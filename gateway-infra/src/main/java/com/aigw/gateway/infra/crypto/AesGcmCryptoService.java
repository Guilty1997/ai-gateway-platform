package com.aigw.gateway.infra.crypto;

import com.aigw.gateway.core.port.CryptoService;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * AES-256-GCM 字段级加解密：密文格式 {@code v1:<Base64(nonce||ciphertext||tag)>}。
 *
 * <p>AAD 使用字段上下文（如 {@code app.secret_enc}）防止密文跨字段替换；
 * nonce 每次随机 12 字节，tag 16 字节。首版密钥版本仅 v1。
 */
public final class AesGcmCryptoService implements CryptoService {

    public static final String PREFIX = "v1:";

    private static final int KEY_BYTES = 32;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder ENCODER = Base64.getEncoder();
    private static final Base64.Decoder DECODER = Base64.getDecoder();

    private final SecretKeySpec key;

    /**
     * 用 Base64 编码的 32 字节主密钥初始化。
     *
     * @param base64Key Base64 编码的 32 字节主密钥
     * @throws IllegalArgumentException 非法 Base64 或解码后长度不为 32 字节
     */
    public AesGcmCryptoService(String base64Key) {
        byte[] decoded;
        try {
            decoded = DECODER.decode(base64Key);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("master key is not valid Base64", e);
        }
        if (decoded.length != KEY_BYTES) {
            throw new IllegalArgumentException("master key must decode to exactly 32 bytes");
        }
        this.key = new SecretKeySpec(decoded, "AES");
    }

    @Override
    public String encrypt(String plaintext, String aad) {
        if (plaintext == null) {
            throw new IllegalArgumentException("plaintext must not be null");
        }
        byte[] nonce = new byte[NONCE_BYTES];
        RANDOM.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            if (aad != null) {
                cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
            }
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] payload = new byte[nonce.length + ciphertext.length];
            System.arraycopy(nonce, 0, payload, 0, nonce.length);
            System.arraycopy(ciphertext, 0, payload, nonce.length, ciphertext.length);
            return PREFIX + ENCODER.encodeToString(payload);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("encryption failed", e);
        }
    }

    @Override
    public String decrypt(String ciphertext, String aad) {
        if (ciphertext == null || !ciphertext.startsWith(PREFIX)) {
            throw new IllegalArgumentException("unsupported ciphertext version or format");
        }
        byte[] payload;
        try {
            payload = DECODER.decode(ciphertext.substring(PREFIX.length()));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("ciphertext is not valid Base64", e);
        }
        if (payload.length <= NONCE_BYTES) {
            throw new IllegalArgumentException("ciphertext too short");
        }
        byte[] nonce = new byte[NONCE_BYTES];
        System.arraycopy(payload, 0, nonce, 0, NONCE_BYTES);
        byte[] encrypted = new byte[payload.length - NONCE_BYTES];
        System.arraycopy(payload, NONCE_BYTES, encrypted, 0, encrypted.length);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            if (aad != null) {
                cipher.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
            }
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("decryption failed (wrong key, AAD or tampered ciphertext)", e);
        }
    }
}
