package org.twiglau.shop.authweb.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.twiglau.shop.authweb.utils.CookieUtils;
import org.twiglau.shop.authweb.utils.JWTTokenUtils;
import org.twiglau.shop.common.feign.MemberClient;
import org.twiglau.shop.common.pojo.Member;
import org.twiglau.shop.common.utils.RedisUtils;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 登录认证控制器。
 * <p>登录成功后把 JWT 写入 cookie（token）和 Redis（user:{id}:token），
 * 由 shop-gateway 的 GlobalTokenFilter 校验并向请求头注入 userId / username。</p>
 */
@Controller
@RequestMapping("/shop")
public class AuthController {

    private final MemberClient memberClient;
    private final CookieUtils cookieUtils;
    private final RedisUtils redisUtils;
    private final JWTTokenUtils jwtTokenUtils;

    @Value("${jwt.secret-key}")
    private String jwtSecretKey;

    @Value("${jwt.token-ttl-seconds:300}")
    private long tokenTtlSeconds;

    @Value("${shop.web.base-url}")
    private String baseUrl;

    public AuthController(MemberClient memberClient, CookieUtils cookieUtils,
                          RedisUtils redisUtils, JWTTokenUtils jwtTokenUtils) {
        this.memberClient = memberClient;
        this.cookieUtils = cookieUtils;
        this.redisUtils = redisUtils;
        this.jwtTokenUtils = jwtTokenUtils;
    }

    /** 登录页：把回跳地址编码后放进隐藏表单域 */
    @GetMapping("/login")
    public String login(String returnURL, Model model) throws UnsupportedEncodingException {
        if (StringUtils.hasText(returnURL)) {
            model.addAttribute("returnURL", URLEncoder.encode(returnURL, "UTF-8"));
        }
        return "login";
    }

    /** 登录提交：校验用户名密码，成功后写 token 并回跳 */
    @PostMapping("/auth")
    public String auth(Member member, String returnURL,
                       HttpServletRequest request, HttpServletResponse response) throws UnsupportedEncodingException {
        Member loginMember = memberClient.findByUsernameAndPwd(member);
        if (loginMember == null) {
            return "login";
        }

        Map<String, Object> claims = new HashMap<>();
        claims.put("id", loginMember.getId());
        claims.put("username", loginMember.getUsername());
        String jwtToken = jwtTokenUtils.generateJwtToken(jwtSecretKey, claims);

        cookieUtils.setCookie(request, response, "token", jwtToken, (int) tokenTtlSeconds, true);
        redisUtils.set("user:" + loginMember.getId() + ":token", jwtToken, tokenTtlSeconds, TimeUnit.SECONDS);

        // 表单里的 returnURL 经过 login() 编码 + 表单提交编码，这里解码一次得到原始地址
        if (StringUtils.hasText(returnURL)) {
            return "redirect:" + URLDecoder.decode(returnURL, "UTF-8");
        }
        return "redirect:" + baseUrl + "/shop/index";
    }

    /** 首页：username 由网关校验 token 后注入请求头 */
    @GetMapping("/index")
    public String index(@RequestHeader Map<String, String> headers, Model model) {
        model.addAttribute("username", headers.get("username"));
        return "index";
    }
}
