package com.aigw.gateway.model.budget;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.ChatMessage;
import com.aigw.gateway.core.model.ModelConfigSnapshot;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContextBudgetServiceTest {

    private static ModelConfigSnapshot cfg(int contextWindow, int maxOut) {
        return new ModelConfigSnapshot(1L, "openai", "http://x", "key", "m",
                60_000L, 5_000L, contextWindow, maxOut, "v1");
    }

    @Test
    void inputBudgetAppliesFivePercentMargin() {
        // (128000 - 4096) * 0.95 = 117708.8 -> 117708
        ContextBudgetService service = new ContextBudgetService(new ApproxTokenEstimatorStub(), 5);
        assertEquals(117_708, service.inputBudget(cfg(128_000, 4_096)));
    }

    @Test
    void withinBudgetKeepsAllHistoryAndSystemPrompt() {
        ContextBudgetService service = new ContextBudgetService(new ApproxTokenEstimatorStub(), 5);
        ContextBudgetService.Budget result = service.compute(
                "sys", List.of(), List.of(ChatMessage.user("q")),
                List.of(ChatMessage.user("old"), ChatMessage.assistant("a")),
                cfg(128_000, 4_096));
        assertFalse(result.trimmed());
        assertEquals(4, result.messages().size()); // sys + 2 历史 + 1 本轮
        assertEquals(ChatMessage.ROLE_SYSTEM, result.messages().get(0).role());
    }

    @Test
    void trimsOldestTurnUntilWithinBudget() {
        // 预算 = (100-20)*0.95 = 76；每条消息估算 10 token（stub）
        ContextBudgetService service = new ContextBudgetService(new FixedEstimator(10), 5);
        List<ChatMessage> history = List.of(
                ChatMessage.user("h1"), ChatMessage.assistant("a1"),
                ChatMessage.user("h2"), ChatMessage.assistant("a2"));
        // fixed = sys(10) + current(10) = 20；history 4 条 = 40，total 60 <= 76，不裁剪
        ContextBudgetService.Budget ok = service.compute("sys", List.of(),
                List.of(ChatMessage.user("q")), history, cfg(100, 20));
        assertFalse(ok.trimmed());

        // 加长历史：6 条 = 60，total 80 > 76 -> 丢弃最旧轮次（2 条）后 60 <= 76
        List<ChatMessage> longer = List.of(
                ChatMessage.user("h1"), ChatMessage.assistant("a1"),
                ChatMessage.user("h2"), ChatMessage.assistant("a2"),
                ChatMessage.user("h3"), ChatMessage.assistant("a3"));
        ContextBudgetService.Budget trimmed = service.compute("sys", List.of(),
                List.of(ChatMessage.user("q")), longer, cfg(100, 20));
        assertTrue(trimmed.trimmed());
        assertEquals(6, trimmed.messages().size()); // sys + 4 条历史 + 1 本轮
    }

    @Test
    void throwsWhenHistoryExhaustedStillOverBudget() {
        ContextBudgetService service = new ContextBudgetService(new FixedEstimator(100), 5);
        ApiException ex = assertThrows(ApiException.class, () -> service.compute(
                "sys", List.of(), List.of(ChatMessage.user("q")),
                List.of(ChatMessage.user("h1")), cfg(100, 20)));
        assertEquals(ErrorCode.BAD_REQUEST, ex.code());
        assertEquals("输入超过模型上下文预算", ex.responseMessage());
    }

    /** 近似估算器：仅用于预算公式口径的独立校验（每字 1 token）。 */
    private static final class ApproxTokenEstimatorStub implements com.aigw.gateway.core.spi.TokenEstimator {
        @Override public String version() { return "test"; }
        @Override public int estimate(String text) { return text == null ? 0 : text.length(); }
        @Override public int estimateMessages(List<String> texts) {
            return texts.stream().mapToInt(this::estimate).sum();
        }
        @Override public int estimateTools(List<com.aigw.gateway.core.model.ToolDefinition> tools) { return 0; }
    }

    /** 每条消息固定 token 的桩，便于推导裁剪边界。 */
    private static final class FixedEstimator implements com.aigw.gateway.core.spi.TokenEstimator {
        private final int perMessage;
        FixedEstimator(int perMessage) { this.perMessage = perMessage; }
        @Override public String version() { return "fixed"; }
        @Override public int estimate(String text) { return perMessage; }
        @Override public int estimateMessages(List<String> texts) { return perMessage * texts.size(); }
        @Override public int estimateTools(List<com.aigw.gateway.core.model.ToolDefinition> tools) { return 0; }
    }
}
