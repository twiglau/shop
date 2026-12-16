# Lua 原子释放锁脚本说明

> 对应代码：`SKUServiceImpl.findBySkuInfoId` 的 `finally` 块中调用 `redisUtils.execLuaScript(...)`。
> 本文解释这段脚本做了什么、参数从哪来、为什么必须用脚本而不是 Java 里分两步执行。

---

## 1. 脚本做了什么

作用只有一句：**确认锁还是自己持有的，才删除它**。

```lua
if redis.call('get',KEYS[1])==ARGV[1] then   -- 读锁当前值，与自己的标识比较
    return redis.call('del',KEYS[1])          -- 相等：删锁，返回 1（删除成功）
else
    return 0                                  -- 不等：什么都不做，返回 0
end
```

逐句拆解：

| 语句 | 含义 |
| --- | --- |
| `redis.call('get',KEYS[1])` | 读取锁 key 当前的值 |
| `== ARGV[1]` | 与该线程写入的唯一标识（UUID）比较 |
| `return redis.call('del',KEYS[1])` | 相等说明锁是自己的，删除并返回 1 |
| `return 0` | 不等说明锁已易主，不删除，返回 0 |

**返回值**：1 表示删除成功，0 表示没删（锁不是自己的，或已不存在）。调用处用 `Long.class` 声明返回类型，但当前代码没有接收这个返回值。

---

## 2. 参数从哪来

Redis Lua 的约定：**key 放到 `KEYS` 数组，普通参数放到 `ARGV` 数组**，下标从 1 开始。

Java 调用处：

```java
redisUtils.execLuaScript(
        "if redis.call('get',KEYS[1])==ARGV[1] then return redis.call('del',KEYS[1]) else return 0 end",
        Long.class,
        Collections.<Object>singletonList(lockKey),
        currentThreadLock);
```

| 脚本参数 | 调用处传入 | 实际值（skuId=1 为例） |
| --- | --- | --- |
| `KEYS[1]` | `Collections.<Object>singletonList(lockKey)` | `"sku:1:lock"` |
| `ARGV[1]` | `currentThreadLock` | 本次线程生成的 UUID 字符串 |
| `Long.class` | 第二个参数 | 声明脚本返回值为 Java `Long` |

`RedisUtils.execLuaScript` 的实现就是把这三个参数原样交给 `RedisTemplate.execute(RedisScript, keys, args)`：

```java
public Object execLuaScript(String script, Class<?> resultCls, List<Object> keys, Object... args) {
    return redisTemplate.execute(RedisScript.of(script, resultCls), keys, args);
}
```

注意 `keys` 参数是 `List<Object>`，所以要写 `Collections.<Object>singletonList(...)` 显式指定泛型，避免 `List<String>` 传不进去。

---

## 3. 为什么必须用脚本，不能在 Java 里分两步

如果拆成「先 `get` 判断，再 `del`」两条命令，中间可能发生线程切换，导致误删别人的锁：

1. 线程 A 持锁查库，耗时超过 5 秒 → 锁自动过期；
2. 线程 B 抢到锁，把自己生成的 UUID 写进去；
3. A 查完库，此时才执行 `del` → **删掉的是 B 的锁**；
4. B 的互斥保护失效，线程 C 又能进来，缓存击穿防护形同虚设。

Lua 脚本在 Redis 内部单线程一次执行完，判断和删除之间不会被插入任何命令，因此不存在这个竞态窗口。再配合锁 value 用 UUID（每个线程唯一），就保证了只会删自己的锁。

这就是「判断 + 删除合成一个原子操作」的含义——不是简单地把两行代码写在一起，而是让 Redis 把它们当一条命令执行。

---

## 4. 本项目中的调用位置

这段代码放在 `findBySkuInfoId` 的 `finally` 块中：

```java
try {
    SkuInfo skuInfo = skuInfoMapper.selectByPrimaryKey(skuInfoId.longValue());
    // ...查子表、回填缓存
    return skuInfo;
} finally {
    redisUtils.execLuaScript(...);   // 无论成功、查不到、还是抛异常，都释放锁
}
```

- `finally` 保证查库成功、查不到（缓存 `"null"`）、中途抛异常三条路径都会释放锁。
- 这是相对 shop-a 原代码的一处调整：原代码在方法末尾释放锁，中途异常会漏掉，只能等 5 秒自动过期；放到 `finally` 后立即释放。

---

## 5. 相关配套机制

| 机制 | 做法 | 作用 |
| --- | --- | --- |
| 锁 value 用 UUID | `UUID.randomUUID().toString()` | 每个线程唯一，删除时才能判断是不是自己的锁 |
| 锁带过期时间 | `setNX(..., 5, TimeUnit.SECONDS)` | 线程崩溃也不会永久占锁（防死锁） |
| value 用 String 序列化 | `RedisConfig` 中 RedisTemplate 全用 `StringRedisSerializer` | 写入锁和 Lua 比较的编码一致，`GET` 结果能直接和 `ARGV[1]` 相等 |

> 实测验证：请求结束后 `exists sku:{id}:lock` 立即为 0，说明锁被脚本成功删除，而不是等 5 秒自动过期。
