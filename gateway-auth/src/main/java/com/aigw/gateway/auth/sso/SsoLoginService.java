package com.aigw.gateway.auth.sso;

import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.PlatformUser;
import com.aigw.gateway.core.model.PlatformUserRole;
import com.aigw.gateway.core.model.SsoPrincipal;
import com.aigw.gateway.core.port.LoginAttemptStore;
import com.aigw.gateway.core.port.PasswordHasher;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import org.springframework.stereotype.Service;

import java.util.Optional;

/** SSO 用户登录校验：仅 role=USER 且 ENABLED 可登录，失败统一且按 ip|username 锁定。 */
@Service
public final class SsoLoginService {

    private final PlatformUserRepository users;
    private final PasswordHasher hasher;
    private final LoginAttemptStore attempts;
    private final int maxFailures;

    public SsoLoginService(PlatformUserRepository users, PasswordHasher hasher,
                           LoginAttemptStore attempts, GatewayProperties properties) {
        this.users = users;
        this.hasher = hasher;
        this.attempts = attempts;
        this.maxFailures = properties.getRateLimit().getLoginFailMax();
    }

    /**
     * 校验 SSO 用户名与密码。
     *
     * @param username 用户名
     * @param rawPassword 明文密码
     * @param clientIp 客户端 IP
     * @return 仅含 USER 角色的 SSO 会话身份
     * @throws ApiException 失败 40112，锁定 40113
     */
    public SsoPrincipal authenticate(String username, String rawPassword, String clientIp) {
        String normalized = username == null ? "" : username.trim();
        String key = key(clientIp, normalized);
        if (attempts.isLocked(key)) {
            throw new ApiException(ErrorCode.ADMIN_LOGIN_LOCKED);
        }
        Optional<PlatformUser> found = users.findByUsername(normalized);
        boolean ok = found
                .filter(user -> user.enabled() && user.role() == PlatformUserRole.USER)
                .map(user -> hasher.matches(rawPassword, user.passwordHash()))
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
        return new SsoPrincipal(user.id(), user.username(), user.role());
    }

    private static String key(String clientIp, String username) {
        return "sso|" + (clientIp == null ? "unknown" : clientIp) + "|" + username;
    }
}
