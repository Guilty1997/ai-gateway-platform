package com.aigw.gateway.core.model;

import java.util.Locale;

/** 平台账号的最小角色集合。 */
public enum PlatformUserRole {
    ADMIN,
    USER;

    /**
     * 解析数据库/接口中的角色字符串。
     *
     * @param value 角色字符串
     * @return 对应角色
     * @throws IllegalArgumentException 角色不属于 ADMIN/USER 或为空
     */
    public static PlatformUserRole from(String value) {
        if (value == null) {
            throw new IllegalArgumentException("role is required");
        }
        return PlatformUserRole.valueOf(value.trim().toUpperCase(Locale.ROOT));
    }

    /**
     * 判断角色字符串是否合法。
     *
     * @param value 待检查值
     * @return 为 ADMIN 或 USER 时返回 true
     */
    public static boolean isValid(String value) {
        if (value == null) {
            return false;
        }
        return "ADMIN".equals(value) || "USER".equals(value);
    }
}
