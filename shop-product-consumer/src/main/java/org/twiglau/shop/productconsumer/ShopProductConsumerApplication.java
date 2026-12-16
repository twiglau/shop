package org.twiglau.shop.productconsumer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

@SpringBootApplication(scanBasePackages = "org.twiglau.shop")
@EnableDiscoveryClient // 只是标记，可以省略
@EnableFeignClients(basePackages = "org.twiglau.shop.common.feign")

public class ShopProductConsumerApplication {

    public static void main(String[] args) {
        SpringApplication.run(ShopProductConsumerApplication.class, args);
    }
}
