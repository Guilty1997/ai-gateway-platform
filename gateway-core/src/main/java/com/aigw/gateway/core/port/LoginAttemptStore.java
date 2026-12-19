package com.aigw.gateway.core.port;

/**
 * 登录失败计数端口（防暴力破解，实现位于 gateway-infra，基于 Caffeine）。
 * key 形式为 {@code ip|username}，失败达到阈值后锁定一段时间。
 */
public interface LoginAttemptStore {

    /** 记录一次失败，返回该 key 当前累计失败次数。 */
    int recordFailure(String key);

    /** 该 key 是否处于锁定状态。 */
    boolean isLocked(String key);

    /** 登录成功后清除失败计数。 */
    void clear(String key);
}
