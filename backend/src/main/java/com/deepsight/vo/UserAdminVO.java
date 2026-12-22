package com.deepsight.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 管理后台展示的用户账号详情视图对象（脱敏不含密码哈希，附带今日实时用量）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserAdminVO {

    /** 用户主键 ID */
    private Long id;

    /** 登录用户名 */
    private String username;

    /** 显示昵称 */
    private String nickname;

    /** 角色：ADMIN / GUEST */
    private String role;

    /** 状态：ENABLED / DISABLED */
    private String status;

    /** 账号过期时间 */
    private OffsetDateTime expireAt;

    /** 个性化每日调研次数上限 */
    private Integer dailySessionLimit;

    /** 个性化每日追问次数上限 */
    private Integer dailyChatLimit;

    /** 个性化每日大模型调用次数上限 */
    private Integer dailyModelCallLimit;

    /** 今日已发起调研次数（来自 Redis 实时统计） */
    private int todayUsedSessions;

    /** 今日已消耗大模型调用次数（来自 Redis 实时统计） */
    private int todayUsedModelCalls;

    /** 最近一次密码重置时间 */
    private OffsetDateTime passwordUpdatedAt;

    /** 最近一次登录成功时间 */
    private OffsetDateTime lastLoginAt;

    /** 最近一次登录成功 IP */
    private String lastLoginIp;

    /** 备注信息 */
    private String remark;

    /** 创建时间 */
    private OffsetDateTime createdAt;
}
