package com.aigw.gateway.boot.web.admin;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.AdminSession;
import jakarta.servlet.http.HttpServletRequest;

/** 管理端 Controller 读取已由 AdminAuthFilter 校验的管理员身份。 */
final class AdminPrincipalSupport {

    private AdminPrincipalSupport() {
    }

    static AdminSession require(HttpServletRequest request) {
        Object value = request.getAttribute(AdminAuthFilter.PRINCIPAL_ATTRIBUTE);
        if (value instanceof AdminSession session) {
            return session;
        }
        throw new ApiException(ErrorCode.ADMIN_UNAUTHORIZED);
    }
}
