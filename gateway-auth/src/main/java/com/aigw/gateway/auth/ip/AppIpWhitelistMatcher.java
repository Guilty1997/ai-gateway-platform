package com.aigw.gateway.auth.ip;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/** 应用 IP/CIDR 白名单匹配；空列表表示不限制，配置错误按拒绝处理。 */
public final class AppIpWhitelistMatcher {

    private static final Logger log = LoggerFactory.getLogger(AppIpWhitelistMatcher.class);

    private AppIpWhitelistMatcher() {
    }

    /**
     * 检查来源 IP 是否命中应用白名单。
     *
     * @param whitelist IP/CIDR 列表
     * @param sourceIp 归一化后的来源 IP
     * @return 命中或白名单为空时返回 true
     */
    public static boolean matches(List<String> whitelist, String sourceIp) {
        if (whitelist == null || whitelist.isEmpty()) {
            return true;
        }
        for (String entry : whitelist) {
            try {
                if (IpRange.parse(entry).contains(sourceIp)) {
                    return true;
                }
            } catch (IllegalArgumentException e) {
                log.warn("invalid app ip whitelist entry '{}': {}", entry, e.getMessage());
            }
        }
        return false;
    }

    /**
     * 强制要求来源 IP 命中白名单。
     *
     * @param whitelist IP/CIDR 列表
     * @param sourceIp 归一化后的来源 IP
     * @throws ApiException 未命中白名单时抛出 40301
     */
    public static void requireAllowed(List<String> whitelist, String sourceIp) {
        if (!matches(whitelist, sourceIp)) {
            throw new ApiException(ErrorCode.IP_NOT_ALLOWED);
        }
    }
}
