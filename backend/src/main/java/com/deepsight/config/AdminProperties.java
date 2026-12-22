package com.deepsight.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 初始管理员账号自动引导配置属性（对应 deepsight.admin.*）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "deepsight.admin")
public class AdminProperties {

    /** 初始管理员登录用户名，默认 admin */
    private String username = "admin";

    /** 初始管理员明文密码（仅在数据库中不存在任何 ADMIN 账号且非空时用于首次初始化，严禁硬编码在配置文件中） */
    private String password = "";
}
