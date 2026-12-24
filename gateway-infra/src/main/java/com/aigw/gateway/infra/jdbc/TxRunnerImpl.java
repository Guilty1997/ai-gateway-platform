package com.aigw.gateway.infra.jdbc;

import com.aigw.gateway.core.port.TxRunner;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

/**
 * 基于 Spring {@link TransactionTemplate} 的短事务执行器。
 *
 * <p>单测禁用 DataSource 自动配置时没有事务管理器，此时退化为直接执行，
 * 避免仅验证 Web/鉴权逻辑的测试被迫启动数据库。
 */
@Component
public class TxRunnerImpl implements TxRunner {

    private final TransactionTemplate transactionTemplate;

    public TxRunnerImpl(ObjectProvider<PlatformTransactionManager> transactionManagers) {
        PlatformTransactionManager manager = transactionManagers.getIfAvailable();
        this.transactionTemplate = manager == null ? null : new TransactionTemplate(manager);
    }

    @Override
    public <T> T inTx(Supplier<T> action) {
        if (transactionTemplate == null) {
            return action.get();
        }
        return transactionTemplate.execute(status -> action.get());
    }
}
