package com.aigw.gateway.auth.ip;

/** 单值头访问器：缺失返回 null；重复头由 Web 适配器抛 40001，避免不同层取到不同值。 */
@FunctionalInterface
public interface HeaderAccessor {

    String single(String name);
}
