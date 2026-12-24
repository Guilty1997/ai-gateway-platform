package com.aigw.gateway.auth.sso;

import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.model.AppRecord;
import com.aigw.gateway.core.model.PlatformUser;
import com.aigw.gateway.core.model.PlatformUserRole;
import com.aigw.gateway.core.port.CryptoService;
import com.aigw.gateway.core.port.RateLimitService;
import com.aigw.gateway.core.port.out.AppRepository;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import com.aigw.gateway.core.port.out.SsoTicketRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SsoTicketServiceTest {

    private static final String SECRET = "sso-app-secret";

    private final MutableRateLimit rateLimit = new MutableRateLimit();
    private final InMemoryTickets tickets = new InMemoryTickets();
    private final InMemoryUsers users = new InMemoryUsers();
    private final InMemoryApps apps = new InMemoryApps();
    private SsoTicketService service;

    @BeforeEach
    void setUp() {
        GatewayProperties properties = new GatewayProperties();
        apps.put("app_a", SECRET, List.of("https://biz.example.com/cb?tenant=1"));
        apps.put("app_b", "other-secret", List.of("https://biz.example.com/cb"));
        users.put(10L, "user-a", PlatformUserRole.USER, PlatformUser.STATUS_ENABLED);
        users.put(11L, "admin-a", PlatformUserRole.ADMIN, PlatformUser.STATUS_ENABLED);
        users.put(12L, "disabled", PlatformUserRole.USER, PlatformUser.STATUS_DISABLED);
        service = new SsoTicketService(properties, apps, new FixedCrypto(), rateLimit, tickets, users);
    }

    @Test
    void authorizeValidationRequiresExactRedirectAndSafeState() {
        assertEquals("app_a", service.validateAuthorize(
                "app_a", "https://biz.example.com/cb?tenant=1", "state-1").appId());
        assertBadRequest(() -> service.validateAuthorize(
                "app_a", "https://biz.example.com/other", null));
        assertBadRequest(() -> service.validateAuthorize(
                "app_a", "https://biz.example.com/cb?tenant=1#frag", null));
        assertBadRequest(() -> service.validateAuthorize(
                "app_a", "https://biz.example.com/cb?tenant=1", "bad state"));
    }

    @Test
    void ticketIsHashedAtRestAndRedirectEncodesParameters() {
        String ticket = service.issueTicket("app_a", 10L);
        assertNotEquals(ticket, tickets.lastHash);
        assertEquals(64, tickets.lastHash.length());

        String location = service.redirectLocation(
                "https://biz.example.com/cb?tenant=1", ticket, "a&b c");
        assertTrue(location.startsWith("https://biz.example.com/cb?tenant=1&ticket="));
        assertTrue(location.endsWith("&state=a%26b%20c"));

        String trailingQuestion = service.redirectLocation("https://biz.example.com/cb?", ticket, null);
        assertTrue(trailingQuestion.startsWith("https://biz.example.com/cb?ticket="));
    }

    @Test
    void exchangeConsumesTicketOnceAndRechecksEnabledUser() {
        String ticket = service.issueTicket("app_a", 10L);
        assertEquals(10L, service.exchange("app_a", SECRET, ticket, "127.0.0.1"));
        assertBadRequest(() -> service.exchange("app_a", SECRET, ticket, "127.0.0.1"));
    }

    @Test
    void exchangeRejectsWrongSecretAndCrossAppTicket() {
        String ticket = service.issueTicket("app_a", 10L);
        ApiException badSecret = assertThrows(ApiException.class,
                () -> service.exchange("app_a", "wrong", ticket, "127.0.0.1"));
        assertEquals("40102", badSecret.code().code());

        ApiException crossApp = assertThrows(ApiException.class,
                () -> service.exchange("app_b", "other-secret", ticket, "127.0.0.1"));
        assertEquals("40001", crossApp.code().code());
    }

    @Test
    void exchangeFailsIfTargetDisabledOrRoleChanged() {
        String disabledTicket = service.issueTicket("app_a", 12L);
        assertBadRequest(() -> service.exchange("app_a", SECRET, disabledTicket, "127.0.0.1"));

        String adminTicket = service.issueTicket("app_a", 11L);
        assertBadRequest(() -> service.exchange("app_a", SECRET, adminTicket, "127.0.0.1"));
    }

    @Test
    void exchangeAppliesAppRateLimitBeforeTicketConsumption() {
        rateLimit.allow = false;
        String ticket = service.issueTicket("app_a", 10L);
        ApiException ex = assertThrows(ApiException.class,
                () -> service.exchange("app_a", SECRET, ticket, "127.0.0.1"));
        assertEquals("42901", ex.code().code());
        assertEquals(0, tickets.consumeCalls);
    }

    private static void assertBadRequest(org.junit.jupiter.api.function.Executable executable) {
        ApiException ex = assertThrows(ApiException.class, executable);
        assertEquals("40001", ex.code().code());
    }

    private static final class FixedCrypto implements CryptoService {
        @Override
        public String encrypt(String plaintext, String aad) {
            return plaintext;
        }

        @Override
        public String decrypt(String ciphertext, String aad) {
            return ciphertext;
        }
    }

    private static final class MutableRateLimit implements RateLimitService {
        boolean allow = true;

        @Override
        public boolean tryAcquire(String key, int permitsPerSecond) {
            return allow;
        }
    }

    private static final class InMemoryTickets implements SsoTicketRepository {
        private final Map<String, Stored> rows = new LinkedHashMap<>();
        String lastHash;
        int consumeCalls;

        @Override
        public void insert(String ticketHash, String appId, long userId, Instant expiresAt) {
            lastHash = ticketHash;
            rows.put(ticketHash, new Stored(appId, userId, false));
        }

        @Override
        public Optional<Long> consumeAndReturnUserId(String ticketHash, String appId) {
            consumeCalls++;
            Stored row = rows.get(ticketHash);
            if (row == null || row.used || !row.appId.equals(appId)) {
                return Optional.empty();
            }
            row.used = true;
            return Optional.of(row.userId);
        }

        private static final class Stored {
            final String appId;
            final long userId;
            boolean used;

            Stored(String appId, long userId, boolean used) {
                this.appId = appId;
                this.userId = userId;
                this.used = used;
            }
        }
    }

    private static final class InMemoryApps implements AppRepository {
        private final Map<String, AppRecord> rows = new LinkedHashMap<>();

        void put(String appId, String secret, List<String> redirectUris) {
            rows.put(appId, new AppRecord(appId, secret, appId, "ENABLED",
                    List.of(), redirectUris, AppRecord.USER_AUTH_ENFORCED, false));
        }

        @Override
        public Optional<AppRecord> findByAppId(String appId) {
            return Optional.ofNullable(rows.get(appId));
        }

        @Override
        public void updateUserAuthMode(String appId, String userAuthMode) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class InMemoryUsers implements PlatformUserRepository {
        private final Map<Long, PlatformUser> rows = new LinkedHashMap<>();

        void put(long id, String username, PlatformUserRole role, String status) {
            Instant now = Instant.now();
            rows.put(id, new PlatformUser(id, username, "hash", role, status, null, now, now));
        }

        @Override
        public Optional<PlatformUser> findByUsername(String username) {
            return rows.values().stream().filter(u -> u.username().equals(username)).findFirst();
        }

        @Override
        public Optional<PlatformUser> findById(long id) {
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public List<PlatformUser> findAll() {
            return List.copyOf(rows.values());
        }

        @Override
        public boolean existsByUsername(String username) {
            return findByUsername(username).isPresent();
        }

        @Override
        public boolean existsAny() {
            return !rows.isEmpty();
        }

        @Override
        public long insert(String username, String passwordHash, PlatformUserRole role) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void updatePasswordHash(long id, String passwordHash, Instant passwordChangedAt) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void updateStatus(long id, String status) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean disableUnlessLastEnabled(long id) {
            return false;
        }

        @Override
        public boolean updateRoleAndStatusUnlessLastEnabledAdmin(long id, PlatformUserRole role, String status) {
            return false;
        }
    }
}
