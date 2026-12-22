package com.deepsight.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.deepsight.common.Result;
import com.deepsight.dto.CreateUserRequest;
import com.deepsight.dto.UpdateUserRequest;
import com.deepsight.service.UserService;
import com.deepsight.vo.CreatedUserCredentialVO;
import com.deepsight.vo.LoginLogVO;
import com.deepsight.vo.UserAdminVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理员账号与登录审计控制器（受 SaInterceptor /api/admin/** 角色 ADMIN 保护）。
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class UserAdminController {

    private final UserService userService;

    /** 获取全部账号列表及今日实时配额用量 */
    @GetMapping("/users")
    public Result<List<UserAdminVO>> listUsers() {
        return Result.ok(userService.listUsers());
    }

    /** 新建 GUEST 体验账号并返回一次性明文密码 */
    @PostMapping("/users")
    public Result<CreatedUserCredentialVO> createUser(@Valid @RequestBody CreateUserRequest request) {
        return Result.ok(userService.createGuestUser(request));
    }

    /** 修改指定账号状态、过期时间或个性化额度 */
    @PutMapping("/users/{id}")
    public Result<UserAdminVO> updateUser(@PathVariable("id") Long id,
                                          @Valid @RequestBody UpdateUserRequest request) {
        Long operatorId = StpUtil.getLoginIdAsLong();
        return Result.ok(userService.updateUser(id, request, operatorId));
    }

    /** 重置指定账号的随机密码并强制踢下线其全部活跃会话 */
    @PostMapping("/users/{id}/reset-password")
    public Result<CreatedUserCredentialVO> resetPassword(@PathVariable("id") Long id) {
        Long operatorId = StpUtil.getLoginIdAsLong();
        return Result.ok(userService.resetPassword(id, operatorId));
    }

    /** 查看最近 100 条登录成功与失败审计日志 */
    @GetMapping("/login-logs")
    public Result<List<LoginLogVO>> listLoginLogs() {
        return Result.ok(userService.listRecentLoginLogs());
    }
}
