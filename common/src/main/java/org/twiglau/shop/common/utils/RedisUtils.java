package org.twiglau.shop.common.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Redis 工具类，封装常用的 String / Hash / List 操作与 Redis 脚本执行。
 * <p>RedisConfig 中 RedisTemplate 的 key/value/hashKey/hashValue 均使用 StringRedisSerializer，
 * 因此 listAll / hvals 等返回集合的方法可直接声明为 {@code List<String>}，避免原始类型警告。</p>
 */
@Component
public class RedisUtils {

    private static final Logger log = LoggerFactory.getLogger(RedisUtils.class);

    private final RedisTemplate<Object, Object> redisTemplate;
    private final StringRedisTemplate stringRedisTemplate;

    public RedisUtils(RedisTemplate<Object, Object> redisTemplate,
                      StringRedisTemplate stringRedisTemplate) {
        this.redisTemplate = redisTemplate;
        this.stringRedisTemplate = stringRedisTemplate;
    }

    /**
     * 向 Redis 中存入 String 类型数据
     */
    public boolean set(String key, Object value) {
        try {
            redisTemplate.opsForValue().set(key, value);
            return true;
        } catch (Exception e) {
            log.warn("Redis set 失败, key={}", key, e);
            return false;
        }
    }

    /**
     * 设置 key/value 的同时设置过期时间
     */
    public boolean set(String key, Object value, long timeout, TimeUnit timeUnit) {
        try {
            redisTemplate.opsForValue().set(key, value, timeout, timeUnit);
            return true;
        } catch (Exception e) {
            log.warn("Redis set 失败, key={}", key, e);
            return false;
        }
    }

    /**
     * 利用 setnx 特性实现分布式锁：获取锁同时设置过期时间
     *
     * @return setnx 成功返回 true；key 已存在返回 false
     */
    public boolean setNX(String key, Object value, long timeout, TimeUnit timeUnit) {
        try {
            return Boolean.TRUE.equals(redisTemplate.opsForValue()
                    .setIfAbsent(key, value, timeout, timeUnit));
        } catch (Exception e) {
            log.warn("Redis setNX 失败, key={}", key, e);
            return false;
        }
    }

    /**
     * 执行 Lua 脚本
     *
     * @param resultCls 脚本返回值的类型，例如 Long.class
     */
    public <T> T execLuaScript(String script, Class<T> resultCls, List<Object> keys, Object... args) {
        return redisTemplate.execute(RedisScript.of(script, resultCls), keys, args);
    }

    /**
     * 根据 key 取出 Redis 中的 String 类型数据
     */
    public Object get(String key) {
        return StringUtils.hasText(key) ? redisTemplate.opsForValue().get(key) : null;
    }

    /**
     * 向 Redis 中存入 Hash 类型数据
     */
    public boolean hset(String key, Object field, Object value) {
        try {
            redisTemplate.opsForHash().put(key, field, value);
            return true;
        } catch (Exception e) {
            log.warn("Redis hset 失败, key={}, field={}", key, field, e);
            return false;
        }
    }

    /**
     * 根据 key 和 field 取出 Hash 中的数据
     */
    public Object hget(String key, Object field) {
        return StringUtils.hasText(key) ? redisTemplate.opsForHash().get(key, field) : null;
    }

    /**
     * 根据 Hash 的 key 获取所有 value
     */
    public List<String> hvals(String key) {
        if (!StringUtils.hasText(key)) {
            return null;
        }
        List<Object> values = stringRedisTemplate.opsForHash().values(key);
        return values == null ? null : values.stream().map(String::valueOf).collect(Collectors.toList());
    }

    /**
     * 根据 Hash 的 key 和 field 删除 value
     */
    public boolean hdel(String key, Object field) {
        try {
            redisTemplate.opsForHash().delete(key, field);
            return true;
        } catch (Exception e) {
            log.warn("Redis hdel 失败, key={}, field={}", key, field, e);
            return false;
        }
    }

    /**
     * 操作 Redis 的 List 数据类型：向左侧追加
     */
    public boolean lpush(String key, Object value) {
        try {
            redisTemplate.opsForList().leftPush(key, value);
            return true;
        } catch (Exception e) {
            log.warn("Redis lpush 失败, key={}, value={}", key, value, e);
            return false;
        }
    }

    /**
     * 操作 Redis 的 List 数据类型：返回 List 中所有 value
     */
    public List<String> listAll(String key) {
        return StringUtils.hasText(key) ? stringRedisTemplate.opsForList().range(key, 0, -1) : null;
    }

    /**
     * 操作 Redis 的 List 数据类型：删除已有 value
     */
    public Long lrem(String key, Object value) {
        return redisTemplate.opsForList().remove(key, 0, value);
    }

    /**
     * 根据 key 删除对应的数据
     */
    public void del(String key) {
        redisTemplate.delete(key);
    }

    /**
     * 批量根据 key 删除对应的数据
     */
    public void del(String... keys) {
        stringRedisTemplate.delete(Arrays.asList(keys));
    }

    /**
     * 判断 key 是否存在
     */
    public boolean exist(String key) {
        try {
            return redisTemplate.hasKey(key);
        } catch (Exception e) {
            log.warn("Redis exist 失败, key={}", key, e);
            return false;
        }
    }

    /**
     * 为某个 key 设置过期时间（秒）
     */
    public boolean expire(String key, long timeout) {
        try {
            return redisTemplate.expire(key, timeout, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("Redis expire 失败, key={}", key, e);
            return false;
        }
    }

    /**
     * 查看 key 的剩余存活时间（秒）
     */
    public long ttl(String key) {
        return redisTemplate.getExpire(key, TimeUnit.SECONDS);
    }
}
