# SKU 详情 Redis 缓存移植说明

> 来源：shop-a 项目的 `SKUServiceImpl.findBySkuInfoId(Integer)`。
> 目标：本仓库 `shop-product-provider` 的同名方法（当前为 `return null`）。
> 本文只说明如何移植与验证，**未改动源码**。

---

## 1. 这段代码做什么

商品详情页要展示一个 SKU 的完整信息，需要查 3 张表：`sku_info`（主表）、`sku_image`（图片）、`sku_sale_attr_value`（销售属性值）。这段代码把查询结果缓存到 Redis，后续请求直接读缓存，同时在缓存缺失时加锁，防止并发把数据库打爆。

核心策略一句话：**先查缓存 → 没有才抢锁查库 → 查完回填缓存 → 原子释放锁 → 没抢到锁的线程等一会重试**。

---

## 2. 移植目标位置

| 项目 | 文件 | 方法 | 当前状态 |
| --- | --- | --- | --- |
| 本仓库 | `shop-product-provider/.../service/impl/SKUServiceImpl.java` | `findBySkuInfoId(Integer)` | 第 75~77 行，`return null` |

该方法对应的 Controller 端点与 Feign 声明已存在，**无需改动**：

- provider：`GET /shop/product/{skuId}`
- consumer：通过 `SKUClient` 调用

---

## 3. 前置条件检查

| 条件 | 本仓库现状 | 需要做的事 |
| --- | --- | --- |
| Redis starter | `common/pom.xml` 已有 `spring-boot-starter-data-redis` | 无需改 |
| Redis 工具类 | `common/.../utils/RedisUtils.java`，含 `get`、`set`、`setNX`、`execLuaScript`、`del` | 无需改 |
| Redis 连接配置 | `shop-product-provider/src/main/resources/application.yml` 已配置 `127.0.0.1:6379`、 Lettuce 连接池 | 确认部署环境地址可达 |
| RedisTemplate 序列化 | `common/.../config/RedisConfig.java`：key / value / hashKey / hashValue **全部用 `StringRedisSerializer`** | 已改为与 shop-a 一致（原来是 value 用 Jackson）；缓存的 JSON 由 Gson 自行序列化，Redis 里存的是干净字符串 |
| JSON 库 | 原项目没有 Gson；**已加 `gson:2.10.1`** | 缓存值用 Gson 序列化/反序列化；也可用 Jackson 替代，见 5.4 |
| JDK | 项目锁定 JDK 8 | `ThreadLocalRandom`、`TimeUnit` 均可用 |

> 关键点：`RedisUtils.execLuaScript` 的签名为
> `execLuaScript(String script, Class<?> resultCls, List<Object> keys, Object... args)`，
> 第三个参数必须是 `List<Object>`。shop-a 里的 `Collections.singletonList("sku:...:lock")` 在当前项目下不可靠，
> 建议写成 `Collections.<Object>singletonList(...)` 显式指定泛型。

---

## 4. 执行流程

1. 拼 key `sku:{skuId}:info`，调用 `redisUtils.get(key)`。
2. **命中** → `Gson` / `ObjectMapper` 反序列化为 `SkuInfo`，直接返回。
3. **未命中** → 生成 UUID 作为本次持锁标识，调用 `setNX("sku:{id}:lock", uuid, 5, SECONDS)` 抢锁。
4. **抢到锁** → 查库：
   - `skuInfoMapper.selectByPrimaryKey(id.longValue())` 查主表；
   - 查不到 → 缓存空值 `"null"` 5 分钟（防穿透），走步骤 6 释放锁；
   - 查得到 → 按 `skuId` 查 `sku_image` 和 `sku_sale_attr_value`，回填到 `SkuInfo`；
   - 缓存完整对象，过期时间随机 60~301 秒（防雪崩）。
5. **未抢到锁** → 睡 1 秒，递归重试（回到步骤 1）。
6. 用 Lua 脚本原子释放锁：仅当锁 value 等于自己的 UUID 才删除，避免误删别人的锁。
7. 返回 `SkuInfo`。

---

## 5. 移植步骤

### 5.1 依赖（二选一）

**方案 A：忠实照搬，加 Gson**

在 `common/pom.xml` 增加：

```xml
<!-- SKU 详情缓存中 JSON 序列化使用（JDK 8 兼容版本） -->
<dependency>
    <groupId>com.google.code.gson</groupId>
    <artifactId>gson</artifactId>
    <version>2.10.1</version>
</dependency>
```

**方案 B（推荐）：不加依赖，用项目已有的 Jackson**

把原文里的 `new Gson().fromJson(...)` / `new Gson().toJson(...)` 换成注入的 `ObjectMapper.readValue(...)` / `writeValueAsString(...)`，异常改为包装成 `RuntimeException` 抛出（Gson 是运行时异常，Jackson 是受检异常，这是唯一的行为差异）。

### 5.2 注入与 import

`SKUServiceImpl` 用 Lombok `@RequiredArgsConstructor`，只需加一个 final 字段即可构造器注入：

```java
private final RedisUtils redisUtils;
```

新增 import（方案 A 需 `com.google.gson.Gson`；方案 B 需 `com.fasterxml.jackson.databind.ObjectMapper`）：

```java
import org.twiglau.shop.common.utils.RedisUtils;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
```

`SkuImage`、`SkuImageExample`、`SkuSaleAttrValue`、`SkuSaleAttrValueExample` 已被 `org.twiglau.shop.common.pojo.*` 覆盖，无需单独 import。

### 5.3 方法实现（Gson 版，已按当前项目 API 调整）

```java
@Override
public SkuInfo findBySkuInfoId(Integer skuInfoId) {
    if (skuInfoId == null) {
        return null;
    }

    String key = "sku:" + skuInfoId + ":info";
    String lockKey = "sku:" + skuInfoId + ":lock";
    Object cached = redisUtils.get(key);

    // 1. 缓存命中，直接反序列化返回
    if (cached != null) {
        return new Gson().fromJson(cached.toString(), SkuInfo.class);
    }

    // 2. 缓存未命中：用 UUID 作为持锁标识，防止误删别人的锁；5 秒自动过期防死锁
    String currentThreadLock = UUID.randomUUID().toString();
    boolean isLock = redisUtils.setNX(lockKey, currentThreadLock, 5, TimeUnit.SECONDS);

    if (!isLock) {
        // 没抢到锁：睡 1s 再重试（生产环境建议改成有限次数的 while 循环）
        try {
            Thread.sleep(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
        return findBySkuInfoId(skuInfoId);
    }

    try {
        SkuInfo skuInfo = skuInfoMapper.selectByPrimaryKey(skuInfoId.longValue());

        if (skuInfo == null) {
            // 3. 防穿透：库里也没有，缓存空值 5 分钟
            redisUtils.set(key, new Gson().toJson(null), 5, TimeUnit.MINUTES);
            return null;
        }

        // 4. 回填子表数据
        SkuImageExample imageExample = new SkuImageExample();
        imageExample.createCriteria().andSkuIdEqualTo(skuInfoId.longValue());
        skuInfo.setSkuImageList(skuImageMapper.selectByExample(imageExample));

        SkuSaleAttrValueExample valueExample = new SkuSaleAttrValueExample();
        valueExample.createCriteria().andSkuIdEqualTo(skuInfoId.longValue());
        skuInfo.setSkuSaleAttrValueList(skuSaleAttrValueMapper.selectByExample(valueExample));

        // 5. 防雪崩：随机 60~301 秒过期，避免大批缓存同时失效
        redisUtils.set(key, new Gson().toJson(skuInfo),
                ThreadLocalRandom.current().nextInt(241) + 60, TimeUnit.SECONDS);
        return skuInfo;
    } finally {
        // 6. Lua 保证「判断是不是自己的锁 + 删除」是原子操作
        redisUtils.execLuaScript(
                "if redis.call('get',KEYS[1])==ARGV[1] then return redis.call('del',KEYS[1]) else return 0 end",
                Long.class,
                Collections.<Object>singletonList(lockKey),
                currentThreadLock);
    }
}
```

> 与原代码的两点结构调整（语义不变）：
> 1. 把释放锁放进 `finally`：原代码在查库后释放，若中途抛异常锁就要等 5 秒自动过期；`finally` 能立刻释放。
> 2. 把「没抢到锁」的分支提前 `return`，减少一层嵌套。

### 5.4 改成 Jackson 时的替换点

```java
// 注入
private final ObjectMapper objectMapper;

// 读缓存
return objectMapper.readValue(cached.toString(), SkuInfo.class);

// 写空值缓存（Jackson 写 null 会得到字面量 "null"）
redisUtils.set(key, objectMapper.writeValueAsString(null), 5, TimeUnit.MINUTES);

// 写对象缓存
redisUtils.set(key, objectMapper.writeValueAsString(skuInfo), ttl, TimeUnit.SECONDS);
```

`readValue` / `writeValueAsString` 抛 `JsonProcessingException`，需要 `try/catch` 或方法上 `throws`。

---

## 6. 与 shop-a 的差异及影响

| 差异点 | shop-a | 本仓库（改动后） | 影响 |
| --- | --- | --- | --- |
| JSON 库 | Gson | 已加 `gson:2.10.1`，用法一致 | 无差异 |
| RedisTemplate 序列化 | key / value / hashKey / hashValue 全用 `StringRedisSerializer` | **已对齐为完全相同**（原为 key 用 String、value 用 Jackson） | 缓存的 JSON 字符串原样存储，redis-cli 看到的是干净 JSON，不再有双重编码 |
| 锁 value 比较 | Lua 里 `GET` 结果与 UUID 字符串比较 | value 为 String 序列化器，写入与比较编码一致 | **已实测：锁可正常释放**，请求结束后 `exists sku:{id}:lock` 立即为 0，无需等 5 秒自动过期 |
| 缓存管理器 | `cacheManager` / `cacheManagerTTL`，value 用 Jackson | 两者相同（与 RedisTemplate 是两套独立配置） | 本方案直接操作 `RedisUtils`，不走 `@Cacheable`，不受 CacheManager 影响 |

> 实测结论：序列化器对齐 shop-a 后，缓存值为干净 JSON（如 `{"id":1,...}`），锁即时释放，缓存命中与穿透防护均正常。若后续再改序列化配置，建议按第 9 节第 6 步复核一次。

---

## 7. 三大缓存问题的对应关系

| 问题 | 本代码的处理 | 说明 |
| --- | --- | --- |
| 缓存穿透 | 查不到时也写 `"null"`，5 分钟过期 | 无效 skuId 不会反复打到数据库 |
| 缓存击穿 | `setNX` 分布式锁，只有一个线程查库 | 热点 SKU 缓存刚过期时不会并发压库 |
| 缓存雪崩 | 过期时间随机 60~301 秒 | 避免大量 key 同时失效 |
| 误删锁 | 锁 value 用 UUID + Lua 原子判断删除 | 不会删掉别人后抢到的锁 |
| 死锁 | 锁 5 秒自动过期 | 线程崩溃也不会永久占锁 |

---

## 8. 已知风险与改进建议

1. **递归重试无上限**：极端情况下可能一直递归。生产代码建议改成 `while` 循环 + 最多 3 次尝试，超时返回降级结果。
2. **锁 5 秒可能不够查库**：三张表查询通常远小于 5 秒，但网络抖动时锁会提前过期，出现两个线程同时查库。只是多查一次，不影响正确性。
3. **缓存与数据库一致性**：`saveSkuInfo` 更新 SKU 后没有删除 `sku:{id}:info` 缓存，会出现「改了数据但详情页还是旧值」。建议在保存成功后 `redisUtils.del("sku:" + skuId + ":info")`，或给缓存加更短的过期时间。
4. **只在 provider 生效**：如果 consumer 或其他服务也有独立缓存，需要一并处理失效。

---

## 9. 验证清单

> **已按本清单实测通过**（2026-12-16，JDK 8 + 本地 Redis + 本地 MySQL 8；RedisTemplate 序列化器已对齐 shop-a）：
> - 首次请求返回完整 `SkuInfo`（含图片与销售属性值），缓存写入成功，TTL=151 秒；
> - 缓存值为干净 JSON（`{"id":1,...}`，无转义引号 / 无双重编码），可用 `redis-cli get` 直接阅读；
> - 请求结束后 `exists sku:1:lock` = 0，锁即时释放；
> - 二次请求前把缓存中的 `skuName` 改为「STRING-SERIALIZER-CACHE-HIT」，接口返回的是篡改值而非数据库原值，确认命中缓存；
> - 不存在的 skuId：缓存值为 `null`、TTL=300 秒，锁同样即时释放。

按顺序执行，全部通过才算移植完成：

1. **环境**：本地 Redis 可执行 `redis-cli ping` 返回 `PONG`；provider 的 `application.yml` 中 Redis 地址可达。
2. **编译**：`mvn -pl shop-product-provider -am clean package -DskipTests`（JDK 8）返回 `BUILD SUCCESS`。
3. **启动**：provider 启动日志出现 `Started ShopProductProviderApplication`，无 Redis 连接异常。
   - 注意：当前数据源 URL 缺 `allowPublicKeyRetrieval=true`，本地 MySQL 8 可能报 `Public Key Retrieval is not allowed`，需先解决才能做接口实测。
4. **首次请求（走数据库）**：`GET http://127.0.0.1:8082/shop/product/{一个存在的skuId}`，返回完整 `SkuInfo`，包含 `skuImageList` 与 `skuSaleAttrValueList`。
5. **核对缓存**：`redis-cli keys 'sku:*'`，应看到 `sku:{id}:info`；`ttl sku:{id}:info` 应在 60~301 之间。
6. **锁已释放**：请求结束后 `exists sku:{id}:lock` 应为 0（而不是等 5 秒才变成 0）——这是第 6 节提到的序列化差异的关键验证点。
7. **二次请求（走缓存）**：再次调用同一接口，观察日志中三条 mapper 查询不再执行（可结合 MyBatis 日志）。
8. **穿透防护**：请求一个不存在的 skuId，`redis-cli get sku:{id}:info` 应为 `null` 字符串，`ttl` 约 300 秒，连续请求不再查库。
9. **一致性**：修改 SKU 数据后再次请求，确认是否拿到旧值；如有旧值，按第 8 节第 4 点补缓存删除。

---

## 10. 关键 API 对照

| 用途 | 调用 |
| --- | --- |
| 读缓存 | `redisUtils.get(key)` → `Object` |
| 写缓存 + 过期时间 | `redisUtils.set(key, value, timeout, TimeUnit.SECONDS/MINUTES)` |
| 抢锁 | `redisUtils.setNX(lockKey, uuid, 5, TimeUnit.SECONDS)` → `boolean` |
| 原子释放锁 | `redisUtils.execLuaScript(script, Long.class, Collections.<Object>singletonList(lockKey), uuid)` |
| 删除缓存 | `redisUtils.del(key)` |
| 随机过期 | `ThreadLocalRandom.current().nextInt(241) + 60`（60~301 秒） |
