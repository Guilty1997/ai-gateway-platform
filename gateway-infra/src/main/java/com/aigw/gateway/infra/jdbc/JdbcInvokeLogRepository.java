package com.aigw.gateway.infra.jdbc;

import com.aigw.gateway.core.model.InvokeLogEntry;
import com.aigw.gateway.core.port.out.InvokeLogRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** invoke_log 的 JDBC 实现：最小写入（P1 非流式闭环）。 */
@Repository
public class JdbcInvokeLogRepository implements InvokeLogRepository {

    private static final String INSERT =
            "INSERT INTO invoke_log (invocation_id, app_id, open_id, agent_id, model_id, request_id, "
                    + "token_in, token_out, token_estimated, token_estimator_version, latency_ms, "
                    + "status, error_code, error_msg, tool_rounds) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)";

    private final JdbcClient jdbc;

    public JdbcInvokeLogRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insert(InvokeLogEntry entry) {
        jdbc.sql(INSERT)
                .param(entry.invocationId())
                .param(entry.appId())
                .param(entry.openId())
                .param(entry.agentId())
                .param(entry.modelId())
                .param(entry.requestId())
                .param(entry.tokenIn())
                .param(entry.tokenOut())
                .param(entry.tokenEstimated())
                .param(entry.tokenEstimatorVersion())
                .param(entry.latencyMs())
                .param(entry.status())
                .param(entry.errorCode())
                .param(entry.errorMsg())
                .update();
    }
}
