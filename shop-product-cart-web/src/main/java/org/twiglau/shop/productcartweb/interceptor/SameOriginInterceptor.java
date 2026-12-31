package org.twiglau.shop.productcartweb.interceptor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;

/**
 * 购物车写接口的同源校验（CSRF 防护，配合 Cookie SameSite=Lax 使用）。
 * <p>规则：所有非 GET/HEAD/OPTIONS 的 /shop/cart/** 请求必须携带 Origin 或 Referer，
 * 且其 host[:port] 必须与当前请求的 Host 头一致；浏览器标记为 Sec-Fetch-Site: cross-site 的直接拒绝。</p>
 * <p>网关已开启 PreserveHostHeader，因此经网关转发后 Host 仍是用户访问的网关地址，
 * 与 Origin 的 authority 可以正确比较；直连时比较的是直连地址。</p>
 * <p>Feign 内部调用的结算接口 /getCheckedCartItems 不带 Origin/Referer，单独放行（只读，不修改数据）。</p>
 */
@Component
public class SameOriginInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(SameOriginInterceptor.class);

    /** Feign 内部结算接口后缀：服务间调用没有浏览器来源头，且不影响数据，放行 */
    private static final String FEIGN_CHECKOUT_SUFFIX = "/getCheckedCartItems";

    /** 步进器 AJAX 接口：来源非法时返回 JSON，便于前端 toast 展示 */
    private static final String AJAX_CHANGE_NUMBER_SUFFIX = "/changeNumberAjax";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        String method = request.getMethod();
        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method) || "OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }
        String uri = request.getRequestURI();
        if (uri.endsWith(FEIGN_CHECKOUT_SUFFIX)) {
            return true;
        }
        if (isSameOrigin(request)) {
            return true;
        }
        log.warn("拒绝非同源写请求: method={}, uri={}, origin={}, referer={}, host={}, secFetchSite={}",
                method, uri, request.getHeader("Origin"), request.getHeader("Referer"),
                request.getHeader("Host"), request.getHeader("Sec-Fetch-Site"));
        reject(response, uri);
        return false;
    }

    private boolean isSameOrigin(HttpServletRequest request) {
        String fetchSite = request.getHeader("Sec-Fetch-Site");
        if (StringUtils.hasText(fetchSite) && "cross-site".equalsIgnoreCase(fetchSite.trim())) {
            return false;
        }
        String source = request.getHeader("Origin");
        if (!StringUtils.hasText(source)) {
            source = request.getHeader("Referer");
        }
        if (!StringUtils.hasText(source)) {
            return false;
        }
        source = source.trim();
        // 沙箱 iframe、file:// 等场景浏览器会发 Origin: null，不能当作同源
        if ("null".equalsIgnoreCase(source)) {
            return false;
        }
        String authority;
        try {
            authority = URI.create(source).getAuthority();
        } catch (IllegalArgumentException e) {
            return false;
        }
        String host = request.getHeader("Host");
        return StringUtils.hasText(authority)
                && StringUtils.hasText(host)
                && authority.equalsIgnoreCase(host);
    }

    private void reject(HttpServletResponse response, String uri) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setCharacterEncoding("UTF-8");
        if (uri.endsWith(AJAX_CHANGE_NUMBER_SUFFIX)) {
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"message\":\"非法请求来源\"}");
        } else {
            response.setContentType(MediaType.TEXT_PLAIN_VALUE);
            response.getWriter().write("非法请求来源，请从购物车页面操作");
        }
    }
}
