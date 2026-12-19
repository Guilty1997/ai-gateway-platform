package com.aigw.gateway.boot.config;

import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.config.PropertyValidator;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * 启动校验：在任何业务 Bean/Web 服务器就绪前验证 gateway.* 配置，不满足直接拒绝启动。
 */
@Configuration
@EnableConfigurationProperties(GatewayProperties.class)
public class GatewayRuntimeConfiguration {

    @Bean
    SmartInitializingSingleton gatewayPropertyValidator(GatewayProperties properties,
                                                        Environment environment,
                                                        @Value("${server.port:8080}") int serverPort) {
        return () -> {
            String managementServerPort = environment.getProperty("management.server.port");
            String exposure = environment.getProperty("management.endpoints.web.exposure.include");
            boolean inContainer = Boolean.parseBoolean(environment.getProperty("GATEWAY_IN_CONTAINER", "false"));
            PropertyValidator.validate(properties, serverPort, managementServerPort, exposure, inContainer);
        };
    }
}
