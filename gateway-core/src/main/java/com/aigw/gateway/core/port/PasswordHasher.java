package com.aigw.gateway.core.port;

/** 密码哈希端口（Argon2id，实现位于 gateway-infra.crypto）。 */
public interface PasswordHasher {

    String hash(String rawPassword);

    boolean matches(String rawPassword, String encodedHash);
}
