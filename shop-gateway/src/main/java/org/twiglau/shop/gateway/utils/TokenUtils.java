package org.twiglau.shop.gateway.utils;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpCookie;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;

/**
 * 从 cookie / Redis 中读取登录 token。
 * <p>直接使用 StringRedisTemplate（SpringBoot 自动配置），
 * 与 auth-web 通过 shop-common RedisUtils 写入的纯字符串 token 格式一致。</p>
 */
@Component
public class TokenUtils {

    private final StringRedisTemplate stringRedisTemplate;

    public TokenUtils(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    /** 从请求 cookie 中取 token */
    public String getTokenFromCookie(ServerHttpRequest request, String key) {
        HttpCookie httpCookie = request.getCookies().getFirst(key);
        return httpCookie == null ? null : httpCookie.getValue();
    }

    /** 从 Redis 取 token；返回 null 表示已过期或被踢下线 */
    public String getTokenFromRedis(String key) {
        return stringRedisTemplate.opsForValue().get(key);
    }
}
