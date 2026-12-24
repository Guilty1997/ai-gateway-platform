package com.aigw.gateway.boot.web.admin;

import com.aigw.gateway.core.model.AdminSession;
import com.aigw.gateway.core.model.PlatformUser;
import com.aigw.gateway.core.model.PlatformUserRole;
import com.aigw.gateway.core.port.out.PlatformUserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.Ordered;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdminAuthFilterTest {

    private static final int ADMIN_PORT = 8081;
    private static final int BUSINESS_PORT = 8080;
    private static final Instant PASSWORD_STAMP = Instant.parse("2026-12-24T00:00:00Z");

    private final AdminSessionStore sessions = new AdminSessionStore();
    private PlatformUserRepository users;
    private AdminAuthFilter filter;

    @BeforeEach
    void setUp() {
        users = mock(PlatformUserRepository.class);
        stubUser(PlatformUserRole.ADMIN, PlatformUser.STATUS_ENABLED, PASSWORD_STAMP);
        filter = new AdminAuthFilter(ADMIN_PORT, sessions, users);
    }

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
    void passesWithValidSessionAndExposesPrincipal() throws Exception {
        MockHttpServletRequest req = request("GET", "/admin/apps", ADMIN_PORT);
        HttpSession session = login(req);
        MockHttpServletRequest second = request("GET", "/admin/apps", ADMIN_PORT);
        second.setSession(session);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(second, resp, chain(chainCalled));

        assertThat(chainCalled).isTrue();
        assertThat(second.getAttribute(AdminAuthFilter.PRINCIPAL_ATTRIBUTE))
                .isEqualTo(new AdminSession(1L, "admin", PlatformUserRole.ADMIN, PASSWORD_STAMP));
        assertThat(session.getAttribute("adminPrincipal")).isNotNull();
    }

    @Test
    void whitelistedEndpointsPassWithoutSessionButSessionRequiresPrincipal() throws Exception {
        assertPassesWithoutSession("POST", "/admin/auth/login");
        assertPassesWithoutSession("POST", "/admin/auth/logout");
        assertThat(dispatch("GET", "/admin/auth/session", null).getStatus()).isEqualTo(401);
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
        MockHttpServletRequest first = request("POST", "/admin/apps", ADMIN_PORT);
        HttpSession session = login(first);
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
        MockHttpServletRequest first = request("POST", "/admin/apps", ADMIN_PORT);
        HttpSession session = login(first);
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
        MockHttpServletRequest first = request("POST", "/admin/apps", ADMIN_PORT);
        HttpSession session = login(first);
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
    void disabledAdminSessionIsInvalidatedWithoutClearingSsoPrincipal() throws Exception {
        MockHttpServletRequest first = request("GET", "/admin/apps", ADMIN_PORT);
        HttpSession session = login(first);
        session.setAttribute("ssoPrincipal", "keep-me");
        stubUser(PlatformUserRole.ADMIN, PlatformUser.STATUS_DISABLED, PASSWORD_STAMP);
        MockHttpServletRequest second = request("GET", "/admin/apps", ADMIN_PORT);
        second.setSession(session);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(second, resp, chain(chainCalled));

        assertThat(chainCalled).isFalse();
        assertThat(resp.getStatus()).isEqualTo(401);
        assertThat(session.getAttribute("adminPrincipal")).isNull();
        assertThat(session.getAttribute("ssoPrincipal")).isEqualTo("keep-me");
    }

    @Test
    void demotedAdminAndPasswordChangeInvalidateOldSessions() throws Exception {
        MockHttpServletRequest first = request("GET", "/admin/apps", ADMIN_PORT);
        HttpSession session = login(first);
        stubUser(PlatformUserRole.USER, PlatformUser.STATUS_ENABLED, PASSWORD_STAMP);
        assertRejectedWithSession(session);

        stubUser(PlatformUserRole.ADMIN, PlatformUser.STATUS_ENABLED, PASSWORD_STAMP.plusSeconds(1));
        HttpSession secondSession = login(request("GET", "/admin/apps", ADMIN_PORT));
        assertRejectedWithSession(secondSession);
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

    private void assertRejectedWithSession(HttpSession session) throws Exception {
        MockHttpServletRequest req = request("GET", "/admin/apps", ADMIN_PORT);
        req.setSession(session);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(req, resp, chain(chainCalled));

        assertThat(chainCalled).isFalse();
        assertThat(resp.getStatus()).isEqualTo(401);
        assertThat(session.getAttribute("adminPrincipal")).isNull();
    }

    private void assertPassesWithoutSession(String method, String uri) throws Exception {
        MockHttpServletResponse resp = dispatch(method, uri, null);
        assertThat(resp.getStatus()).isEqualTo(200);
    }

    private MockHttpServletResponse dispatch(String method, String uri, HttpSession session) throws Exception {
        MockHttpServletRequest req = request(method, uri, ADMIN_PORT);
        if (session != null) {
            req.setSession(session);
        }
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();
        filter.doFilter(req, resp, chain(chainCalled));
        if (session == null && !"GET".equals(method) && !uri.endsWith("/session")) {
            assertThat(chainCalled).isTrue();
        }
        return resp;
    }

    private HttpSession login(MockHttpServletRequest req) {
        sessions.establish(req, new AdminSession(1L, "admin", PlatformUserRole.ADMIN, PASSWORD_STAMP));
        return req.getSession(false);
    }

    private void stubUser(PlatformUserRole role, String status, Instant passwordChangedAt) {
        Instant now = Instant.now();
        when(users.findById(1L)).thenReturn(Optional.of(new PlatformUser(
                1L, "admin", "hash", role, status, passwordChangedAt, now, now)));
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
