package com.aigw.gateway.boot.web.api;

import com.aigw.gateway.boot.web.api.dto.ChatResponseDto;
import com.aigw.gateway.boot.web.api.filter.ChatPrecheckFilter;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.ChatRequest;
import com.aigw.gateway.core.model.PrecheckResult;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 业务对话入口（P1 最小闭环：仅非流式；流式在 P2 接入）。 */
@RestController
@RequestMapping("/api/ai")
public final class ChatController {

    private final ChatExecutionService executionService;

    public ChatController(ChatExecutionService executionService) {
        this.executionService = executionService;
    }

    @PostMapping("/chat")
    public ChatResponseDto chat(HttpServletRequest request) {
        PrecheckResult pre = (PrecheckResult) request.getAttribute(ChatPrecheckFilter.PRECHECK_ATTRIBUTE);
        ChatRequest chatRequest = (ChatRequest) request.getAttribute(ChatPrecheckFilter.REQUEST_ATTRIBUTE);
        if (pre == null || chatRequest == null) {
            throw new ApiException(ErrorCode.INTERNAL_ERROR, "预检上下文缺失");
        }
        if (pre.stream()) {
            throw new ApiException(ErrorCode.BAD_REQUEST,
                    "流式调用尚未开放（P1 仅支持非流式，请显式传 stream=false）");
        }
        return executionService.executeSync(pre, chatRequest.message());
    }
}
