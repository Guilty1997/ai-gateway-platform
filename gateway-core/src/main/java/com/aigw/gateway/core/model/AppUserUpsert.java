package com.aigw.gateway.core.model;

/** app_user 幂等写入项；platform_user_id 不由管理端或 sync 写入。 */
public record AppUserUpsert(String openId, String displayName, String status) {
}
