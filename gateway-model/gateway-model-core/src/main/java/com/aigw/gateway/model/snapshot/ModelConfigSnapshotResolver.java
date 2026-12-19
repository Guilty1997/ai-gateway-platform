package com.aigw.gateway.model.snapshot;

import com.aigw.gateway.core.model.ModelConfigRecord;
import com.aigw.gateway.core.model.ModelConfigSnapshot;
import com.aigw.gateway.core.port.CryptoService;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * 将 {@link ModelConfigRecord} 解析为执行段不可变的 {@link ModelConfigSnapshot}（详细设计 §7.2）。
 *
 * <p>version 由配置字段的稳定拼接做 SHA-256 得到，字段不包含明文 apiKey（用密文参与），
 * 因此同一配置重复解析得到相同 version，配置任一变更即产生新 version。
 */
public final class ModelConfigSnapshotResolver {

    /** AAD 与 infra 加密实现保持一致，防止密文跨字段替换。 */
    public static final String API_KEY_AAD = "model_config.api_key_enc";

    private final CryptoService cryptoService;

    public ModelConfigSnapshotResolver(CryptoService cryptoService) {
        this.cryptoService = cryptoService;
    }

    /**
     * 解析并固化快照；{@code apiKeyEnc} 解密失败时抛出运行时异常（准备段映射为 50001）。
     */
    public ModelConfigSnapshot resolve(ModelConfigRecord record) {
        String apiKey = cryptoService.decrypt(record.apiKeyEnc(), API_KEY_AAD);
        String version = versionOf(record);
        return new ModelConfigSnapshot(
                record.id(),
                record.provider(),
                record.baseUrl(),
                apiKey,
                record.modelName(),
                record.timeoutMs(),
                record.connectTimeoutMs(),
                record.contextWindow(),
                record.maxOutputTokens(),
                version);
    }

    /**
     * 仅由配置字段计算 version（不触发解密），供管理端配置变更时比对。
     */
    public static String versionOf(ModelConfigRecord record) {
        String material = String.join("|",
                record.provider(),
                record.baseUrl(),
                record.apiKeyEnc(),
                record.modelName(),
                String.valueOf(record.timeoutMs()),
                String.valueOf(record.connectTimeoutMs()),
                String.valueOf(record.contextWindow()),
                String.valueOf(record.maxOutputTokens()));
        return sha256(material);
    }

    private static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
