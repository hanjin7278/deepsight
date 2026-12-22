package com.deepsight.service;

import com.deepsight.common.BizException;
import com.deepsight.common.ErrorCode;
import com.deepsight.common.IpUtils;
import com.deepsight.config.QuotaProperties;
import com.deepsight.entity.SysUser;
import com.deepsight.mapper.SysUserMapper;
import com.deepsight.vo.QuotaStatusVO;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 大模型调用配额校验、原子预留与消耗记账服务。
 * 说明：为什么采用“发起时预留上限、执行中按实际记账”——
 * 单次深度调研需调用大模型约 10~20 次，若仅在每次调用时扣减，可能跑到中途额度耗尽导致报告半途夭折；
 * 因此发起前通过 Redis Lua 脚本一次性原子确认账号与 IP 剩余额度足以支撑单次上限，执行过程中再由 Hook 记录真实调用次数。
 */
@Service
public class QuotaService {

    private static final ZoneId SHANGHAI_ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final long KEY_TTL_SECONDS = 48 * 3600L;

    private final StringRedisTemplate stringRedisTemplate;
    private final QuotaProperties quotaProperties;
    private final SysUserMapper sysUserMapper;
    private final DefaultRedisScript<Long> reserveScript;

    public QuotaService(StringRedisTemplate stringRedisTemplate,
                        QuotaProperties quotaProperties,
                        SysUserMapper sysUserMapper) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.quotaProperties = quotaProperties;
        this.sysUserMapper = sysUserMapper;
        this.reserveScript = new DefaultRedisScript<>();
        this.reserveScript.setLocation(new ClassPathResource("lua/reserve_quota.lua"));
        this.reserveScript.setResultType(Long.class);
    }

    /**
     * 发起深度调研前原子校验并预留一次会话配额（管理员免限额）。
     */
    public void checkAndReserveSessionQuota(Long userId, String clientIp) {
        SysUser user = requireActiveUser(userId);
        if (!quotaProperties.isEnabled() || "ADMIN".equals(user.getRole())) {
            return;
        }
        String day = todayKey();
        String ipKey = IpUtils.toQuotaIpKey(clientIp, quotaProperties.getIpv6PrefixLength());

        int userSessionLimit = resolveLimit(user.getDailySessionLimit(), quotaProperties.getUserDailySessionLimit());
        int userModelLimit = resolveLimit(user.getDailyModelCallLimit(), quotaProperties.getUserDailyModelCallLimit());

        List<String> keys = List.of(
                userSessionKey(day, userId),
                ipSessionKey(day, ipKey),
                userModelKey(day, userId),
                ipModelKey(day, ipKey),
                globalTokenKey(day)
        );
        Long code = stringRedisTemplate.execute(
                reserveScript,
                keys,
                String.valueOf(userSessionLimit),
                String.valueOf(quotaProperties.getIpDailySessionLimit()),
                String.valueOf(userModelLimit),
                String.valueOf(quotaProperties.getIpDailyModelCallLimit()),
                String.valueOf(quotaProperties.getSessionModelCallCap()),
                String.valueOf(KEY_TTL_SECONDS),
                String.valueOf(quotaProperties.getGlobalDailyTokenLimit())
        );
        handleReserveCode(code, "调研");
    }

    /**
     * 发起报告追问前原子校验并预留一次追问配额（管理员免限额）。
     */
    public void checkAndReserveChatQuota(Long userId, String clientIp) {
        SysUser user = requireActiveUser(userId);
        if (!quotaProperties.isEnabled() || "ADMIN".equals(user.getRole())) {
            return;
        }
        String day = todayKey();
        String ipKey = IpUtils.toQuotaIpKey(clientIp, quotaProperties.getIpv6PrefixLength());

        int userChatLimit = resolveLimit(user.getDailyChatLimit(), quotaProperties.getUserDailyChatLimit());
        int userModelLimit = resolveLimit(user.getDailyModelCallLimit(), quotaProperties.getUserDailyModelCallLimit());

        List<String> keys = List.of(
                userChatKey(day, userId),
                ipChatKey(day, ipKey),
                userModelKey(day, userId),
                ipModelKey(day, ipKey),
                globalTokenKey(day)
        );
        Long code = stringRedisTemplate.execute(
                reserveScript,
                keys,
                String.valueOf(userChatLimit),
                String.valueOf(quotaProperties.getIpDailyChatLimit()),
                String.valueOf(userModelLimit),
                String.valueOf(quotaProperties.getIpDailyModelCallLimit()),
                String.valueOf(quotaProperties.getChatModelCallCap()),
                String.valueOf(KEY_TTL_SECONDS),
                String.valueOf(quotaProperties.getGlobalDailyTokenLimit())
        );
        handleReserveCode(code, "追问");
    }

    /**
     * 在每次大模型实际调用完成后累加账号、IP 的模型调用次数及全站 Token 消耗。
     */
    public void recordModelUsage(Long userId, String clientIp, long tokensUsed) {
        String day = todayKey();
        String ipKey = IpUtils.toQuotaIpKey(clientIp, quotaProperties.getIpv6PrefixLength());
        Duration ttl = Duration.ofSeconds(KEY_TTL_SECONDS);

        incrementWithExpire(userModelKey(day, userId), 1L, ttl);
        incrementWithExpire(ipModelKey(day, ipKey), 1L, ttl);
        if (tokensUsed > 0) {
            incrementWithExpire(globalTokenKey(day), tokensUsed, ttl);
        }
    }

    /**
     * 查询指定用户今日已用调研会话次数（供管理后台账号列表展示）。
     */
    public int getUserTodaySessions(Long userId) {
        return readInt(userSessionKey(todayKey(), userId));
    }

    /**
     * 查询指定用户今日已消耗大模型调用次数（供管理后台账号列表展示）。
     */
    public int getUserTodayModelCalls(Long userId) {
        return readInt(userModelKey(todayKey(), userId));
    }

    /**
     * 查询当前登录用户与客户端 IP 今日剩余配额详情。
     */
    public QuotaStatusVO getQuotaStatus(Long userId, String clientIp) {
        SysUser user = requireActiveUser(userId);
        String day = todayKey();
        String ipKey = IpUtils.toQuotaIpKey(clientIp, quotaProperties.getIpv6PrefixLength());

        int userSessionLimit = resolveLimit(user.getDailySessionLimit(), quotaProperties.getUserDailySessionLimit());
        int userChatLimit = resolveLimit(user.getDailyChatLimit(), quotaProperties.getUserDailyChatLimit());
        int userModelLimit = resolveLimit(user.getDailyModelCallLimit(), quotaProperties.getUserDailyModelCallLimit());

        int userUsedSessions = readInt(userSessionKey(day, userId));
        int userUsedChats = readInt(userChatKey(day, userId));
        int userUsedModels = readInt(userModelKey(day, userId));

        int ipUsedSessions = readInt(ipSessionKey(day, ipKey));
        int ipUsedChats = readInt(ipChatKey(day, ipKey));
        int ipUsedModels = readInt(ipModelKey(day, ipKey));

        boolean enforced = quotaProperties.isEnabled() && !"ADMIN".equals(user.getRole());
        int remSessions = enforced
                ? Math.max(0, Math.min(userSessionLimit - userUsedSessions,
                quotaProperties.getIpDailySessionLimit() - ipUsedSessions))
                : 999;
        int remChats = enforced
                ? Math.max(0, Math.min(userChatLimit - userUsedChats,
                quotaProperties.getIpDailyChatLimit() - ipUsedChats))
                : 999;

        return new QuotaStatusVO(
                enforced,
                remSessions,
                remChats,
                userUsedSessions,
                userSessionLimit,
                ipUsedSessions,
                quotaProperties.getIpDailySessionLimit(),
                userUsedModels,
                userModelLimit,
                ipUsedModels,
                quotaProperties.getIpDailyModelCallLimit()
        );
    }

    private void handleReserveCode(Long code, String actionLabel) {
        if (code != null && code == 1L) {
            return;
        }
        int err = code == null ? -99 : code.intValue();
        String message = switch (err) {
            case -1 -> "当前账号今日实时" + actionLabel + "次数已用完，可体验精选课题回放（次日 0 点重置）";
            case -2 -> "当前网络 IP 今日实时" + actionLabel + "次数已达上限，可体验精选课题回放（次日 0 点重置）";
            case -3, -4 -> "今日剩余大模型调用额度不足以完成本次" + actionLabel + "，可体验精选课题回放（次日 0 点重置）";
            case -5 -> "全站今日实时推理 Token 预算已达上限，当前仅开放精选课题回放";
            default -> ErrorCode.QUOTA_EXCEEDED.getDefaultMessage();
        };
        throw new BizException(ErrorCode.QUOTA_EXCEEDED, message);
    }

    private SysUser requireActiveUser(Long userId) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null || !"ENABLED".equals(user.getStatus())) {
            throw new BizException(ErrorCode.ACCOUNT_DISABLED);
        }
        return user;
    }

    private int resolveLimit(Integer customLimit, int defaultLimit) {
        return (customLimit != null && customLimit > 0) ? customLimit : defaultLimit;
    }

    private int readInt(String key) {
        String val = stringRedisTemplate.opsForValue().get(key);
        if (val == null || val.isBlank()) {
            return 0;
        }
        try {
            return Integer.parseInt(val);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private void incrementWithExpire(String key, long delta, Duration ttl) {
        Long after = stringRedisTemplate.opsForValue().increment(key, delta);
        if (after != null && after == delta) {
            stringRedisTemplate.expire(key, ttl);
        }
    }

    private String todayKey() {
        return LocalDate.now(SHANGHAI_ZONE).format(DAY_FMT);
    }

    private String userSessionKey(String day, Long userId) {
        return "ds:quota:" + day + ":user:" + userId + ":session";
    }

    private String userChatKey(String day, Long userId) {
        return "ds:quota:" + day + ":user:" + userId + ":chat";
    }

    private String userModelKey(String day, Long userId) {
        return "ds:quota:" + day + ":user:" + userId + ":model";
    }

    private String ipSessionKey(String day, String ipKey) {
        return "ds:quota:" + day + ":ip:" + ipKey + ":session";
    }

    private String ipChatKey(String day, String ipKey) {
        return "ds:quota:" + day + ":ip:" + ipKey + ":chat";
    }

    private String ipModelKey(String day, String ipKey) {
        return "ds:quota:" + day + ":ip:" + ipKey + ":model";
    }

    private String globalTokenKey(String day) {
        return "ds:quota:" + day + ":global:tokens";
    }
}
