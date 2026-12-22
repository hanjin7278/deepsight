package com.deepsight.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 管理后台展示的登录审计日志视图对象（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoginLogVO {

    /** 日志主键 ID */
    private Long id;

    /** 关联用户 ID */
    private Long userId;

    /** 登录用户名 */
    private String username;

    /** 客户端真实 IP */
    private String clientIp;

    /** 客户端 User-Agent */
    private String userAgent;

    /** 是否登录成功 */
    private Boolean success;

    /** 失败原因说明 */
    private String failReason;

    /** 登录时间 */
    private OffsetDateTime createdAt;
}
