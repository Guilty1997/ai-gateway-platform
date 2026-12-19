package com.aigw.gateway.auth.signature;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * 业务请求签名校验：canonical 固定 7 段以 {@code \n} 连接，
 * HMAC-SHA256(secret, canonical) 与 Base64 解码后的签名常量时间比较，避免时序侧信道。
 *
 * <p>头部格式与时间戳窗口也在此校验，不依赖 Servlet API。
 */
public final class SignatureVerifier {

    private static final String ALGORITHM = "HmacSHA256";
    private static final Pattern APP_ID = Pattern.compile("^[A-Za-z0-9_.:-]{1,64}$");
    private static final Pattern USER_ID = Pattern.compile("^[A-Za-z0-9_.:@-]{1,128}$");
    private static final Pattern TIMESTAMP = Pattern.compile("^\\d{10,16}$");
    private static final Pattern NONCE = Pattern.compile("^[A-Za-z0-9_-]{16,64}$");

    /** 允许的时间偏移窗口（毫秒）：now - ts 落在 [-future, +past] 内。 */
    private final long futureSkewMs;
    private final long pastSkewMs;

    public SignatureVerifier(long futureSkewMs, long pastSkewMs) {
        this.futureSkewMs = futureSkewMs;
        this.pastSkewMs = pastSkewMs;
    }

    /**
     * 校验头部格式，防止畸形头进入后续计算。
     *
     * @param headers 认证头
     * @throws ApiException 头部缺失或格式非法（40001）
     */
    public void validateHeaders(AppAuthHeaders headers) {
        if (headers == null
                || !matches(APP_ID, headers.appId())
                || !matches(USER_ID, headers.userId())
                || !matches(TIMESTAMP, headers.timestamp())
                || !matches(NONCE, headers.nonce())
                || headers.signature() == null || headers.signature().isBlank()) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "认证头缺失或格式错误");
        }
    }

    /**
     * 校验时间戳是否落在允许窗口内，防重放。
     *
     * @param timestamp 毫秒时间戳字符串
     * @param nowMs     当前时间（毫秒）
     * @throws ApiException 时间戳超出窗口（40103）
     */
    public void validateTimestamp(String timestamp, long nowMs) {
        long ts;
        try {
            ts = Long.parseLong(timestamp);
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "X-Timestamp 非数字");
        }
        long delta = nowMs - ts;
        if (delta < -futureSkewMs || delta > pastSkewMs) {
            throw new ApiException(ErrorCode.TIMESTAMP_OUT_OF_WINDOW);
        }
    }

    /** canonical 固定 7 段：METHOD / PATH / appId / userId / timestamp / nonce / sha256hex(rawBody)。 */
    public String canonicalString(String method, String path, AppAuthHeaders headers, byte[] rawBody) {
        return String.join("\n",
                method.toUpperCase(),
                path,
                headers.appId(),
                headers.userId(),
                headers.timestamp(),
                headers.nonce(),
                sha256Hex(rawBody == null ? new byte[0] : rawBody));
    }

    /**
     * 校验签名：签名非法 Base64 或不匹配时拒绝。
     *
     * @param secret          解密后的应用 secret
     * @param canonical       规范化签名串
     * @param signatureBase64 Base64 编码的签名
     * @throws ApiException 签名缺失、非法或与期望值不匹配（40102）
     */
    public void verify(String secret, String canonical, String signatureBase64) {
        byte[] provided;
        try {
            provided = Base64.getDecoder().decode(signatureBase64);
        } catch (IllegalArgumentException e) {
            throw new ApiException(ErrorCode.SIGNATURE_INVALID);
        }
        byte[] expected;
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            expected = mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException | java.security.InvalidKeyException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
        if (!MessageDigest.isEqual(expected, provided)) {
            throw new ApiException(ErrorCode.SIGNATURE_INVALID);
        }
    }

    private static boolean matches(Pattern pattern, String value) {
        return value != null && pattern.matcher(value).matches();
    }

    private static String sha256Hex(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(data);
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
