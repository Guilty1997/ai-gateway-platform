package com.aigw.gateway.boot.web.sso;

import org.springframework.web.util.HtmlUtils;

/** SSO 服务端登录页渲染；不引入额外模板依赖，输入统一 HTML 转义。 */
public final class LoginPageRenderer {

    private LoginPageRenderer() {
    }

    public static String render(String csrfToken, String errorMessage) {
        String error = errorMessage == null || errorMessage.isBlank()
                ? ""
                : "<div class=\"error\">" + HtmlUtils.htmlEscape(errorMessage) + "</div>";
        return """
                <!doctype html>
                <html lang="zh-CN">
                <head>
                  <meta charset="utf-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <title>AI 网关平台登录</title>
                  <style>
                    body{font-family:system-ui,-apple-system,sans-serif;background:#f5f6f8;margin:0}
                    main{max-width:360px;margin:12vh auto;background:#fff;padding:32px;border-radius:8px;
                         box-shadow:0 2px 12px rgba(0,0,0,.08)}
                    h1{font-size:22px;margin:0 0 8px}p{color:#666;margin:0 0 24px}
                    label{display:block;margin:14px 0 6px}input{width:100%%;box-sizing:border-box;padding:9px;
                         border:1px solid #d9d9d9;border-radius:4px}
                    button{width:100%%;margin-top:20px;padding:10px;border:0;border-radius:4px;
                         background:#1677ff;color:#fff;font-size:15px}
                    .error{background:#fff2f0;border:1px solid #ffccc7;color:#cf1322;padding:9px;
                         margin-bottom:12px;border-radius:4px}
                  </style>
                </head>
                <body>
                <main>
                  <h1>平台账号登录</h1>
                  <p>请使用已启用的终端用户账号完成 SSO 登录。</p>
                  %s
                  <form method="post" action="/sso/login">
                    <input type="hidden" name="csrfToken" value="%s">
                    <label for="username">用户名</label>
                    <input id="username" name="username" autocomplete="username" required>
                    <label for="password">密码</label>
                    <input id="password" name="password" type="password" autocomplete="current-password" required>
                    <button type="submit">登录</button>
                  </form>
                </main>
                </body>
                </html>
                """.formatted(error, HtmlUtils.htmlEscape(csrfToken));
    }

    public static String renderSuccess() {
        return """
                <!doctype html>
                <html lang="zh-CN"><head><meta charset="utf-8"><title>登录成功</title></head>
                <body><main><h1>登录成功</h1><p>可返回业务系统继续操作。</p></main></body></html>
                """;
    }
}
