# 购物车模块链路说明

> 涉及模块：`shop-product-cart-web`（9005）、`shop-gateway`（8081）、`shop-auth-web`（9004）、`shop-product-detail-web`（9002）、`common`。
> 核心约定：购物车数据**全部存 Redis，不落 MySQL**；跨模块跳转统一走网关基地址 `shop.web.base-url`，不硬编码端口。

---

## 1. 一句话总览

购物车是「按人隔离、高频小幅修改、可容忍丢失」的会话态数据：身份由网关注入的 `userId` 或 cookie `user-key` 决定，状态用 Redis Hash + List 双 key 表达，登录后把临时车并入登录车，结算时按商品服务实时价刷新。

---

## 2. 全链路流程图

```mermaid
flowchart TD
    A["商品详情页 /shop/product/{id}.html<br/>提交 skuId、num"] --> B["POST /shop/cart/addToCart<br/>网关 8081 → cart-web 9005"]
    B --> C{"CartInterceptor<br/>网关注入 userId?"}
    C -- "否" --> D["临时车 cart:{userKey}<br/>cookie user-key，30 天"]
    C -- "是" --> E["登录车 cart:{userId}"]
    D --> F["Redis 写入<br/>hset Hash 购物项，lpush :sorted 顺序"]
    E --> F
    F --> G["GET /shop/cart/index<br/>展示购物车"]
    G --> H{"userId 存在?"}
    H -- "是" --> I["mergeTempCart<br/>数量叠加 / 勾选取并集 / 同步顺序<br/>del 临时车"]
    H -- "否" --> J["勾选 / 改数量 / 删除<br/>hset / hdel + lrem"]
    I --> J
    J --> K["POST /shop/cart/getCheckedCartItems<br/>订单模块通过 Feign 调用"]
    K --> L["过滤 check=true<br/>peek 调 SKUClient 刷新实时价"]
    L --> M["返回 CartItem 列表<br/>subtotal 现算 → 下单"]
```

分段详图（可直接在浏览器打开，支持浅色 / 深色）：

- 附图 1：[加购与身份判定](flow-01-add-to-cart.svg)
- 附图 2：[登录合并临时车](flow-02-login-merge.svg)
- 附图 3：[交互与结算](flow-03-checkout.svg)

---

## 3. 身份判定与 key 选择

`CartInterceptor` 在 `preHandle` 中构造 `UserInfo` 放入 request 域，`postHandle` 把 `user-key` 写回 cookie：

| 场景 | 身份来源 | 购物车 key | 说明 |
| --- | --- | --- | --- |
| 已登录 | 网关注入 `userId` / `username` 请求头 | `cart:{userId}` | 跟随账号，跨设备一致 |
| 未登录 | cookie `user-key`（无则 UUID 新建） | `cart:{userKey}` | cookie 有效期 30 天 |

- 登录用户同样保留 `userKey`，正是用它找到之前未登录时的临时车并执行合并。
- `Servlet getHeader` 对头名大小写不敏感，避免 `@RequestHeader Map` 注入时大小写不匹配的问题。
- `/shop/logout` 只清理 Redis `user:{id}:token` 与 `token` cookie，**不清 `cart:{userId}` 和 `user-key`**，所以退出后再登录购物车仍在。

---

## 4. Redis 数据结构与操作映射

每个购物车占两个 key：

| key | 类型 | 内容 | 作用 |
| --- | --- | --- | --- |
| `cart:{key}` | Hash | `field = skuId`，`value = CartItem JSON`（Gson） | 按 SKU 精确 `hget` / `hset` / `hdel`，勾选、改数量、删除都是 O(1) |
| `cart:{key}:sorted` | List | 只存 skuId 字符串 | Redis Hash 无序，用 `lpush` 把新加商品放最前，`listAll` 遍历回显顺序 |

`CartItem` 保存 `skuId`、`check`、`stock`、`skuName`、`skuDefaultImg`、`price`、`number`、`skuSaleAttrValueList`；`subtotal` 是 getter 按 `price × number` 实时计算。`Cart` 的 `totalType` / `totalNumber` / `totalPrice` 也由 getter 实时汇总，不存冗余字段，避免与 Redis 数据不同步。

操作映射（实现在 `ProductCartServiceImpl`，写操作全部为 Lua 原子脚本，脚本见 `resources/scripts/*.lua`）：

| 操作 | Redis 命令 |
| --- | --- |
| `addToCart` | 先 `SKUClient.findBySkuInfoId()` 校验商品存在、`getSkuStock()` 校验有库存并生成快照；`add_cart.lua` 内 `HGET` 同 SKU 累加数量并封顶 99、新商品校验种类上限 100、`HSET` + `LREM` + `LPUSH` + `EXPIRE` |
| `checkCartItem` | `check_cart_item.lua`：`HGET` → 改 `check` → `HSET` → 刷新双 key TTL |
| `changeCartItemNumber` | `change_cart_item_number.lua`：校验库存后 `HGET` → 改 `number`（1~99）→ `HSET` → 刷新 TTL；`number < 1` 拒绝，删除只走 `deleteCartItemBySkuId` |
| `deleteCartItemBySkuId` | `delete_cart_item.lua`：`HDEL` + `LREM` + 刷新双 key TTL |
| `getUserCart` | 登录先 `mergeTempCart`（Lua 原子合并），再 `LRANGE sorted` + 一次 `HMGET` 取回全部 JSON 拼成 `Cart`；脏 JSON 跳过并从 hash/sorted 清理，sorted 中指向缺失 hash 的孤儿 skuId 顺手 `LREM` |

> `lrem(key, 0, value)` 中 count=0 表示删除列表中所有匹配值，配合 `lpush` 保证同一 skuId 在 sorted 里只出现一次。

### 4.1 为什么需要 Hash + List 双结构

一句话：**Hash 存「每个 SKU 的购物项数据」，List 存「SKU 的展示顺序」**；两者各司其职，又不能互相替代。

**为什么 Hash 不够**：购物车的本质是 `skuId -> CartItem` 映射，按 `skuId` 查改删正好是 Hash field 操作（O(1)）；但 Redis Hash **不保证 field 顺序**（`HKEYS` 返回顺序不可依赖），只用 Hash 无法稳定还原用户先加/后加的顺序，合并临时车、删除再加购后顺序会乱。

**为什么 List 不够**：List 能保序（`LPUSH` / `LRANGE` / `LREM`），但按下标访问：

- 要改某个 `skuId` 的数量，得先 `LRANGE` 全量扫描找位置再 `LSET`，O(n)；
- 把完整 `CartItem` JSON 塞进 List，改一个字段也要整串读改写，去重、合并容易产生重复元素或下标错乱。

**两个 key 的分工**：

| key | 类型 | 内容 | 承担的操作 |
| --- | --- | --- | --- |
| `cart:{key}` | Hash | `field = skuId`，`value = CartItem JSON` | 按 SKU 精确 `HGET` / `HSET` / `HDEL`，O(1) |
| `cart:{key}:sorted` | List | 只存 `skuId` 字符串 | `LRANGE` 读展示顺序；`LREM` + `LPUSH` 去重并把新加商品放最前 |

**典型读写流程**：

- **读购物车**：先 `LRANGE cart:{key}:sorted 0 -1` 拿顺序，再逐个 `HGET cart:{key} skuId` 拼出 `CartItem`。
- **加购**：`HGET` 判断是否已有；`HSET` 写数据；`LREM` 删旧位置后 `LPUSH` 放最前，保证 List 不重复。
- **改数量 / 勾选**：只动 Hash 对应 field；删除时再 `LREM` 去掉 List 里的 skuId。
- **合并临时车**：Lua 脚本同时操作两组 key（读临时车 sorted → 合并写登录车 Hash → 更新登录车 sorted → 删临时车），整段原子执行，保证两个结构一致。

**为什么不用别的方案**：

| 替代方案 | 问题 |
| --- | --- |
| 只用 Hash + 在 `CartItem` 里加 `addTime` 字段 | 每次展示要全量 `HGETALL` 再在 Java 排序，改顺序/大数据量不划算 |
| 只用 List 存完整 `CartItem` JSON | 按 skuId 更新要遍历查找，去重和合并都麻烦 |
| 用 ZSet（`score = 加入时间`）代替 List | 可行，`ZADD/ZREM/ZRANGE` 也能排序且 member 唯一自动去重；本项目用 List 更直观，但需手工 `LREM` 防重复 |
| 整个购物车存一个 JSON 字符串 | 每次改数量都要读整个 JSON 再写回，并发下易覆盖，需要额外版本控制 |

**代价与注意点**：

- **双 key 同步**：Hash 写了但 List 没更新，会出现“有数据没展示”或“有顺序没数据”；单条写操作按顺序同时维护两个 key，批量合并放进 Lua 脚本一次完成。
- **TTL 一起刷**：每次写购物车后对 `cart:{key}` 与 `cart:{key}:sorted` 都 `EXPIRE` 30 天。
- **`sorted` 其实是 List 不是 ZSet**：命名沿用常见购物车示例，只存顺序；后续若需按“最近修改时间”重排，换成 ZSet 更合适。

---

## 5. 临时车合并登录车

`mergeTempCart` 在登录用户首次访问 `/shop/cart/index` 时触发，以下 1~5 步由单个 Lua 脚本在 Redis 内原子执行（Redis 单线程，无需分布式锁）：

1. 读取 `cart:{userKey}:sorted`，为空则直接返回；
2. **逆序**遍历（因为 `lpush` 是最新在前，逆序即还原加入先后顺序），逐项 `hget` 临时车；
3. 同 SKU：数量叠加、勾选取并集；新 SKU：直接写入 `cart:{userId}`；
4. 对每个 SKU 执行 `lrem(userSortedKey, skuId)` + `lpush(userSortedKey, skuId)`，让临时车商品排在登录车商品之前；
5. `redisUtils.del(tempKey, tempSortedKey)` 删除临时车两个 key。

合并完立即删除临时车，因此重复访问不会重复叠加（幂等）。`CartItem` 中的 `BigDecimal` 由 Java 侧以字符串写入 Redis，Lua `cjson` 只修改 `number` 与 `check`，价格精度不受 Lua double 影响。

---

## 6. 接口清单

控制器：`shop-product-cart-web/.../controller/ProductCartController.java`，统一前缀 `/shop/cart`。

| 方法 | 路径 | 作用 |
| --- | --- | --- |
| `POST` | `/addToCart` | 详情页加购；成功走 PRG：302 跳转 `/shop/cart/addSuccess?skuId=...`，失败 302 回 `/shop/cart/index` |
| `GET` | `/addSuccess?skuId=` | 加购成功页（PRG 落地页），按 skuId 查购物车展示商品、数量、小计；刷新幂等 |
| `GET` | `/index` | 购物车首页，登录用户触发合并 |
| `POST` | `/checkCartItem` | 勾选 / 取消勾选（表单参数 `skuId`、`check`），302 回购物车页 |
| `POST` | `/changeNumber` | 修改数量（1~99），非 AJAX 回退入口 |
| `POST` | `/changeNumberAjax` | 数量步进器 AJAX 接口，返回 `CartUpdateVO`（`skuId`、`number`、`subtotal`、`totalNumber`、`totalPrice`）；降级返回 JSON 503 |
| `POST` | `/deleteCartItem` | 删除单个购物项 |
| `POST` | `/getCheckedCartItems` | 供订单模块 Feign 调用，入参 `UserInfo`，返回已勾选购物项；不走同源校验 |

### 6.1 写接口的 POST 化与同源校验（CSRF 防护）

> 完整的判定规则、字段定义、场景对照与验证命令见 [same-origin-check.md](same-origin-check.md)。

- **有副作用的接口一律 POST**：`checkCartItem`、`changeNumber`、`changeNumberAjax`、`deleteCartItem` 均为 `@PostMapping`，GET 访问返回 405；前端通过 `postCart(url, params)` 动态构造隐藏表单提交，AJAX 改数量用 `$.post(..., "json")`，不再用 `window.location.href` / `$.getJSON`。
- **同源校验拦截器**：`SameOriginInterceptor` 注册在 `CartInterceptor` 之前，对 `/shop/cart/**` 的所有非 GET/HEAD/OPTIONS 请求检查：
  1. `Sec-Fetch-Site: cross-site` 直接拒绝；
  2. 取 `Origin` 头，缺失则回退 `Referer`；缺失或为 `null` 拒绝；
  3. 解析来源的 authority，与请求 `Host` 头忽略大小写比较，不一致拒绝；
  4. 校验失败返回 **403**：`/changeNumberAjax` 返回 JSON `{"message":"非法请求来源"}`，其他写接口返回纯文本提示。
- **为什么能经网关通过**：网关开启 `PreserveHostHeader`，转发后 `Host` 仍是用户访问的网关地址（如 `127.0.0.1:8081`），与浏览器发送的同源 `Origin` 一致；直连 9005 时比较 `127.0.0.1:9005`。
- **Feign 放行**：`/getCheckedCartItems` 是服务间调用，不带 `Origin/Referer`，且只读不改数据，拦截器中按 URI 后缀单独放行。

> 验证：GET 访问四个写接口均 405；POST 无来源、跨源 Origin、`Sec-Fetch-Site: cross-site` 均 403；同源 Origin/Referer 的 POST 正常执行并 302/200；Feign 结算接口无 Origin 仍返回 200。

---

## 7. 结算实时价与库存

加购时存入 Redis 的是商品快照价，可能已过期。`getCheckedCartItems` 只取 `check=true` 的项，通过 `SKUClient.findPriceMap(skuIds)` **一次批量**查询实时价覆盖 `price`，同时通过 `getSkuStock(skuIds)` **一次批量**查询库存写入 `CartItem.stock`，**不回写 Redis**：

```java
List<CartItem> checked = cartItems.stream()
        .filter(item -> Boolean.TRUE.equals(item.getCheck()))
        .collect(Collectors.toList());
if (checked.isEmpty()) {
    return Collections.emptyList();
}
// 两次 Feign 调用替代逐项查询的 N+1；任一次失败整体降级为 503
List<Long> skuIds = checked.stream().map(CartItem::getSkuId).collect(Collectors.toList());
Map<Long, BigDecimal> priceMap = skuClient.findPriceMap(skuIds);
Map<Long, Boolean> stockMap = querySkuStock(skuIds);
for (CartItem item : checked) {
    BigDecimal currentPrice = priceMap == null ? null : priceMap.get(item.getSkuId());
    if (currentPrice != null) {
        item.setPrice(currentPrice);
    }
    item.setStock(Boolean.TRUE.equals(stockMap.get(item.getSkuId())));
}
return checked;
```

- 商品服务不可用时（查价/查库存抛异常）包装为 `CartServiceUnavailableException`，走熔断与 `CartDegradationHandler`，结算接口返回 503，不返回过期价格。
- `CartItem.stock` 表示当前是否有可用库存（仅结算返回时按实时库存刷新，供订单模块下单前参考；下单锁定库存时仍会做最终原子校验）。
- `findPriceMap` 在 `shop-product-provider` 中一次 `selectByExample ... andIdIn(skuIds)` 查询组装 `Map<Long, BigDecimal>`，避免结算时对每个商品单独调 `findPriceBySkuId`。
- 历史写法曾用 `peek` 而非 `map` 逐项刷新价格：这里只是原地修改对象属性，没有类型转换；`peek` 接收 `Consumer`，不能 `return item;`，且后续有 `collect` 终结操作所以必然执行。改为批量刷新后该逐项逻辑已移入 provider，`peek` 的语义注意点仍然适用。

---

## 8. 为什么用 Redis，而不是 MySQL

1. **热点高频读写**：勾选、加减数量、删商品每次点击就写一次，Redis 内存读写亚毫秒级；MySQL 每行都要连接、事务、磁盘 IO。
2. **会话态数据**：购物车允许丢失、不需强事务与审计，更适合内存型存储。
3. **数据结构天然契合**：按 `skuId` 增删改查正是 Hash 的 field 操作，List 一行补齐顺序；换 MySQL 需要 `cart` + `cart_item` 两张表、关联查询和排序字段维护。
4. **支持未登录加购**：cookie `user-key` 即可开临时车，不用强制登录建用户记录；登录后再按 `userId` 合并。
5. **服务无状态、易扩展**：多个 cart-web 实例共享同一份 Redis；登录 token 也在 Redis，基础设施统一，后续秒杀扣库存的 Lua 脚本可复用 `RedisUtils.execLuaScript` / `setNX`。
6. **退出登录不丢车**：`/shop/logout` 只清 token，`cart:{userId}` 保留。

---

## 9. 已知限制与处理方案

| 点 | 原问题 | 处理方式 | 当前状态 |
| --- | --- | --- | --- |
| 9.1 过期时间 | `cart:{key}` 与 `:sorted` 均未设 TTL | 每次写操作后滑动刷新 30 天 TTL，与 `user-key` cookie 对齐 | 已实现 |
| 9.2 合并原子性 | 分步 `hget`/`hset`/`lpush`/`del` 非原子 | 单 Lua 脚本原子合并 + `BigDecimal` 字符串化保精度，天然幂等 | 已实现 |
| 9.3 持久化与降级 | Docker Redis 未显式开 AOF；`RedisUtils` 异常时静默返回 false | AOF 持久化 + 显式失败提示 + Redis 超时与 Resilience4j 熔断降级 | 已实现 |
| 9.4 读路径/库存/价格 | 逐个 `hget` 的 N+1、脏 JSON 导致 500、无库存可加购、结算逐项查价 | HMGET 一次取回 + 脏数据/孤儿清理；写操作 Lua 原子化与校验；加购/改数量校验库存；`findPriceMap`/`getSkuStock` 批量刷新；`CartUpdateVO` 统一响应 | 已实现 |
| 大 key | 单用户购物车条目有限，风险低 | 单车种类上限 100、单商品数量上限 99 已落地 | 已实现 |

> 已落地项验证于 2026-12-30：TTL 均为 2592000 秒；20 并发 Lua 原子合并后数量只叠加一次、`price="2899.50"` / `"0.01"` 零精度损失且临时车已删除；AOF 开启后重启 Redis 购物车数据不丢；停 Redis 后页面返回友好提示、熔断 OPEN 毫秒级降级、结算接口 503，恢复后半开探测自动闭合。

### 9.1 给购物车 key 设 TTL（滑动过期）

> **当前状态：已实现**——见 `ProductCartServiceImpl.refreshCartTtl()`。

**问题根因**：`hset` / `lpush` 只写数据不设过期时间，长期不访问的购物车会永久留在 Redis，累积成僵尸车。

**处理思路**：选 30 天作为 TTL（与 `CartInterceptor` 中 `user-key` cookie 的 30 天有效期对齐）；每次购物车发生写入时，同时刷新 `cart:{key}` 和 `cart:{key}:sorted` 两个 key 的 TTL，实现「活跃用户不掉车、30 天不访问自动清理」。

**落地步骤**：

1. `ProductCartServiceImpl` 增加常量与刷新方法：

```java
private static final int CART_TTL_SECONDS = 30 * 24 * 60 * 60;

/** 每次写购物车后刷新两个 key 的 TTL，实现滑动过期 */
private void refreshCartTtl(String cartKey) {
    redisUtils.expire(cartKey, CART_TTL_SECONDS);
    redisUtils.expire(sortedKey(cartKey), CART_TTL_SECONDS);
}
```

2. 在以下写操作的末尾调用 `refreshCartTtl(cartKey)`：
   - `addToCart`（含 `hset` + `lpush` 之后）
   - `checkCartItem` / `changeCartItemNumber`（`hset` 之后）
   - `deleteCartItemBySkuId`（`hdel` + `lrem` 之后）
   - `mergeTempCart`（写入登录车并 `del` 临时车之后，对 `userCartKey` 调用）

3. 若希望「只看不写」的浏览也保活，可在 `getUserCart` 末尾补一次 `refreshCartTtl(cartKey)`；若空车（sorted 已空）则不必续期，让 key 自然过期。

**注意事项**：
- `RedisUtils.expire(String key, long timeout)` 内部调用 `redisTemplate.expire`，对不存在的 key 返回 `false`，无副作用；
- Hash / List 的 `hset`、`lpush` 不会清除已有 TTL，因此每次变更后统一 `expire` 即可，不必担心写操作把过期时间抹掉；
- 如果以后给同一 key 误用 `redisUtils.set(...)`（String 覆盖），会清掉 TTL，需注意不要混用类型。

**验证**：

```bash
curl -X POST -H 'Content-Type: application/json' \
  -d '{"userId":"1","username":"zhangsan"}' \
  http://127.0.0.1:8081/shop/cart/getCheckedCartItems
redis-cli ttl cart:1           # 约 2592000 秒
redis-cli ttl cart:1:sorted    # 约 2592000 秒
```

---

### 9.2 保证临时车合并的原子性与幂等

> **当前状态：已实现 Lua 严格原子合并**——见 `resources/scripts/merge_cart.lua`、`ProductCartServiceImpl.MERGE_CART_SCRIPT` / `mergeTempCart()`；另增加了 `userKey` 判空，避免 Feign 结算调用时误操作 `cart:null`。分布式锁方案为演进过程中的历史实现（见下方「演进对照」）。

**问题根因**：分步合并由多次 `hget` / `hset` / `lrem` / `lpush` / `del` 组成，不是原子事务。若同一用户并发发起两次 `/shop/cart/index`，两个请求可能都读到未删除的临时车，导致数量被叠加两次。

**处理思路**：把「读临时车 sorted + 逐项合并 + 写登录车 + 删临时车 + 刷新 TTL」整体放进一个 Lua 脚本，由 Redis 单线程原子执行，天然幂等且无需分布式锁。关键点是 `BigDecimal` 精度保护：Java 侧把 `BigDecimal` 序列化为字符串，Lua `cjson` 只改 `number` 与 `check`，价格字段原样透传。

**演进对照：分布式锁 + Lua 原子释放（历史实现，已被 Lua 整脚本取代）**：

1. 在 `mergeTempCart` 开头抢锁，value 用 UUID 作为持锁标识，TTL 10 秒防死锁：

```java
String lockKey = "cart:merge:" + userInfo.getUserId() + ":" + userInfo.getUserKey();
String lockValue = UUID.randomUUID().toString();
boolean locked = redisUtils.setNX(lockKey, lockValue, 10, TimeUnit.SECONDS);
if (!locked) {
    // 另一个请求正在合并或刚合并完，直接跳过，读登录车即可
    return;
}
try {
    doMergeTempCart(userInfo);   // 原合并逻辑
} finally {
    // Lua 仅当锁 value 等于自己的 UUID 才删除，避免误删别人的锁
    redisUtils.execLuaScript(
        "if redis.call('get',KEYS[1])==ARGV[1] then return redis.call('del',KEYS[1]) else return 0 end",
        Long.class,
        Collections.<Object>singletonList(lockKey),
        lockValue);
}
```

2. 锁内第一件事仍是检查 `redisUtils.listAll(tempSortedKey)` 是否为空；若为空说明已被前一个请求合并完，直接返回，这是幂等的关键。
3. 合并结束后 `redisUtils.del(tempKey, tempSortedKey)` 删除临时车两个 key，与锁一起放在 `finally` 之前/之内，保证任何异常路径都不留临时车。
4. 锁释放复用项目已有的 `RedisUtils.execLuaScript` 与 `docs/redis/lua-lock-release.md` 中的范式，keys 参数务必写成 `Collections.<Object>singletonList(...)`。

**最终实现（严格原子 Lua 脚本）**：

1. `ProductCartServiceImpl` 的 `Gson` 注册 `BigDecimal` 序列化器，输出 `toPlainString()` 字符串（Gson 反序列化字符串到 `BigDecimal` 原生支持），避免 Lua 5.1 `cjson` 把 JSON 数字解析成 double 造成精度损失与标度变化；新商品直接透传原始 JSON，不经过 `cjson.encode`。
2. 脚本正文放在 `shop-product-cart-web/src/main/resources/scripts/merge_cart.lua`，`ProductCartServiceImpl` 用 `DefaultRedisScript<Long>` + `setLocation(new ClassPathResource("scripts/merge_cart.lua"))` 加载（首次执行读取、按 SHA1 缓存），KEYS 顺序为 `[临时车 hash, 临时车 sorted, 登录车 hash, 登录车 sorted]`，ARGV[1] 为 TTL 秒数；逆序遍历临时车 sorted 还原加入顺序，同 SKU 数量叠加、勾选取并集，最后 `DEL` 临时车双 key 并 `EXPIRE` 登录车双 key。
3. 通过 `redisUtils.executeScript(MERGE_CART_SCRIPT, keys, String.valueOf(CART_TTL_SECONDS))` 执行（`RedisUtils` 统一使用 `StringRedisTemplate` 序列化 KEYS/ARGV）；脚本异常包装为 `CartServiceUnavailableException`，由熔断与 `CartDegradationHandler` 兜底。

> **踩坑**：Spring Data Redis 的 `DefaultScriptExecutor` 用 `StringRedisSerializer` 序列化 ARGV，传 `Integer` 会抛 `ClassCastException: java.lang.Integer cannot be cast to java.lang.String`，TTL 必须传 `String.valueOf(...)`。此前解锁脚本只传 UUID 字符串才未触发该问题。

**验证**（实测通过）：

```bash
# 造登录车 skuId=1 number=3 price="2899.50"、临时车 skuId=1 number=2 price="2899.50" + skuId=2 price="0.01"
seq 1 20 | xargs -P 20 -I{} curl -s -o /dev/null -w "%{http_code}\n" \
  -H 'userId: 99' -H 'Cookie: user-key=tt-lua' http://127.0.0.1:9005/shop/cart/index
# 结果：20 个 200 且无降级页；cart:99 中 skuId=1 number=5/check=true/price="2899.50"，
# skuId=2 price="0.01" 原样透传；临时车 exists=0；TTL 均为 2592000
redis-cli hget cart:99 1
redis-cli exists cart:tt-lua cart:tt-lua:sorted
redis-cli ttl cart:99 cart:99:sorted
```

---

### 9.3 Redis 持久化与故障降级

> **当前状态：已全部实现**——AOF 见 `deploy/infra/docker-compose.yml`；显式失败提示与超时/熔断降级见下文及 `CartServiceUnavailableException`、`ProductCartServiceImpl`、`ProductCartController`、`error.html`。

**问题根因**：
- `deploy/infra/docker-compose.yml` 中 Redis 服务已挂载 `redis-data:/data`，但未显式开启 AOF，默认只做 RDB 快照，容器异常重启时可能丢失最近一次快照之后的写入；
- `RedisUtils` 大部分方法在异常时只 `log.warn` 后返回 `false` / `null`，`ProductCartServiceImpl` 未检查返回值，控制器仍会渲染「空购物车」并返回 200，属于静默失败。

**处理一：开启 AOF 持久化**

在 `deploy/infra/docker-compose.yml` 的 `redis` 服务下增加启动命令（数据卷不变，不会影响已有数据）：

```yaml
  redis:
    image: redis:7.2-alpine
    container_name: shop-redis
    restart: unless-stopped
    command: ["redis-server", "--appendonly", "yes", "--appendfsync", "everysec"]
    ports:
      - "${REDIS_HOST_PORT:-6379}:6379"
    volumes:
      - redis-data:/data
```

`everysec` 是性能与安全的折中：最多丢 1 秒写入。执行 `docker compose -f deploy/infra/docker-compose.yml up -d redis` 生效，验证：

```bash
redis-cli config get appendonly       # 1
redis-cli info persistence | grep -E 'aof_enabled|aof_last_bgrewrite_status'
```

**处理二：显式失败提示，消除静默异常**

`RedisUtils` 大多数方法在异常时只 `log.warn` 后返回 `false` / `null`，上层无法区分「无数据」与「Redis 挂了」。在不改变这些既有方法语义的前提下，为 `RedisUtils` 补充三个**不吞异常**的方法，Service 仍然只注入 `RedisUtils` 而不直接使用 `StringRedisTemplate`：

1. `RedisUtils.ping()`：发一次 `PING`，连接失败/超时直接抛出；`ProductCartServiceImpl.assertRedisAvailable()` 在每个业务入口调用它，并把异常包装为 `CartServiceUnavailableException`；
2. `RedisUtils.executeScript(RedisScript<T>, List<String>, Object...)`：执行外置 Lua 脚本（`resources/scripts/*.lua`），用 `StringRedisTemplate` 的 `StringRedisSerializer` 序列化 KEYS/ARGV，异常直接抛出，写操作不再依赖布尔返回值判断成败；
3. `RedisUtils.hmget(key, fields)`：一次 `HMGET` 批量取回购物车 JSON，同样不吞异常；
4. 写操作任一步失败（探活、Lua 执行、读取、商品服务异常）都抛 `CartServiceUnavailableException`，由 `CartDegradationHandler` 统一处理：页面渲染 `templates/error.html`（带 `errorMsg`），对用户显示「购物车服务暂时不可用，请稍后重试」，而不是静默空车或 500 堆栈；结算接口 `/getCheckedCartItems` 返回 **503**，避免 Feign 调用方把空列表当成「没有勾选商品」下单。

> **踩坑**：降级响应统一放在 `CartDegradationHandler`（`@ControllerAdvice(assignableTypes = ProductCartController.class)`），捕获 `CartServiceUnavailableException` 与熔断 OPEN 抛出的 `CallNotPermittedException`：页面请求渲染 `error.html`，`/getCheckedCartItems` 返回 503。结算分支必须**直接返回 `ResponseEntity.status(503)`**，不能在 `@ExceptionHandler` 内部抛 `ResponseStatusException`——Spring 会把它当作「异常处理器本身失败」而返回 500，不会交给 `ResponseStatusExceptionResolver`。

**处理三：Redis 超时与 Resilience4j 熔断降级**

1. `shop-product-cart-web/pom.xml` 引入 `commons-pool2`、`spring-boot-starter-aop`、`resilience4j-spring-boot2:1.7.0`（适配 Spring Boot 2.7）。
2. `application.yml` 配置超时与连接池：

```yaml
spring:
  redis:
    timeout: ${REDIS_TIMEOUT:2s}
    lettuce:
      pool:
        max-active: 16
        max-idle: 8
        min-idle: 2
        max-wait: 1s
```

3. `ProductCartServiceImpl` 的 6 个 public 方法只加 `@CircuitBreaker(name = "cartRedis")`（不配 `fallbackMethod`），内部互相调用抽成私有方法（`doGetUserCart` / `doDeleteCartItemBySkuId`），避免同一次请求被重复计数。
4. 降级逻辑独立在 `CartDegradationHandler`：用 `@ControllerAdvice(assignableTypes = ProductCartController.class)` 限定作用域，统一捕获 `CartServiceUnavailableException` 和 `CallNotPermittedException`；业务异常 `IllegalArgumentException` 不被捕获，仍由控制器 redirect。
5. `resilience4j.circuitbreaker.instances.cartRedis` 配置：`minimumNumberOfCalls: 5`、`failureRateThreshold: 50`、`slidingWindowSize: 10`、`waitDurationInOpenState: 15s`、`permittedNumberOfCallsInHalfOpenState: 3`、`automaticTransitionFromOpenToHalfOpenEnabled: true`，并配 `ignoreExceptions: java.lang.IllegalArgumentException`（只排除熔断统计）。

> **踩坑**：Resilience4j 1.7 的 `fallbackMethod` 只能按方法名在当前被代理的 Service 类内查找，不支持 `类名.方法名` 或指定外部 Bean，因此不能把 fallback 方法直接挪到独立类。改为不配 `fallbackMethod` + 全局 `@ControllerAdvice` 后，降级响应完全集中在一个类里，ServiceImpl 只保留熔断接入点。

**验证降级**（已实测通过）：

```bash
docker compose -f deploy/infra/docker-compose.yml stop redis
# 页面：返回 error.html，含「购物车服务暂时不可用，请稍后重试」；连续失败后熔断 OPEN，响应时间降至毫秒级
curl -i --max-time 5 http://127.0.0.1:9005/shop/cart/index
# 结算接口：HTTP 503
curl -i --max-time 5 -X POST -H 'Content-Type: application/json' \
  -d '{"userId":"1"}' http://127.0.0.1:9005/shop/cart/getCheckedCartItems
docker compose -f deploy/infra/docker-compose.yml start redis
# 等待 15s 后 HALF_OPEN 探测成功自动闭合，页面与结算恢复正常
```

---

## 10. 本地验证记录

已验证（JDK 8 + 本地 Redis + 本地 MySQL + Eureka 8000 / 网关 8081 / cart-web 9005）：

```bash
# 单独打包购物车模块（打包前先停掉 9005，避免覆盖运行中的 jar）
JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-1.8.jdk/Contents/Home \
  mvn -pl shop-product-cart-web -am -DskipTests package

# 页面与结算接口
curl -i http://127.0.0.1:8081/shop/cart/index
curl -s -X POST -H 'Content-Type: application/json' \
  -d '{"userId":"1","username":"zhangsan"}' \
  http://127.0.0.1:8081/shop/cart/getCheckedCartItems

# 核对 Redis 中的双 key
redis-cli hgetall cart:1
redis-cli lrange cart:1:sorted 0 -1
```

结果：`/shop/cart/index` 返回 200；结算接口返回已勾选商品，实时价 2899.0 / 2499.0，小计 11596.0 / 7497.0。测试账号 `zhangsan / 123456`。

下一步 `shop-product-order-web` 的接入点即 `POST /shop/cart/getCheckedCartItems`。
