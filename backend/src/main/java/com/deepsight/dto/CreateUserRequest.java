package com.deepsight.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 管理员新建体验账号入参（POJO）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateUserRequest {

    /** 登录用户名（字母、数字、下划线或连字符，3~32 位） */
    @NotBlank(message = "用户名不能为空")
    @Pattern(regexp = "^[a-zA-Z0-9_-]{3,32}$", message = "用户名需为 3~32 位字母、数字、下划线或连字符")
    private String username;

    /** 显示昵称，如“某互联网公司面试官” */
    private String nickname;

    /** 账号过期时间，为空表示永不过期 */
    private OffsetDateTime expireAt;

    /** 个性化每日调研次数上限，为空则沿用默认配置 */
    private Integer dailySessionLimit;

    /** 个性化每日追问次数上限，为空则沿用默认配置 */
    private Integer dailyChatLimit;

    /** 个性化每日大模型调用次数上限，为空则沿用默认配置 */
    private Integer dailyModelCallLimit;

    /** 备注信息（例如投递公司与岗位） */
    private String remark;
}
