package org.twiglau.shop.productprovider;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

// 扫描 org.twiglau.shop，才能加载 common 模块中的 RedisUtils / RedisConfig 等组件
@SpringBootApplication(scanBasePackages = "org.twiglau.shop")
@EnableDiscoveryClient
@MapperScan("org.twiglau.shop.common.mapper")
@EnableCaching
public class ShopProductProviderApplication {
    public static void main(String[] args) {
        SpringApplication.run(ShopProductProviderApplication.class, args);
    }
}
