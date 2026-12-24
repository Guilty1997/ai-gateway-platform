package com.aigw.gateway.audit;

import com.aigw.gateway.core.json.JsonSupport;
import com.aigw.gateway.core.model.AdminAuditEntry;
import com.aigw.gateway.core.port.TxRunner;
import com.aigw.gateway.core.port.out.AdminAuditRepository;
import org.springframework.stereotype.Service;

import java.util.function.Function;
import java.util.function.Supplier;

/** 管理写操作审计门面：业务写入与 admin_audit_log 位于同一短事务。 */
@Service
public final class AdminAuditService {

    public static final String RESULT_SUCCESS = "SUCCESS";

    private final AdminAuditRepository repository;
    private final TxRunner txRunner;

    public AdminAuditService(AdminAuditRepository repository, TxRunner txRunner) {
        this.repository = repository;
        this.txRunner = txRunner;
    }

    /**
     * 在事务内执行写操作并记录脱敏前后摘要。
     *
     * @param operator 当前管理员用户名
     * @param sourceIp 解析后的来源 IP
     * @param action 审计动作
     * @param resourceType 资源类型
     * @param resourceId 资源标识
     * @param before 写前摘要提供者，可为 null
     * @param operation 实际写操作
     * @param after 写后摘要映射，可为 null
     * @param <T> 操作返回类型
     * @return 实际写操作返回值
     */
    public <T> T audited(String operator, String sourceIp, String action, String resourceType, String resourceId,
                         Supplier<Object> before, Supplier<T> operation, Function<T, Object> after) {
        return txRunner.inTx(() -> {
            String beforeJson = serialize(before == null ? null : before.get());
            T result = operation.get();
            String afterJson = serialize(after == null ? null : after.apply(result));
            repository.insert(new AdminAuditEntry(operator, sourceIp, action, resourceType, resourceId,
                    beforeJson, afterJson, RESULT_SUCCESS));
            return result;
        });
    }

    private static String serialize(Object value) {
        return value == null ? null : JsonSupport.writeString(value);
    }
}
