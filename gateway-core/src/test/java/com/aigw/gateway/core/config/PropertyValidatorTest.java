package com.aigw.gateway.core.config;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PropertyValidatorTest {

    private static final String VALID_KEY = Base64.getEncoder()
            .encodeToString("0123456789abcdef0123456789abcdef".getBytes());

    private GatewayProperties valid() {
        GatewayProperties p = new GatewayProperties();
        p.getCrypto().setMasterKey(VALID_KEY);
        return p;
    }

    @Test
    void validDefaultsPass() {
        assertThatCode(() -> PropertyValidator.validate(valid(), 8080, null, "health,info,prometheus", false))
                .doesNotThrowAnyException();
    }

    @Test
    void validatesInitialAdminPairingAndPassword() {
        GatewayProperties p = valid();
        p.getAdmin().setInitialUser("administrator1");
        assertThat(PropertyValidator.collectErrors(p, 8080, null, "health", false))
                .anyMatch(e -> e.contains("initial-user") && e.contains("initial-password")
                        && e.contains("together"));

        p.getAdmin().setInitialPassword("short");
        assertThat(PropertyValidator.collectErrors(p, 8080, null, "health", false))
                .anyMatch(e -> e.contains("initial-password") && e.contains("at least 12"));

        p.getAdmin().setInitialPassword("administrator1");
        assertThat(PropertyValidator.collectErrors(p, 8080, null, "health", false))
                .anyMatch(e -> e.contains("initial-password") && e.contains("differ from initial-user"));

        p.getAdmin().setInitialPassword("InitPass123456");
        assertThat(PropertyValidator.collectErrors(p, 8080, null, "health", false)).isEmpty();

        GatewayProperties passwordOnly = valid();
        passwordOnly.getAdmin().setInitialPassword("InitPass123456");
        assertThat(PropertyValidator.collectErrors(passwordOnly, 8080, null, "health", false))
                .anyMatch(e -> e.contains("provided together"));
    }

    @Test
    void rejectsInvalidMasterKey() {
        GatewayProperties p = valid();
        p.getCrypto().setMasterKey(Base64.getEncoder().encodeToString("too-short".getBytes()));
        assertThat(PropertyValidator.collectErrors(p, 8080, null, "health", false))
                .anyMatch(e -> e.contains("master-key"));
        p.getCrypto().setMasterKey("not-base64!!");
        assertThat(PropertyValidator.collectErrors(p, 8080, null, "health", false))
                .anyMatch(e -> e.contains("valid Base64"));
    }

    @Test
    void rejectsMarginOutside3To5() {
        GatewayProperties p = valid();
        p.getModel().setBudgetMarginPercent(0);
        assertThat(PropertyValidator.collectErrors(p, 8080, null, "health", false))
                .anyMatch(e -> e.contains("budget-margin-percent"));
    }

    @Test
    void rejectsTrustedProxyInvalid() {
        GatewayProperties p = valid();
        p.getSecurity().getTrustedProxies().add("10.0.0.0/33");
        assertThat(PropertyValidator.collectErrors(p, 8080, null, "health", false))
                .anyMatch(e -> e.contains("trusted-proxies"));
        assertThat(PropertyValidator.isValidIpOrCidr("10.0.0.0/8")).isTrue();
        assertThat(PropertyValidator.isValidIpOrCidr("::1")).isTrue();
        assertThat(PropertyValidator.isValidIpOrCidr("2001:db8::/32")).isTrue();
        assertThat(PropertyValidator.isValidIpOrCidr("300.1.1.1")).isFalse();
        assertThat(PropertyValidator.isValidIpOrCidr("example.com")).isFalse();
    }

    @Test
    void rejectsLeaseShorterThanTotalTimeoutPlus30s() {
        GatewayProperties p = valid();
        p.getChat().setTotalTimeoutMs(120_000);
        p.getChat().setLeaseSeconds(149);
        assertThat(PropertyValidator.collectErrors(p, 8080, null, "health", false))
                .anyMatch(e -> e.contains("lease-seconds"));
        p.getChat().setLeaseSeconds(150);
        assertThat(PropertyValidator.collectErrors(p, 8080, null, "health", false)).isEmpty();
    }

    @Test
    void rejectsToolPoolAndGraceMisconfiguration() {
        GatewayProperties p = valid();
        p.getTool().setCorePoolSize(10);
        p.getTool().setMaxPoolSize(5);
        p.getModel().setRetiredForceCloseGraceMs(1000);
        assertThat(PropertyValidator.collectErrors(p, 8080, null, "health", false))
                .anyMatch(e -> e.contains("max-pool-size"))
                .anyMatch(e -> e.contains("retired-force-close-grace-ms"));
    }

    @Test
    void rejectsWildcardBindUnlessInContainer() {
        GatewayProperties p = valid();
        p.getAdmin().setBindAddress("0.0.0.0");
        assertThat(PropertyValidator.collectErrors(p, 8080, null, "health", false))
                .anyMatch(e -> e.contains("bind-address"));
        assertThat(PropertyValidator.collectErrors(p, 8080, null, "health", true)).isEmpty();
    }

    @Test
    void rejectsManagementServerPortAndDisallowedExposure() {
        GatewayProperties p = valid();
        assertThat(PropertyValidator.collectErrors(p, 8080, "9090", "health,env", false))
                .anyMatch(e -> e.contains("management.server.port"))
                .anyMatch(e -> e.contains("disallowed endpoint"));
    }

    @Test
    void rejectsSameAdminAndBusinessPort() {
        GatewayProperties p = valid();
        p.getAdmin().setPort(8080);
        assertThatThrownBy(() -> PropertyValidator.validate(p, 8080, null, "health", false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("gateway.admin.port");
    }

    @Test
    void collectsMultipleErrorsAtOnce() {
        GatewayProperties p = new GatewayProperties();
        assertThat(PropertyValidator.collectErrors(p, 8081, "9999", "health,env", false))
                .hasSizeGreaterThanOrEqualTo(4)
                .anyMatch(e -> e.contains("gateway.admin.port"))
                .anyMatch(e -> e.contains("master-key"))
                .anyMatch(e -> e.contains("management.server.port"))
                .anyMatch(e -> e.contains("disallowed endpoint"));
        assertThat(VALID_KEY).isNotBlank();
    }
}
