package com.aigw.gateway.auth.app;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.model.AppRecord;
import com.aigw.gateway.core.model.AppUser;
import com.aigw.gateway.core.model.AppUserUpsert;
import com.aigw.gateway.core.port.AppUserMetrics;
import com.aigw.gateway.core.port.out.AppUserRepository;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AppUserAdmissionServiceTest {

    @Test
    void enforcedRejectsUnregisteredAndDisabledUsersWith40302() {
        RecordingMetrics metrics = new RecordingMetrics();
        InMemoryUsers users = new InMemoryUsers();
        AppUserAdmissionService service = new AppUserAdmissionService(users, metrics);

        ApiException missing = assertThrows(ApiException.class,
                () -> service.check("app_1", "missing", AppRecord.USER_AUTH_ENFORCED));
        assertEquals("40302", missing.code().code());
        assertEquals("NOT_REGISTERED", metrics.reason);

        users.put("app_1", "disabled", "DISABLED");
        ApiException disabled = assertThrows(ApiException.class,
                () -> service.check("app_1", "disabled", AppRecord.USER_AUTH_ENFORCED));
        assertEquals("40302", disabled.code().code());
        assertEquals("DISABLED", metrics.reason);
    }

    @Test
    void enforcedAllowsEnabledUser() {
        RecordingMetrics metrics = new RecordingMetrics();
        InMemoryUsers users = new InMemoryUsers();
        users.put("app_1", "u1", "ENABLED");
        AppUserAdmissionService service = new AppUserAdmissionService(users, metrics);

        service.check("app_1", "u1", AppRecord.USER_AUTH_ENFORCED);

        assertEquals(null, metrics.reason);
    }

    @Test
    void passthroughSkipsRegistryAndRecordsMetric() {
        RecordingMetrics metrics = new RecordingMetrics();
        InMemoryUsers users = new InMemoryUsers();
        AppUserAdmissionService service = new AppUserAdmissionService(users, metrics);

        service.check("app_1", "unregistered", AppRecord.USER_AUTH_PASSTHROUGH);

        assertEquals("PASSTHROUGH", metrics.reason);
        assertEquals(0, users.lookups);
    }

    private static final class RecordingMetrics implements AppUserMetrics {
        String reason;

        @Override
        public void admissionRejected(String appId, String reason) {
            this.reason = reason;
        }

        @Override
        public void passthrough(String appId) {
            this.reason = "PASSTHROUGH";
        }

        @Override
        public void syncRequest(String appId, String result) {
        }

        @Override
        public void syncUsers(String appId, int count) {
        }
    }

    private static final class InMemoryUsers implements AppUserRepository {
        private final java.util.Map<String, AppUser> rows = new java.util.LinkedHashMap<>();
        int lookups;

        void put(String appId, String openId, String status) {
            Instant now = Instant.now();
            rows.put(appId + "/" + openId, new AppUser(1L, appId, openId, openId, status, null, now, now));
        }

        @Override
        public Optional<AppUser> findByAppIdAndOpenId(String appId, String openId) {
            lookups++;
            return Optional.ofNullable(rows.get(appId + "/" + openId));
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
            throw new UnsupportedOperationException();
        }
    }
}
