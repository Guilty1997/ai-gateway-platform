package com.aigw.gateway.boot.web.api.filter;

import com.aigw.gateway.auth.ip.ClientIpResolver;
import com.aigw.gateway.auth.ip.HeaderAccessor;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;

import java.util.Enumeration;

/** 把 Servlet 请求适配为 ClientIpResolver 的 remoteAddr + 单值头访问器（重复头 → 40001）。 */
public final class ServletClientIpAdapter {

    private final ClientIpResolver resolver;

    public ServletClientIpAdapter(ClientIpResolver resolver) {
        this.resolver = resolver;
    }

    public String resolve(HttpServletRequest request) {
        return resolver.resolve(request.getRemoteAddr(), name -> single(request, name));
    }

    private static String single(HttpServletRequest request, String name) {
        Enumeration<String> values = request.getHeaders(name);
        if (values == null || !values.hasMoreElements()) {
            return null;
        }
        String first = values.nextElement();
        if (values.hasMoreElements()) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "重复头: " + name);
        }
        return first;
    }
}
