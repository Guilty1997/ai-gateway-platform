package com.aigw.gateway.auth.app;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.model.AppRecord;
import com.aigw.gateway.core.model.AppUser;
import com.aigw.gateway.core.model.AppUserUpsert;
import com.aigw.gateway.core.port.TxRunner;
import com.aigw.gateway.core.port.out.AppRepository;
import com.aigw.gateway.core.port.out.AppUserRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminAppUserServiceTest {

    private static final TxRunner DIRECT_TX = new TxRunner() {
        @Override
        public <T> T inTx(java.util.function.Supplier<T> action) {
            return action.get();
        }
    };

    @Test
    void rejectsUnknownAppButAllowsManagingDisabledApp() {
        InMemoryApps apps = new InMemoryApps();
        apps.put(new AppRecord("app_disabled", "enc", "disabled", "DISABLED",
                List.of(), List.of(), "ENFORCED", false));
        AdminAppUserService service = new AdminAppUserService(
                new AdminAppService(apps), new InMemoryAppUsers(), DIRECT_TX);

        ApiException missing = assertThrows(ApiException.class,
                () -> service.list("app_missing", null, null, 0, 20));
        assertEquals("40101", missing.code().code());
        assertEquals(0, service.list("app_disabled", null, null, 0, 20).total());
    }

    @Test
    void upsertIsIdempotentAndNormalizesDisplayName() {
        InMemoryApps apps = new InMemoryApps();
        apps.put(new AppRecord("app_1", "enc", "demo", "ENABLED", List.of(), List.of(), "ENFORCED", false));
        InMemoryAppUsers users = new InMemoryAppUsers();
        AdminAppUserService service = new AdminAppUserService(new AdminAppService(apps), users, DIRECT_TX);

        AppUser first = service.upsert("app_1", "user-1", "  Alice  ", "ENABLED");
        AppUser second = service.upsert("app_1", "user-1", "Bob", "DISABLED");

        assertEquals(first.id(), second.id());
        assertEquals("Bob", second.displayName());
        assertEquals("DISABLED", second.status());
        assertEquals(1, users.rows.size());
    }

    @Test
    void importRejectsMoreThan500ItemsBeforeWriting() {
        InMemoryApps apps = new InMemoryApps();
        apps.put(new AppRecord("app_1", "enc", "demo", "ENABLED", List.of(), List.of(), "ENFORCED", false));
        InMemoryAppUsers users = new InMemoryAppUsers();
        AdminAppUserService service = new AdminAppUserService(new AdminAppService(apps), users, DIRECT_TX);
        List<AppUserUpsert> tooMany = new ArrayList<>();
        for (int i = 0; i < 501; i++) {
            tooMany.add(new AppUserUpsert("u" + i, null, "ENABLED"));
        }

        ApiException ex = assertThrows(ApiException.class,
                () -> service.importUsers("app_1", tooMany));
        assertEquals("40001", ex.code().code());
        assertEquals(0, users.batchCalls);
    }

    @Test
    void listFiltersByAppStatusAndKeyword() {
        InMemoryApps apps = new InMemoryApps();
        apps.put(new AppRecord("app_1", "enc", "demo", "ENABLED", List.of(), List.of(), "ENFORCED", false));
        InMemoryAppUsers users = new InMemoryAppUsers();
        users.upsert("app_1", new AppUserUpsert("alice", "Alice", "ENABLED"));
        users.upsert("app_1", new AppUserUpsert("alice-disabled", "Alice", "DISABLED"));
        users.upsert("app_2", new AppUserUpsert("alice", "Alice", "ENABLED"));
        AdminAppUserService service = new AdminAppUserService(new AdminAppService(apps), users, DIRECT_TX);

        AdminAppUserService.AppUserPage page = service.list("app_1", "ENABLED", "ali", 0, 20);

        assertEquals(1, page.total());
        assertEquals("alice", page.items().get(0).openId());
        assertTrue(page.items().stream().allMatch(u -> u.appId().equals("app_1")));
    }

    private static final class InMemoryApps implements AppRepository {
        private final Map<String, AppRecord> rows = new LinkedHashMap<>();

        void put(AppRecord app) {
            rows.put(app.appId(), app);
        }

        @Override
        public Optional<AppRecord> findByAppId(String appId) {
            return Optional.ofNullable(rows.get(appId));
        }

        @Override
        public void updateUserAuthMode(String appId, String userAuthMode) {
            AppRecord old = rows.get(appId);
            rows.put(appId, new AppRecord(old.appId(), old.secretEnc(), old.name(), old.status(),
                    old.ipWhitelist(), old.redirectUris(), userAuthMode, old.deleted()));
        }
    }

    private static final class InMemoryAppUsers implements AppUserRepository {
        private final Map<String, AppUser> rows = new LinkedHashMap<>();
        private long nextId = 1L;
        int batchCalls;

        @Override
        public Optional<AppUser> findByAppIdAndOpenId(String appId, String openId) {
            return Optional.ofNullable(rows.get(appId + "/" + openId));
        }

        @Override
        public long countByApp(String appId, String status, String keyword) {
            return filtered(appId, status, keyword).size();
        }

        @Override
        public List<AppUser> findByApp(String appId, String status, String keyword, int offset, int limit) {
            List<AppUser> all = filtered(appId, status, keyword);
            int from = Math.min(offset, all.size());
            int to = Math.min(from + limit, all.size());
            return all.subList(from, to);
        }

        @Override
        public AppUser upsert(String appId, AppUserUpsert input) {
            String key = appId + "/" + input.openId();
            AppUser old = rows.get(key);
            Instant now = Instant.now();
            AppUser saved = new AppUser(old == null ? nextId++ : old.id(), appId, input.openId(),
                    input.displayName(), input.status(), null,
                    old == null ? now : old.createdAt(), now);
            rows.put(key, saved);
            return saved;
        }

        @Override
        public void upsertAll(String appId, List<AppUserUpsert> inputs) {
            batchCalls++;
            inputs.forEach(input -> upsert(appId, input));
        }

        private List<AppUser> filtered(String appId, String status, String keyword) {
            return rows.values().stream()
                    .filter(u -> u.appId().equals(appId))
                    .filter(u -> status == null || u.status().equals(status))
                    .filter(u -> keyword == null
                            || u.openId().toLowerCase().contains(keyword.toLowerCase())
                            || (u.displayName() != null
                            && u.displayName().toLowerCase().contains(keyword.toLowerCase())))
                    .toList();
        }
    }
}
