package com.deepsight.controller;

import com.deepsight.common.IpUtils;
import com.deepsight.common.Result;
import com.deepsight.config.QuotaProperties;
import com.deepsight.dto.LoginRequest;
import com.deepsight.service.AuthService;
import com.deepsight.vo.UserVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 登录认证控制器（MVC 控制层）。
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final QuotaProperties quotaProperties;

    /** 用户名密码登录 */
    @PostMapping("/login")
    public Result<UserVO> login(@Valid @RequestBody LoginRequest request, HttpServletRequest servletRequest) {
        String clientIp = IpUtils.extractClientIp(servletRequest, quotaProperties.getTrustedProxies());
        String userAgent = servletRequest.getHeader("User-Agent");
        return Result.ok(authService.login(request, clientIp, userAgent));
    }

    /** 退出当前会话 */
    @PostMapping("/logout")
    public Result<Void> logout() {
        authService.logout();
        return Result.ok();
    }

    /** 查询当前已登录用户信息 */
    @GetMapping("/me")
    public Result<UserVO> me() {
        return Result.ok(authService.currentUser());
    }
}
