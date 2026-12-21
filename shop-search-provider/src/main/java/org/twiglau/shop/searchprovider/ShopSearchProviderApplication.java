package org.twiglau.shop.searchprovider;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

@SpringBootApplication(scanBasePackages = "org.twiglau.shop")
@EnableDiscoveryClient
// ⭐ 注意：@EnableAsync 搬到了 shop-sync-consumer 的 Application 上
// search-provider 只有同步查询逻辑，不需要 @Async
public class ShopSearchProviderApplication {
    public static void main(String[] args) {
        SpringApplication.run(ShopSearchProviderApplication.class, args);
    }
}
