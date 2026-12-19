package com.aigw.gateway.model.snapshot;

import com.aigw.gateway.core.model.ModelConfigRecord;
import com.aigw.gateway.core.model.ModelConfigSnapshot;
import com.aigw.gateway.core.port.CryptoService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class ModelConfigSnapshotResolverTest {

    private static final CryptoService PASSTHROUGH = new CryptoService() {
        @Override
        public String encrypt(String plaintext, String aad) {
            return "enc:" + plaintext;
        }

        @Override
        public String decrypt(String ciphertext, String aad) {
            assertEquals(ModelConfigSnapshotResolver.API_KEY_AAD, aad);
            return ciphertext.replaceFirst("^enc:", "");
        }
    };

    private final ModelConfigSnapshotResolver resolver = new ModelConfigSnapshotResolver(PASSTHROUGH);

    private static ModelConfigRecord record() {
        return new ModelConfigRecord(42L, "openai", "https://api.openai.com/v1", "enc:sk-secret",
                "gpt-4o", true, 60_000L, 5_000L, 128_000, 4_096, false);
    }

    @Test
    void resolveDecryptsApiKeyAndFreezesFields() {
        ModelConfigSnapshot snapshot = resolver.resolve(record());
        assertEquals(42L, snapshot.modelId());
        assertEquals("sk-secret", snapshot.apiKey());
        assertEquals("gpt-4o", snapshot.modelName());
        assertEquals(128_000, snapshot.contextWindow());
        assertEquals(4_096, snapshot.maxOutputTokens());
        assertEquals(ModelConfigSnapshotResolver.versionOf(record()), snapshot.version());
    }

    @Test
    void versionIsStableForSameConfigAndChangesWithAnyField() {
        String v1 = ModelConfigSnapshotResolver.versionOf(record());
        assertEquals(v1, ModelConfigSnapshotResolver.versionOf(record()));
        ModelConfigRecord changed = new ModelConfigRecord(42L, "openai", "https://other/v1", "enc:sk-secret",
                "gpt-4o", true, 60_000L, 5_000L, 128_000, 4_096, false);
        assertNotEquals(v1, ModelConfigSnapshotResolver.versionOf(changed));
    }

    @Test
    void snapshotToStringMasksApiKey() {
        String text = resolver.resolve(record()).toString();
        assertEquals(false, text.contains("sk-secret"));
        assertEquals(true, text.contains("apiKey=***"));
    }
}
