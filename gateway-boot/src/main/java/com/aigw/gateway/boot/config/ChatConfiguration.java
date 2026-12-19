package com.aigw.gateway.boot.config;

import com.aigw.gateway.auth.ip.ClientIpResolver;
import com.aigw.gateway.auth.precheck.ChatPrecheckService;
import com.aigw.gateway.auth.signature.ChatRequestAuthenticator;
import com.aigw.gateway.auth.signature.SignatureVerifier;
import com.aigw.gateway.boot.web.api.ChatExecutionService;
import com.aigw.gateway.boot.web.api.filter.ServletClientIpAdapter;
import com.aigw.gateway.core.client.ModelClientFactory;
import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.id.IdGenerator;
import com.aigw.gateway.core.port.CryptoService;
import com.aigw.gateway.core.port.NonceStore;
import com.aigw.gateway.core.port.RateLimitService;
import com.aigw.gateway.core.port.out.AgentRepository;
import com.aigw.gateway.core.port.out.AppRepository;
import com.aigw.gateway.core.port.out.InvokeLogRepository;
import com.aigw.gateway.core.port.out.ModelConfigRepository;
import com.aigw.gateway.core.spi.TokenEstimator;
import com.aigw.gateway.infra.cache.CaffeineNonceStore;
import com.aigw.gateway.infra.cache.CaffeineRateLimitService;
import com.aigw.gateway.model.budget.ContextBudgetService;
import com.aigw.gateway.model.registry.ModelClientRegistry;
import com.aigw.gateway.model.snapshot.ModelConfigSnapshotResolver;
import com.aigw.gateway.model.springai.SpringAiClientFactory;
import com.aigw.gateway.model.token.ApproximateTokenEstimator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/** P1 业务闭环装配：认证、预检、模型客户端、预算与执行门面。 */
@Configuration
public class ChatConfiguration {

    @Bean
    RateLimitService rateLimitService() {
        return new CaffeineRateLimitService();
    }

    @Bean
    NonceStore nonceStore(GatewayProperties properties) {
        var security = properties.getSecurity();
        return new CaffeineNonceStore(security.getNonceTtlSeconds(), security.getNonceCapacity());
    }

    @Bean
    TokenEstimator tokenEstimator() {
        return new ApproximateTokenEstimator();
    }

    @Bean
    SignatureVerifier signatureVerifier(GatewayProperties properties) {
        var security = properties.getSecurity();
        return new SignatureVerifier(security.getTimestampFutureSkewSeconds() * 1_000L,
                security.getTimestampPastSkewSeconds() * 1_000L);
    }

    @Bean
    ChatRequestAuthenticator chatRequestAuthenticator(SignatureVerifier verifier, NonceStore nonceStore) {
        return new ChatRequestAuthenticator(verifier, nonceStore);
    }

    @Bean
    ClientIpResolver clientIpResolver(GatewayProperties properties) {
        return new ClientIpResolver(properties.getSecurity().getTrustedProxies());
    }

    @Bean
    ServletClientIpAdapter servletClientIpAdapter(ClientIpResolver resolver) {
        return new ServletClientIpAdapter(resolver);
    }

    @Bean
    ChatPrecheckService chatPrecheckService(GatewayProperties properties, AppRepository apps,
                                            AgentRepository agents, ModelConfigRepository models,
                                            CryptoService crypto, RateLimitService rateLimitService,
                                            SignatureVerifier verifier, ChatRequestAuthenticator authenticator,
                                            IdGenerator idGenerator) {
        return new ChatPrecheckService(properties, apps, agents, models, crypto, rateLimitService,
                verifier, authenticator, idGenerator);
    }

    @Bean
    ModelClientFactory modelClientFactory() {
        return new SpringAiClientFactory();
    }

    @Bean
    ModelClientRegistry modelClientRegistry(ModelClientFactory factory, GatewayProperties properties) {
        Duration forceClose = Duration.ofMillis(properties.getChat().getTotalTimeoutMs()
                + properties.getModel().getRetiredForceCloseGraceMs());
        return new ModelClientRegistry(factory, forceClose);
    }

    @Bean
    ModelConfigSnapshotResolver modelConfigSnapshotResolver(CryptoService crypto) {
        return new ModelConfigSnapshotResolver(crypto);
    }

    @Bean
    ContextBudgetService contextBudgetService(TokenEstimator estimator, GatewayProperties properties) {
        return new ContextBudgetService(estimator, properties.getModel().getBudgetMarginPercent());
    }

    @Bean
    IdGenerator idGenerator() {
        return new IdGenerator();
    }

    @Bean
    ChatExecutionService chatExecutionService(AgentRepository agents, ModelConfigRepository models,
                                              ModelConfigSnapshotResolver snapshotResolver,
                                              ModelClientRegistry registry, ContextBudgetService budgetService,
                                              TokenEstimator estimator, InvokeLogRepository invokeLogs,
                                              IdGenerator idGenerator) {
        return new ChatExecutionService(agents, models, snapshotResolver, registry, budgetService,
                estimator, invokeLogs, idGenerator);
    }
}
