package com.deepsight.common;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 统一接口响应包装对象（POJO）。
 *
 * @param <T> 响应业务数据类型
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Result<T> {

    /** 业务状态码：0 表示成功，非 0 表示异常 */
    private int code;

    /** 提示信息 */
    private String message;

    /** 响应业务数据载荷 */
    private T data;

    /**
     * 构造成功响应。
     */
    public static <T> Result<T> ok(T data) {
        return new Result<>(0, "ok", data);
    }

    /**
     * 构造无载荷的成功响应。
     */
    public static Result<Void> ok() {
        return new Result<>(0, "ok", null);
    }

    /**
     * 构造失败响应。
     */
    public static <T> Result<T> fail(int code, String message) {
        return new Result<>(code, message, null);
    }

    /**
     * 按标准错误码构造失败响应。
     */
    public static <T> Result<T> fail(ErrorCode errorCode, String customMessage) {
        String msg = (customMessage == null || customMessage.isBlank())
                ? errorCode.getDefaultMessage()
                : customMessage;
        return new Result<>(errorCode.getCode(), msg, null);
    }
}
