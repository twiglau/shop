package org.twiglau.shop.productcartweb;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.twiglau.shop.common.feign.SKUClient;

/**
 * 购物车 Web 启动类。
 * <p>扫描 org.twiglau.shop 以加载 common 中的 RedisConfig / RedisUtils；
 * 只注册 SKUClient（不引入 ProductClient，避免多继承接口造成注入歧义）。</p>
 */
@SpringBootApplication(scanBasePackages = "org.twiglau.shop")
@EnableDiscoveryClient
@EnableFeignClients(clients = SKUClient.class)
public class ShopProductCartWebApplication {

    public static void main(String[] args) {
        SpringApplication.run(ShopProductCartWebApplication.class, args);
    }
}
