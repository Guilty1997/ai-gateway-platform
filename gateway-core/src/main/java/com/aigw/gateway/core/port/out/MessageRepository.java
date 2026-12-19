package com.aigw.gateway.core.port.out;

/**
 * message 仓储端口。
 * 历史加载只读 model_content（有界三步查询）；写入落 content(完整 raw) 与
 * model_content(截断模型视图)。
 * SQL 实现见 gateway-infra.jdbc（P2 落地）。
 */
public interface MessageRepository {
}
