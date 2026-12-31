package org.twiglau.shop.common.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Redis 通用工具类：封装 String / Hash / List 操作与脚本执行，底层统一使用 StringRedisTemplate。
 * <p>这是通用工具库，部分方法当前业务暂未使用，保留完整能力，避免后续重复造轮子。方法语义约定：</p>
 * <ul>
 *   <li><b>写操作（副作用型）</b>：{@code set} / {@code hset} / {@code hdel} / {@code lpush} / {@code lrem} /
 *       {@code expire} / {@code del} 返回 {@code void}，失败时内部记录 WARN 日志；</li>
 *   <li><b>查询类</b>：{@code get} / {@code hget} / {@code hvals} / {@code hmget} / {@code listAll} /
 *       {@code exist} / {@code ttl} 返回数据或状态，Redis 异常直接向上抛出，由调用方决定降级；</li>
 *   <li><b>竞争与脚本类</b>：{@code setNX} 返回是否抢锁成功；{@code executeScript} / {@code execLuaScript}
 *       返回脚本结果（KEYS/ARGV 均按字符串序列化，ARGV 必须传 String）；{@code ping} 为轻量探活，异常直接抛出。</li>
 * </ul>
 * <p>如未来某个写操作需要判断是否成功，可另加返回 boolean 的变体（如 {@code trySet}），不要改动现有 {@code void} 语义。</p>
 */
@Component
public class RedisUtils {

    private static final Logger log = LoggerFactory.getLogger(RedisUtils.class);

    private final StringRedisTemplate stringRedisTemplate;

    public RedisUtils(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    // ==================== String ====================

    /**
     * 向 Redis 中存入 String 类型数据；失败只记录日志
     */
    public void set(String key, String value) {
        try {
            stringRedisTemplate.opsForValue().set(key, value);
        } catch (Exception e) {
            log.warn("Redis set 失败, key={}", key, e);
        }
    }

    /**
     * 设置 key/value 并同时设置过期时间；失败只记录日志
     */
    public void set(String key, String value, long timeout, TimeUnit timeUnit) {
        try {
            stringRedisTemplate.opsForValue().set(key, value, timeout, timeUnit);
        } catch (Exception e) {
            log.warn("Redis set 失败, key={}", key, e);
        }
    }

    /**
     * 利用 setnx 特性实现分布式锁：获取锁同时设置过期时间
     *
     * @return setnx 成功返回 true；key 已存在或 Redis 异常返回 false
     */
    public boolean setNX(String key, String value, long timeout, TimeUnit timeUnit) {
        try {
            return Boolean.TRUE.equals(stringRedisTemplate.opsForValue()
                    .setIfAbsent(key, value, timeout, timeUnit));
        } catch (Exception e) {
            log.warn("Redis setNX 失败, key={}", key, e);
            return false;
        }
    }

    /**
     * 根据 key 取出 Redis 中的 String 类型数据；key 不存在返回 null
     */
    public String get(String key) {
        return StringUtils.hasText(key) ? stringRedisTemplate.opsForValue().get(key) : null;
    }

    /**
     * 判断 key 是否存在；Redis 异常直接抛出
     */
    public boolean exist(String key) {
        if (!StringUtils.hasText(key)) {
            return false;
        }
        return Boolean.TRUE.equals(stringRedisTemplate.hasKey(key));
    }

    /**
     * 为某个 key 设置过期时间（秒）；失败只记录日志
     */
    public void expire(String key, long timeout) {
        try {
            stringRedisTemplate.expire(key, timeout, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("Redis expire 失败, key={}", key, e);
        }
    }

    /**
     * 查看 key 的剩余存活时间（秒）：key 不存在返回 -2，未设置过期返回 -1
     */
    public long ttl(String key) {
        // Spring Data 的 core 包标注 @NonNullApi，getExpire 非空，直接返回并自动拆箱即可
        return stringRedisTemplate.getExpire(key, TimeUnit.SECONDS);
    }

    // ==================== Hash ====================

    /**
     * 向 Redis 中存入 Hash 类型数据；失败只记录日志
     */
    public void hset(String key, String field, String value) {
        try {
            stringRedisTemplate.opsForHash().put(key, field, value);
        } catch (Exception e) {
            log.warn("Redis hset 失败, key={}, field={}", key, field, e);
        }
    }

    /**
     * 根据 key 和 field 取出 Hash 中的数据；不存在返回 null，Redis 异常直接抛出
     */
    public String hget(String key, String field) {
        if (!StringUtils.hasText(key)) {
            return null;
        }
        Object value = stringRedisTemplate.opsForHash().get(key, field);
        return value == null ? null : String.valueOf(value);
    }

    /**
     * 根据 Hash 的 key 获取所有 value；Redis 异常直接抛出
     */
    public List<String> hvals(String key) {
        if (!StringUtils.hasText(key)) {
            return null;
        }
        return stringRedisTemplate.opsForHash().values(key).stream()
                .map(String::valueOf)
                .collect(Collectors.toList());
    }

    /**
     * 批量读取 Hash 的多个 field（Redis 的 HMGET 命令）：按 fields 顺序返回对应 value，
     * 不存在的 field 对应 null。一次网络往返替代逐个 hget；Redis 异常直接抛出。
     */
    public List<String> hmget(String key, List<String> fields) {
        if (!StringUtils.hasText(key) || fields == null || fields.isEmpty()) {
            return Collections.emptyList();
        }
        List<Object> rawValues = stringRedisTemplate.opsForHash()
                .multiGet(key, new ArrayList<Object>(fields));
        return rawValues.stream()
                .map(value -> value == null ? null : String.valueOf(value))
                .collect(Collectors.toList());
    }

    /**
     * 根据 Hash 的 key 和 field 删除 value；失败只记录日志
     */
    public void hdel(String key, String field) {
        try {
            stringRedisTemplate.opsForHash().delete(key, field);
        } catch (Exception e) {
            log.warn("Redis hdel 失败, key={}, field={}", key, field, e);
        }
    }

    // ==================== List ====================

    /**
     * 向 List 左侧追加一个元素；失败只记录日志
     */
    public void lpush(String key, String value) {
        try {
            stringRedisTemplate.opsForList().leftPush(key, value);
        } catch (Exception e) {
            log.warn("Redis lpush 失败, key={}, value={}", key, value, e);
        }
    }

    /**
     * 返回 List 中所有 value（新→旧）；Redis 异常直接抛出
     */
    public List<String> listAll(String key) {
        return StringUtils.hasText(key) ? stringRedisTemplate.opsForList().range(key, 0, -1) : null;
    }

    /**
     * 删除 List 中所有等于 value 的元素；失败只记录日志
     */
    public void lrem(String key, String value) {
        try {
            stringRedisTemplate.opsForList().remove(key, 0, value);
        } catch (Exception e) {
            log.warn("Redis lrem 失败, key={}, value={}", key, value, e);
        }
    }

    // ==================== 通用 key ====================

    /**
     * 根据 key 删除对应的数据
     */
    public void del(String key) {
        stringRedisTemplate.delete(key);
    }

    /**
     * 批量根据 key 删除对应的数据
     */
    public void del(String... keys) {
        if (keys == null || keys.length == 0) {
            return;
        }
        stringRedisTemplate.delete(Arrays.asList(keys));
    }

    // ==================== Lua 脚本与探活 ====================

    /**
     * 执行内联 Lua 脚本（字符串脚本），KEYS 与 ARGV 均按 String 序列化，异常直接抛出。
     *
     * @param resultCls 脚本返回值的类型，例如 Long.class
     * @return 脚本返回值，由调用方按业务含义判断
     */
    public <T> T execLuaScript(String script, Class<T> resultCls, List<String> keys, Object... args) {
        return stringRedisTemplate.execute(RedisScript.of(script, resultCls), keys, args);
    }

    /**
     * 执行预编译/外置的 Lua 脚本（如 DefaultRedisScript），KEYS 与 ARGV 均按 String 序列化，
     * 异常直接抛出、不吞，供上层熔断与显式降级使用。
     */
    public <T> T executeScript(RedisScript<T> script, List<String> keys, Object... args) {
        return stringRedisTemplate.execute(script, keys, args);
    }

    /**
     * 轻量探活：发送一次 PING，连接失败/超时会直接抛出异常（不吞）。
     * 与其它吞异常返回 false 的方法区分，上层可据此触发熔断与友好提示。
     */
    public void ping() {
        stringRedisTemplate.execute((RedisCallback<String>) connection -> connection.ping());
    }
}
