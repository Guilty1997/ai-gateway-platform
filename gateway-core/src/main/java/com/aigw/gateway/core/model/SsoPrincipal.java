package com.aigw.gateway.core.model;

/** SSO 登录会话身份，只允许 USER 角色。 */
public record SsoPrincipal(long userId, String username, PlatformUserRole role) {
}
