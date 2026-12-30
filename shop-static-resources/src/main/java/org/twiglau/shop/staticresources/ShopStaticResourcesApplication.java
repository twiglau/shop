package org.twiglau.shop.staticresources;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.netflix.eureka.EnableEurekaClient;

/**
 * 统一静态资源服务，对应 shop-a 的 shop-static-resources。
 * 所有 css/js/img/index/list/order/pay/trade 静态文件集中在此，由 shop-gateway 统一路由。
 */
@SpringBootApplication
@EnableEurekaClient
public class ShopStaticResourcesApplication {

    public static void main(String[] args) {
        SpringApplication.run(ShopStaticResourcesApplication.class, args);
    }
}
