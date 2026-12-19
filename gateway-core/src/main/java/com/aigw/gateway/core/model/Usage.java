package com.aigw.gateway.core.model;

/** 模型 usage 统计（缺失时由平台按估算回退，并通过 token_estimated 标记）。 */
public record Usage(int promptTokens, int completionTokens, int totalTokens) {

    public static Usage empty() {
        return new Usage(0, 0, 0);
    }

    public static Usage of(int promptTokens, int completionTokens) {
        return new Usage(promptTokens, completionTokens, promptTokens + completionTokens);
    }
}
