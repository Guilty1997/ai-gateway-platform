package com.aigw.gateway.core.model;

/** 当前登录管理员的会话身份（不依赖 Servlet，供 Filter/审计传递）。 */
public record AdminSession(long userId, String username) {
}
