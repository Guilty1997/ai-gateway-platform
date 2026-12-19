package com.aigw.gateway.boot.web.support;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Controller 内异常统一响应（Filter 阶段异常由 ErrorResponseWriter 直接输出）。 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponseWriter.ErrorBody> handleApiException(ApiException ex) {
        ErrorInfo info = ErrorInfo.from(ex);
        String requestId = null;
        return ResponseEntity.status(info.httpStatus()).body(ErrorResponseWriter.body(info, requestId));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponseWriter.ErrorBody> handleUnexpected(Exception ex) {
        log.error("unhandled exception", ex);
        ErrorInfo info = ErrorInfo.internal(ex);
        return ResponseEntity.status(info.httpStatus()).body(ErrorResponseWriter.body(info, null));
    }
}
