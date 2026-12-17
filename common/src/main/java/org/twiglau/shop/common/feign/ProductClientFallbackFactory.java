package org.twiglau.shop.common.feign;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * {@link ProductClient} 的熔断降级工厂。
 *
 * <p>当调用 shop-product-provider 失败（超时 / 异常）或熔断器打开时，
 * Feign 会调用本工厂的 {@link #create(Throwable)} 得到一个降级实例，
 * 后续方法调用不再走网络，而是由这里给出的代理对象返回安全默认值。</p>
 *
 * <p>这里用 JDK 动态代理统一兜底，避免为接口里每个方法都手写返回空值：
 * 集合返回空集合、Map 返回空 Map、数值返回 0、对象返回 null，
 * 保证调用方拿到的是"可空但不可崩"的结果，而不是直接抛 500。</p>
 */
@Slf4j
@Component
public class ProductClientFallbackFactory implements FallbackFactory<ProductClient> {

    @Override
    public ProductClient create(Throwable cause) {
        log.warn("[ProductClient] 熔断降级触发，远程调用不可用: {}", cause == null ? "" : cause.getMessage());

        return (ProductClient) Proxy.newProxyInstance(
                ProductClient.class.getClassLoader(),
                new Class<?>[]{ProductClient.class},
                (proxy, method, args) -> defaultValue(method.getReturnType()));
    }

    /**
     * 按返回类型给出安全默认值：集合/Map 空容器，基本类型 0/false，其余 null。
     */
    private Object defaultValue(Class<?> returnType) {
        if (returnType == void.class) {
            return null;
        }
        if (List.class.isAssignableFrom(returnType)) {
            return Collections.emptyList();
        }
        if (Map.class.isAssignableFrom(returnType)) {
            return Collections.emptyMap();
        }
        if (Set.class.isAssignableFrom(returnType)) {
            return Collections.emptySet();
        }
        if (returnType == BigDecimal.class) {
            return BigDecimal.ZERO;
        }
        if (returnType == boolean.class || returnType == Boolean.class) {
            return false;
        }
        if (returnType == int.class || returnType == Integer.class) {
            return 0;
        }
        if (returnType == long.class || returnType == Long.class) {
            return 0L;
        }
        if (returnType == double.class || returnType == Double.class) {
            return 0D;
        }
        if (returnType == float.class || returnType == Float.class) {
            return 0F;
        }
        if (returnType == short.class || returnType == Short.class) {
            return (short) 0;
        }
        if (returnType == byte.class || returnType == Byte.class) {
            return (byte) 0;
        }
        if (returnType == char.class || returnType == Character.class) {
            return '\0';
        }
        return null;
    }
}
