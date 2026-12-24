package com.aigw.gateway.auth;

import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.AdminSession;
import com.aigw.gateway.core.model.PlatformUser;
import com.aigw.gateway.core.port.LoginAttemptStore;
import com.aigw.gateway.core.port.PasswordHasher;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * 管理端登录校验：用户名+密码（常量时间哈希比较），失败统一错误码
 * （不区分「用户名不存在」与「密码错误」），失败按 ip|username 计数并锁定。
 */
@Service
public class AdminLoginService {

    private final PlatformUserRepository users;
    private final PasswordHasher hasher;
    private final LoginAttemptStore attempts;
    private final int maxFailures;

    public AdminLoginService(PlatformUserRepository users, PasswordHasher hasher,
                             LoginAttemptStore attempts, GatewayProperties properties) {
        this.users = users;
        this.hasher = hasher;
        this.attempts = attempts;
        this.maxFailures = properties.getRateLimit().getLoginFailMax();
    }

    /** 校验并返回会话身份；失败抛 ApiException（40112），锁定返回 40113（HTTP 429）。 */
    public AdminSession authenticate(String username, String rawPassword, String clientIp) {
        String key = key(clientIp, username);
        if (attempts.isLocked(key)) {
            throw new ApiException(ErrorCode.ADMIN_LOGIN_LOCKED);
        }
        Optional<PlatformUser> found = users.findByUsername(username);
        boolean ok = found.filter(PlatformUser::enabledAdmin)
                .map(u -> hasher.matches(rawPassword, u.passwordHash()))
                .orElse(false);
        if (!ok) {
            int failures = attempts.recordFailure(key);
            if (failures >= maxFailures) {
                throw new ApiException(ErrorCode.ADMIN_LOGIN_LOCKED);
            }
            throw new ApiException(ErrorCode.ADMIN_LOGIN_FAILED);
        }
        attempts.clear(key);
        PlatformUser user = found.orElseThrow();
        return new AdminSession(user.id(), user.username(), user.role(), user.passwordChangedAt());
    }

    private static String key(String clientIp, String username) {
        return (clientIp == null ? "unknown" : clientIp) + "|" + (username == null ? "" : username);
    }
}
