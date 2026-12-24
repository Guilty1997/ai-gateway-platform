package com.aigw.gateway.core.port.out;

import java.time.Instant;
import java.util.Optional;

/** sso_ticket 仓储端口（消费 SQL 必须带 app_id 条件）。 */
public interface SsoTicketRepository {

    void insert(String ticketHash, String appId, long userId, Instant expiresAt);

    /**
     * 原子消费一次性的 ticket 并返回绑定的用户 id。
     *
     * @param ticketHash ticket 的 SHA-256 十六进制摘要
     * @param appId 兑换应用标识
     * @return 成功时返回绑定的 userId；不存在、不匹配、过期或已使用时返回空
     */
    Optional<Long> consumeAndReturnUserId(String ticketHash, String appId);
}
