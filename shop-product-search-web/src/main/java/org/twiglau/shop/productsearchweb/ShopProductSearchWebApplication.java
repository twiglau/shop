package org.twiglau.shop.productsearchweb;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 商品搜索前端 Web 启动类。
 * <p>Feign 接口定义在 common 模块（org.twiglau.shop.common.feign），
 * 不在本类所在包下，需显式指定 basePackages。</p>
 * <p>扫描范围必须覆盖 org.twiglau.shop，才能加载 common 里的
 * GlobalCorsConfig、FeignContractConfig 等配置类。</p>
 */
@SpringBootApplication(scanBasePackages = "org.twiglau.shop")
@EnableDiscoveryClient
@EnableFeignClients(basePackages = "org.twiglau.shop.common.feign")
public class ShopProductSearchWebApplication {

    public static void main(String[] args) {
        SpringApplication.run(ShopProductSearchWebApplication.class, args);
    }
}
