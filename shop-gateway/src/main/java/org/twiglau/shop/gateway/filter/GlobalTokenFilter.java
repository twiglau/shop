package org.twiglau.shop.gateway.filter;

import com.google.gson.Gson;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.web.server.ServerWebExchange;
import org.twiglau.shop.gateway.pojo.Member;
import org.twiglau.shop.gateway.utils.JWTTokenUtils;
import org.twiglau.shop.gateway.utils.TokenUtils;
import reactor.core.publisher.Mono;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.List;

/**
 * 全局登录态过滤器：
 * <ol>
 *   <li>从 cookie 取 token，用 JWT 密钥解析出会员 id / username；</li>
 *   <li>到 Redis 校验 user:{id}:token 是否有效（与 auth-web 登录时写入的 key 一致）；</li>
 *   <li>有效则把 userId / username 透传到下游请求头，供 auth-web、cart-web 等读取；</li>
 *   <li>无效且命中 required.login.paths 时重定向到登录页，否则放行。</li>
 * </ol>
 */
@Component
public class GlobalTokenFilter implements GlobalFilter, Ordered {

    private final TokenUtils tokenUtils;
    private final JWTTokenUtils jwtTokenUtils;
    private final Gson gson = new Gson();

    @Value("#{'${required.login.paths:}'.empty ? null : '${required.login.paths:}'.split(',') }")
    private List<String> requiredLoginPaths;

    @Value("${jwt.secret-key}")
    private String jwtSecretKey;

    public GlobalTokenFilter(TokenUtils tokenUtils, JWTTokenUtils jwtTokenUtils) {
        this.tokenUtils = tokenUtils;
        this.jwtTokenUtils = jwtTokenUtils;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        ServerHttpResponse response = exchange.getResponse();
        String requestURL = request.getURI().toString();

        // 登录页与登录提交接口必须放行，否则会死循环
        if (requestURL.contains("/shop/login") || requestURL.contains("/shop/auth")) {
            return chain.filter(exchange);
        }

        String token = tokenUtils.getTokenFromCookie(request, "token");
        Member member = null;
        if (token != null && !token.isEmpty()) {
            try {
                member = gson.fromJson(jwtTokenUtils.parseToken(jwtSecretKey, token), Member.class);
            } catch (Exception e) {
                // token 被篡改或格式错误：视为未登录，而不是抛 500
                member = null;
            }
        }

        boolean loggedIn = member != null && member.getId() != null
                && tokenUtils.getTokenFromRedis("user:" + member.getId() + ":token") != null;

        if (loggedIn) {
            // WebFlux 中必须把 mutate() 的结果交给 exchange.mutate() 再传给 chain.filter，
            // 只调用 request.mutate().header(...) 会丢弃修改，下游读不到 username 请求头。
            ServerHttpRequest mutatedRequest = request.mutate()
                    .header("userId", String.valueOf(member.getId()))
                    .header("username", member.getUsername() == null ? "" : member.getUsername())
                    .build();
            return chain.filter(exchange.mutate().request(mutatedRequest).build());
        }

        if (isLoginRequired(requestURL)) {
            response.setStatusCode(HttpStatus.FOUND);
            try {
                response.getHeaders().set(HttpHeaders.LOCATION,
                        "/shop/login?returnURL=" + URLEncoder.encode(requestURL, "UTF-8"));
            } catch (UnsupportedEncodingException e) {
                return Mono.error(e);
            }
            return response.setComplete();
        }

        // 未登录但非强制登录路径（如商品详情、搜索、静态资源）正常放行
        return chain.filter(exchange);
    }

    private boolean isLoginRequired(String requestURL) {
        return !CollectionUtils.isEmpty(requiredLoginPaths)
                && requiredLoginPaths.stream().anyMatch(requestURL::contains);
    }

    @Override
    public int getOrder() {
        return 0;
    }
}
