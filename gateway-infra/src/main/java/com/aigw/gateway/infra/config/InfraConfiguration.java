package com.aigw.gateway.infra.config;

import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.port.CryptoService;
import com.aigw.gateway.infra.crypto.AesGcmCryptoService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** infra 装配：用 gateway.crypto.master-key 构造字段级 CryptoService（启动校验保证密钥合法）。 */
@Configuration
public class InfraConfiguration {

    @Bean
    public CryptoService cryptoService(GatewayProperties properties) {
        return new AesGcmCryptoService(properties.getCrypto().getMasterKey());
    }
}
