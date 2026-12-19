package com.aigw.gateway.model.token;

import com.aigw.gateway.core.json.JsonSupport;
import com.aigw.gateway.core.model.ToolDefinition;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ApproximateTokenEstimatorTest {

    private final ApproximateTokenEstimator estimator = new ApproximateTokenEstimator();

    @Test
    void versionIsFrozenAsApproxV1() {
        assertEquals("approx-v1", estimator.version());
    }

    @Test
    void cjkCountsOneTokenPerCharacter() {
        assertEquals(4, estimator.estimate("你好世界"));
        assertEquals(1, estimator.estimate("你"));
        // 假名与全角同样按字计
        assertEquals(2, estimator.estimate("こん"));
    }

    @Test
    void nonCjkCountsFourCharactersPerTokenRoundedUp() {
        assertEquals(1, estimator.estimate("abcd"));
        assertEquals(2, estimator.estimate("abcde"));
        assertEquals(3, estimator.estimate("abcdefgh1"));
    }

    @Test
    void mixedTextCombinesCjkAndNonCjk() {
        // "你好abcd" = 2 CJK + 4 拉丁/4 = 2 + 1 = 3
        assertEquals(3, estimator.estimate("你好abcd"));
        // 代理对（emoji U+1F600）按 1 个 code point 计
        assertEquals(1, estimator.estimate("😀"));
    }

    @Test
    void emptyAndBlankText() {
        assertEquals(0, estimator.estimate(""));
        assertEquals(0, estimator.estimate(null));
        assertEquals(1, estimator.estimate(" "));
    }

    @Test
    void messagesSumPerTextWithMinimumOne() {
        assertEquals(0, estimator.estimateMessages(List.of()));
        assertEquals(3, estimator.estimateMessages(List.of("你好", "ab")));
        assertEquals(1, estimator.estimateMessages(List.of("")));
    }

    @Test
    void toolsEstimatedFromSchemaJson() {
        assertEquals(0, estimator.estimateTools(List.of()));
        ToolDefinition tool = new ToolDefinition("get_weather", "查询天气",
                JsonSupport.readTree("{\"type\":\"object\",\"properties\":{\"city\":{\"type\":\"string\"}}}"));
        int tokens = estimator.estimateTools(List.of(tool));
        // schema 含 CJK 描述与英文结构，至少 1 且可复现
        assertEquals(tokens, estimator.estimateTools(List.of(tool)));
        assertEquals(true, tokens >= 1);
    }
}
