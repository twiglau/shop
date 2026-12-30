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
import java.util.HashMap;
import java.util.Map;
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
    public String login(String returnURL, Model model) {
        // Spring 已对 query 参数解码一次，这里原样放入隐藏域（Thymeleaf 自动 HTML 转义）
        model.addAttribute("returnURL", returnURL);
        return "login";
    }

    /** 登录提交：校验用户名密码，成功后写 token 并回跳；失败带回错误提示与已填用户名 */
    @PostMapping("/auth")
    public String auth(Member member, String returnURL, Model model,
                       HttpServletRequest request, HttpServletResponse response) {
        if (!StringUtils.hasText(member.getUsername()) || !StringUtils.hasText(member.getPassword())) {
            model.addAttribute("errorMsg", "请输入账户名和密码");
            model.addAttribute("username", member.getUsername());
            // 失败时原样回填，保证重试成功后回跳地址不变
            model.addAttribute("returnURL", returnURL);
            return "login";
        }

        Member loginMember = memberClient.findByUsernameAndPwd(member);
        if (loginMember == null) {
            model.addAttribute("errorMsg", "用户名或密码错误");
            model.addAttribute("username", member.getUsername());
            // 失败时原样回填，保证重试成功后回跳地址不变
            model.addAttribute("returnURL", returnURL);
            return "login";
        }

        Map<String, Object> claims = new HashMap<>();
        claims.put("id", loginMember.getId());
        claims.put("username", loginMember.getUsername());
        String jwtToken = jwtTokenUtils.generateJwtToken(jwtSecretKey, claims);

        cookieUtils.setCookie(request, response, "token", jwtToken, (int) tokenTtlSeconds, true);
        redisUtils.set("user:" + loginMember.getId() + ":token", jwtToken, tokenTtlSeconds, TimeUnit.SECONDS);

        // 表单提交后 Spring 已解码一次，这里直接回跳原始地址
        if (StringUtils.hasText(returnURL)) {
            return "redirect:" + returnURL;
        }
        return "redirect:" + baseUrl + "/shop/index";
    }

    /** 退出登录：清 cookie 与 Redis token，回到首页未登录态 */
    @GetMapping("/logout")
    public String logout(@RequestHeader(value = "userId", required = false) String userId,
                         HttpServletRequest request, HttpServletResponse response) {
        if (StringUtils.hasText(userId)) {
            try {
                redisUtils.del("user:" + Long.valueOf(userId) + ":token");
            } catch (Exception ignored) {
                // userId 非法或 Redis 异常时仍继续清理浏览器 cookie
            }
        }
        cookieUtils.removeCookie(request, response, "token");
        return "redirect:" + baseUrl + "/shop/index";
    }
}
