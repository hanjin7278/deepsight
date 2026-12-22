package com.deepsight.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 系统登录审计日志实体类，对应表 sys_login_log。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@TableName("sys_login_log")
public class SysLoginLog {

    /** 日志自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关联用户 ID，用户名不存在时为空 */
    private Long userId;

    /** 尝试登录的用户名 */
    private String username;

    /** 客户端真实 IP 地址 */
    private String clientIp;

    /** 浏览器或客户端 User-Agent 标识 */
    private String userAgent;

    /** 是否登录成功 */
    private Boolean success;

    /** 登录失败原因说明，成功时为空 */
    private String failReason;

    /** 登录发生时间 */
    private OffsetDateTime createdAt;
}
