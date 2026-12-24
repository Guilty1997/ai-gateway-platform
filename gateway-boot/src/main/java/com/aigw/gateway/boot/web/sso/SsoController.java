package com.aigw.gateway.boot.web.sso;

import com.aigw.gateway.auth.sso.SsoLoginService;
import com.aigw.gateway.auth.sso.SsoTicketService;
import com.aigw.gateway.boot.web.api.filter.ServletClientIpAdapter;
import com.aigw.gateway.core.error.ApiException;
import com.aigw.gateway.core.error.ErrorCode;
import com.aigw.gateway.core.model.AppRecord;
import com.aigw.gateway.core.model.PlatformUserRole;
import com.aigw.gateway.core.model.SsoPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 轻量 SSO 端点：授权跳转、服务端登录页与 ticket 兑换。 */
@RestController
@RequestMapping("/sso")
public class SsoController {

    private final SsoTicketService ticketService;
    private final SsoLoginService loginService;
    private final SsoSessionStore sessions;
    private final ServletClientIpAdapter ipAdapter;

    public SsoController(SsoTicketService ticketService, SsoLoginService loginService,
                         SsoSessionStore sessions, ServletClientIpAdapter ipAdapter) {
        this.ticketService = ticketService;
        this.loginService = loginService;
        this.sessions = sessions;
        this.ipAdapter = ipAdapter;
    }

    /** ticket 兑换请求。 */
    public record ExchangeRequest(String appId, String secret, String ticket) {
    }

    /** 已登录 USER 的授权跳转：校验 app/redirectUri/state 后签发一次性 ticket。 */
    @GetMapping("/authorize")
    public ResponseEntity<Void> authorize(@RequestParam(required = false) String appId,
                                          @RequestParam(required = false) String redirectUri,
                                          @RequestParam(required = false) String state,
                                          HttpServletRequest request) {
        AppRecord app = ticketService.validateAuthorize(appId, redirectUri, state);
        SsoPrincipal principal = resolvePrincipal(request);
        if (principal == null) {
            HttpSession loginSession = request.getSession(true);
            sessions.rememberReturnTo(loginSession, SsoSessionStore.currentRelativeUrl(request));
            return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, "/sso/login").build();
        }
        String ticket = ticketService.issueTicket(app.appId(), principal.userId());
        String location = ticketService.redirectLocation(redirectUri, ticket, state);
        return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, location).build();
    }

    /** 渲染平台登录页并确保表单 CSRF token 存在。 */
    @GetMapping("/login")
    public ResponseEntity<String> loginPage(HttpServletRequest request) {
        HttpSession session = request.getSession(true);
        String csrf = sessions.ensureCsrf(session);
        return html(HttpStatus.OK, LoginPageRenderer.render(csrf, null));
    }

    /** 表单登录：仅 USER 可登录；成功后转到 authorize 或展示成功页。 */
    @PostMapping("/login")
    public ResponseEntity<String> loginSubmit(@RequestParam(required = false) String username,
                                              @RequestParam(required = false) String password,
                                              HttpServletRequest request) {
        try {
            SsoPrincipal principal = loginService.authenticate(
                    username, password, ipAdapter.resolve(request));
            request.changeSessionId();
            HttpSession session = request.getSession(false);
            sessions.establish(session, principal);
            String target = sessions.takeReturnTo(session);
            if (target != null) {
                return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, target).build();
            }
            return html(HttpStatus.OK, LoginPageRenderer.renderSuccess());
        } catch (ApiException e) {
            if (e.code() != ErrorCode.ADMIN_LOGIN_FAILED && e.code() != ErrorCode.ADMIN_LOGIN_LOCKED) {
                throw e;
            }
            HttpSession session = request.getSession(true);
            String csrf = sessions.ensureCsrf(session);
            return html(HttpStatus.valueOf(e.code().httpStatus()),
                    LoginPageRenderer.render(csrf, e.responseMessage()));
        }
    }

    /** 业务系统用 appId+secret 兑换 ticket；不使用 Session/CSRF，消费后复核用户角色与状态。 */
    @PostMapping("/ticket/exchange")
    public Map<String, String> exchange(@RequestBody(required = false) ExchangeRequest body,
                                        HttpServletRequest request) {
        if (body == null) {
            throw new ApiException(ErrorCode.BAD_REQUEST, "请求体不能为空");
        }
        long userId = ticketService.exchange(body.appId(), body.secret(), body.ticket(),
                ipAdapter.resolve(request));
        return Map.of("userId", String.valueOf(userId));
    }

    private SsoPrincipal resolvePrincipal(HttpServletRequest request) {
        Object attr = request.getAttribute(SsoSecurityFilter.PRINCIPAL_ATTRIBUTE);
        if (attr instanceof SsoPrincipal principal && principal.role() == PlatformUserRole.USER) {
            return principal;
        }
        SsoPrincipal sessionPrincipal = sessions.get(request.getSession(false));
        if (sessionPrincipal != null && sessionPrincipal.role() == PlatformUserRole.USER) {
            return sessionPrincipal;
        }
        return null;
    }

    private static ResponseEntity<String> html(HttpStatus status, String body) {
        return ResponseEntity.status(status)
                .contentType(new MediaType(MediaType.TEXT_HTML, java.nio.charset.StandardCharsets.UTF_8))
                .body(body);
    }
}
