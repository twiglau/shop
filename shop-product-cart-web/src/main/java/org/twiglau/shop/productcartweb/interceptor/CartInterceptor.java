package org.twiglau.shop.productcartweb.interceptor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;
import org.twiglau.shop.common.vo.UserInfo;
import org.twiglau.shop.productcartweb.utils.CookieUtils;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.UUID;

/**
 * 购物车身份拦截器：
 * <ul>
 *   <li>网关注入 userId / username 请求头 → 登录用户，使用 cart:{userId}</li>
 *   <li>否则读取 cookie 的 user-key，不存在则生成 UUID → 临时用户，使用 cart:{userKey}</li>
 * </ul>
 * 请求结束时把 user-key 写回 cookie（30 天），保证未登录加购后仍可找回临时车。
 * <p>Cookie 统一带 HttpOnly + SameSite=Lax，Secure 由 shop.cookie.secure 控制（本地 HTTP 默认 false）。</p>
 */
@Component
public class CartInterceptor implements HandlerInterceptor {

    /** 与 auth-web 中 /shop/logout 清除的 cookie 名一致 */
    private static final String USER_KEY_COOKIE = "user-key";
    private static final int USER_KEY_MAX_AGE = 30 * 24 * 60 * 60;

    private final CookieUtils cookieUtils;

    /** 本地 HTTP 保持 false；生产 HTTPS 用 COOKIE_SECURE=true 打开 */
    @Value("${shop.cookie.secure}")
    private boolean cookieSecure;

    public CartInterceptor(CookieUtils cookieUtils) {
        this.cookieUtils = cookieUtils;
    }

    /**
     * 目标方法执行前执行
     * @param request current HTTP request
     * @param response current HTTP response
     * @param handler chosen handler to execute, for type and/or instance evaluation
     * @return
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // Servlet getHeader 对头名大小写不敏感；区别于 @RequestHeader Map 注入
        String userId = request.getHeader("userId");

        UserInfo userInfo = new UserInfo();
        if (StringUtils.hasText(userId)) {
            userInfo.setUserId(userId);
            userInfo.setUsername(request.getHeader("username"));
        }

        String userKey = cookieUtils.getCookieValue(request, USER_KEY_COOKIE);
        if (!StringUtils.hasText(userKey)) {
            userKey = UUID.randomUUID().toString();
        }
        userInfo.setUserKey(userKey);

        request.setAttribute("userInfo", userInfo);
        return true;
    }

    /**
     * 目标方法执行后执行, 视图响应之前
     * @param request current HTTP request
     * @param response current HTTP response
     * @param handler the handler (or {@link HandlerMethod}) that started asynchronous
     * execution, for type and/or instance examination
     * @param modelAndView the {@code ModelAndView} that the handler returned
     * (can also be {@code null})
     */
    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response,
                           Object handler, org.springframework.web.servlet.ModelAndView modelAndView) {
        UserInfo userInfo = (UserInfo) request.getAttribute("userInfo");
        if (userInfo != null && StringUtils.hasText(userInfo.getUserKey())) {
            cookieUtils.setCookie(response, USER_KEY_COOKIE, userInfo.getUserKey(),
                    USER_KEY_MAX_AGE, cookieSecure);
        }
    }
}
