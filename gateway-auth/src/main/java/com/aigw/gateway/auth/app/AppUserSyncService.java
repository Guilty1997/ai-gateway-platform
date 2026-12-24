package com.aigw.gateway.auth.app;

import com.aigw.gateway.auth.precheck.AppRequestAuthenticatorService;
import com.aigw.gateway.auth.signature.AppAuthHeaders;
import com.aigw.gateway.core.model.AppUserUpsert;
import com.aigw.gateway.core.port.AppUserMetrics;
import com.aigw.gateway.core.port.TxRunner;
import com.aigw.gateway.core.port.out.AppUserRepository;
import org.springframework.stereotype.Service;

import java.util.List;

/** 业务系统按应用签名同步本 app 业务用户的服务。 */
@Service
public final class AppUserSyncService {

    private static final String SCOPE = "app-user-sync";

    private final AppRequestAuthenticatorService appAuth;
    private final AppUserRepository users;
    private final TxRunner txRunner;
    private final AppUserMetrics metrics;

    public AppUserSyncService(AppRequestAuthenticatorService appAuth, AppUserRepository users,
                              TxRunner txRunner, AppUserMetrics metrics) {
        this.appAuth = appAuth;
        this.users = users;
        this.txRunner = txRunner;
        this.metrics = metrics;
    }

    /** 认证业务系统请求，返回验签后的可信 appId；此阶段不消耗 nonce。 */
    public AppRequestAuthenticatorService.AuthenticatedApp authenticate(
            String sourceIp, AppAuthHeaders headers, String method, String path, byte[] rawBody, long nowMs) {
        return appAuth.authenticate(sourceIp, headers, method, path, rawBody, nowMs, SCOPE);
    }

    /**
     * 在解析 body 后校验批量、执行应用限流并原子消耗 nonce。
     *
     * @return 规范化后的 upsert 列表
     */
    public List<AppUserUpsert> admitAndConsume(AppRequestAuthenticatorService.AuthenticatedApp auth,
                                               List<AppUserUpsert> inputs) {
        List<AppUserUpsert> normalized = AppUserValidation.normalizeBatch(inputs);
        appAuth.enforceAppRateLimit(SCOPE, auth.appId());
        appAuth.consumeNonce(auth);
        return normalized;
    }

    /** 记录一次在认证完成后被拒绝的同步请求。 */
    public void recordRejected(String appId) {
        metrics.syncRequest(appId, "rejected");
    }

    /**
     * 在一个短事务内 upsert 当前 app 的用户；请求应用固定取自验签结果。
     *
     * @return 写入条数
     */
    public int upsertAll(String appId, List<AppUserUpsert> inputs) {
        List<AppUserUpsert> normalized = AppUserValidation.normalizeBatch(inputs);
        try {
            int count = txRunner.inTx(() -> {
                users.upsertAll(appId, normalized);
                return normalized.size();
            });
            metrics.syncRequest(appId, "success");
            metrics.syncUsers(appId, count);
            return count;
        } catch (RuntimeException e) {
            metrics.syncRequest(appId, "error");
            throw e;
        }
    }
}
