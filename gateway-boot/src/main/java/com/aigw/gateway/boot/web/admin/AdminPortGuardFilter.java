package com.aigw.gateway.boot.web.admin;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/**
 * 端口隔离守卫（最高优先级之一：HIGHEST_PRECEDENCE + 10，位于业务 Filter 之前）。
 *
 * <ul>
 *   <li>业务端口：拒绝 {@code /admin/**} 与 {@code /actuator/**}（404），
 *       避免管理面与指标泄露；</li>
 *   <li>管理端口：仅允许 {@code /admin/**}、{@code /actuator/health}、{@code /actuator/health/**}
 *       （liveness/readiness 探针）、{@code /actuator/info}、{@code /actuator/prometheus}，其余 404。</li>
 * </ul>
 */
public class AdminPortGuardFilter implements Filter {

    private final int adminPort;

    public AdminPortGuardFilter(int adminPort) {
        this.adminPort = adminPort;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;
        String path = httpRequest.getRequestURI();
        boolean adminPortRequest = httpRequest.getLocalPort() == adminPort;
        if (adminPortRequest) {
            if (!isAllowedOnAdminPort(path)) {
                httpResponse.sendError(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
        } else if (isAdminOrActuatorPath(path)) {
            httpResponse.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        chain.doFilter(request, response);
    }

    static boolean isAdminOrActuatorPath(String path) {
        return path.equals("/admin") || path.startsWith("/admin/")
                || path.equals("/actuator") || path.startsWith("/actuator/");
    }

    static boolean isAllowedOnAdminPort(String path) {
        if (path.equals("/admin") || path.startsWith("/admin/")) {
            return true;
        }
        return path.equals("/actuator/health")
                || path.startsWith("/actuator/health/")
                || path.equals("/actuator/info")
                || path.equals("/actuator/prometheus");
    }
}
