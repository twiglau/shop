package org.twiglau.shop.authweb;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.twiglau.shop.common.feign.MemberClient;

/**
 * 认证 Web 启动类。
 * <p>只注册 MemberClient 一个 Feign 客户端，避免引入商品/搜索客户端；
 * RedisUtils / RedisConfig 来自 shop-common，由 scanBasePackages 扫描装配。</p>
 */
@SpringBootApplication(scanBasePackages = "org.twiglau.shop")
@EnableDiscoveryClient
@EnableFeignClients(clients = MemberClient.class)
public class ShopAuthWebApplication {

    public static void main(String[] args) {
        SpringApplication.run(ShopAuthWebApplication.class, args);
    }
}
