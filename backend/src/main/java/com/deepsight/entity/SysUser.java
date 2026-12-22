package com.deepsight.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 系统用户实体类，对应数据库表 sys_user。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@TableName("sys_user")
public class SysUser {

    /** 用户自增主键 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 登录用户名，全局唯一 */
    private String username;

    /** 登录密码的 BCrypt 哈希值，严禁存储明文或返回给前端 */
    private String passwordHash;

    /** 用户显示名称 */
    private String nickname;

    /** 用户角色：ADMIN 管理员；GUEST 体验用户 */
    private String role;

    /** 账号状态：ENABLED 启用；DISABLED 禁用 */
    private String status;

    /** 账号过期时间，为空表示永不过期 */
    private OffsetDateTime expireAt;

    /** 该账号每日可发起调研次数上限，为空则采用全局默认配置 */
    private Integer dailySessionLimit;

    /** 该账号每日可发起报告追问次数上限，为空则采用全局默认配置 */
    private Integer dailyChatLimit;

    /** 该账号每日可消耗的大模型调用次数上限，为空则采用全局默认配置 */
    private Integer dailyModelCallLimit;

    /** 最近一次设置或重置密码的时间 */
    private OffsetDateTime passwordUpdatedAt;

    /** 最近一次登录成功时间 */
    private OffsetDateTime lastLoginAt;

    /** 最近一次登录成功的客户端 IP */
    private String lastLoginIp;

    /** 备注说明 */
    private String remark;

    /** 记录创建时间 */
    private OffsetDateTime createdAt;

    /** 记录最后更新时间 */
    private OffsetDateTime updatedAt;
}
