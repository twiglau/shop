package org.twiglau.shop.productdetailweb;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.twiglau.shop.common.feign.SKUClient;
import org.twiglau.shop.common.feign.SPUClient;

/**
 * 商品详情前端 Web 启动类。
 * <p>Feign 接口定义在 common 模块（org.twiglau.shop.common.feign），
 * 不在本类所在包下，需显式指定扫描范围。</p>
 * <p>这里用 {@code clients} 显式只注册详情页用到的 SKUClient / SPUClient
 * （clients 非空时 FeignClientsRegistrar 不再扫描 basePackages），
 * 避免把继承了二者的 ProductClient 也注册成 Bean，导致按类型注入出现多个候选 Bean。</p>
 * <p>扫描范围必须覆盖 org.twiglau.shop，才能加载 common 里的
 * GlobalCorsConfig、FeignContractConfig 等配置类。</p>
 */
@SpringBootApplication(scanBasePackages = "org.twiglau.shop")
@EnableDiscoveryClient
@EnableFeignClients(clients = {SKUClient.class, SPUClient.class})
public class ShopProductDetailWebApplication {

    public static void main(String[] args) {
        SpringApplication.run(ShopProductDetailWebApplication.class, args);
    }
}
