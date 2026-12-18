package org.twiglau.shop.searchprovider;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

@SpringBootApplication(scanBasePackages = "org.twiglau.shop")
@EnableDiscoveryClient
public class ShopSearchProviderApplication {
    public static void main(String[] args) {
        SpringApplication.run(ShopSearchProviderApplication.class, args);
    }
}
