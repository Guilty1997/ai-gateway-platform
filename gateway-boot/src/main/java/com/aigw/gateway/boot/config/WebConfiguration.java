package com.aigw.gateway.boot.config;

import com.aigw.gateway.auth.PlatformUserBootstrap;
import com.aigw.gateway.auth.app.AppUserSyncService;
import com.aigw.gateway.auth.precheck.ChatPrecheckService;
import com.aigw.gateway.boot.web.admin.AdminAuthFilter;
import com.aigw.gateway.boot.web.admin.AdminPortGuardFilter;
import com.aigw.gateway.boot.web.admin.AdminSessionStore;
import com.aigw.gateway.boot.web.api.filter.AppUserSyncFilter;
import com.aigw.gateway.boot.web.api.filter.ChatPrecheckFilter;
import com.aigw.gateway.boot.web.api.filter.RawBodyCachingFilter;
import com.aigw.gateway.boot.web.api.filter.ServletClientIpAdapter;
import com.aigw.gateway.boot.web.sso.SsoSecurityFilter;
import com.aigw.gateway.boot.web.sso.SsoSessionStore;
import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.port.PasswordHasher;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * 业务端口与管理端口的 Filter 装配（顺序冻结：端口守卫 +10 → 管理认证 +20 →
 * 原始 body 缓存 +30 → 业务预检 +40）。注册顺序即执行顺序，
 * 改常量会破坏预检对缓存 body 的前提。
 */
@Configuration
public class WebConfiguration {

    @Bean
    FilterRegistrationBean<AdminPortGuardFilter> adminPortGuardFilter(GatewayProperties properties) {
        FilterRegistrationBean<AdminPortGuardFilter> registration =
                new FilterRegistrationBean<>(new AdminPortGuardFilter(properties.getAdmin().getPort()));
        registration.setName("adminPortGuardFilter");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        registration.addUrlPatterns("/*");
        return registration;
    }

    @Bean
    FilterRegistrationBean<AdminAuthFilter> adminAuthFilter(GatewayProperties properties,
                                                           AdminSessionStore sessions,
                                                           PlatformUserRepository users,
                                                           MeterRegistry meterRegistry) {
        FilterRegistrationBean<AdminAuthFilter> registration =
                new FilterRegistrationBean<>(new AdminAuthFilter(
                        properties.getAdmin().getPort(), sessions, users, meterRegistry));
        registration.setName("adminAuthFilter");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
        registration.addUrlPatterns("/admin", "/admin/*");
        return registration;
    }

    @Bean
    PlatformUserBootstrap platformUserBootstrap(GatewayProperties properties,
                                                PlatformUserRepository users, PasswordHasher hasher) {
        return new PlatformUserBootstrap(properties, users, hasher);
    }

    @Bean
    FilterRegistrationBean<RawBodyCachingFilter> rawBodyCachingFilter() {
        FilterRegistrationBean<RawBodyCachingFilter> registration =
                new FilterRegistrationBean<>(new RawBodyCachingFilter());
        registration.setName("rawBodyCachingFilter");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 30);
        registration.addUrlPatterns("/api/ai/chat", "/api/app/users/sync");
        return registration;
    }

    @Bean
    FilterRegistrationBean<ChatPrecheckFilter> chatPrecheckFilter(ChatPrecheckService precheckService,
                                                                  ServletClientIpAdapter ipAdapter) {
        FilterRegistrationBean<ChatPrecheckFilter> registration =
                new FilterRegistrationBean<>(new ChatPrecheckFilter(precheckService, ipAdapter));
        registration.setName("chatPrecheckFilter");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 40);
        registration.addUrlPatterns("/api/ai/chat");
        return registration;
    }

    @Bean
    FilterRegistrationBean<AppUserSyncFilter> appUserSyncFilter(AppUserSyncService syncService,
                                                                ServletClientIpAdapter ipAdapter) {
        FilterRegistrationBean<AppUserSyncFilter> registration =
                new FilterRegistrationBean<>(new AppUserSyncFilter(syncService, ipAdapter));
        registration.setName("appUserSyncFilter");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 40);
        registration.addUrlPatterns("/api/app/users/sync");
        return registration;
    }

    @Bean
    FilterRegistrationBean<SsoSecurityFilter> ssoSecurityFilter(SsoSessionStore sessions) {
        FilterRegistrationBean<SsoSecurityFilter> registration =
                new FilterRegistrationBean<>(new SsoSecurityFilter(sessions));
        registration.setName("ssoSecurityFilter");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 40);
        registration.addUrlPatterns("/sso/*");
        return registration;
    }
}
