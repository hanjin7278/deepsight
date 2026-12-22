package com.deepsight.common;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * 统一业务错误码枚举（关联对应的 HTTP 状态码）。
 */
@Getter
public enum ErrorCode {

    BAD_REQUEST(40000, HttpStatus.BAD_REQUEST, "请求参数不合法"),
    UNAUTHORIZED(40100, HttpStatus.UNAUTHORIZED, "请先登录后再访问"),
    AUTH_FAILED(40101, HttpStatus.UNAUTHORIZED, "用户名或密码错误"),
    ACCOUNT_LOCKED(40102, HttpStatus.TOO_MANY_REQUESTS, "登录失败次数过多，请 15 分钟后再试"),
    FORBIDDEN(40300, HttpStatus.FORBIDDEN, "当前账号无权限执行该操作"),
    ACCOUNT_DISABLED(40301, HttpStatus.FORBIDDEN, "当前账号已被禁用或已过期"),
    NOT_FOUND(40400, HttpStatus.NOT_FOUND, "请求的资源不存在"),
    CONFLICT(40900, HttpStatus.CONFLICT, "当前资源状态冲突，无法执行该操作"),
    QUOTA_EXCEEDED(42900, HttpStatus.TOO_MANY_REQUESTS, "今日实时调研次数已用完，可体验精选课题回放"),
    INTERNAL_ERROR(50000, HttpStatus.INTERNAL_SERVER_ERROR, "服务内部繁忙，请稍后重试");

    /** 业务错误码 */
    private final int code;

    /** 对应的 HTTP 响应状态码 */
    private final HttpStatus httpStatus;

    /** 默认中文错误描述 */
    private final String defaultMessage;

    ErrorCode(int code, HttpStatus httpStatus, String defaultMessage) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }
}
