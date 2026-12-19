package com.aigw.gateway.boot.config;

import com.aigw.gateway.core.config.GatewayProperties;
import org.apache.catalina.connector.Connector;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 管理端口：在同一个 Spring 上下文/DispatcherServlet 上追加第二个 Tomcat Connector，
 * 使管理面与业务端口复用同一套 Bean，仅靠端口与 Filter 做隔离。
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
