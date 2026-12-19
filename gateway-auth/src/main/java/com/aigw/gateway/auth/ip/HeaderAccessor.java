package com.aigw.gateway.auth.ip;

/** 单值头访问器：缺失返回 null；重复头由 Web 适配器抛 40001（阶段 3）。 */
@FunctionalInterface
public interface HeaderAccessor {

    String single(String name);
}
