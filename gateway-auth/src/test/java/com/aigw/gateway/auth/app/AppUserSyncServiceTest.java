package com.aigw.gateway.auth.app;

import com.aigw.gateway.auth.precheck.AppRequestAuthenticatorService;
import com.aigw.gateway.auth.signature.AppAuthHeaders;
import com.aigw.gateway.auth.signature.ChatRequestAuthenticator;
import com.aigw.gateway.auth.signature.SignatureVerifier;
import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.model.AppRecord;
import com.aigw.gateway.core.model.AppUser;
import com.aigw.gateway.core.model.AppUserUpsert;
import com.aigw.gateway.core.port.AppUserMetrics;
import com.aigw.gateway.core.port.CryptoService;
import com.aigw.gateway.core.port.NonceStore;
import com.aigw.gateway.core.port.RateLimitService;
import com.aigw.gateway.core.port.TxRunner;
import com.aigw.gateway.core.port.out.AppRepository;
import com.aigw.gateway.core.port.out.AppUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppUserSyncServiceTest {

    private static final String APP_ID = "app_sync";
    private static final String SECRET = "sync-secret";
    private static final long NOW = 1_700_000_000_000L;

    private final MutableRateLimit rateLimit = new MutableRateLimit();
    private final RecordingNonceStore nonces = new RecordingNonceStore();
    private final RecordingUsers users = new RecordingUsers();
    private final RecordingMetrics metrics = new RecordingMetrics();
    private AppUserSyncService service;

    @BeforeEach
    void setUp() {
        GatewayProperties properties = new GatewayProperties();
        SignatureVerifier verifier = new SignatureVerifier(30_000L, 300_000L);
        AppRequestAuthenticatorService appAuth = new AppRequestAuthenticatorService(
                properties,
                new FixedApps(),
                new FixedCrypto(),
                rateLimit,
                verifier,
                new ChatRequestAuthenticator(verifier, nonces));
        service = new AppUserSyncService(appAuth, users, directTx(), metrics);
    }

    @Test
    void syncUsesVerifiedAppScopeAndConsumesNonceOnce() throws Exception {
        AppAuthHeaders headers = headers(APP_ID, SECRET, "sync-nonce-000001");
        AppRequestAuthenticatorService.AuthenticatedApp auth = service.authenticate(
                "127.0.0.1", headers, "POST", "/api/app/users/sync",
                "{}".getBytes(StandardCharsets.UTF_8), NOW);
        List<AppUserUpsert> admitted = service.admitAndConsume(auth,
                List.of(new AppUserUpsert("u1", " Alice ", "ENABLED")));

        assertEquals(APP_ID, auth.appId());
        assertEquals("Alice", admitted.get(0).displayName());
        assertEquals(1, nonces.calls);
        assertEquals(1, service.upsertAll(auth.appId(), admitted));
        assertEquals(APP_ID, users.lastAppId);
        assertEquals("success", metrics.lastSyncResult);
        assertEquals(1, metrics.lastSyncUsers);
    }

    @Test
    void rateLimitFailureDoesNotConsumeNonce() throws Exception {
        rateLimit.allowApp = false;
        AppAuthHeaders headers = headers(APP_ID, SECRET, "sync-nonce-000001");
        AppRequestAuthenticatorService.AuthenticatedApp auth = service.authenticate(
                "127.0.0.1", headers, "POST", "/api/app/users/sync",
                "{}".getBytes(StandardCharsets.UTF_8), NOW);

        ApiException ex = assertThrows(ApiException.class,
                () -> service.admitAndConsume(auth, List.of()));

        assertEquals("42901", ex.code().code());
        assertEquals(0, nonces.calls);
    }

    @Test
    void moreThan500ItemsIsRejectedBeforeRateLimitAndNonce() throws Exception {
        AppAuthHeaders headers = headers(APP_ID, SECRET, "sync-nonce-000001");
        AppRequestAuthenticatorService.AuthenticatedApp auth = service.authenticate(
                "127.0.0.1", headers, "POST", "/api/app/users/sync",
                "{}".getBytes(StandardCharsets.UTF_8), NOW);
        List<AppUserUpsert> items = new ArrayList<>();
        for (int i = 0; i < 501; i++) {
            items.add(new AppUserUpsert("u" + i, null, "ENABLED"));
        }

        ApiException ex = assertThrows(ApiException.class,
                () -> service.admitAndConsume(auth, items));

        assertEquals("40001", ex.code().code());
        assertEquals(0, nonces.calls);
    }

    @Test
    void replayedNonceIsRejected() throws Exception {
        AppAuthHeaders headers = headers(APP_ID, SECRET, "sync-nonce-000001");
        AppRequestAuthenticatorService.AuthenticatedApp auth = service.authenticate(
                "127.0.0.1", headers, "POST", "/api/app/users/sync",
                "{}".getBytes(StandardCharsets.UTF_8), NOW);
        service.admitAndConsume(auth, List.of());

        ApiException ex = assertThrows(ApiException.class,
                () -> service.admitAndConsume(auth, List.of()));
        assertEquals("40104", ex.code().code());
    }

    @Test
    void unknownAppAndBadSignatureAreRejectedBeforeNonce() throws Exception {
        AppAuthHeaders unknown = headers("app_missing", SECRET, "sync-nonce-000002");
        ApiException missing = assertThrows(ApiException.class,
                () -> service.authenticate("127.0.0.1", unknown, "POST", "/api/app/users/sync",
                        "{}".getBytes(StandardCharsets.UTF_8), NOW));
        assertEquals("40101", missing.code().code());

        AppAuthHeaders bad = headers(APP_ID, "wrong-secret", "sync-nonce-000003");
        ApiException signature = assertThrows(ApiException.class,
                () -> service.authenticate("127.0.0.1", bad, "POST", "/api/app/users/sync",
                        "{}".getBytes(StandardCharsets.UTF_8), NOW));
        assertEquals("40102", signature.code().code());
        assertEquals(0, nonces.calls);
    }

    private static TxRunner directTx() {
        return new TxRunner() {
            @Override
            public <T> T inTx(java.util.function.Supplier<T> action) {
                return action.get();
            }
        };
    }

    private static AppAuthHeaders headers(String appId, String secret, String nonce) throws Exception {
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        String ts = String.valueOf(NOW);
        String canonical = String.join("\n", "POST", "/api/app/users/sync", appId, "ops", ts, nonce,
                hex(MessageDigest.getInstance("SHA-256").digest(body)));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = Base64.getEncoder().encodeToString(
                mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        return new AppAuthHeaders(appId, "ops", ts, nonce, signature);
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            out.append(Character.forDigit((b >> 4) & 0xF, 16));
            out.append(Character.forDigit(b & 0xF, 16));
        }
        return out.toString();
    }

    private static final class MutableRateLimit implements RateLimitService {
        boolean allowApp = true;

        @Override
        public boolean tryAcquire(String key, int permitsPerSecond) {
            return !key.contains(":app:") || allowApp;
        }
    }

    private static final class RecordingNonceStore implements NonceStore {
        private final Set<String> seen = new HashSet<>();
        int calls;

        @Override
        public ConsumeResult tryConsume(String appId, String nonce) {
            calls++;
            return seen.add(appId + "|" + nonce) ? ConsumeResult.ACCEPTED : ConsumeResult.REPLAYED;
        }
    }

    private static final class FixedCrypto implements CryptoService {
        @Override
        public String encrypt(String plaintext, String aad) {
            return plaintext;
        }

        @Override
        public String decrypt(String ciphertext, String aad) {
            return SECRET;
        }
    }

    private static final class FixedApps implements AppRepository {
        @Override
        public Optional<AppRecord> findByAppId(String appId) {
            if (!APP_ID.equals(appId)) {
                return Optional.empty();
            }
            return Optional.of(new AppRecord(APP_ID, "enc", "sync-app", "ENABLED",
                    List.of(), List.of(), AppRecord.USER_AUTH_ENFORCED, false));
        }

        @Override
        public void updateUserAuthMode(String appId, String userAuthMode) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class RecordingUsers implements AppUserRepository {
        String lastAppId;
        int lastCount;

        @Override
        public Optional<AppUser> findByAppIdAndOpenId(String appId, String openId) {
            return Optional.empty();
        }

        @Override
        public long countByApp(String appId, String status, String keyword) {
            return 0;
        }

        @Override
        public List<AppUser> findByApp(String appId, String status, String keyword, int offset, int limit) {
            return List.of();
        }

        @Override
        public AppUser upsert(String appId, AppUserUpsert input) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void upsertAll(String appId, List<AppUserUpsert> inputs) {
            lastAppId = appId;
            lastCount = inputs.size();
            assertTrue(inputs.stream().allMatch(item -> item.openId().startsWith("u")));
        }
    }

    private static final class RecordingMetrics implements AppUserMetrics {
        String lastSyncResult;
        int lastSyncUsers;

        @Override
        public void admissionRejected(String appId, String reason) {
        }

        @Override
        public void passthrough(String appId) {
        }

        @Override
        public void syncRequest(String appId, String result) {
            lastSyncResult = result;
        }

        @Override
        public void syncUsers(String appId, int count) {
            lastSyncUsers = count;
        }
    }
}
