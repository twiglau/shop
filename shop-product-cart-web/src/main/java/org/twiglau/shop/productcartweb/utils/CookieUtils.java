package org.twiglau.shop.productcartweb.utils;

import org.springframework.stereotype.Component;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;

/**
 * 购物车 Cookie 工具：读写临时用户标识 user-key。
 * <p>写入时统一加 Path=/、HttpOnly、SameSite=Lax；Secure 由 shop.cookie.secure 控制：
 * 本地 HTTP 保持 false，生产 HTTPS 用 COOKIE_SECURE=true 打开。</p>
 * <p>不设置 domain，避免 127.0.0.1 与 localhost 混用时 cookie 丢失。</p>
 */
@Component
public class CookieUtils {

    public String getCookieValue(HttpServletRequest request, String cookieName) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null || cookieName == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (cookieName.equals(cookie.getName())) {
                try {
                    return URLDecoder.decode(cookie.getValue(), "UTF-8");
                } catch (UnsupportedEncodingException e) {
                    return cookie.getValue();
                }
            }
        }
        return null;
    }

    /**
     * 写入 Cookie：HttpOnly 防 JS 读取，SameSite=Lax 防跨站携带，Secure 按环境配置。
     * <p>Servlet Cookie 没有 setSameSite，需要手动拼 Set-Cookie 响应头；
     * 不再调用 response.addCookie，避免生成两个同名 Set-Cookie。</p>
     */
    public void setCookie(HttpServletResponse response, String cookieName, String cookieValue,
                          int maxAge, boolean secure) {
        String value = cookieValue == null ? "" : cookieValue;
        try {
            value = URLEncoder.encode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
        StringBuilder header = new StringBuilder();
        header.append(cookieName).append('=').append(value);
        header.append("; Path=/");
        if (maxAge > 0) {
            header.append("; Max-Age=").append(maxAge);
        }
        header.append("; HttpOnly");
        if (secure) {
            header.append("; Secure");
        }
        header.append("; SameSite=Lax");
        response.addHeader("Set-Cookie", header.toString());
    }
}
