package org.twiglau.shop.productcartweb.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.twiglau.shop.productcartweb.interceptor.CartInterceptor;
import org.twiglau.shop.productcartweb.interceptor.SameOriginInterceptor;

/**
 * 注册购物车拦截器：
 * 1. 先做同源校验，非法写请求直接 403，避免进入后续业务逻辑；
 * 2. 再解析 userId / user-key 身份。
 */
@Configuration
public class InterceptorConfig implements WebMvcConfigurer {

    private final SameOriginInterceptor sameOriginInterceptor;
    private final CartInterceptor cartInterceptor;

    public InterceptorConfig(SameOriginInterceptor sameOriginInterceptor, CartInterceptor cartInterceptor) {
        this.sameOriginInterceptor = sameOriginInterceptor;
        this.cartInterceptor = cartInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(sameOriginInterceptor).addPathPatterns("/shop/cart/**");
        registry.addInterceptor(cartInterceptor).addPathPatterns("/shop/cart/**");
    }
}
