package com.aigw.gateway.auth;

import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.model.PlatformUser;
import com.aigw.gateway.core.model.PlatformUserRole;
import com.aigw.gateway.core.port.PasswordHasher;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlatformUserBootstrapTest {

    private static final String PASSWORD = "InitPass123456";

    @Test
    void createsInitialAdminWithHashedPasswordWhenTableEmpty() {
        FakeRepository repository = new FakeRepository();
        FakeHasher hasher = new FakeHasher();
        GatewayProperties props = new GatewayProperties();
        props.getAdmin().setInitialUser("admin");
        props.getAdmin().setInitialPassword(PASSWORD);

        new PlatformUserBootstrap(props, repository, hasher).run(null);

        assertEquals(1, repository.inserts);
        PlatformUser created = repository.findByUsername("admin").orElseThrow();
        assertEquals(PlatformUser.STATUS_ENABLED, created.status());
        assertEquals(PlatformUserRole.ADMIN, created.role());
        assertTrue(created.enabled());
        assertFalse(PASSWORD.equals(created.passwordHash()));
        assertTrue(hasher.matches(PASSWORD, created.passwordHash()));
    }

    @Test
    void skipsWhenAnyUserExists() {
        FakeRepository repository = new FakeRepository();
        repository.insert("existing", "h:already-there", PlatformUserRole.ADMIN);
        GatewayProperties props = new GatewayProperties();
        props.getAdmin().setInitialUser("admin");
        props.getAdmin().setInitialPassword(PASSWORD);

        new PlatformUserBootstrap(props, repository, new FakeHasher()).run(null);

        assertEquals(1, repository.inserts);
        assertTrue(repository.findByUsername("existing").isPresent());
        assertTrue(repository.findByUsername("admin").isEmpty());
    }

    @Test
    void skipsWhenInitialAccountNotConfigured() {
        FakeRepository repository = new FakeRepository();

        new PlatformUserBootstrap(new GatewayProperties(), repository, new FakeHasher()).run(null);

        assertEquals(0, repository.inserts);
        assertFalse(repository.existsAny());
    }

    @Test
    void skipsWhenInitialPasswordMissing() {
        FakeRepository repository = new FakeRepository();
        GatewayProperties props = new GatewayProperties();
        props.getAdmin().setInitialUser("admin");

        new PlatformUserBootstrap(props, repository, new FakeHasher()).run(null);

        assertEquals(0, repository.inserts);
    }

    private static final class FakeHasher implements PasswordHasher {
        @Override
        public String hash(String rawPassword) {
            return "h:" + rawPassword;
        }

        @Override
        public boolean matches(String rawPassword, String encodedHash) {
            return ("h:" + rawPassword).equals(encodedHash);
        }
    }

    private static final class FakeRepository implements PlatformUserRepository {
        private final Map<String, PlatformUser> rows = new LinkedHashMap<>();
        private int inserts;

        @Override
        public Optional<PlatformUser> findByUsername(String username) {
            return Optional.ofNullable(rows.get(username));
        }

        @Override
        public Optional<PlatformUser> findById(long id) {
            return rows.values().stream().filter(u -> u.id() == id).findFirst();
        }

        @Override
        public List<PlatformUser> findAll() {
            return List.copyOf(rows.values());
        }

        @Override
        public boolean existsByUsername(String username) {
            return rows.containsKey(username);
        }

        @Override
        public boolean existsAny() {
            return !rows.isEmpty();
        }

        @Override
        public long insert(String username, String passwordHash, PlatformUserRole role) {
            inserts++;
            long id = rows.size() + 1L;
            Instant now = Instant.now();
            rows.put(username, new PlatformUser(id, username, passwordHash, role,
                    PlatformUser.STATUS_ENABLED, null, now, now));
            return id;
        }

        @Override
        public void updatePasswordHash(long id, String passwordHash, Instant passwordChangedAt) {
            PlatformUser old = findById(id).orElseThrow();
            rows.put(old.username(), new PlatformUser(old.id(), old.username(), passwordHash, old.role(),
                    old.status(), passwordChangedAt, old.createdAt(), old.updatedAt()));
        }

        @Override
        public void updateStatus(long id, String status) {
            PlatformUser old = findById(id).orElseThrow();
            rows.put(old.username(), new PlatformUser(old.id(), old.username(), old.passwordHash(), old.role(),
                    status, old.passwordChangedAt(), old.createdAt(), old.updatedAt()));
        }

        @Override
        public boolean disableUnlessLastEnabled(long id) {
            PlatformUser target = findById(id).orElse(null);
            long enabledCount = rows.values().stream().filter(PlatformUser::enabled).count();
            if (target == null || !target.enabled() || enabledCount <= 1L) {
                return false;
            }
            updateStatus(id, "DISABLED");
            return true;
        }

        @Override
        public boolean updateRoleAndStatusUnlessLastEnabledAdmin(long id, PlatformUserRole role, String status) {
            PlatformUser old = findById(id).orElse(null);
            if (old == null) {
                return false;
            }
            updateStatus(id, status);
            rows.put(old.username(), new PlatformUser(old.id(), old.username(), old.passwordHash(), role,
                    status, old.passwordChangedAt(), old.createdAt(), old.updatedAt()));
            return true;
        }
    }
}
