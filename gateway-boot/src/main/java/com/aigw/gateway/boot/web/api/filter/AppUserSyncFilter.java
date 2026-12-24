package com.aigw.gateway.boot.web.api.filter;

import com.aigw.gateway.auth.app.AppUserSyncService;
import com.aigw.gateway.auth.precheck.AppRequestAuthenticatorService;
import com.aigw.gateway.auth.signature.AppAuthHeaders;
import com.aigw.gateway.boot.web.support.ErrorResponseWriter;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.json.JsonSupport;
import com.aigw.gateway.core.model.AppUserUpsert;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** `/api/app/users/sync` 的签名、限流与 nonce 预检；本身不创建会话或调用日志。 */
public final class AppUserSyncFilter extends OncePerRequestFilter {

    public static final String CONTEXT_ATTRIBUTE = "gateway.appUserSyncContext";
    private static final int MAX_USERS = 500;
    private static final Set<String> USER_FIELDS = Set.of("openId", "displayName", "status");

    /** 验签通过后的可信同步上下文。 */
    public record SyncContext(String appId, List<AppUserUpsert> users) {
    }

    private final AppUserSyncService syncService;
    private final ServletClientIpAdapter ipAdapter;

    public AppUserSyncFilter(AppUserSyncService syncService, ServletClientIpAdapter ipAdapter) {
        this.syncService = syncService;
        this.ipAdapter = ipAdapter;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"/api/app/users/sync".equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            byte[] rawBody = (byte[]) request.getAttribute(RawBodyCachingFilter.BODY_ATTRIBUTE);
            if (rawBody == null) {
                throw new ApiException(ErrorCode.BAD_REQUEST, "请求体缓存缺失");
            }
            AppAuthHeaders headers = new AppAuthHeaders(
                    request.getHeader("X-App-Id"),
                    request.getHeader("X-User-Id"),
                    request.getHeader("X-Timestamp"),
                    request.getHeader("X-Nonce"),
                    request.getHeader("X-Signature"));
            AppRequestAuthenticatorService.AuthenticatedApp auth = syncService.authenticate(
                    ipAdapter.resolve(request), headers, request.getMethod(), request.getRequestURI(),
                    rawBody, System.currentTimeMillis());
            List<AppUserUpsert> normalized;
            try {
                List<AppUserUpsert> users = parseUsers(rawBody);
                normalized = syncService.admitAndConsume(auth, users);
            } catch (ApiException e) {
                syncService.recordRejected(auth.appId());
                throw e;
            }
            request.setAttribute(CONTEXT_ATTRIBUTE, new SyncContext(auth.appId(), normalized));
            chain.doFilter(request, response);
        } catch (ApiException e) {
            ErrorResponseWriter.writeJson(response, e.code(), e.responseMessage(), null);
        }
    }

    private static List<AppUserUpsert> parseUsers(byte[] rawBody) {
        JsonNode root;
        try {
            root = JsonSupport.readTree(new String(rawBody, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "请求体 JSON 非法");
        }
        if (root == null || !root.isObject() || root.propertyNames().size() != 1 || !root.has("users")) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "请求体只能包含 users");
        }
        JsonNode array = root.get("users");
        if (!array.isArray()) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "users 必须为数组");
        }
        if (array.size() > MAX_USERS) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "users 单次最多 " + MAX_USERS + " 条");
        }
        List<AppUserUpsert> users = new ArrayList<>(array.size());
        for (JsonNode item : array.values()) {
            if (!item.isObject()) {
                throw new ApiException(ErrorCode.BAD_REQUEST, "users 元素必须为对象");
            }
            for (String name : item.propertyNames()) {
                if (!USER_FIELDS.contains(name)) {
                    throw new ApiException(ErrorCode.BAD_REQUEST, "users 元素包含未知字段: " + name);
                }
            }
            JsonNode openId = item.get("openId");
            JsonNode status = item.get("status");
            JsonNode displayName = item.get("displayName");
            if (openId == null || !openId.isString() || status == null || !status.isString()) {
                throw new ApiException(ErrorCode.BAD_REQUEST, "openId 与 status 必须为字符串");
            }
            String display = null;
            if (displayName != null && !displayName.isNull()) {
                if (!displayName.isString()) {
                    throw new ApiException(ErrorCode.BAD_REQUEST, "displayName 必须为字符串");
                }
                display = displayName.asString();
            }
            users.add(new AppUserUpsert(openId.asString(), display, status.asString()));
        }
        return List.copyOf(users);
    }
}
