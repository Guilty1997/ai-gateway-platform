package com.aigw.gateway.core.config;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 启动配置校验（详细设计 §3.4）。任一条件不满足均拒绝启动，避免带病运行。
 */
public final class PropertyValidator {

    private static final int MIN_INITIAL_PASSWORD_LENGTH = 12;
    private static final Set<String> ALLOWED_EXPOSURE_ENDPOINTS = Set.of("health", "info", "prometheus");
    private static final Pattern IPV4 = Pattern.compile("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$");
    private static final Pattern IPV6_CHARS = Pattern.compile("^[0-9a-fA-F:.]+$");

    private PropertyValidator() {
    }

    public static List<String> collectErrors(GatewayProperties p, int serverPort,
                                             String managementServerPort, String exposureInclude,
                                             boolean inContainer) {
        List<String> errors = new ArrayList<>();
        if (p == null) {
            errors.add("gateway properties must not be null");
            return errors;
        }

        // 管理端口
        if (p.getAdmin().getPort() < 1 || p.getAdmin().getPort() > 65535) {
            errors.add("gateway.admin.port must be within 1..65535");
        }
        if (serverPort > 0 && p.getAdmin().getPort() == serverPort) {
            errors.add("gateway.admin.port must differ from server.port");
        }
        String bindAddress = p.getAdmin().getBindAddress();
        if (bindAddress == null || bindAddress.isBlank()) {
            errors.add("gateway.admin.bind-address must not be blank");
        } else if (isWildcardAddress(bindAddress) && !inContainer) {
            errors.add("gateway.admin.bind-address must not be 0.0.0.0/:: unless GATEWAY_IN_CONTAINER=true");
        }
        // 初始管理员：账号与密码必须成对出现；密码 >= 12 位且不能等于用户名
        String initialUser = p.getAdmin().getInitialUser();
        String initialPassword = p.getAdmin().getInitialPassword();
        boolean hasUser = initialUser != null && !initialUser.isBlank();
        boolean hasPassword = initialPassword != null && !initialPassword.isBlank();
        if (hasUser != hasPassword) {
            errors.add("gateway.admin.initial-user and initial-password must be provided together");
        }
        if (hasUser) {
            if (initialPassword.length() < MIN_INITIAL_PASSWORD_LENGTH) {
                errors.add("gateway.admin.initial-password must be at least 12 characters");
            }
            if (initialPassword.equals(initialUser.trim())) {
                errors.add("gateway.admin.initial-password must differ from initial-user");
            }
        }

        // 主密钥：Base64 解码后必须为 32 字节
        String masterKey = p.getCrypto().getMasterKey();
        if (masterKey == null || masterKey.isBlank()) {
            errors.add("GATEWAY_MASTER_KEY (gateway.crypto.master-key) is required");
        } else {
            try {
                byte[] decoded = Base64.getDecoder().decode(masterKey.trim());
                if (decoded.length != 32) {
                    errors.add("gateway.crypto.master-key must decode to exactly 32 bytes");
                }
            } catch (IllegalArgumentException e) {
                errors.add("gateway.crypto.master-key must be valid Base64");
            }
        }

        // 预算余量
        int margin = p.getModel().getBudgetMarginPercent();
        if (margin < 3 || margin > 5) {
            errors.add("gateway.model.budget-margin-percent must be within [3, 5]");
        }

        // 受信代理
        for (String proxy : p.getSecurity().getTrustedProxies()) {
            if (!isValidIpOrCidr(proxy)) {
                errors.add("gateway.security.trusted-proxies contains invalid IP/CIDR: " + proxy);
            }
        }
        if (p.getSecurity().getNonceTtlSeconds() <= 0
                || p.getSecurity().getNonceTtlSeconds() < p.getSecurity().getTimestampPastSkewSeconds()
                + p.getSecurity().getTimestampFutureSkewSeconds()) {
            errors.add("gateway.security.nonce-ttl-seconds must be >= past-skew + future-skew");
        }
        if (p.getSecurity().getNonceCapacity() <= 0) {
            errors.add("gateway.security.nonce-capacity must be > 0");
        }

        // 时间与 SSE 队列
        long totalTimeoutMs = p.getChat().getTotalTimeoutMs();
        if (totalTimeoutMs <= 0) {
            errors.add("gateway.chat.total-timeout-ms must be > 0");
        }
        long heartbeat = p.getChat().getHeartbeatIntervalMs();
        if (heartbeat <= 0 || heartbeat >= totalTimeoutMs) {
            errors.add("gateway.chat.heartbeat-interval-ms must be > 0 and < total-timeout-ms");
        }
        if (p.getChat().getSseQueueCapacity() < 1) {
            errors.add("gateway.chat.sse-queue-capacity must be >= 1");
        }
        if (p.getChat().getSseQueueBytes() < 65536) {
            errors.add("gateway.chat.sse-queue-bytes must be >= 65536");
        }
        if ((long) p.getChat().getLeaseSeconds() * 1000L < totalTimeoutMs + 30_000L) {
            errors.add("gateway.chat.lease-seconds * 1000 must be >= total-timeout-ms + 30000");
        }

        // 工具池与结果边界
        if (p.getTool().getCorePoolSize() < 1) {
            errors.add("gateway.tool.core-pool-size must be >= 1");
        }
        if (p.getTool().getMaxPoolSize() < p.getTool().getCorePoolSize()) {
            errors.add("gateway.tool.max-pool-size must be >= core-pool-size");
        }
        if (p.getTool().getQueueCapacity() < 0) {
            errors.add("gateway.tool.queue-capacity must be >= 0");
        }
        if (p.getTool().getTimeoutMs() <= 0) {
            errors.add("gateway.tool.timeout-ms must be > 0");
        }
        if (p.getTool().getMaxResultBytes() <= 0) {
            errors.add("gateway.tool.max-result-bytes must be > 0");
        }
        if (p.getTool().getMaxFillChars() <= 0) {
            errors.add("gateway.tool.max-fill-chars must be > 0");
        }
        if (p.getModel().getRetiredForceCloseGraceMs() < 30_000L) {
            errors.add("gateway.model.retired-force-close-grace-ms must be >= 30000");
        }
        if (p.getModel().getRetryMaxAttempts() < 1) {
            errors.add("gateway.model.retry-max-attempts must be >= 1");
        }
        if (p.getModel().getDefaultTimeoutMs() <= 0 || p.getModel().getDefaultConnectTimeoutMs() <= 0) {
            errors.add("gateway.model default timeout/connect-timeout must be > 0");
        }

        // 限流与 SSO
        if (p.getRateLimit().getGlobalSseConcurrency() < 1) {
            errors.add("gateway.rate-limit.global-sse-concurrency must be >= 1");
        }
        if (p.getRateLimit().getAppQps() < 1 || p.getRateLimit().getUnauthIpQps() < 1) {
            errors.add("gateway.rate-limit qps values must be >= 1");
        }
        if (p.getSso().getTicketTtlSeconds() <= 0) {
            errors.add("gateway.sso.ticket-ttl-seconds must be > 0");
        }

        // Actuator 暴露面与 management.server.port 互斥
        if (managementServerPort != null && !managementServerPort.isBlank()) {
            errors.add("management.server.port must not be set; admin port uses a second Tomcat connector");
        }
        if (exposureInclude != null && !exposureInclude.isBlank()) {
            for (String item : exposureInclude.split(",")) {
                String endpoint = item.trim();
                if (!endpoint.isEmpty() && !ALLOWED_EXPOSURE_ENDPOINTS.contains(endpoint)) {
                    errors.add("management.endpoints.web.exposure.include contains disallowed endpoint: " + endpoint);
                }
            }
        }
        return errors;
    }

    public static void validate(GatewayProperties p, int serverPort,
                                String managementServerPort, String exposureInclude,
                                boolean inContainer) {
        List<String> errors = collectErrors(p, serverPort, managementServerPort, exposureInclude, inContainer);
        if (!errors.isEmpty()) {
            throw new IllegalStateException("Invalid gateway configuration:\n - " + String.join("\n - ", errors));
        }
    }

    public static boolean isValidIpOrCidr(String raw) {
        if (raw == null) {
            return false;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return false;
        }
        String address = value;
        String prefixPart = null;
        int slash = value.indexOf('/');
        if (slash >= 0) {
            if (value.indexOf('/', slash + 1) >= 0) {
                return false;
            }
            address = value.substring(0, slash);
            prefixPart = value.substring(slash + 1);
            if (prefixPart.isEmpty()) {
                return false;
            }
        }
        if (address.contains(":")) {
            if (!IPV6_CHARS.matcher(address).matches() || address.equals(":")) {
                return false;
            }
            return validPrefix(prefixPart, 128);
        }
        var matcher = IPV4.matcher(address);
        if (!matcher.matches()) {
            return false;
        }
        for (int i = 1; i <= 4; i++) {
            if (Integer.parseInt(matcher.group(i)) > 255) {
                return false;
            }
        }
        return validPrefix(prefixPart, 32);
    }

    private static boolean validPrefix(String prefixPart, int max) {
        if (prefixPart == null) {
            return true;
        }
        try {
            int prefix = Integer.parseInt(prefixPart);
            return prefix >= 0 && prefix <= max;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static boolean isWildcardAddress(String address) {
        String value = address.trim();
        return "0.0.0.0".equals(value) || "::".equals(value) || "0:0:0:0:0:0:0:0".equals(value);
    }
}
