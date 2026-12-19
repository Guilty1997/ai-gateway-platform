package com.aigw.gateway.boot.config;

import com.aigw.gateway.boot.web.admin.AdminPortGuardFilter;
import com.aigw.gateway.core.config.GatewayProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/** 业务端口与管理端口的 Filter 装配（Filter 顺序见详细设计 §6.1）。 */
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
}
