package org.twiglau.shop.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.lang.NonNull;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 全局跨域配置类
 */
@Configuration
public class GlobalCorsConfig {

    @Bean
    public WebMvcConfigurer corsConfigurer() {

        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(@NonNull CorsRegistry registry) {
                registry.addMapping("/**") // 对哪些路径进行跨域访问
                        // Spring 5.3 起 allowedOrigins("*") 不能与 allowCredentials(true) 同用，
                        // 否则启动报 IllegalArgumentException，改用 allowedOriginPatterns
                        .allowedOriginPatterns("*") // 开放哪些 ip、端口、域名
                        .allowCredentials(true) // 是否允许发送 cookie
                        .allowedMethods("GET", "POST", "PUT", "DELETE"); // 允许哪些请求方式
            }
        };

    }
}
