package org.twiglau.shop.syncconsumer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Canal → Elasticsearch 同步消费者。
 *
 * <p>职责边界（和 shop-search-provider 严格分离）：
 *   shop-search-provider：HTTP 入站 → 查 ES（纯读）
 *   shop-sync-consumer：  Canal binlog 入站 → 写 ES（纯写）
 *
 * <p>为什么独立成模块？
 *   故障隔离：Canal Server 连不上 → sync-consumer 挂了，但 shop-search-provider 正常对外提供搜索 API。
 */
@SpringBootApplication(scanBasePackages = "org.twiglau.shop")
@EnableDiscoveryClient
@EnableAsync   // 启用 @Async，CanalSkuSyncConsumer 的 pollLoopAsync 要走 ThreadPoolTaskExecutor
public class ShopSyncConsumerApplication {
    public static void main(String[] args) {
        SpringApplication.run(ShopSyncConsumerApplication.class, args);
    }
}
