package com.aigw.gateway.boot.config;

import com.aigw.gateway.core.config.GatewayProperties;
import org.apache.catalina.connector.Connector;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 管理端口：同一 Spring 上下文/DispatcherServlet 上追加第二个 Tomcat Connector。
 * Boot 4.2 使用 {@code addAdditionalConnectors(Connector...)}（P0-0 已验证）。
 */
@Configuration
public class AdminServerConfiguration {

    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> adminConnectorCustomizer(
            GatewayProperties properties,
            @Value("${server.port:8080}") int serverPort) {
        return factory -> {
            GatewayProperties.Admin admin = properties.getAdmin();
            if (admin.getPort() == serverPort) {
                throw new IllegalStateException("gateway.admin.port must differ from server.port");
            }
            Connector connector = new Connector("org.apache.coyote.http11.Http11NioProtocol");
            connector.setPort(admin.getPort());
            connector.setProperty("address", admin.getBindAddress());
            connector.setURIEncoding("UTF-8");
            factory.addAdditionalConnectors(connector);
        };
    }
}
