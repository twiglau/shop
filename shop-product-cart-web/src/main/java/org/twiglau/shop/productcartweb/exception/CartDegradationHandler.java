package org.twiglau.shop.productcartweb.exception;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.twiglau.shop.productcartweb.controller.ProductCartController;

import javax.servlet.http.HttpServletRequest;
import java.util.Collections;

/**
 * 购物车降级处理器：Redis 不可用或熔断 OPEN 时统一返回友好提示。
 * <p>降级响应集中在此类，ProductCartServiceImpl 只需通过 @CircuitBreaker 接入熔断，
 * 不再为每个方法重复声明 fallbackMethod。</p>
 */
@ControllerAdvice(assignableTypes = ProductCartController.class)
public class CartDegradationHandler {

    private static final Logger log = LoggerFactory.getLogger(CartDegradationHandler.class);
    private static final String MESSAGE = "购物车服务暂时不可用，请稍后重试";

    @Value("${shop.web.base-url}")
    private String baseUrl;

    @ExceptionHandler({CartServiceUnavailableException.class, CallNotPermittedException.class})
    public Object handle(Exception e, HttpServletRequest request, Model model) {
        log.warn("购物车服务降级: uri={}, reason={}", request.getRequestURI(), e.toString());

        // Feign 调用方需要明确知道失败，不能把空列表当成「没有勾选商品」。
        // 这里必须直接返回 ResponseEntity：在 @ExceptionHandler 内部抛 ResponseStatusException
        // 会被 Spring 视为「异常处理器失败」而返回 500，不会交给 ResponseStatusExceptionResolver。
        if (request.getRequestURI().endsWith("/getCheckedCartItems")) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(MESSAGE);
        }
        // 数量步进器 AJAX 调用返回 JSON 503，前端 $.getJSON 走 fail 提示
        if (request.getRequestURI().endsWith("/changeNumberAjax")) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Collections.singletonMap("message", MESSAGE));
        }

        model.addAttribute("errorMsg", MESSAGE);
        model.addAttribute("baseUrl", baseUrl);
        return "error";
    }

    /**
     * 参数或业务校验失败：AJAX/结算接口返回 JSON 400，页面请求回购物车首页。
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public Object handleIllegalArgument(IllegalArgumentException e, HttpServletRequest request) {
        log.warn("购物车请求校验失败: uri={}, reason={}", request.getRequestURI(), e.getMessage());
        if (request.getRequestURI().endsWith("/changeNumberAjax")
                || request.getRequestURI().endsWith("/getCheckedCartItems")) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Collections.singletonMap("message", e.getMessage()));
        }
        return "redirect:" + baseUrl + "/shop/cart/index";
    }
}
