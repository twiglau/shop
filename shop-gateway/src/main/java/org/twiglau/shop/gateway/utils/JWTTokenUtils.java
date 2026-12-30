package org.twiglau.shop.gateway.utils;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * JWT 解析工具（网关侧只做解析；生成由 shop-auth-web 登录成功后完成）。
 */
@Component
public class JWTTokenUtils {

    /**
     * 解析 token，返回 claims 的 JSON 字符串（形如 {"id":1,"username":"zhangsan"}）。
     *
     * <p>密钥需与 shop-auth-web 的 jwt.secret-key 一致；token 无效或签名不匹配时
     * 会抛异常，由调用方捕获并视为未登录。</p>
     */
    public String parseToken(String secretKey, String token) {
        return Jwts.parser()
                .setSigningKey(secretKey)
                .parseClaimsJws(token)
                .getBody()
                .toString();
    }
}
