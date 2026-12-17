package org.twiglau.shop.userprovider;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * 用户服务提供者启动类。
 * <p>扫描 common 模块中的 mapper 接口，并向 Eureka 注册自身。</p>
 */
@SpringBootApplication(scanBasePackages = "org.twiglau.shop")
@EnableDiscoveryClient
@MapperScan("org.twiglau.shop.common.mapper")
public class ShopUserProviderApplication {

    public static void main(String[] args) {
        SpringApplication.run(ShopUserProviderApplication.class, args);
    }
}
