package com.aigw.gateway.auth;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.model.PlatformUser;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 平台用户管理领域测试（改密、创建、启停约束）。 */
class AdminUserServiceTest {

    private static final String OLD = "OldPassword123456";
    private static final String NEW = "NewPassword123456";

    private InMemoryUsers repository;
    private AdminUserService service;

    @BeforeEach
    void setUp() {
        repository = new InMemoryUsers();
        repository.insert("admin", "h:" + OLD);
        repository.insert("second", "h:" + OLD);
        service = new AdminUserService(repository, new PrefixHasher());
    }

    @Test
    void changesPasswordAfterVerifyingOldPassword() {
        service.changePassword(1L, OLD, NEW);
        assertTrue(repository.findByUsername("admin").orElseThrow()
                .passwordHash().equals("h:" + NEW));
    }

    @Test
    void rejectsWrongOldPassword() {
        ApiException ex = assertThrows(ApiException.class,
                () -> service.changePassword(1L, "wrong", NEW));
        assertEquals("40115", ex.code().code());
    }

    @Test
    void rejectsWeakOrSameAsUsernamePassword() {
        assertThrows(ApiException.class, () -> service.changePassword(1L, OLD, "short"));
        assertThrows(ApiException.class, () -> service.changePassword(1L, OLD, "admin"));
    }

    @Test
    void createsUserWithHashedPasswordAndRejectsDuplicate() {
        long id = service.createUser("third", NEW);
        assertEquals("h:" + NEW, repository.findById(id).orElseThrow().passwordHash());
        ApiException ex = assertThrows(ApiException.class, () -> service.createUser("third", NEW));
        assertEquals("40907", ex.code().code());
    }

    @Test
    void refusesToDisableSelfOrLastEnabledAdmin() {
        ApiException self = assertThrows(ApiException.class, () -> service.setStatus(1L, 1L, "DISABLED"));
        assertEquals("40001", self.code().code());

        service.setStatus(1L, 2L, "DISABLED");
        assertFalse(repository.findById(2L).orElseThrow().enabled());

        // 用非本人 operator 触发「最后一个启用账号」分支（避免先命中自禁用校验）
        ApiException last = assertThrows(ApiException.class,
                () -> service.setStatus(2L, 1L, "DISABLED"));
        assertEquals("40908", last.code().code());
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

    private static final class InMemoryUsers implements PlatformUserRepository {
        private final Map<String, PlatformUser> rows = new LinkedHashMap<>();
        private long nextId = 1L;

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
        public long insert(String username, String passwordHash) {
            long id = nextId++;
            Instant now = Instant.now();
            rows.put(username, new PlatformUser(id, username, passwordHash,
                    PlatformUser.STATUS_ENABLED, now, now));
            return id;
        }

        @Override
        public void updatePasswordHash(long id, String passwordHash) {
            PlatformUser old = findById(id).orElseThrow();
            rows.put(old.username(), new PlatformUser(old.id(), old.username(), passwordHash,
                    old.status(), old.createdAt(), old.updatedAt()));
        }

        @Override
        public void updateStatus(long id, String status) {
            PlatformUser old = findById(id).orElseThrow();
            rows.put(old.username(), new PlatformUser(old.id(), old.username(), old.passwordHash(),
                    status, old.createdAt(), old.updatedAt()));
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
    }
}
