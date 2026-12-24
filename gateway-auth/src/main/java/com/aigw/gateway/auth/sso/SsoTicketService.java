package com.aigw.gateway.auth.sso;

import com.aigw.gateway.auth.ip.AppIpWhitelistMatcher;
import com.aigw.gateway.core.config.GatewayProperties;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.AppRecord;
import com.aigw.gateway.core.model.PlatformUser;
import com.aigw.gateway.core.model.PlatformUserRole;
import com.aigw.gateway.core.port.CryptoService;
import com.aigw.gateway.core.port.RateLimitService;
import com.aigw.gateway.core.port.out.AppRepository;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import com.aigw.gateway.core.port.out.SsoTicketRepository;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;

/** SSO 授权参数校验、一次性 ticket 签发与原子兑换。 */
@Service
public final class SsoTicketService {

    private static final String AAD_APP_SECRET = "app.secret_enc";
    private static final int TICKET_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final GatewayProperties properties;
    private final AppRepository apps;
    private final CryptoService crypto;
    private final RateLimitService rateLimiter;
    private final SsoTicketRepository tickets;
    private final PlatformUserRepository users;
    private final Pattern statePattern;

    public SsoTicketService(GatewayProperties properties, AppRepository apps, CryptoService crypto,
                            RateLimitService rateLimiter, SsoTicketRepository tickets,
                            PlatformUserRepository users) {
        this.properties = properties;
        this.apps = apps;
        this.crypto = crypto;
        this.rateLimiter = rateLimiter;
        this.tickets = tickets;
        this.users = users;
        this.statePattern = Pattern.compile(properties.getSso().getStatePattern());
    }

    /**
     * 校验 authorize 请求并返回目标应用。
     *
     * @param appId 应用标识
     * @param redirectUri 回调地址
     * @param state 可选 state
     * @return 已启用的应用记录
     */
    public AppRecord validateAuthorize(String appId, String redirectUri, String state) {
        if (appId == null || appId.isBlank()) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "appId 不能为空");
        }
        AppRecord app = apps.findByAppId(appId)
                .filter(AppRecord::enabled)
                .orElseThrow(() -> new ApiException(ErrorCode.BAD_REQUEST, "appId 或 redirectUri 非法"));
        if (!validRedirectUri(redirectUri) || !app.redirectUris().contains(redirectUri)) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "appId 或 redirectUri 非法");
        }
        if (state != null && !state.isEmpty() && !statePattern.matcher(state).matches()) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "state 格式非法");
        }
        return app;
    }

    /**
     * 为已登录 USER 签发一次性 ticket，库中只保存 SHA-256 摘要。
     */
    public String issueTicket(String appId, long userId) {
        byte[] raw = new byte[TICKET_BYTES];
        RANDOM.nextBytes(raw);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        Instant expiresAt = Instant.now().plusSeconds(properties.getSso().getTicketTtlSeconds());
        tickets.insert(sha256Hex(ticket), appId, userId, expiresAt);
        return ticket;
    }

    /** 构造回跳地址：正确处理既有 query，并 URL 编码 ticket/state。 */
    public String redirectLocation(String redirectUri, String ticket, String state) {
        StringBuilder target = new StringBuilder(redirectUri);
        target.append(querySeparator(redirectUri)).append("ticket=").append(encode(ticket));
        if (state != null && !state.isEmpty()) {
            target.append("&state=").append(encode(state));
        }
        return target.toString();
    }

    /**
     * 用 appId+secret 兑换 ticket；原子消费后再复核目标用户仍为启用 USER。
     *
     * @return 平台 userId
     */
    public long exchange(String appId, String secret, String ticket, String sourceIp) {
        if (appId == null || appId.isBlank() || secret == null || secret.isEmpty()
                || ticket == null || ticket.isBlank()) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "appId、secret 与 ticket 必填");
        }
        AppRecord app = apps.findByAppId(appId)
                .filter(AppRecord::enabled)
                .orElseThrow(() -> new ApiException(ErrorCode.APP_UNAUTHORIZED));
        String expectedSecret = crypto.decrypt(app.secretEnc(), AAD_APP_SECRET);
        if (!MessageDigest.isEqual(secret.getBytes(StandardCharsets.UTF_8),
                expectedSecret.getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException(ErrorCode.SIGNATURE_INVALID);
        }
        AppIpWhitelistMatcher.requireAllowed(app.ipWhitelist(), sourceIp);
        if (!rateLimiter.tryAcquire("sso:exchange:app:" + appId,
                properties.getRateLimit().getAppQps())) {
            throw new ApiException(ErrorCode.RATE_LIMITED);
        }
        long userId = tickets.consumeAndReturnUserId(sha256Hex(ticket), appId)
                .orElseThrow(() -> new ApiException(ErrorCode.BAD_REQUEST, "ticket 无效"));
        PlatformUser user = users.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.BAD_REQUEST, "ticket 无效"));
        if (!user.enabled() || user.role() != PlatformUserRole.USER) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "ticket 无效");
        }
        return user.id();
    }

    private static boolean validRedirectUri(String value) {
        if (value == null || value.isBlank() || value.indexOf('#') >= 0) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                return false;
            }
        }
        return true;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String querySeparator(String redirectUri) {
        if (redirectUri.endsWith("?") || redirectUri.endsWith("&")) {
            return "";
        }
        return redirectUri.contains("?") ? "&" : "?";
    }

    private static String sha256Hex(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
