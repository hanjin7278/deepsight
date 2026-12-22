package com.deepsight.common;

import lombok.Getter;

/**
 * 通用业务异常，由全局异常处理器转换为对应的 HTTP 状态码与 Result 结构。
 */
@Getter
public class BizException extends RuntimeException {

    /** 关联的业务错误码枚举 */
    private final ErrorCode errorCode;

    public BizException(ErrorCode errorCode) {
        super(errorCode.getDefaultMessage());
        this.errorCode = errorCode;
    }

    public BizException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
