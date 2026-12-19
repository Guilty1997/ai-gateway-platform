package com.aigw.gateway.core.client;

/** 模型调用不可恢复异常（上游错误、超时、协议错误等）。 */
public class ModelException extends RuntimeException {

    private final boolean retryable;

    public ModelException(String message, boolean retryable) {
        super(message);
        this.retryable = retryable;
    }

    public ModelException(String message, Throwable cause, boolean retryable) {
        super(message, cause);
        this.retryable = retryable;
    }

    public boolean isRetryable() {
        return retryable;
    }

    public static ModelException timeout(String message, Throwable cause) {
        return new ModelException(message, cause, false);
    }

    public static ModelException upstream(String message, Throwable cause, boolean retryable) {
        return new ModelException(message, cause, retryable);
    }
}
