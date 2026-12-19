package com.aigw.gateway.auth.signature;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SignatureVerifierTest {

    private static final String SECRET = "app-secret";
    private static final String NONCE = "0123456789abcdef";
    private final SignatureVerifier verifier = new SignatureVerifier(30_000L, 300_000L);

    private static AppAuthHeaders headers(String timestamp) {
        return new AppAuthHeaders("app_1", "user-1", timestamp, NONCE, "signature-placeholder");
    }

    private static String sign(String secret, String canonical) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return Base64.getEncoder().encodeToString(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void canonicalStringHasSevenSegmentsWithoutTrailingNewline() {
        String canonical = verifier.canonicalString("post", "/api/ai/chat", headers("1700000000000"),
                "{}".getBytes(StandardCharsets.UTF_8));
        String[] parts = canonical.split("\n", -1);
        assertEquals(7, parts.length);
        assertEquals("POST", parts[0]);
        assertEquals("/api/ai/chat", parts[1]);
        assertEquals("app_1", parts[2]);
        assertEquals("user-1", parts[3]);
        assertEquals("1700000000000", parts[4]);
        assertEquals(NONCE, parts[5]);
        assertEquals(64, parts[6].length()); // lowercase hex SHA-256
        assertEquals(false, canonical.endsWith("\n"));
    }

    @Test
    void verifyAcceptsCorrectSignature() throws Exception {
        AppAuthHeaders h = headers("1700000000000");
        String canonical = verifier.canonicalString("POST", "/api/ai/chat", h, "{}".getBytes(StandardCharsets.UTF_8));
        verifier.verify(SECRET, canonical, sign(SECRET, canonical));
    }

    @Test
    void verifyRejectsWrongSecretAndInvalidBase64() throws Exception {
        AppAuthHeaders h = headers("1700000000000");
        String canonical = verifier.canonicalString("POST", "/api/ai/chat", h, "{}".getBytes(StandardCharsets.UTF_8));
        ApiException wrong = assertThrows(ApiException.class,
                () -> verifier.verify("other-secret", canonical, sign(SECRET, canonical)));
        assertEquals(ErrorCode.SIGNATURE_INVALID, wrong.code());
        ApiException invalid = assertThrows(ApiException.class,
                () -> verifier.verify(SECRET, canonical, "not-base64!"));
        assertEquals(ErrorCode.SIGNATURE_INVALID, invalid.code());
    }

    @Test
    void timestampWindowAcceptsPastAndFutureWithinSkew() {
        long now = 1_700_000_000_000L;
        verifier.validateTimestamp(String.valueOf(now - 300_000L), now); // 恰好 past 边界
        verifier.validateTimestamp(String.valueOf(now + 30_000L), now);  // 恰好 future 边界
    }

    @Test
    void timestampWindowRejectsOutsideSkew() {
        long now = 1_700_000_000_000L;
        ApiException tooOld = assertThrows(ApiException.class,
                () -> verifier.validateTimestamp(String.valueOf(now - 300_001L), now));
        assertEquals(ErrorCode.TIMESTAMP_OUT_OF_WINDOW, tooOld.code());
        ApiException tooFuture = assertThrows(ApiException.class,
                () -> verifier.validateTimestamp(String.valueOf(now + 30_001L), now));
        assertEquals(ErrorCode.TIMESTAMP_OUT_OF_WINDOW, tooFuture.code());
    }

    @Test
    void headerFormatValidation() {
        verifier.validateHeaders(headers("1700000000000"));
        assertThrows(ApiException.class, () -> verifier.validateHeaders(headers("abc")));
        assertThrows(ApiException.class, () -> verifier.validateHeaders(
                new AppAuthHeaders("bad id!", "user-1", "1700000000000", NONCE, "sig")));
        assertThrows(ApiException.class, () -> verifier.validateHeaders(
                new AppAuthHeaders("app_1", "user-1", "1700000000000", "short", "sig")));
    }
}
