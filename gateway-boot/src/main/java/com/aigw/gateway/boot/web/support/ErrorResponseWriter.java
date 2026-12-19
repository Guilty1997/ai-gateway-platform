package com.aigw.gateway.boot.web.support;

import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.error.ErrorInfo;
import com.aigw.gateway.core.json.JsonSupport;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Filter 阶段统一 JSON 错误输出（Web 适配器；
 * 不放在 gateway-common 以保持 common 无 Web 依赖）。
 */
public final class ErrorResponseWriter {

    private ErrorResponseWriter() {
    }

    /** Filter 统一错误响应体：{code,message,requestId}，字段只增不改。 */
    public record ErrorBody(String code, String message, String requestId) {
    }

    public static ErrorBody body(ErrorInfo info, String requestId) {
        return new ErrorBody(info.code(), info.message(), requestId);
    }

    public static void writeJson(HttpServletResponse response, ErrorCode code, String message, String requestId)
            throws IOException {
        writeJson(response, ErrorInfo.of(code, message), requestId);
    }

    public static void writeJson(HttpServletResponse response, ErrorInfo info, String requestId) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.resetBuffer();
        response.setStatus(info.httpStatus());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(JsonSupport.writeString(body(info, requestId)));
        response.getWriter().flush();
    }
}
