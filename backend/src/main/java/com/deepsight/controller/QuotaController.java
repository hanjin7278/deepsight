package com.deepsight.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.deepsight.common.IpUtils;
import com.deepsight.common.Result;
import com.deepsight.config.QuotaProperties;
import com.deepsight.service.QuotaService;
import com.deepsight.vo.QuotaStatusVO;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 调用配额查询控制器（供前端顶部状态栏展示今日剩余次数）。
 */
@RestController
@RequestMapping("/api/quota")
@RequiredArgsConstructor
public class QuotaController {

    private final QuotaService quotaService;
    private final QuotaProperties quotaProperties;

    /** 查询当前登录用户与客户端 IP 今日剩余配额 */
    @GetMapping("/me")
    public Result<QuotaStatusVO> myQuota(HttpServletRequest servletRequest) {
        Long userId = StpUtil.getLoginIdAsLong();
        String clientIp = IpUtils.extractClientIp(servletRequest, quotaProperties.getTrustedProxies());
        return Result.ok(quotaService.getQuotaStatus(userId, clientIp));
    }
}
