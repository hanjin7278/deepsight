package com.deepsight.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 用户名密码登录请求入参（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoginRequest {

    /** 登录用户名 */
    @NotBlank(message = "用户名不能为空")
    private String username;

    /** 登录密码明文（仅经 HTTPS 传输，服务端不记录日志） */
    @NotBlank(message = "密码不能为空")
    private String password;
}
