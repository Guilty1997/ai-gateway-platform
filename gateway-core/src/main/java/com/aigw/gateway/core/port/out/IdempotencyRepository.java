package com.aigw.gateway.core.port.out;

/**
 * idempotency_record 仓储端口：占位/分类/带 attempt_id 栅栏的状态更新见设计 §4.3.1。
 * SQL 实现见 gateway-infra.jdbc（P2 落地）。
 */
public interface IdempotencyRepository {
}
