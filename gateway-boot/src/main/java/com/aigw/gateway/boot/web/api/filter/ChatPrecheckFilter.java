package com.aigw.gateway.boot.web.api.filter;

import com.aigw.gateway.auth.precheck.AppRequestAuthenticatorService;
import com.aigw.gateway.auth.precheck.ChatPrecheckService;
import com.aigw.gateway.auth.signature.AppAuthHeaders;
import com.aigw.gateway.boot.web.support.ErrorResponseWriter;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.json.JsonSupport;
import com.aigw.gateway.core.model.ChatRequest;
import com.aigw.gateway.core.model.PrecheckResult;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * /api/ai/chat 预检 Filter：读缓存 body → 解析头 → 认证（验签）→ 解析 body → 语义预检；
 * 成功把 {@link PrecheckResult} 与 {@link ChatRequest} 放入 request attribute，
 * 失败直接写统一 JSON。P1 最小闭环不含流式并发许可（P2 接入）。
 */
public final class ChatPrecheckFilter extends OncePerRequestFilter {

    public static final String PRECHECK_ATTRIBUTE = "gateway.precheck";
    public static final String REQUEST_ATTRIBUTE = "gateway.chatRequest";

    private final ChatPrecheckService precheckService;
    private final ServletClientIpAdapter ipAdapter;

    public ChatPrecheckFilter(ChatPrecheckService precheckService, ServletClientIpAdapter ipAdapter) {
        this.precheckService = precheckService;
        this.ipAdapter = ipAdapter;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"/api/ai/chat".equals(request.getRequestURI());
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

            String sourceIp = ipAdapter.resolve(request);
            // 阶段一：验签（覆盖原始 body 字节）
            AppRequestAuthenticatorService.AuthenticatedApp auth = precheckService.authenticate(
                    sourceIp, headers, request.getMethod(), request.getRequestURI(), rawBody,
                    System.currentTimeMillis());
            // 阶段二：验签通过后才解析 body 并做字段语义校验；JSON 非法统一转 40001
            ChatRequest chatRequest;
            try {
                chatRequest = JsonSupport.readValue(
                        new String(rawBody, StandardCharsets.UTF_8), ChatRequest.class);
            } catch (RuntimeException parseError) {
                throw new ApiException(ErrorCode.BAD_REQUEST, "请求体 JSON 非法");
            }
            if (chatRequest == null) {
                throw new ApiException(ErrorCode.BAD_REQUEST, "请求体 JSON 非法");
            }
            PrecheckResult pre = precheckService.precheck(auth, chatRequest);

            request.setAttribute(PRECHECK_ATTRIBUTE, pre);
            request.setAttribute(REQUEST_ATTRIBUTE, chatRequest);
            chain.doFilter(request, response);
        } catch (ApiException e) {
            ErrorResponseWriter.writeJson(response, e.code(), e.responseMessage(), null);
        }
    }
}
