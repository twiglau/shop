package org.twiglau.shop.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.netflix.eureka.EnableEurekaClient;

/**
 * 网关启动类。
 * <p>注意不要把 org.twiglau.shop.common 中的 MVC/MyBatis 组件扫进来：
 * Spring Cloud Gateway 基于 WebFlux，classpath 中出现 spring-webmvc 会启动失败，
 * 因此本模块独立维护 JWT/Token/Redis 工具，不依赖 shop-common。</p>
 */
@SpringBootApplication
@EnableEurekaClient
public class ShopGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(ShopGatewayApplication.class, args);
    }
}
