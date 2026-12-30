package org.twiglau.shop.productcartweb.exception;

/**
 * 购物车依赖的 Redis 不可用或写入失败时抛出，供控制器转为友好提示，
 * 避免 RedisUtils 吞掉异常后静默展示空购物车。
 */
public class CartServiceUnavailableException extends RuntimeException {

    public CartServiceUnavailableException(String message) {
        super(message);
    }

    public CartServiceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
