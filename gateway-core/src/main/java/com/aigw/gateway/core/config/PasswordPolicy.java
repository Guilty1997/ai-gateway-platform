package com.aigw.gateway.core.config;

/**
 * 管理端密码强度策略：启动引导与运行时改密共用同一口径，避免两处校验规则漂移。
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 12;

    private PasswordPolicy() {
    }

    public static boolean isValid(String rawPassword, String username) {
        if (rawPassword == null || rawPassword.isBlank() || rawPassword.length() < MIN_LENGTH) {
            return false;
        }
        String name = username == null ? "" : username.trim();
        return !name.isEmpty() && !rawPassword.equals(name);
    }
}
