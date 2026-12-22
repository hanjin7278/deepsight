package com.deepsight.dto;

import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 管理员更新账号信息、状态与个性化配额入参（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateUserRequest {

    /** 显示昵称 */
    private String nickname;

    /** 账号状态：ENABLED 启用；DISABLED 禁用 */
    @Pattern(regexp = "^(ENABLED|DISABLED)$", message = "状态仅支持 ENABLED 或 DISABLED")
    private String status;

    /** 账号过期时间，为空表示清空过期限制 */
    private OffsetDateTime expireAt;

    /** 个性化每日调研次数上限，为空则使用默认配置 */
    private Integer dailySessionLimit;

    /** 个性化每日追问次数上限，为空则使用默认配置 */
    private Integer dailyChatLimit;

    /** 个性化每日大模型调用次数上限，为空则使用默认配置 */
    private Integer dailyModelCallLimit;

    /** 备注信息 */
    private String remark;
}
