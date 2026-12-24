package com.aigw.gateway.boot.web.sso;

import com.aigw.gateway.core.model.PlatformUserRole;
import com.aigw.gateway.core.model.SsoPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class SsoSecurityFilterTest {

    private final SsoSessionStore sessions = new SsoSessionStore();
    private final SsoSecurityFilter filter = new SsoSecurityFilter(sessions);

    @Test
    void authorizeDoesNotTreatAdminPrincipalAsSsoPrincipal() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/sso/authorize");
        req.setQueryString("appId=app_1&redirectUri=https%3A%2F%2Fbiz.example.com%2Fcb");
        HttpSession session = req.getSession(true);
        session.setAttribute("adminPrincipal", "admin");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(req, resp, chain(chainCalled));

        assertThat(chainCalled).isTrue();
        assertThat(req.getAttribute(SsoSecurityFilter.PRINCIPAL_ATTRIBUTE)).isNull();
    }

    @Test
    void authorizeWithUserPrincipalPassesAndExposesPrincipal() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/sso/authorize");
        HttpSession session = req.getSession(true);
        sessions.establish(session, new SsoPrincipal(10L, "user", PlatformUserRole.USER));
        req.setSession(session);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(req, resp, chain(chainCalled));

        assertThat(chainCalled).isTrue();
        assertThat(req.getAttribute(SsoSecurityFilter.PRINCIPAL_ATTRIBUTE))
                .isEqualTo(new SsoPrincipal(10L, "user", PlatformUserRole.USER));
    }

    @Test
    void postLoginRequiresMatchingFormCsrfToken() throws Exception {
        MockHttpServletRequest missing = new MockHttpServletRequest("POST", "/sso/login");
        missing.setSession(loginSession());
        MockHttpServletResponse missingResp = new MockHttpServletResponse();
        AtomicBoolean missingChain = new AtomicBoolean();
        filter.doFilter(missing, missingResp, chain(missingChain));
        assertThat(missingChain).isFalse();
        assertThat(missingResp.getStatus()).isEqualTo(400);
        assertThat(missingResp.getContentAsString()).contains("\"code\":\"40001\"");

        MockHttpServletRequest valid = new MockHttpServletRequest("POST", "/sso/login");
        HttpSession validSession = loginSession();
        valid.setSession(validSession);
        valid.addParameter("csrfToken", sessions.csrfToken(validSession));
        MockHttpServletResponse validResp = new MockHttpServletResponse();
        AtomicBoolean validChain = new AtomicBoolean();
        filter.doFilter(valid, validResp, chain(validChain));
        assertThat(validChain).isTrue();
    }

    @Test
    void ticketExchangeBypassesSessionAndCsrf() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/sso/ticket/exchange");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(req, resp, chain(chainCalled));

        assertThat(chainCalled).isTrue();
    }

    @Test
    void unknownSsoPathReturns404() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/sso/unknown");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        AtomicBoolean chainCalled = new AtomicBoolean();

        filter.doFilter(req, resp, chain(chainCalled));

        assertThat(chainCalled).isFalse();
        assertThat(resp.getStatus()).isEqualTo(404);
    }

    private HttpSession loginSession() {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/sso/login");
        HttpSession session = req.getSession(true);
        sessions.ensureCsrf(session);
        return session;
    }

    private static FilterChain chain(AtomicBoolean called) {
        return (request, response) -> called.set(true);
    }
}
