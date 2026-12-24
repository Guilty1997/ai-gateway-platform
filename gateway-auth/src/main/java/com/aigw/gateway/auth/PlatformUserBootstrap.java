package com.aigw.gateway.auth;

import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.model.PlatformUserRole;
import com.aigw.gateway.core.port.PasswordHasher;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

/**
 * 启动引导：platform_user 为空且配置了初始账号时，创建首个管理员。
 * 已有任意用户或未配置初始账号则跳过。
 * 密码由 PasswordHasher 哈希后存储，明文不落库、不进日志。
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PlatformUserBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PlatformUserBootstrap.class);

    private final GatewayProperties properties;
    private final PlatformUserRepository users;
    private final PasswordHasher hasher;

    public PlatformUserBootstrap(GatewayProperties properties, PlatformUserRepository users, PasswordHasher hasher) {
        this.properties = properties;
        this.users = users;
        this.hasher = hasher;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (users.existsAny()) {
            log.info("platform_user is not empty; skipping initial admin bootstrap");
            return;
        }
        String username = properties.getAdmin().getInitialUser();
        String password = properties.getAdmin().getInitialPassword();
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            log.warn("platform_user is empty and no initial admin configured; "
                    + "set GATEWAY_ADMIN_INITIAL_USER / GATEWAY_ADMIN_INITIAL_PASSWORD to bootstrap");
            return;
        }
        long id = users.insert(username.trim(), hasher.hash(password), PlatformUserRole.ADMIN);
        log.warn("Initial admin '{}' created from environment (id={}); "
                + "change the initial password as soon as possible", username.trim(), id);
    }
}
