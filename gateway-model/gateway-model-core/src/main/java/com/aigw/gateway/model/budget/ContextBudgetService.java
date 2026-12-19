package com.aigw.gateway.model.budget;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.ChatMessage;
import com.aigw.gateway.core.model.ModelConfigSnapshot;
import com.aigw.gateway.core.model.ToolCallSpec;
import com.aigw.gateway.core.model.ToolDefinition;
import com.aigw.gateway.core.spi.TokenEstimator;

import java.util.ArrayList;
import java.util.List;

/**
 * 上下文预算与历史裁剪。
 *
 * <p>输入预算 = {@code floor((contextWindow - maxOutputTokens) * (1 - margin))}，
 * margin 由 {@code gateway.model.budget-margin-percent}（3–5）提供。
 * 超限时从最旧完整轮次开始丢弃历史；系统提示、工具定义、本轮输入绝不裁剪。
 * 全部历史耗尽仍超限时抛 40001（准备段）或由上层转为终态 error（循环中）。
 */
public final class ContextBudgetService {

    /** 计算后的入参：裁剪后的消息与 token 统计。 */
    public record Budget(
            List<ChatMessage> messages,
            int estimatedTokens,
            int budget,
            boolean trimmed) {
    }

    private final TokenEstimator estimator;
    private final int marginPercent;

    public ContextBudgetService(TokenEstimator estimator, int marginPercent) {
        this.estimator = estimator;
        this.marginPercent = marginPercent;
    }

    /** 输入预算（token 数），margin 以百分比传入（如 5 表示 5%）。 */
    public int inputBudget(ModelConfigSnapshot cfg) {
        int usable = cfg.contextWindow() - cfg.maxOutputTokens();
        return (int) Math.floor(usable * (1.0 - marginPercent / 100.0));
    }

    /**
     * 组装本轮模型入参并做预算裁剪。
     *
     * @param systemPrompt 系统提示词（不裁剪）
     * @param tools        工具定义（不裁剪）
     * @param currentTurn  本轮用户/工具消息（不裁剪）
     * @param history      历史消息（按时间从旧到新；按完整 user→assistant 轮次从最旧丢弃）
     * @param cfg          模型配置快照
     * @return 裁剪后的预算结果；耗尽历史仍超限抛 40001
     */
    public Budget compute(String systemPrompt, List<ToolDefinition> tools,
                          List<ChatMessage> currentTurn, List<ChatMessage> history,
                          ModelConfigSnapshot cfg) {
        int budget = inputBudget(cfg);
        int fixed = estimator.estimate(systemPrompt)
                + estimator.estimateTools(tools)
                + estimator.estimateMessages(render(currentTurn));

        List<ChatMessage> kept = new ArrayList<>(history == null ? List.of() : history);
        int total = fixed + estimator.estimateMessages(render(kept));
        boolean trimmed = false;

        while (total > budget && !kept.isEmpty()) {
            int removed = dropOldestTurn(kept);
            trimmed = true;
            total = fixed + estimator.estimateMessages(render(kept));
            if (removed == 0) {
                break;
            }
        }
        if (total > budget) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "输入超过模型上下文预算");
        }

        List<ChatMessage> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isEmpty()) {
            messages.add(ChatMessage.system(systemPrompt));
        }
        messages.addAll(kept);
        messages.addAll(currentTurn);
        return new Budget(List.copyOf(messages), total, budget, trimmed);
    }

    /**
     * 丢弃最旧的一个完整轮次：从首个 user 到首个 assistant 之后，
     * 或到下一个 user 之前。
     */
    private static int dropOldestTurn(List<ChatMessage> history) {
        int firstUser = -1;
        for (int i = 0; i < history.size(); i++) {
            if (ChatMessage.ROLE_USER.equals(history.get(i).role())) {
                firstUser = i;
                break;
            }
        }
        if (firstUser < 0) {
            // 无 user 起点：至少丢弃一条，避免死循环
            return history.remove(0) == null ? 0 : 1;
        }
        int end = firstUser + 1;
        while (end < history.size() && !ChatMessage.ROLE_USER.equals(history.get(end).role())) {
            end++;
        }
        for (int i = end - 1; i >= firstUser; i--) {
            history.remove(i);
        }
        return end - firstUser;
    }

    /** 将消息渲染为估算用文本：role + content + 工具调用 JSON。 */
    private static List<String> render(List<ChatMessage> messages) {
        List<String> texts = new ArrayList<>();
        for (ChatMessage message : messages) {
            StringBuilder sb = new StringBuilder()
                    .append(message.role()).append('\n')
                    .append(message.content() == null ? "" : message.content());
            if (message.toolCallId() != null) {
                sb.append('\n').append(message.toolCallId());
            }
            for (ToolCallSpec call : message.toolCalls()) {
                sb.append('\n').append(call.id()).append(':').append(call.name())
                        .append(':').append(call.arguments());
            }
            texts.add(sb.toString());
        }
        return texts;
    }
}
