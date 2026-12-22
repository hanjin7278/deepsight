package com.deepsight.service;

import com.deepsight.entity.SysLoginLog;
import com.deepsight.mapper.SysLoginLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

/**
 * 登录审计日志写入服务。
 * 说明：独立使用 REQUIRES_NEW 事务传播级别，确保在登录认证抛出业务异常时失败审计日志不会随外层事务一起回滚。
 */
@Service
@RequiredArgsConstructor
public class LoginLogService {

    private final SysLoginLogMapper sysLoginLogMapper;

    /**
     * 记录一次登录尝试结果。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(Long userId, String username, String clientIp, String userAgent, boolean success, String failReason) {
        SysLoginLog logItem = new SysLoginLog();
        logItem.setUserId(userId);
        logItem.setUsername(username == null ? "" : username);
        logItem.setClientIp(clientIp == null ? "unknown" : clientIp);
        if (userAgent != null && userAgent.length() > 500) {
            logItem.setUserAgent(userAgent.substring(0, 500));
        } else {
            logItem.setUserAgent(userAgent);
        }
        logItem.setSuccess(success);
        logItem.setFailReason(failReason);
        logItem.setCreatedAt(OffsetDateTime.now());
        sysLoginLogMapper.insert(logItem);
    }
}
