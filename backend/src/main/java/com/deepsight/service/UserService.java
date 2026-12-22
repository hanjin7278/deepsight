package com.deepsight.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.deepsight.common.BizException;
import com.deepsight.common.ErrorCode;
import com.deepsight.dto.CreateUserRequest;
import com.deepsight.dto.UpdateUserRequest;
import com.deepsight.entity.SysLoginLog;
import com.deepsight.entity.SysUser;
import com.deepsight.mapper.SysLoginLogMapper;
import com.deepsight.mapper.SysUserMapper;
import com.deepsight.vo.CreatedUserCredentialVO;
import com.deepsight.vo.LoginLogVO;
import com.deepsight.vo.UserAdminVO;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 管理员账号管理服务：负责创建面试体验账号、调整个性化额度、启停账号、重置随机密码及查看登录日志。
 */
@Service
@RequiredArgsConstructor
public class UserService {

    /** 排除易混淆字符（0/O/1/l/I）后的随机密码字符表 */
    private static final String PASSWORD_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
    private static final int RANDOM_PASSWORD_LENGTH = 12;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final SysUserMapper sysUserMapper;
    private final SysLoginLogMapper sysLoginLogMapper;
    private final PasswordEncoder passwordEncoder;
    private final AuthService authService;
    private final QuotaService quotaService;

    /**
     * 查询全部账号及其实时今日配额消耗。
     */
    public List<UserAdminVO> listUsers() {
        List<SysUser> users = sysUserMapper.selectList(
                new LambdaQueryWrapper<SysUser>().orderByAsc(SysUser::getId)
        );
        return users.stream().map(this::toAdminVO).collect(Collectors.toList());
    }

    /**
     * 创建新的 GUEST 体验账号并生成 12 位一次性随机明文密码。
     */
    @Transactional
    public CreatedUserCredentialVO createGuestUser(CreateUserRequest request) {
        String username = request.getUsername().trim();
        Long exists = sysUserMapper.selectCount(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username)
        );
        if (exists != null && exists > 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "用户名已存在: " + username);
        }

        String rawPassword = generateRandomPassword();
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setNickname(request.getNickname() == null || request.getNickname().isBlank()
                ? username
                : request.getNickname().trim());
        user.setRole("GUEST");
        user.setStatus("ENABLED");
        user.setExpireAt(request.getExpireAt());
        user.setDailySessionLimit(request.getDailySessionLimit());
        user.setDailyChatLimit(request.getDailyChatLimit());
        user.setDailyModelCallLimit(request.getDailyModelCallLimit());
        user.setPasswordUpdatedAt(OffsetDateTime.now());
        user.setRemark(request.getRemark());
        sysUserMapper.insert(user);

        return new CreatedUserCredentialVO(user.getId(), user.getUsername(), rawPassword);
    }

    /**
     * 修改指定账号的状态、过期时间、个性化额度与备注；禁用或已过期时立即踢下线。
     */
    @Transactional
    public UserAdminVO updateUser(Long userId, UpdateUserRequest request, Long operatorUserId) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        if (userId.equals(operatorUserId) && "DISABLED".equals(request.getStatus())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "禁止禁用当前正在操作的管理员自身账号");
        }

        if (request.getNickname() != null) {
            user.setNickname(request.getNickname().trim());
        }
        if (request.getStatus() != null) {
            user.setStatus(request.getStatus());
        }
        user.setExpireAt(request.getExpireAt());
        user.setDailySessionLimit(request.getDailySessionLimit());
        user.setDailyChatLimit(request.getDailyChatLimit());
        user.setDailyModelCallLimit(request.getDailyModelCallLimit());
        user.setRemark(request.getRemark());
        user.setUpdatedAt(OffsetDateTime.now());
        sysUserMapper.updateById(user);

        if ("DISABLED".equals(user.getStatus())
                || (user.getExpireAt() != null && user.getExpireAt().isBefore(OffsetDateTime.now()))) {
            StpUtil.logout(userId);
        }
        return toAdminVO(user);
    }

    /**
     * 重置指定账号的随机密码并立即踢下线所有旧会话，返回一次性新密码明文。
     *
     * @param userId     被重置口令的账号 ID
     * @param operatorId 当前操作的管理员 ID；禁止重置自己：重置会立刻踢掉自己的会话，
     *                   页面来不及展示新口令，管理员将丢失登录能力
     */
    @Transactional
    public CreatedUserCredentialVO resetPassword(Long userId, Long operatorId) {
        if (userId.equals(operatorId)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不能重置自己的口令（会立即踢下线且无法看到新口令）");
        }
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在");
        }
        String newPassword = generateRandomPassword();
        authService.resetPasswordAndKickout(userId, newPassword);
        return new CreatedUserCredentialVO(user.getId(), user.getUsername(), newPassword);
    }

    /**
     * 查询最近 100 条登录审计记录（方便查看面试官何时登录体验）。
     */
    public List<LoginLogVO> listRecentLoginLogs() {
        List<SysLoginLog> logs = sysLoginLogMapper.selectList(
                new LambdaQueryWrapper<SysLoginLog>()
                        .orderByDesc(SysLoginLog::getId)
                        .last("LIMIT 100")
        );
        return logs.stream()
                .map(item -> new LoginLogVO(
                        item.getId(),
                        item.getUserId(),
                        item.getUsername(),
                        item.getClientIp(),
                        item.getUserAgent(),
                        item.getSuccess(),
                        item.getFailReason(),
                        item.getCreatedAt()
                ))
                .collect(Collectors.toList());
    }

    private String generateRandomPassword() {
        StringBuilder sb = new StringBuilder(RANDOM_PASSWORD_LENGTH);
        for (int i = 0; i < RANDOM_PASSWORD_LENGTH; i++) {
            sb.append(PASSWORD_ALPHABET.charAt(SECURE_RANDOM.nextInt(PASSWORD_ALPHABET.length())));
        }
        return sb.toString();
    }

    private UserAdminVO toAdminVO(SysUser user) {
        return new UserAdminVO(
                user.getId(),
                user.getUsername(),
                user.getNickname(),
                user.getRole(),
                user.getStatus(),
                user.getExpireAt(),
                user.getDailySessionLimit(),
                user.getDailyChatLimit(),
                user.getDailyModelCallLimit(),
                quotaService.getUserTodaySessions(user.getId()),
                quotaService.getUserTodayModelCalls(user.getId()),
                user.getPasswordUpdatedAt(),
                user.getLastLoginAt(),
                user.getLastLoginIp(),
                user.getRemark(),
                user.getCreatedAt()
        );
    }
}
