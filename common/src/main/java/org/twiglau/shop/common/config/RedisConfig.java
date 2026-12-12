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
 * <p>默认模板的 key/value 都用 JDK 序列化，在 redis-cli 里看到的是乱码，故改用：
 * key 走 String，value 走 JSON，既便于排查也便于跨语言读取。</p>
 */
@Configuration
public class RedisConfig {

    @Bean
    public RedisTemplate<Object, Object> redisTemplate(RedisConnectionFactory connectionFactory) {
        RedisTemplate<Object, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);

        StringRedisSerializer keySerializer = new StringRedisSerializer();
        GenericJackson2JsonRedisSerializer valueSerializer = new GenericJackson2JsonRedisSerializer();

        template.setKeySerializer(keySerializer);
        template.setHashKeySerializer(keySerializer);
        template.setValueSerializer(valueSerializer);
        template.setHashValueSerializer(valueSerializer);

        // 兜底序列化器：避免个别操作（如 opsForHyperLogLog、execute 回调）回退到 JDK 序列化
        template.setDefaultSerializer(valueSerializer);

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
