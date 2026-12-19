package com.aigw.gateway.model.springai;

import com.aigw.gateway.core.client.ModelClient;
import com.aigw.gateway.core.client.ModelClientFactory;
import com.aigw.gateway.core.model.ModelConfigSnapshot;
import com.openai.client.OpenAIClient;
import com.openai.client.OpenAIClientImpl;
import com.openai.core.ClientOptions;
import com.openai.core.Timeout;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.http.okhttp.SpringAiOpenAiHttpClient;

import java.time.Duration;

/**
 * 按 {@link ModelConfigSnapshot} 动态构造底层 OpenAI 兼容客户端。
 *
 * <p>不使用 application.yml 静态配置；每次构造显式设置连接/读取超时，
 * SDK 自身重试关闭（maxRetries=0），平台重试由 {@link SpringAiModelClient} 承担，
 * 避免两层重试叠加放大上游压力。
 *
 * <p>安全约定：{@code baseUrl} 由管理员配置，本工厂不做 SSRF 白名单校验；
 * 管理端模型连通性测试（{@code POST /admin/models/{id}/test}）在 P5 接入时须先过 SSRF 校验，
 * 注意本地 mock 端点使用 127.0.0.1，白名单需放行本地回环。
 */
public final class SpringAiClientFactory implements ModelClientFactory {

    private static final Duration WRITE_TIMEOUT = Duration.ofSeconds(5);

    @Override
    public ModelClient create(ModelConfigSnapshot snapshot) {
        if (!"openai".equalsIgnoreCase(snapshot.provider())
                && !"openai-compatible".equalsIgnoreCase(snapshot.provider())) {
            throw new IllegalArgumentException("unsupported provider: " + snapshot.provider());
        }
        Timeout timeout = Timeout.builder()
                .connect(Duration.ofMillis(snapshot.connectTimeoutMs()))
                .read(Duration.ofMillis(snapshot.timeoutMs()))
                .write(WRITE_TIMEOUT)
                .request(Duration.ofMillis(snapshot.timeoutMs() + snapshot.connectTimeoutMs()))
                .build();
        SpringAiOpenAiHttpClient httpClient = SpringAiOpenAiHttpClient.builder().timeout(timeout).build();
        ClientOptions clientOptions = ClientOptions.builder()
                .baseUrl(normalizeBaseUrl(snapshot.baseUrl()))
                .apiKey(snapshot.apiKey())
                .timeout(timeout)
                .maxRetries(0)
                .httpClient(httpClient)
                .build();
        OpenAIClient openAiClient = new OpenAIClientImpl(clientOptions);
        OpenAiChatOptions defaults = OpenAiChatOptions.builder()
                .model(snapshot.modelName())
                .maxCompletionTokens(snapshot.maxOutputTokens())
                .build();
        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .openAiClient(openAiClient)
                .openAiClientAsync(openAiClient.async())
                .options(defaults)
                .build();
        return new SpringAiModelClient(chatModel, snapshot);
    }

    /** 兼容用户配置带或不带 {@code /v1} 后缀。 */
    private static String normalizeBaseUrl(String baseUrl) {
        return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }
}
