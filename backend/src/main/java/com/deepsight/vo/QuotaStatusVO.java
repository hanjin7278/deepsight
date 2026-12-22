package com.deepsight.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 当前登录账号与客户端 IP 今日调用额度视图对象（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class QuotaStatusVO {

    /** 是否受配额限制（ADMIN 账号或关闭配额时为 false） */
    private boolean quotaEnabled;

    /** 前端顶栏直接展示的今日当前有效剩余调研次数（取账号剩余与 IP 剩余的较小值） */
    private int effectiveRemainingSessions;

    /** 前端直接展示的今日当前有效剩余追问次数（取账号剩余与 IP 剩余的较小值） */
    private int effectiveRemainingChats;

    /** 账号今日已用调研次数 */
    private int userUsedSessions;

    /** 账号今日调研次数上限 */
    private int userSessionLimit;

    /** 客户端 IP 今日已用调研次数 */
    private int ipUsedSessions;

    /** 客户端 IP 今日调研次数上限 */
    private int ipSessionLimit;

    /** 账号今日已消耗大模型调用次数 */
    private int userUsedModelCalls;

    /** 账号今日大模型调用次数上限 */
    private int userModelCallLimit;

    /** 客户端 IP 今日已消耗大模型调用次数 */
    private int ipUsedModelCalls;

    /** 客户端 IP 今日大模型调用次数上限 */
    private int ipModelCallLimit;
}
