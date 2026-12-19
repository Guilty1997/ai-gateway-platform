package com.aigw.gateway.core.port.out;

/**
 * idempotency_record 仓储端口：负责占位、分类与带 attempt_id 栅栏的状态更新，
 * 防止执行权被接管后旧执行者仍写入终态；SQL 实现待 P2 落地。
 */
public interface IdempotencyRepository {
}
