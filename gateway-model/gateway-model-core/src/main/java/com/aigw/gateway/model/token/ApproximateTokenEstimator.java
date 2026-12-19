package com.aigw.gateway.model.token;

import com.aigw.gateway.core.model.ToolDefinition;
import com.aigw.gateway.core.spi.TokenEstimator;
import com.aigw.gateway.core.json.JsonSupport;

import java.util.List;

/**
 * 近似 token 估算器（版本 {@code approx-v1}，对外契约标识，勿改）。
 *
 * <p>为什么这样估：真实 tokenizer 需引入第三方 SDK，
 * P1 只需可复现、可测试的近似值用于预算与配额；公式冻结后不得修改
 * （避免同一请求前后估算不一致），精度校准只能新增 approx-v2。
 *
 * <p>规则（可复现）：
 * <ol>
 *   <li>逐 Unicode code point 扫描：CJK 统一表意文字（U+4E00..U+9FFF）、
 *       扩展 A（U+3400..U+4DBF）、
 *       平假名/片假名（U+3040..U+30FF）、韩文（U+AC00..U+D7AF）、
 *       全角（U+FF00..U+FFEF）按 1 token/字；</li>
 *   <li>其余字符按 4 字符/token，向上取整（{@code ceil(n/4)}）；</li>
 *   <li>单条文本结果至少 1 token（{@code max(1, tokens)}）；空文本返回 0；</li>
 *   <li>消息列表按每条渲染文本分别估算后求和；工具按其 schema JSON 字符串估算；</li>
 *   <li>合计结果至少 1 token（列表非空时）。</li>
 * </ol>
 */
public final class ApproximateTokenEstimator implements TokenEstimator {

    public static final String VERSION = "approx-v1";

    private static final int CHARS_PER_TOKEN = 4;

    @Override
    public String version() {
        return VERSION;
    }

    @Override
    public int estimate(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int cjk = 0;
        int other = 0;
        for (int offset = 0; offset < text.length(); ) {
            int cp = text.codePointAt(offset);
            offset += Character.charCount(cp);
            if (isCjk(cp)) {
                cjk++;
            } else {
                other++;
            }
        }
        return Math.max(1, cjk + ceilDiv(other, CHARS_PER_TOKEN));
    }

    @Override
    public int estimateMessages(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (String text : texts) {
            total += estimate(text);
        }
        return Math.max(1, total);
    }

    @Override
    public int estimateTools(List<ToolDefinition> tools) {
        if (tools == null || tools.isEmpty()) {
            return 0;
        }
        int total = 0;
        for (ToolDefinition tool : tools) {
            String schema = tool.name() + "\n" + tool.description() + "\n"
                    + JsonSupport.writeString(tool.parameters());
            total += estimate(schema);
        }
        return Math.max(1, total);
    }

    private static boolean isCjk(int cp) {
        return (cp >= 0x4E00 && cp <= 0x9FFF)
                || (cp >= 0x3400 && cp <= 0x4DBF)
                || (cp >= 0x3040 && cp <= 0x30FF)
                || (cp >= 0xAC00 && cp <= 0xD7AF)
                || (cp >= 0xFF00 && cp <= 0xFFEF);
    }

    private static int ceilDiv(int value, int divisor) {
        return (value + divisor - 1) / divisor;
    }
}
