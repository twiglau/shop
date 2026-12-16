package org.twiglau.shop.common.config;

import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration;

/**
 * Redis 配置。
 * <p>Spring Boot 自动配置里 {@code @ConditionalOnMissingBean(name = "redisTemplate")}，
 * 只要容器中存在名为 redisTemplate 的 Bean，就会使用它而不再创建默认的（JDK 序列化）模板。</p>
 * <p>RedisTemplate 的 key / value / hashKey / hashValue 全部用 StringRedisSerializer，与 shop-a 保持一致：
 * 存进去的 JSON 字符串原样保存，redis-cli 里可直接读到，缓存逻辑用 Gson 自行序列化/反序列化。</p>
 * 注意：下面的两个 CacheManager 是另一套配置（供 {@code @Cacheable} 使用），与 RedisTemplate 互不影响。
 */
@Configuration
public class RedisConfig {

    @Bean
    public RedisTemplate<Object, Object> redisTemplate(RedisConnectionFactory connectionFactory) {
        RedisTemplate<Object, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);

        // 与 shop-a 一致：key / value / hashKey / hashValue 全部用 String 序列化
        StringRedisSerializer serializer = new StringRedisSerializer();
        template.setKeySerializer(serializer);
        template.setValueSerializer(serializer);
        template.setHashKeySerializer(serializer);
        template.setHashValueSerializer(serializer);

        return template;
    }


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
