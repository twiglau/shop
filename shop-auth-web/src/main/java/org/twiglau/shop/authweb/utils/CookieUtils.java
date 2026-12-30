package org.twiglau.shop.authweb.utils;

import org.springframework.stereotype.Component;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/**
 * 简化版 Cookie 工具：登录成功后写入 token cookie。
 */
@Component
public class CookieUtils {

    public void setCookie(HttpServletRequest request, HttpServletResponse response,
                          String cookieName, String cookieValue, int maxAge, boolean encode) {
        String value = cookieValue == null ? "" : cookieValue;
        if (encode) {
            try {
                value = URLEncoder.encode(value, "UTF-8");
            } catch (UnsupportedEncodingException e) {
                throw new IllegalStateException(e);
            }
        }
        Cookie cookie = new Cookie(cookieName, value);
        if (maxAge > 0) {
            cookie.setMaxAge(maxAge);
        }
        cookie.setPath("/");
        response.addCookie(cookie);
    }
}
