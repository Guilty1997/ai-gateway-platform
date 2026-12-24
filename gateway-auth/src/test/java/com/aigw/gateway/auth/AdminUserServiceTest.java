package com.aigw.gateway.auth;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.model.PlatformUser;
import com.aigw.gateway.core.model.PlatformUserRole;
import com.aigw.gateway.core.port.PasswordHasher;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
        repository.insert("admin", "h:" + OLD, PlatformUserRole.ADMIN);
        repository.insert("second", "h:" + OLD, PlatformUserRole.ADMIN);
        service = new AdminUserService(repository, new PrefixHasher());
    }

    @Test
    void changesPasswordAfterVerifyingOldPassword() {
        service.changePassword(1L, OLD, NEW);
        PlatformUser changed = repository.findByUsername("admin").orElseThrow();
        assertTrue(changed.passwordHash().equals("h:" + NEW));
        assertTrue(changed.passwordChangedAt() != null);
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
        PlatformUser created = service.createUser("third", NEW, PlatformUser.ROLE_USER);
        assertEquals("h:" + NEW, repository.findById(created.id()).orElseThrow().passwordHash());
        assertEquals(PlatformUserRole.USER, created.role());
        ApiException ex = assertThrows(ApiException.class,
                () -> service.createUser("third", NEW, PlatformUser.ROLE_USER));
        assertEquals("40907", ex.code().code());
    }

    @Test
    void userDisableIsNotBlockedByLastEnabledAdminRule() {
        PlatformUser user = service.createUser("plain-user", NEW, PlatformUser.ROLE_USER);
        service.setStatus(1L, user.id(), PlatformUser.STATUS_DISABLED);
        assertFalse(repository.findById(user.id()).orElseThrow().enabled());
    }

    @Test
    void demotingLastEnabledAdminIsRejected() {
        service.setStatus(1L, 2L, PlatformUser.STATUS_DISABLED);
        ApiException ex = assertThrows(ApiException.class,
                () -> service.updateUser(2L, 1L, null, PlatformUser.ROLE_USER));
        assertEquals("40908", ex.code().code());
    }

    @Test
    void listsUsersWithRoleStatusAndKeywordFilters() {
        service.createUser("ops-user", NEW, PlatformUser.ROLE_USER);
        assertEquals(1, service.listUsers("USER", "ENABLED", "ops").size());
        assertEquals(0, service.listUsers("ADMIN", "ENABLED", "ops").size());
    }

    @Test
    void concurrentDisableOfTwoAdminsAlwaysLeavesOneEnabledAdmin() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<String> first = pool.submit(() -> {
                start.await();
                try {
                    service.updateUser(2L, 1L, PlatformUser.STATUS_DISABLED, null);
                    return "OK";
                } catch (ApiException e) {
                    return e.code().code();
                }
            });
            Future<String> second = pool.submit(() -> {
                start.await();
                try {
                    service.updateUser(1L, 2L, PlatformUser.STATUS_DISABLED, null);
                    return "OK";
                } catch (ApiException e) {
                    return e.code().code();
                }
            });
            start.countDown();
            String firstResult = first.get();
            String secondResult = second.get();

            assertTrue((firstResult.equals("OK") && secondResult.equals("40908"))
                    || (secondResult.equals("OK") && firstResult.equals("40908")));
            long enabledAdmins = repository.findAll().stream().filter(PlatformUser::enabledAdmin).count();
            assertEquals(1L, enabledAdmins);
        } finally {
            pool.shutdownNow();
        }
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
        private final Map<Long, PlatformUser> rows = new ConcurrentHashMap<>();
        private long nextId = 1L;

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
            long id = nextId++;
            Instant now = Instant.now();
            rows.put(id, new PlatformUser(id, username, passwordHash, role,
                    PlatformUser.STATUS_ENABLED, null, now, now));
            return id;
        }

        @Override
        public void updatePasswordHash(long id, String passwordHash, Instant passwordChangedAt) {
            PlatformUser old = findById(id).orElseThrow();
            rows.put(old.id(), new PlatformUser(old.id(), old.username(), passwordHash, old.role(),
                    old.status(), passwordChangedAt, old.createdAt(), old.updatedAt()));
        }

        @Override
        public void updateStatus(long id, String status) {
            PlatformUser old = findById(id).orElseThrow();
            rows.put(old.id(), new PlatformUser(old.id(), old.username(), old.passwordHash(), old.role(),
                    status, old.passwordChangedAt(), old.createdAt(), old.updatedAt()));
        }

        @Override
        public synchronized boolean disableUnlessLastEnabled(long id) {
            PlatformUser target = findById(id).orElse(null);
            long enabledAdmins = rows.values().stream().filter(PlatformUser::enabledAdmin).count();
            if (target == null || !target.enabled()) {
                return false;
            }
            if (target.enabledAdmin() && enabledAdmins <= 1L) {
                return false;
            }
            updateStatus(id, "DISABLED");
            return true;
        }

        @Override
        public synchronized boolean updateRoleAndStatusUnlessLastEnabledAdmin(
                long id, PlatformUserRole role, String status) {
            PlatformUser target = findById(id).orElse(null);
            if (target == null) {
                return false;
            }
            long enabledAdmins = rows.values().stream().filter(PlatformUser::enabledAdmin).count();
            boolean removesEnabledAdmin = target.enabledAdmin()
                    && (role != PlatformUserRole.ADMIN || !PlatformUser.STATUS_ENABLED.equals(status));
            if (removesEnabledAdmin && enabledAdmins <= 1L) {
                return false;
            }
            rows.put(id, new PlatformUser(target.id(), target.username(), target.passwordHash(), role,
                    status, target.passwordChangedAt(), target.createdAt(), target.updatedAt()));
            return true;
        }
    }
}
