package com.aigw.gateway.infra.crypto;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AesGcmCryptoServiceTest {

    private static final String KEY = Base64.getEncoder().encodeToString(
            "0123456789abcdef0123456789abcdef".getBytes(java.nio.charset.StandardCharsets.UTF_8));

    @Test
    void roundTripWithAad() {
        AesGcmCryptoService crypto = new AesGcmCryptoService(KEY);
        String cipher = crypto.encrypt("sk-sensitive-value", "model_config.api_key_enc");
        assertTrue(cipher.startsWith(AesGcmCryptoService.PREFIX));
        assertEquals("sk-sensitive-value", crypto.decrypt(cipher, "model_config.api_key_enc"));
    }

    @Test
    void randomNonceProducesDifferentCiphertext() {
        AesGcmCryptoService crypto = new AesGcmCryptoService(KEY);
        String c1 = crypto.encrypt("same", "aad");
        String c2 = crypto.encrypt("same", "aad");
        assertNotEquals(c1, c2);
        assertEquals("same", crypto.decrypt(c1, "aad"));
        assertEquals("same", crypto.decrypt(c2, "aad"));
    }

    @Test
    void aadPreventsCrossFieldCiphertextSwap() {
        AesGcmCryptoService crypto = new AesGcmCryptoService(KEY);
        String cipher = crypto.encrypt("secret", "app.secret_enc");
        assertThrows(IllegalArgumentException.class, () -> crypto.decrypt(cipher, "model_config.api_key_enc"));
    }

    @Test
    void wrongKeyFailsToDecrypt() {
        String otherKey = Base64.getEncoder().encodeToString(
                "fedcba9876543210fedcba9876543210".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String cipher = new AesGcmCryptoService(KEY).encrypt("secret", "aad");
        assertThrows(IllegalArgumentException.class, () -> new AesGcmCryptoService(otherKey).decrypt(cipher, "aad"));
    }

    @Test
    void tamperedCiphertextFails() {
        AesGcmCryptoService crypto = new AesGcmCryptoService(KEY);
        String cipher = crypto.encrypt("secret", "aad");
        String tampered = cipher.substring(0, cipher.length() - 2) + "AA";
        assertThrows(IllegalArgumentException.class, () -> crypto.decrypt(tampered, "aad"));
    }

    @Test
    void invalidKeyLengthRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new AesGcmCryptoService(Base64.getEncoder().encodeToString("short".getBytes())));
    }

    @Test
    void invalidCiphertextFormatRejected() {
        AesGcmCryptoService crypto = new AesGcmCryptoService(KEY);
        assertThrows(IllegalArgumentException.class, () -> crypto.decrypt("v2:abc", "aad"));
        assertThrows(IllegalArgumentException.class, () -> crypto.decrypt("v1:not-base64!", "aad"));
    }
}
