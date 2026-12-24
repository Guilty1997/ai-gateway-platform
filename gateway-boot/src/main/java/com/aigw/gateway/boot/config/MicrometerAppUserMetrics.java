package com.aigw.gateway.boot.config;

import com.aigw.gateway.core.metrics.MetricsNames;
import com.aigw.gateway.core.port.AppUserMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/** 基于 Micrometer 的 EXT-01 用户指标实现。 */
@Component
public final class MicrometerAppUserMetrics implements AppUserMetrics {

    private final MeterRegistry registry;

    public MicrometerAppUserMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    @Override
    public void admissionRejected(String appId, String reason) {
        registry.counter(MetricsNames.APP_USER_ADMISSION_REJECTED, "app", appId, "reason", reason).increment();
    }

    @Override
    public void passthrough(String appId) {
        registry.counter(MetricsNames.APP_USER_PASSTHROUGH, "app", appId).increment();
    }

    @Override
    public void syncRequest(String appId, String result) {
        registry.counter(MetricsNames.APP_USER_SYNC_REQUESTS, "app", appId, "result", result).increment();
    }

    @Override
    public void syncUsers(String appId, int count) {
        registry.counter(MetricsNames.APP_USER_SYNC_USERS, "app", appId).increment(count);
    }
}
