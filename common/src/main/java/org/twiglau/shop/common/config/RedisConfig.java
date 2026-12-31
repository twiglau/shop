package org.twiglau.shop.common.config;

import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration;

/**
 * Redis 配置。
 * <p>普通 String / Hash / List 与 Lua 脚本操作统一通过 {@link org.twiglau.shop.common.utils.RedisUtils}
 * 封装，底层只使用 Spring Boot 自动配置的 {@code StringRedisTemplate}（key/value 均 StringRedisSerializer），
 * 不再单独定义 {@code RedisTemplate<Object, Object>}，避免一个工具类同时维护两套模板。</p>
 * <p>注意：下面的两个 CacheManager 是另一套配置（供 {@code @Cacheable} 使用），与 RedisUtils 互不影响。</p>
 */
@Configuration
public class RedisConfig {


    /**
     * 主缓存管理器==>作为主配置
     * @Primary 主缓存管理器
     * <p>默认配置里 entryTtl 为 -1（永不过期），Redis 内存会只增不减</p>
     * @param redisConnectionFactory
     * @return
     */
    @Bean
    @Primary
    public CacheManager cacheManager(RedisConnectionFactory redisConnectionFactory){
        RedisCacheConfiguration cacheConfiguration = RedisCacheConfiguration.defaultCacheConfig()
                .disableCachingNullValues()//禁用缓存null值
                .serializeKeysWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(new GenericJackson2JsonRedisSerializer()));
        return RedisCacheManager.builder(redisConnectionFactory).cacheDefaults(cacheConfiguration).build();
    }

    /**
     * 缓存管理器
     * 允许缓存null值,并设置缓存过期时间为5min
     * @param redisConnectionFactory
     * @return
     */
    @Bean
    public CacheManager cacheManagerTTL(RedisConnectionFactory redisConnectionFactory){
        RedisCacheConfiguration cacheConfiguration = RedisCacheConfiguration.defaultCacheConfig()
                //.disableCachingNullValues()//禁用缓存null值
                .entryTtl(Duration.ofMinutes(5))//设置过期时间为5min
                .serializeKeysWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(new GenericJackson2JsonRedisSerializer()));
        return RedisCacheManager.builder(redisConnectionFactory).cacheDefaults(cacheConfiguration).build();
    }
}
