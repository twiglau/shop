package org.twiglau.shop.productsearchweb;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.twiglau.shop.common.feign.MemberClient;
import org.twiglau.shop.common.feign.ProductCategoryClient;
import org.twiglau.shop.common.feign.SKUClient;

/**
 * 商品搜索/首页 Web 启动类：负责首页分类商品展示与列表筛选。
 * <p>按职责只注册分类、SKU、会员三个 Feign 客户端；登录认证仍归 shop-auth-web，
 * 且不使用聚合了 SKU/SPU 的 ProductClient，避免注入歧义。</p>
 */
@SpringBootApplication(scanBasePackages = "org.twiglau.shop")
@EnableDiscoveryClient
@EnableFeignClients(clients = {ProductCategoryClient.class, SKUClient.class, MemberClient.class})
public class ShopProductSearchWebApplication {

    public static void main(String[] args) {
        SpringApplication.run(ShopProductSearchWebApplication.class, args);
    }
}
