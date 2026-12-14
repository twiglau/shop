# MyBatis `<foreach>` 与 IN 查询

`<foreach>` 用来把 Java 集合拼成 SQL 片段，最典型的场景是 `IN (?,?,?)`、批量插入。

以 `WareSkuCustomMapper.getSkuStockBatch` 为例：

```xml
<select id="getSkuStockBatch" resultType="map">
    select sku_id as skuId,
           sum(ifnull(stock, 0) - ifnull(stock_locked, 0)) as available
    from ware_sku
    where sku_id in
    <foreach collection="skuIds" item="id" open="(" close=")" separator=",">#{id}</foreach>
    group by sku_id
</select>
```

---

## 一、`<foreach>` 参数逐个解释

```xml
<foreach collection="skuIds" item="id" open="(" close=")" separator=",">
    #{id}
</foreach>
```

| 属性 | 含义 | 本例取值 |
| --- | --- | --- |
| `collection` | 要遍历的集合名，**来自 `@Param` 注解** | `@Param("skuIds") List<Long> skuIds` |
| `item` | 每次遍历出的元素别名，供 `#{id}` 引用 | 每个 Long 值 |
| `open` | 循环**开始前**拼接的字符串 | `(` |
| `close` | 循环**结束后**拼接的字符串 | `)` |
| `separator` | 元素**之间**的分隔符（最后一个后面不加） | `,` |

传入 `[1, 6, 999999]` 时生成的 SQL：

```sql
select sku_id as skuId,
       sum(ifnull(stock,0) - ifnull(stock_locked,0)) as available
from ware_sku
where sku_id in ( ? , ? , ? )      -- 三个占位符
group by sku_id
```

三个 `?` 由 JDBC 依次绑定 `1`、`6`、`999999`。

### `collection` 的名字必须和 `@Param` 一致

```java
List<Map<String, Object>> getSkuStockBatch(@Param("skuIds") List<Long> skuIds);
//                                          ↑ 这里写什么，collection 就填什么
```

不写 `@Param` 时，MyBatis 只认内置名字：

```xml
<foreach collection="list" ...>        <!-- List 参数 -->
<foreach collection="array" ...>       <!-- 数组参数 -->
<foreach collection="collection" ...>  <!-- 任意 Collection -->
```

显式 `@Param` 可读性最好，也避免这类隐性约定。

---

## 二、为什么必须用 `<foreach>`

| 写法 | 生成 SQL | 结果 |
| --- | --- | --- |
| `in (#{skuIds})` | `in (?)` | ❌ 只绑一个值，List 传给 `setLong` 抛类型异常 |
| `in (${skuIds})` | `in (1,6,999999)` | ⚠️ 字符串直接拼接，不预编译，有注入风险 |
| `<foreach>` + `#{id}` | `in (?,?,?)` | ✅ 结构正确且参数安全绑定 |

### `#{}` 与 `${}` 的区别

| 写法 | 行为 | 适用 |
| --- | --- | --- |
| `#{xxx}` | 编译成 `?`，由 `PreparedStatement` 绑定值 | 所有**值** |
| `${xxx}` | 原样字符串替换 | 表名、列名、`order by` 字段等不能用占位符的位置 |

```java
// ❌ 危险：order by 用了 ${}
example.setOrderByClause(sortFromFrontend);

// ✅ 白名单映射
Map<String, String> SORT = new HashMap<>();
SORT.put("idAsc", "id asc");
SORT.put("idDesc", "id desc");
example.setOrderByClause(SORT.getOrDefault(sort, "id desc"));
```

---

## 三、`group by sku_id` 为什么必须有

`ware_sku` 里**一个 SKU 可能有多行**（分布在多个仓库）：

| sku_id | warehouse_id | stock | stock_locked | 可用 |
| --- | --- | --- | --- | --- |
| 1 | 1 | 100 | 5 | 95 |
| 1 | 2 | 10 | 0 | 10 |
| 6 | 3 | 25 | 0 | 25 |

**不加 `group by`**：

```sql
select sum(stock - stock_locked) from ware_sku where sku_id in (1,6)
-- 95 + 10 + 25 = 130，只有一个总数，无法对应到具体 sku
```

同时 `select` 里还有 `sku_id`，在 `sql_mode=ONLY_FULL_GROUP_BY` 下会直接报错。

**加上 `group by sku_id`**：按 sku 分组，`sum()` 只在组内求和，得到每个 sku 的可用库存：

```text
sku_id=1 → 95 + 10 = 105
sku_id=6 → 25
```

`group by` 的本质就是"把行分桶，聚合函数在桶内计算"。

---

## 四、两个容易踩的坑

### ① 集合为空时，`<foreach>` 什么都不输出

```sql
-- skuIds 为空列表时的产物
where sku_id in          ← 语法错误
```

`open` / `close` 只在"至少有一个元素"时才拼接。所以调用前必须判空：

```java
if (skuIds == null || skuIds.isEmpty()) {
    return Collections.emptyMap();
}
```

### ② `#{}` 里的名字必须和 `item` 相同

```xml
<foreach collection="skuIds" item="id">
    #{id}               <!-- 写 #{skuId} 会报 There is no getter for property named 'skuId' -->
</foreach>
```

---

## 五、可选的 `index` 属性

```xml
<foreach collection="skuIds" item="id" index="i" separator=",">
    #{id}
</foreach>
```

- 遍历 List / 数组：`index` 是下标（0,1,2…）
- 遍历 Map：`index` 是 key，`item` 是 value

按 skuId 批量查询库存这种场景用不上，但拼"带序号的字段"时有用。

---

## 六、其他常见用法

### 批量插入

```xml
<insert id="batchInsert">
    insert into sku_image (sku_id, img_name, img_url, is_default) values
    <foreach collection="list" item="it" separator=",">
        (#{it.skuId}, #{it.imgName}, #{it.imgUrl}, #{it.isDefault})
    </foreach>
</insert>
```

一次往返替代 N 次单条 insert。注意 MySQL 对单条 SQL 长度有 `max_allowed_packet` 限制。

### `foreach` 中的 `AND` 拼接

```xml
<select id="selectBySkuIds">
    select * from sku_info
    <where>
        <foreach collection="skuIds" item="id" open="id in (" close=")" separator=",">#{id}</foreach>
    </where>
</select>
```

`<where>` 会自动处理开头多余的 `and`/`or`，并只在有内容时输出 `where`。

---

## 七、IN 列表长度控制

SQL 解析成本随列表长度增长，且受 `max_allowed_packet` 限制。经验值：

| 列表长度 | 建议 |
| --- | --- |
| < 500 | 直接用 |
| 500 ~ 5000 | 观察执行计划，必要时分批（每批 500） |
| > 5000 | 必须分批，或改成关联查询 / 临时表 |

分批示例：

```java
List<Long> ids = ...;
Map<Long, Boolean> result = new HashMap<>();
for (int i = 0; i < ids.size(); i += 500) {
    List<Long> batch = ids.subList(i, Math.min(i + 500, ids.size()));
    // 调 mapper，合并结果
}
```

当前"商品详情页查几个 SKU 的库存"，列表长度只有个位数，不需要担心。

---

## 八、相关文档

| 文档 | 内容 |
| --- | --- |
| [../mysql/readme.md](../mysql/readme.md) | 数据库脚本与表结构说明 |
| [../linux/microservice-deploy.md](../linux/microservice-deploy.md) | 服务部署与配置 |
