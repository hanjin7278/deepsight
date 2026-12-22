package com.deepsight.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.deepsight.common.BizException;
import com.deepsight.common.ErrorCode;
import com.deepsight.common.IpUtils;
import com.deepsight.config.QuotaProperties;
import com.deepsight.dto.LoginRequest;
import com.deepsight.entity.SysUser;
import com.deepsight.mapper.SysUserMapper;
import com.deepsight.vo.UserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.OffsetDateTime;

/**
 * 登录认证、暴力破解防护与当前用户会话服务。
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    /** 15 分钟窗口内允许的最大连续密码错误次数 */
    private static final int MAX_LOGIN_FAILURES = 5;

    /** 触发防爆破锁定后的冷却时长 */
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final SysUserMapper sysUserMapper;
    private final PasswordEncoder passwordEncoder;
    private final StringRedisTemplate stringRedisTemplate;
    private final QuotaProperties quotaProperties;
    private final LoginLogService loginLogService;

    /**
     * 校验用户名密码、执行防爆破检查并建立 Sa-Token Redis 会话。
     *
     * @param request   登录入参
     * @param clientIp  客户端真实 IP
     * @param userAgent 客户端 User-Agent
     * @return 脱敏后的用户信息视图对象
     */
    @Transactional
    public UserVO login(LoginRequest request, String clientIp, String userAgent) {
        String username = request.getUsername().trim();
        String ipKey = IpUtils.toQuotaIpKey(clientIp, quotaProperties.getIpv6PrefixLength());
        String ipFailKey = "ds:login:fail:ip:" + ipKey;
        String userFailKey = "ds:login:fail:user:" + username;

        if (readCount(ipFailKey) >= MAX_LOGIN_FAILURES || readCount(userFailKey) >= MAX_LOGIN_FAILURES) {
            loginLogService.record(null, username, clientIp, userAgent, false, "触发连续失败锁定");
            throw new BizException(ErrorCode.ACCOUNT_LOCKED);
        }

        SysUser user = sysUserMapper.selectOne(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username)
        );
        if (user == null || !passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            incrementFailCounter(ipFailKey);
            incrementFailCounter(userFailKey);
            loginLogService.record(user == null ? null : user.getId(), username, clientIp, userAgent, false, "用户名或密码错误");
            throw new BizException(ErrorCode.AUTH_FAILED);
        }

        if (!"ENABLED".equals(user.getStatus())) {
            loginLogService.record(user.getId(), username, clientIp, userAgent, false, "账号已禁用");
            throw new BizException(ErrorCode.ACCOUNT_DISABLED);
        }
        if (user.getExpireAt() != null && user.getExpireAt().isBefore(OffsetDateTime.now())) {
            loginLogService.record(user.getId(), username, clientIp, userAgent, false, "账号已过期");
            throw new BizException(ErrorCode.ACCOUNT_DISABLED, "该体验账号已过期，请联系管理员获取新账号");
        }

        // 登录成功后清除该账号的失败计数
        stringRedisTemplate.delete(userFailKey);

        user.setLastLoginAt(OffsetDateTime.now());
        user.setLastLoginIp(clientIp);
        user.setUpdatedAt(OffsetDateTime.now());
        sysUserMapper.updateById(user);

        loginLogService.record(user.getId(), username, clientIp, userAgent, true, null);

        StpUtil.login(user.getId());
        UserVO userVO = toVO(user);
        StpUtil.getSession().set("currentUser", userVO);
        return userVO;
    }

    /**
     * 退出当前会话。
     */
    public void logout() {
        StpUtil.logout();
    }

    /**
     * 获取当前登录用户信息，并兜底校验账号未禁用、未过期。
     */
    public UserVO currentUser() {
        Long userId = StpUtil.getLoginIdAsLong();
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null || !"ENABLED".equals(user.getStatus())
                || (user.getExpireAt() != null && user.getExpireAt().isBefore(OffsetDateTime.now()))) {
            StpUtil.logout();
            throw new BizException(ErrorCode.ACCOUNT_DISABLED);
        }
        return toVO(user);
    }

    /**
     * 重置指定账号的密码并强制踢掉该账号所有已登录会话。
     */
    @Transactional
    public void resetPasswordAndKickout(Long userId, String newRawPassword) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        user.setPasswordHash(passwordEncoder.encode(newRawPassword));
        user.setPasswordUpdatedAt(OffsetDateTime.now());
        user.setUpdatedAt(OffsetDateTime.now());
        sysUserMapper.updateById(user);
        StpUtil.logout(userId);
    }

    private int readCount(String key) {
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

    private void incrementFailCounter(String key) {
        Long count = stringRedisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            stringRedisTemplate.expire(key, LOCK_DURATION);
        }
    }

    private UserVO toVO(SysUser user) {
        return new UserVO(
                user.getId(),
                user.getUsername(),
                user.getNickname(),
                user.getRole(),
                user.getExpireAt()
        );
    }
}
