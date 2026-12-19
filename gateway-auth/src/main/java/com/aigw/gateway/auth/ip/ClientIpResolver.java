package com.aigw.gateway.auth.ip;

import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;

/**
 * 真实 IP 解析：仅当直连对端是可信代理时才采信 X-Forwarded-For，
 * 从右往左跳过可信 hop，取第一个不可信 hop；全部可信取最左值。
 * 解析失败 fail-closed（40001），避免伪造来源 IP 绕过白名单与限流。
 *
 * <p>不依赖 Servlet API，Web 适配由 boot 层负责。
 */
public final class ClientIpResolver {

    private static final String XFF = "X-Forwarded-For";

    private final List<IpRange> trustedProxies;

    public ClientIpResolver(List<String> trustedProxies) {
        this.trustedProxies = trustedProxies == null ? List.of()
                : trustedProxies.stream().map(IpRange::parse).toList();
    }

    public String resolve(String remoteAddr, HeaderAccessor headers) {
        String tcp = normalize(remoteAddr);
        if (!isTrusted(tcp)) {
            return tcp;
        }
        String xff = headers == null ? null : headers.single(XFF);
        if (xff == null || xff.isBlank()) {
            return tcp;
        }
        String[] hops = xff.split(",");
        String[] parsed = new String[hops.length];
        for (int i = hops.length - 1; i >= 0; i--) {
            parsed[i] = normalize(hops[i].trim());
            if (!isTrusted(parsed[i])) {
                return parsed[i];
            }
        }
        return parsed[0]; // 全部可信取最左
    }

    /** 严格解析 IP 字面量并归一化 IPv4-mapped IPv6；非法输入抛 40001。 */
    private static String normalize(String value) {
        if (value == null || value.isBlank()) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "非法 IP 地址");
        }
        String candidate = value.trim();
        // IPv4-mapped IPv6：::ffff:192.168.1.1 → 192.168.1.1
        int mapped = candidate.toLowerCase().indexOf("::ffff:");
        if (mapped >= 0) {
            String tail = candidate.substring(mapped + 7);
            if (tail.matches("^\\d{1,3}(\\.\\d{1,3}){3}$")) {
                candidate = tail;
            }
        }
        // 严格字面量：拒绝域名、端口、方括号、空白；IPv6 仅含 hex 与冒号
        boolean ipv4 = candidate.matches("^\\d{1,3}(\\.\\d{1,3}){3}$");
        boolean ipv6 = candidate.contains(":") && candidate.matches("^[0-9a-fA-F:.]+$");
        if (!ipv4 && !ipv6) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "非法 IP 地址: " + value);
        }
        try {
            InetAddress address = InetAddress.getByName(candidate);
            byte[] bytes = address.getAddress();
            if (bytes.length == 4) {
                return (bytes[0] & 0xFF) + "." + (bytes[1] & 0xFF) + "."
                        + (bytes[2] & 0xFF) + "." + (bytes[3] & 0xFF);
            }
            return address.getHostAddress();
        } catch (UnknownHostException e) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "非法 IP 地址: " + value);
        }
    }

    private boolean isTrusted(String address) {
        for (IpRange range : trustedProxies) {
            if (range.contains(address)) {
                return true;
            }
        }
        return false;
    }
}
