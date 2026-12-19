package com.aigw.gateway.auth.ip;

import java.net.InetAddress;
import java.util.regex.Pattern;

/** 单个 IP 或 CIDR 网段；CIDR 在解析时已按前缀掩码归一化，匹配只做前缀位比较。 */
public final class IpRange {

    private static final Pattern IPV4 = Pattern.compile("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$");

    private final byte[] network;
    private final int prefixBits;

    private IpRange(byte[] network, int prefixBits) {
        this.network = network;
        this.prefixBits = prefixBits;
    }

    /** 解析单 IP 或 CIDR；非法输入抛 IllegalArgumentException。 */
    public static IpRange parse(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("empty IP/CIDR");
        }
        String trimmed = value.trim();
        int slash = trimmed.indexOf('/');
        if (slash < 0) {
            return new IpRange(parseLiteral(trimmed), 128);
        }
        String address = trimmed.substring(0, slash);
        String prefix = trimmed.substring(slash + 1);
        byte[] bytes = parseLiteral(address);
        int bits = bytes.length == 4 ? 32 : 128;
        int parsed;
        try {
            parsed = Integer.parseInt(prefix);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("invalid CIDR prefix: " + value, e);
        }
        if (parsed < 0 || parsed > bits) {
            throw new IllegalArgumentException("CIDR prefix out of range: " + value);
        }
        return new IpRange(mask(bytes, parsed), parsed);
    }

    public boolean contains(String address) {
        byte[] bytes = parseLiteral(address);
        if (bytes.length != network.length) {
            return false;
        }
        byte[] masked = mask(bytes, prefixBits);
        return java.util.Arrays.equals(masked, network);
    }

    private static byte[] parseLiteral(String value) {
        var matcher = IPV4.matcher(value);
        if (matcher.matches()) {
            byte[] bytes = new byte[4];
            for (int i = 1; i <= 4; i++) {
                int octet = Integer.parseInt(matcher.group(i));
                if (octet > 255) {
                    throw new IllegalArgumentException("invalid IPv4: " + value);
                }
                bytes[i - 1] = (byte) octet;
            }
            return bytes;
        }
        if (value.contains(":") && !value.contains("[") && !value.contains("%")) {
            try {
                byte[] bytes = InetAddress.getByName(value).getAddress();
                if (bytes.length == 16) {
                    return bytes;
                }
            } catch (java.net.UnknownHostException e) {
                throw new IllegalArgumentException("invalid IPv6: " + value, e);
            }
        }
        throw new IllegalArgumentException("invalid IP literal: " + value);
    }

    private static byte[] mask(byte[] bytes, int prefixBits) {
        byte[] result = bytes.clone();
        int fullBytes = prefixBits / 8;
        int remaining = prefixBits % 8;
        for (int i = fullBytes + (remaining == 0 ? 0 : 1); i < result.length; i++) {
            result[i] = 0;
        }
        if (remaining != 0) {
            result[fullBytes] = (byte) (result[fullBytes] & (0xFF << (8 - remaining)));
        }
        return result;
    }
}
