package com.aigw.gateway.core.port;

/** 密码哈希端口（实现位于 gateway-infra.crypto，当前为 PBKDF2WithHmacSHA256）。 */
public interface PasswordHasher {

    String hash(String rawPassword);

    boolean matches(String rawPassword, String encodedHash);
}
