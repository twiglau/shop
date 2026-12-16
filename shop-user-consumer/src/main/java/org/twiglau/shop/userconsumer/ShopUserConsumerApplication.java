package org.twiglau.shop.userconsumer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;

/**
 * 用户服务消费者启动类。
 * <p>Feign 接口定义在 common 模块（org.twiglau.shop.common.feign），
 * 不在本类所在包下，故需显式指定 basePackages。</p>
 * <p>扫描范围必须覆盖 org.twiglau.shop，才能加载 common 里的
 * RedisConfig、FeignContractConfig（自定义 Contract）等配置类。</p>
 */
@SpringBootApplication(scanBasePackages = "org.twiglau.shop")
@EnableDiscoveryClient // 只是标记，可以省略
@EnableFeignClients(basePackages = "org.twiglau.shop.common.feign")
public class ShopUserConsumerApplication {

    public static void main(String[] args) {

        SpringApplication.run(ShopUserConsumerApplication.class, args);
    }
}
