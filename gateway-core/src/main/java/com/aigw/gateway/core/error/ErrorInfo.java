package com.aigw.gateway.core.error;

/**
 * 错误信息载体（不依赖 Web；HTTP 输出由 gateway-boot 的适配器完成）。
 */
public record ErrorInfo(String code, int httpStatus, String message) {

    public static ErrorInfo of(ErrorCode code) {
        return new ErrorInfo(code.code(), code.httpStatus(), code.defaultMessage());
    }

    public static ErrorInfo of(ErrorCode code, String message) {
        String msg = message != null ? message : code.defaultMessage();
        return new ErrorInfo(code.code(), code.httpStatus(), msg);
    }

    public static ErrorInfo from(ApiException ex) {
        return new ErrorInfo(ex.code().code(), ex.code().httpStatus(), ex.responseMessage());
    }

    /** 未知异常统一映射为 50003，不向外泄露内部异常文本。 */
    public static ErrorInfo internal(Throwable cause) {
        return of(ErrorCode.INTERNAL_ERROR);
    }

    /** 幂等栅栏 0 行（租约被接管）显式映射为 40902，不误报 PERSIST_ERROR。 */
    public static ErrorInfo leaseLost() {
        return of(ErrorCode.REQUEST_IN_PROGRESS, "请求已失效：租约被其他执行者接管");
    }

    /** 客户端断开 / 取消（仅用于内部审计与日志，不向已断开客户端发送）。 */
    public static ErrorInfo cancelled(String reason) {
        return of(ErrorCode.INTERNAL_ERROR, "请求已取消：" + (reason == null ? "CLIENT_CLOSED" : reason));
    }

    /** 总超时复用 50003，message 固定为「请求处理超时」，便于调用方按文案区分超时。 */
    public static ErrorInfo timeout() {
        return of(ErrorCode.INTERNAL_ERROR, "请求处理超时");
    }
}
