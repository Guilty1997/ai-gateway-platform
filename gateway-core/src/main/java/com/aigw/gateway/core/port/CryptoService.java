package com.aigw.gateway.core.port;

/** 敏感字段加解密端口（AES-256-GCM，v1: 前缀；实现位于 gateway-infra.crypto）。 */
public interface CryptoService {

    String encrypt(String plaintext, String aad);

    String decrypt(String ciphertext, String aad);
}
