package com.aigw.gateway.auth.sso;

import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.model.PlatformUser;
import com.aigw.gateway.core.model.PlatformUserRole;
import com.aigw.gateway.core.model.SsoPrincipal;
import com.aigw.gateway.core.port.LoginAttemptStore;
import com.aigw.gateway.core.port.PasswordHasher;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SsoLoginServiceTest {

    private final InMemoryUsers users = new InMemoryUsers();
    private final Attempts attempts = new Attempts();
    private SsoLoginService service;

    @BeforeEach
    void setUp() {
        GatewayProperties properties = new GatewayProperties();
        users.add("admin", "h:password", PlatformUserRole.ADMIN);
        users.add("user", "h:password", PlatformUserRole.USER);
        users.add("disabled", "h:password", PlatformUserRole.USER, PlatformUser.STATUS_DISABLED);
        service = new SsoLoginService(users, new PrefixHasher(), attempts, properties);
    }

    @Test
    void onlyEnabledUserCanLogin() {
        SsoPrincipal principal = service.authenticate("user", "password", "127.0.0.1");
        assertEquals(PlatformUserRole.USER, principal.role());

        ApiException admin = assertThrows(ApiException.class,
                () -> service.authenticate("admin", "password", "127.0.0.1"));
        assertEquals("40112", admin.code().code());

        ApiException disabled = assertThrows(ApiException.class,
                () -> service.authenticate("disabled", "password", "127.0.0.1"));
        assertEquals("40112", disabled.code().code());
    }

    @Test
    void fifthFailureLocksWithUnifiedError() {
        for (int i = 0; i < 4; i++) {
            ApiException failed = assertThrows(ApiException.class,
                    () -> service.authenticate("user", "wrong", "127.0.0.1"));
            assertEquals("40112", failed.code().code());
        }
        ApiException locked = assertThrows(ApiException.class,
                () -> service.authenticate("user", "wrong", "127.0.0.1"));
        assertEquals("40113", locked.code().code());
    }

    private static final class PrefixHasher implements PasswordHasher {
        @Override
        public String hash(String rawPassword) {
            return "h:" + rawPassword;
        }

        @Override
        public boolean matches(String rawPassword, String encodedHash) {
            return hash(rawPassword).equals(encodedHash);
        }
    }

    private static final class Attempts implements LoginAttemptStore {
        private final Map<String, Integer> counts = new LinkedHashMap<>();

        @Override
        public int recordFailure(String key) {
            return counts.merge(key, 1, Integer::sum);
        }

        @Override
        public boolean isLocked(String key) {
            return counts.getOrDefault(key, 0) >= 5;
        }

        @Override
        public void clear(String key) {
            counts.remove(key);
        }
    }

    private static final class InMemoryUsers implements PlatformUserRepository {
        private final Map<Long, PlatformUser> rows = new LinkedHashMap<>();
        private long nextId = 1L;

        void add(String username, String hash, PlatformUserRole role) {
            add(username, hash, role, PlatformUser.STATUS_ENABLED);
        }

        void add(String username, String hash, PlatformUserRole role, String status) {
            Instant now = Instant.now();
            rows.put(nextId, new PlatformUser(nextId++, username, hash, role, status, null, now, now));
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
