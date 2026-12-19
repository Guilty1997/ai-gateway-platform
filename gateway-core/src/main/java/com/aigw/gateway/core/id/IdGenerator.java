package com.aigw.gateway.core.id;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Objects;

/**
 * 平台 ID 生成器：ULID / 随机串 / 十六进制串。
 *
 * <p>对外暴露的 ID 格式约定（前缀属于契约，改动会破坏调用方解析）：
 * <ul>
 *   <li>appId: {@code app_} + 16 位 Base62</li>
 *   <li>requestId: {@code req_} + 20 位 Base62</li>
 *   <li>conversationId: {@code conv_} + 32 位小写 hex</li>
 *   <li>invocationId: {@code inv_} + 26 位 ULID（Crockford Base32）</li>
 *   <li>callId（模型未返回时兜底）: {@code call_} + 26 位 ULID</li>
 *   <li>secret / ticket: 32 字节随机 → Base64URL（43 字符，无 padding）</li>
 * </ul>
 */
public final class IdGenerator {

    private static final char[] BASE62 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz".toCharArray();
    private static final char[] CROCKFORD = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private final SecureRandom random = new SecureRandom();
    private final Clock clock;

    public IdGenerator() {
        this(Clock.systemUTC());
    }

    public IdGenerator(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public String appId() {
        return "app_" + base62(16);
    }

    public String requestId() {
        return "req_" + base62(20);
    }

    public String invocationId() {
        return "inv_" + ulid();
    }

    public String callId() {
        return "call_" + ulid();
    }

    public String conversationId() {
        return "conv_" + hex(16);
    }

    public String secret() {
        return base64Url(32);
    }

    public String ticket() {
        return base64Url(32);
    }

    public String ulid() {
        long timestamp = clock.millis() & 0xFFFFFFFFFFFFL;
        byte[] randomness = new byte[10];
        random.nextBytes(randomness);
        char[] out = new char[26];
        // 48-bit timestamp -> 10 chars
        for (int i = 9; i >= 0; i--) {
            out[i] = CROCKFORD[(int) (timestamp & 0x1F)];
            timestamp >>>= 5;
        }
        // 80-bit randomness -> 16 chars
        int bitBuffer = 0;
        int bitCount = 0;
        int index = 10;
        for (byte b : randomness) {
            bitBuffer = (bitBuffer << 8) | (b & 0xFF);
            bitCount += 8;
            while (bitCount >= 5) {
                bitCount -= 5;
                out[index++] = CROCKFORD[(bitBuffer >>> bitCount) & 0x1F];
            }
        }
        if (bitCount > 0) {
            out[index] = CROCKFORD[(bitBuffer << (5 - bitCount)) & 0x1F];
        }
        return new String(out);
    }

    private String base62(int length) {
        char[] out = new char[length];
        for (int i = 0; i < length; i++) {
            out[i] = BASE62[random.nextInt(BASE62.length)];
        }
        return new String(out);
    }

    private String hex(int bytes) {
        byte[] data = new byte[bytes];
        random.nextBytes(data);
        char[] out = new char[bytes * 2];
        for (int i = 0; i < bytes; i++) {
            int v = data[i] & 0xFF;
            out[i * 2] = HEX[v >>> 4];
            out[i * 2 + 1] = HEX[v & 0x0F];
        }
        return new String(out);
    }

    private String base64Url(int bytes) {
        byte[] data = new byte[bytes];
        random.nextBytes(data);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(data);
    }

    /** 当前时间（便于测试注入固定时钟）。 */
    public Instant now() {
        return clock.instant();
    }
}
