package com.aigw.gateway.core.error;

/**
 * 业务异常：携带 {@link ErrorCode} 与可选 detail（覆盖默认 message 时使用）。
 */
public class ApiException extends RuntimeException {

    private final ErrorCode code;
    private final String detail;

    public ApiException(ErrorCode code) {
        this(code, null, null);
    }

    public ApiException(ErrorCode code, String detail) {
        this(code, detail, null);
    }

    public ApiException(ErrorCode code, String detail, Throwable cause) {
        super(detail != null ? detail : code.defaultMessage(), cause);
        this.code = code;
        this.detail = detail;
    }

    public ErrorCode code() {
        return code;
    }

    public String detail() {
        return detail;
    }

    /** 返回对外响应中使用的 message（detail 优先，否则默认文案）。 */
    public String responseMessage() {
        return detail != null ? detail : code.defaultMessage();
    }
}
