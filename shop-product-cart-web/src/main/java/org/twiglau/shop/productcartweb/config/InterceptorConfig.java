package org.twiglau.shop.productcartweb.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.twiglau.shop.productcartweb.interceptor.CartInterceptor;

/**
 * 注册购物车拦截器：所有 /shop/cart/** 请求都需要先解析 userId / user-key。
 */
@Configuration
public class InterceptorConfig implements WebMvcConfigurer {

    private final CartInterceptor cartInterceptor;

    public InterceptorConfig(CartInterceptor cartInterceptor) {
        this.cartInterceptor = cartInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(cartInterceptor).addPathPatterns("/shop/cart/**");
    }
}
