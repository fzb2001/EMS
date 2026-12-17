package com.ems.common.web;

/**
 * 业务异常：由 GlobalExceptionHandler 转为 HTTP 状态码与 code 一致的统一响应体。
 * code 使用 HTTP 语义码：400 参数/状态非法、401 未登录、403 无权限、404 不存在、409 冲突、500 服务异常。
 */
public class BizException extends RuntimeException {

    private final int code;
    private final Object data;

    public BizException(int code, String message) {
        this(code, message, null);
    }

    public BizException(int code, String message, Object data) {
        super(message);
        this.code = code;
        this.data = data;
    }

    public static BizException badRequest(String message) {
        return new BizException(400, message);
    }

    public static BizException unauthorized(String message) {
        return new BizException(401, message);
    }

    public static BizException forbidden(String message) {
        return new BizException(403, message);
    }

    public static BizException notFound(String message) {
        return new BizException(404, message);
    }

    public static BizException conflict(String message) {
        return new BizException(409, message);
    }

    public static BizException conflict(String message, Object data) {
        return new BizException(409, message, data);
    }

    public int getCode() {
        return code;
    }

    public Object getData() {
        return data;
    }
}
