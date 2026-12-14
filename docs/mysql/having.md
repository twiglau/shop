# SQL `HAVING` 是什么

`HAVING` 用来对**分组后的结果**做过滤，和 `WHERE` 是同一类筛选，区别只在**执行时机**。

以按销售属性值组合反查 skuId 的查询为例：

```sql
SELECT s.sku_id
FROM sku_sale_attr_value s
JOIN sku_info i ON s.sku_id = i.id
WHERE i.product_id = #{spuId}
GROUP BY s.sku_id
HAVING GROUP_CONCAT(s.sale_attr_value_id ORDER BY s.sale_attr_value_id SEPARATOR '#') = #{valueKey}
ORDER BY s.sku_id
LIMIT 1
```

---

## 一、`WHERE` 与 `HAVING` 的区别

| | `WHERE` | `HAVING` |
| --- | --- | --- |
| 作用对象 | 分组**前**的每一行 | 分组**后**的每个组 |
| 能否使用聚合函数 | ❌ 不能 | ✅ 能 |
| 执行时机 | `GROUP BY` 之前 | `GROUP BY` 之后 |
| 典型用途 | `status = 1`、`product_id = 6` | `sum(x) > 100`、`count(*) = 2` |

### SQL 的执行顺序

```text
FROM → JOIN → WHERE → GROUP BY → 聚合函数计算 → HAVING → SELECT → ORDER BY → LIMIT
                   ↑                              ↑
              过滤原始行                    过滤分组结果
```

`SELECT` 中的列和聚合值，要到 `HAVING` 阶段才算出来，所以 `WHERE` 里拿不到 `GROUP_CONCAT` 的结果。

---

## 二、为什么这个查询必须用 HAVING

`GROUP_CONCAT` 是聚合函数，输入是"一组的全部行"。`WHERE` 阶段行还没分组，聚合值不存在：

```sql
-- ❌ 直接报错
select sku_id from sku_sale_attr_value
where group_concat(sale_attr_value_id) = '17#19'
group by sku_id;

-- ERROR 1111 (HY000): Invalid use of group function
```

所以只能放到 `HAVING`。

---

## 三、用真实数据走一遍

表数据：

| sku_id | sale_attr_value_id |
| --- | --- |
| 11 | 17 |
| 11 | 19 |
| 12 | 18 |
| 12 | 19 |

传入 `spuId=6, valueKey="17#19"`。

**① `JOIN` + `WHERE`**：只保留 `product_id = 6` 的行（sku 11、12 的记录）

**② `GROUP BY s.sku_id`**：分成两组

```text
组 1：sku_id=11 → [(17), (19)]
组 2：sku_id=12 → [(18), (19)]
```

**③ 聚合计算**：每组跑一次 `GROUP_CONCAT`

```text
组 1 → "17#19"
组 2 → "18#19"
```

**④ `HAVING`**：只保留拼串等于 `"17#19"` 的组

```text
组 1 → "17#19" = "17#19"  ✅ 保留
组 2 → "18#19" ≠ "17#19"  ❌ 丢弃
```

**⑤ `SELECT` + `ORDER BY` + `LIMIT 1`**：输出 `11`

语义是"找出销售属性值组合**恰好等于**用户所选组合的那个 SKU"，而不是"包含其中任意一个的 SKU"。

后者用 `IN` 就够了，但会误匹配：用户选了「红色 + 128G」，`IN` 会把「红色 + 256G」的 SKU 也捞出来。

---

## 四、两个实用细节

### ① `HAVING` 可以引用 `SELECT` 别名，`WHERE` 不行

这是 MySQL 的扩展（标准 SQL 不允许）：

```sql
-- 写法 A：重复写聚合表达式
HAVING GROUP_CONCAT(...) = #{valueKey}

-- 写法 B：用别名，更短
SELECT sku_id, GROUP_CONCAT(...) AS skuKey
FROM ...
GROUP BY sku_id
HAVING skuKey = #{valueKey}
```

写法 B 需要把查询包成派生表才能只输出 `sku_id`，反而多一层临时表；写法 A 更直接。

### ② 能放进 `WHERE` 的条件一定别放 `HAVING`

```sql
WHERE i.product_id = #{spuId}                              -- ✅ 能用索引，先缩小行集
...
HAVING GROUP_CONCAT(...) = #{valueKey}                     -- ❌ 基于聚合结果，无法走索引
```

`HAVING` 是分组**之后**的过滤，数据库必须先把所有行分组、算完聚合才能筛。所以查询里加了 `JOIN sku_info` 并用 `WHERE` 限定 `product_id`，把需要分组的行从"全表"降到"当前商品的几个 SKU" —— 这才是性能提升的关键，`HAVING` 本身优化不了。

对比：不加 `WHERE` 时是全表扫描 + 全表分组；加了之后只处理当前商品的若干行。

---

## 五、其他常见 HAVING 写法

```sql
-- 筛出有 3 个以上销售属性的 sku
HAVING COUNT(*) >= 3

-- 筛出可用库存为 0 的 sku（ware_sku 场景）
HAVING SUM(stock - stock_locked) = 0

-- 多个条件用 AND 组合
HAVING COUNT(*) >= 3 AND SUM(stock) > 0
```

---

## 六、一条经验

> 看到 `GROUP BY` 之后还想加条件，就用 `HAVING`；没有 `GROUP BY` 时用 `WHERE`。

判断顺序：

1. 条件里有没有聚合函数（`count` / `sum` / `group_concat` …）？有 → 必须 `HAVING`
2. 没有聚合函数，但依赖分组后的结果？→ `HAVING`
3. 其余情况 → 一律 `WHERE`，性能更好

---

## 七、相关文档

| 文档 | 内容 |
| --- | --- |
| [../mybatis/foreach.md](../mybatis/foreach.md) | MyBatis `<foreach>` 与 IN 查询、`#{}`/`${}` 的区别 |
| [readme.md](./readme.md) | 数据库脚本与表结构说明 |
