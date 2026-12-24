package com.aigw.gateway.boot.web.api.filter;

import com.aigw.gateway.boot.web.support.ErrorResponseWriter;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.io.InputStream;
import java.util.Enumeration;
import java.util.Set;

/**
 * 缓存签名业务接口的原始 body（≤1 MiB）、校验 Content-Encoding、拒绝重复认证头。
 */
public final class RawBodyCachingFilter extends OncePerRequestFilter {

    public static final String BODY_ATTRIBUTE = "gateway.rawBody";
    private static final int MAX_BODY_BYTES = 1024 * 1024;
    private static final Set<String> PATHS = Set.of("/api/ai/chat", "/api/app/users/sync");
    private static final String[] AUTH_HEADERS = {
            "X-App-Id", "X-User-Id", "X-Timestamp", "X-Nonce", "X-Signature"
    };

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !PATHS.contains(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String encoding = request.getHeader("Content-Encoding");
        if (encoding != null && !encoding.isBlank()) {
            ErrorResponseWriter.writeJson(response, ErrorCode.UNSUPPORTED_ENCODING, null, null);
            return;
        }
        for (String name : AUTH_HEADERS) {
            if (isDuplicated(request, name)) {
                ErrorResponseWriter.writeJson(response, ErrorCode.BAD_REQUEST, "重复认证头: " + name, null);
                return;
            }
        }
        byte[] body;
        try (InputStream in = request.getInputStream()) {
            body = in.readNBytes(MAX_BODY_BYTES + 1);
        }
        if (body.length > MAX_BODY_BYTES) {
            ErrorResponseWriter.writeJson(response, ErrorCode.PAYLOAD_TOO_LARGE, null, null);
            return;
        }
        CachedBodyHttpServletRequest wrapped = new CachedBodyHttpServletRequest(request, body);
        wrapped.setAttribute(BODY_ATTRIBUTE, body);
        chain.doFilter(wrapped, response);
    }

    private static boolean isDuplicated(HttpServletRequest request, String name) {
        Enumeration<String> values = request.getHeaders(name);
        if (values == null || !values.hasMoreElements()) {
            return false;
        }
        values.nextElement();
        return values.hasMoreElements();
    }
}
