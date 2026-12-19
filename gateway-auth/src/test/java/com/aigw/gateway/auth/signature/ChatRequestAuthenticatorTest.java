package com.aigw.gateway.auth.signature;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.port.NonceStore;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ChatRequestAuthenticatorTest {

    private static final String SECRET = "app-secret";
    private static final long NOW = 1_700_000_000_000L;

    private static final class FakeNonceStore implements NonceStore {
        final Map<String, ConsumeResult> results = new HashMap<>();
        int calls;

        @Override
        public ConsumeResult tryConsume(String appId, String nonce) {
            calls++;
            return results.getOrDefault(appId + "|" + nonce, ConsumeResult.ACCEPTED);
        }
    }

    private static String sign(String secret, String canonical) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return Base64.getEncoder().encodeToString(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
    }

    private static AppAuthHeaders validHeaders(SignatureVerifier verifier, String nonce) throws Exception {
        AppAuthHeaders h = new AppAuthHeaders("app_1", "user-1", String.valueOf(NOW), nonce, "sig");
        String canonical = verifier.canonicalString("POST", "/api/ai/chat", h,
                "{}".getBytes(StandardCharsets.UTF_8));
        return new AppAuthHeaders(h.appId(), h.userId(), h.timestamp(), h.nonce(), sign(SECRET, canonical));
    }

    @Test
    void validRequestConsumesNonceOnce() throws Exception {
        SignatureVerifier verifier = new SignatureVerifier(30_000L, 300_000L);
        FakeNonceStore nonces = new FakeNonceStore();
        ChatRequestAuthenticator auth = new ChatRequestAuthenticator(verifier, nonces);
        AppAuthHeaders h = validHeaders(verifier, "0123456789abcdef");

        auth.authenticate(SECRET, "POST", "/api/ai/chat", h, "{}".getBytes(StandardCharsets.UTF_8), NOW);
        assertEquals(1, nonces.calls);
    }

    @Test
    void replayedNonceRejectedAfterSignatureCheck() throws Exception {
        SignatureVerifier verifier = new SignatureVerifier(30_000L, 300_000L);
        FakeNonceStore nonces = new FakeNonceStore();
        nonces.results.put("app_1|0123456789abcdef", NonceStore.ConsumeResult.REPLAYED);
        ChatRequestAuthenticator auth = new ChatRequestAuthenticator(verifier, nonces);
        AppAuthHeaders h = validHeaders(verifier, "0123456789abcdef");

        ApiException ex = assertThrows(ApiException.class, () ->
                auth.authenticate(SECRET, "POST", "/api/ai/chat", h, "{}".getBytes(StandardCharsets.UTF_8), NOW));
        assertEquals(ErrorCode.NONCE_REPLAYED, ex.code());
    }

    @Test
    void badSignatureDoesNotConsumeNonce() throws Exception {
        SignatureVerifier verifier = new SignatureVerifier(30_000L, 300_000L);
        FakeNonceStore nonces = new FakeNonceStore();
        ChatRequestAuthenticator auth = new ChatRequestAuthenticator(verifier, nonces);
        AppAuthHeaders h = new AppAuthHeaders("app_1", "user-1", String.valueOf(NOW),
                "0123456789abcdef", Base64.getEncoder().encodeToString("bad".getBytes()));

        ApiException ex = assertThrows(ApiException.class, () ->
                auth.authenticate(SECRET, "POST", "/api/ai/chat", h, "{}".getBytes(StandardCharsets.UTF_8), NOW));
        assertEquals(ErrorCode.SIGNATURE_INVALID, ex.code());
        assertEquals(0, nonces.calls); // 验签失败不消耗 nonce
    }

    @Test
    void capacityExceededMapsToRateLimited() throws Exception {
        SignatureVerifier verifier = new SignatureVerifier(30_000L, 300_000L);
        FakeNonceStore nonces = new FakeNonceStore();
        nonces.results.put("app_1|0123456789abcdef", NonceStore.ConsumeResult.CAPACITY_EXCEEDED);
        ChatRequestAuthenticator auth = new ChatRequestAuthenticator(verifier, nonces);
        AppAuthHeaders h = validHeaders(verifier, "0123456789abcdef");

        ApiException ex = assertThrows(ApiException.class, () ->
                auth.authenticate(SECRET, "POST", "/api/ai/chat", h, "{}".getBytes(StandardCharsets.UTF_8), NOW));
        assertEquals(ErrorCode.RATE_LIMITED, ex.code());
    }
}
