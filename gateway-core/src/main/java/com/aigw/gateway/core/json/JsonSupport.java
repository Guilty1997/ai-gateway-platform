package com.aigw.gateway.core.json;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * JSON 工具统一封装（Jackson 3，包名 {@code tools.jackson.*}）。
 *
 * <p>Boot 4.2 默认 Jackson 3.1.8，Spring AI 2.1 同样基于 Jackson 3；OpenAI Java SDK 内部使用
 * Jackson 2（{@code com.fasterxml.jackson.*}），其使用范围被隔离在 SDK 内部，
 * 业务代码不直接使用 Jackson 2。
 */
public final class JsonSupport {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    private JsonSupport() {
    }

    public static ObjectMapper mapper() {
        return MAPPER;
    }

    public static String writeString(Object value) {
        return MAPPER.writeValueAsString(value);
    }

    public static byte[] writeBytes(Object value) {
        return MAPPER.writeValueAsBytes(value);
    }

    public static JsonNode readTree(String json) {
        return MAPPER.readTree(json);
    }

    public static JsonNode readTree(byte[] json) {
        return MAPPER.readTree(json);
    }

    public static <T> T readValue(String json, Class<T> type) {
        return MAPPER.readValue(json, type);
    }

    public static <T> T readValue(byte[] json, Class<T> type) {
        return MAPPER.readValue(json, type);
    }

    public static <T> T convertValue(Object value, Class<T> type) {
        return MAPPER.convertValue(value, type);
    }

    public static <T> T treeToValue(JsonNode node, Class<T> type) {
        return MAPPER.treeToValue(node, type);
    }

    public static JsonNode valueToTree(Object value) {
        return MAPPER.valueToTree(value);
    }
}
