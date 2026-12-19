package com.aigw.gateway.auth.ip;

import com.aigw.gateway.core.error.ApiException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ClientIpResolverTest {

    private static HeaderAccessor header(String value) {
        return name -> "X-Forwarded-For".equals(name) ? value : null;
    }

    @Test
    void untrustedRemoteIgnoresXff() {
        ClientIpResolver resolver = new ClientIpResolver(java.util.List.of("10.0.0.1"));
        assertEquals("203.0.113.5", resolver.resolve("203.0.113.5", header("198.51.100.9")));
    }

    @Test
    void trustedRemotePicksFirstUntrustedHopFromRight() {
        // XFF: client, proxy2(trusted), proxy1(trusted) -> 取 client
        ClientIpResolver resolver = new ClientIpResolver(java.util.List.of("10.0.0.0/8"));
        assertEquals("203.0.113.5",
                resolver.resolve("10.0.0.1", header("203.0.113.5, 10.0.0.2, 10.0.0.3")));
    }

    @Test
    void partialTrustStopsAtFirstUntrustedFromRight() {
        ClientIpResolver resolver = new ClientIpResolver(java.util.List.of("10.0.0.0/8"));
        // 最右是不可信的 192.0.2.9 -> 取它，忽略左侧
        assertEquals("192.0.2.9",
                resolver.resolve("10.0.0.1", header("203.0.113.5, 192.0.2.9, 10.0.0.2")));
    }

    @Test
    void allTrustedHopsTakeLeftmost() {
        ClientIpResolver resolver = new ClientIpResolver(java.util.List.of("10.0.0.0/8"));
        assertEquals("10.0.0.9", resolver.resolve("10.0.0.1", header("10.0.0.9, 10.0.0.2")));
    }

    @Test
    void mappedIpv6IsNormalized() {
        ClientIpResolver resolver = new ClientIpResolver(java.util.List.of());
        assertEquals("192.0.2.1", resolver.resolve("::ffff:192.0.2.1", header(null)));
    }

    @Test
    void blankXffFallsBackToRemote() {
        ClientIpResolver resolver = new ClientIpResolver(java.util.List.of("10.0.0.1"));
        assertEquals("10.0.0.1", resolver.resolve("10.0.0.1", header("  ")));
    }

    @Test
    void malformedHopFailsClosed() {
        ClientIpResolver resolver = new ClientIpResolver(java.util.List.of("10.0.0.1"));
        assertThrows(ApiException.class, () -> resolver.resolve("10.0.0.1", header("not-an-ip")));
        assertThrows(ApiException.class, () -> resolver.resolve("example.com", header(null)));
        assertThrows(ApiException.class, () -> resolver.resolve("10.0.0.1:8080", header(null)));
    }

    @Test
    void ipRangeCidrMatch() {
        IpRange range = IpRange.parse("192.168.1.0/24");
        assertEquals(true, range.contains("192.168.1.42"));
        assertEquals(false, range.contains("192.168.2.1"));
    }
}
