package com.aigw.gateway.boot.web.admin;

import com.aigw.gateway.core.model.AdminSession;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.springframework.core.Ordered;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class AdminAuthFilterTest {

    private static final int ADMIN_PORT = 8081;
    private static final int BUSINESS_PORT = 8080;

    private final AdminSessionStore sessions = new AdminSessionStore();
    private final AdminAuthFilter filter = new AdminAuthFilter(ADMIN_PORT, sessions);

    @Test
    void rejectsMissingSessionOnAdminPort() throws Exception {
        MockHttpServletRequest req = request("GET", "/admin/apps", ADMIN_PORT);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(req, resp, chain(chainCalled));

        assertThat(chainCalled).isFalse();
        assertThat(resp.getStatus()).isEqualTo(401);
        assertThat(resp.getContentType()).contains("application/json");
        assertThat(resp.getContentAsString()).contains("\"code\":\"40111\"");
    }

    @Test
    void passesWithValidSessionAndExposesIdentity() throws Exception {
        MockHttpServletRequest req = request("GET", "/admin/apps", ADMIN_PORT);
        HttpSession session = login(req);
        MockHttpServletRequest second = request("GET", "/admin/apps", ADMIN_PORT);
        second.setSession(session);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(second, resp, chain(chainCalled));

        assertThat(chainCalled).isTrue();
        assertThat(second.getAttribute("adminSession")).isEqualTo(new AdminSession(1L, "admin"));
    }

    @Test
    void whitelistedEndpointsPassWithoutSession() throws Exception {
        assertPassesWithoutSession("POST", "/admin/auth/login");
        assertPassesWithoutSession("POST", "/admin/auth/logout");
        assertPassesWithoutSession("GET", "/admin/auth/session");
    }

    @Test
    void whitelistMatchesMethodAndPathExactly() throws Exception {
        MockHttpServletRequest req = request("GET", "/admin/auth/login", ADMIN_PORT);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(req, resp, chain(chainCalled));

        assertThat(chainCalled).isFalse();
        assertThat(resp.getStatus()).isEqualTo(401);
    }

    @Test
    void rejectsWriteWithoutCsrfToken() throws Exception {
        MockHttpServletRequest req = request("POST", "/admin/apps", ADMIN_PORT);
        HttpSession session = login(req);
        MockHttpServletRequest second = request("POST", "/admin/apps", ADMIN_PORT);
        second.setSession(session);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(second, resp, chain(chainCalled));

        assertThat(chainCalled).isFalse();
        assertThat(resp.getStatus()).isEqualTo(403);
        assertThat(resp.getContentAsString()).contains("\"code\":\"40114\"");
    }

    @Test
    void rejectsWriteWithWrongCsrfToken() throws Exception {
        MockHttpServletRequest req = request("POST", "/admin/apps", ADMIN_PORT);
        HttpSession session = login(req);
        MockHttpServletRequest second = request("POST", "/admin/apps", ADMIN_PORT);
        second.setSession(session);
        second.addHeader("X-CSRF-Token", "wrong-token");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(second, resp, chain(chainCalled));

        assertThat(chainCalled).isFalse();
        assertThat(resp.getStatus()).isEqualTo(403);
    }

    @Test
    void passesWriteWithValidCsrfToken() throws Exception {
        MockHttpServletRequest req = request("POST", "/admin/apps", ADMIN_PORT);
        HttpSession session = login(req);
        String csrf = sessions.csrfToken(session);
        MockHttpServletRequest second = request("POST", "/admin/apps", ADMIN_PORT);
        second.setSession(session);
        second.addHeader("X-CSRF-Token", csrf);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(second, resp, chain(chainCalled));

        assertThat(chainCalled).isTrue();
        assertThat(resp.getStatus()).isEqualTo(200);
    }

    @Test
    void doesNotInterceptActuatorPaths() throws Exception {
        MockHttpServletRequest req = request("GET", "/actuator/health", ADMIN_PORT);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(req, resp, chain(chainCalled));

        assertThat(chainCalled).isTrue();
    }

    @Test
    void doesNotHandleBusinessPort() throws Exception {
        MockHttpServletRequest req = request("GET", "/admin/apps", BUSINESS_PORT);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(req, resp, chain(chainCalled));

        assertThat(chainCalled).isTrue();
        assertThat(resp.getStatus()).isEqualTo(200);
    }

    @Test
    void orderedAfterAdminPortGuard() {
        assertThat(filter.getOrder()).isEqualTo(Ordered.HIGHEST_PRECEDENCE + 20);
    }

    private void assertPassesWithoutSession(String method, String uri) throws Exception {
        MockHttpServletRequest req = request(method, uri, ADMIN_PORT);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(req, resp, chain(chainCalled));

        assertThat(chainCalled).as(method + " " + uri).isTrue();
    }

    private HttpSession login(MockHttpServletRequest req) {
        sessions.establish(req, new AdminSession(1L, "admin"));
        return req.getSession(false);
    }

    private static MockHttpServletRequest request(String method, String uri, int localPort) {
        MockHttpServletRequest req = new MockHttpServletRequest(method, uri);
        req.setLocalPort(localPort);
        return req;
    }

    private static FilterChain chain(AtomicBoolean called) {
        return (request, response) -> called.set(true);
    }
}
