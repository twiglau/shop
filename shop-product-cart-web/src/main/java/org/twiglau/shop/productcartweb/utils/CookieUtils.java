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

    public void setCookie(HttpServletResponse response, String cookieName, String cookieValue, int maxAge) {
        String value = cookieValue == null ? "" : cookieValue;
        try {
            value = URLEncoder.encode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
        Cookie cookie = new Cookie(cookieName, value);
        cookie.setPath("/");
        if (maxAge > 0) {
            cookie.setMaxAge(maxAge);
        }
        response.addCookie(cookie);
    }
}
