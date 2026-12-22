package com.deepsight.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 新建账号或重置密码后一次性返回给管理员的明文凭据对象（POJO）。
 * 说明：服务端仅存储 BCrypt 哈希，明文密码仅在本次响应弹窗中展示一次。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreatedUserCredentialVO {

    /** 用户主键 ID */
    private Long userId;

    /** 登录用户名 */
    private String username;

    /** 一次性明文随机密码 */
    private String plainPassword;
}
