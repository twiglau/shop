package org.twiglau.shop.authweb.utils;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * JWT 生成工具（与 shop-gateway 的解析逻辑对齐）。
 */
@Component
public class JWTTokenUtils {

    /**
     * 生成 JWT，claims 中至少包含 id 与 username，供网关解析后透传到下游请求头。
     *
     * <p>注意 jjwt 0.9.1 中 setClaims() 会覆盖先前设置的 id/subject/issuedAt，
     * 因此直接使用 claims 构建，避免无意义的链式调用。</p>
     */
    public String generateJwtToken(String secretKey, Map<String, Object> claims) {
        return Jwts.builder()
                .setClaims(claims)
                .signWith(SignatureAlgorithm.HS256, secretKey)
                .compact();
    }
}
