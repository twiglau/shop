package org.twiglau.shop.common.config;

import feign.Contract;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 用自定义契约替换 Feign 默认契约，使 {@code @FeignClient} 接口可以多接口 / 多级继承。
 *
 * <p>替换原理：Feign 每个客户端子上下文的 {@code FeignClientsConfiguration} 里，
 * {@code Contract} Bean 带 {@code @ConditionalOnMissingBean}，且默认会向父上下文查找，
 * 所以在这里注册一个 {@code Contract} 就能整体替换掉默认实现。</p>
 *
 * <p>使用前提：应用要能扫描到 {@code org.twiglau.shop.common.config} 包，
 * 即 {@code @SpringBootApplication} 的扫描范围要覆盖到 {@code org.twiglau.shop}。</p>
 */
@Configuration
public class FeignContractConfig {

    @Bean
    public Contract feignContract() {
        return new HierarchicalContract();
    }
}
