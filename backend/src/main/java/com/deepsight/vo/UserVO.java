package com.deepsight.vo;

import cn.dev33.satoken.json.SaJsonType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.OffsetDateTime;

/**
 * 返回给前端的当前登录用户视图对象（POJO，脱敏不包含密码哈希，支持存入 Sa-Token Redis 会话）。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserVO implements SaJsonType, Serializable {

    /** 用户 ID */
    private Long id;

    /** 登录用户名 */
    private String username;

    /** 用户显示昵称 */
    private String nickname;

    /** 角色：ADMIN 管理员；GUEST 体验用户 */
    private String role;

    /** 账号过期时间，为空表示永不过期 */
    private OffsetDateTime expireAt;
}
