package com.aigw.gateway.boot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** 网关启动入口：装配双端口、Flyway 与全部模块 Bean。 */
@SpringBootApplication(scanBasePackages = "com.aigw.gateway")
@ConfigurationPropertiesScan("com.aigw.gateway")
public class AiGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(AiGatewayApplication.class, args);
    }
}
