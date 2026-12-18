# Elasticsearch 字段类型选型：text vs keyword

> 核心问题：为什么 brand、category 定义为 `keyword`，而 name 定义为 `text`？

---

## 0. 口诀速记

| 类型 | 是否分词 | 存的是什么 | 用什么查 | 典型用途 |
|------|---------|-----------|---------|---------|
| **text** | ✅ 会分词 | 分词后的词项（term） | `match` / `match_phrase` | 全文搜索（商品名、描述、评论） |
| **keyword** | ❌ 不分词 | 整个值原样当一个 term | `term` / `terms` / `wildcard` | 精确匹配、筛选、聚合、排序 |

**一句话**：text 是给"搜里面的内容"用的；keyword 是给"按这个值筛选/分组"用的。

---

## 1. brand 和 category 为什么用 keyword

这两个字段在商品业务里有三个共同特点：

### ① 它们是枚举标签，不是待搜索的文本

```
brand 可能值：Apple | Huawei | Xiaomi | Samsung | ASUS ROG
category 可能值：手机 | 电脑 | 耳机 | 智能穿戴
```

用户不会说"帮我在品牌字段里搜 ASUS"，而是说"**筛选**华硕的产品"、"**按**品牌分组看各有多少"。这是**筛选/分组**场景，需要**精确值**。

如果 brand 用 text，"ASUS ROG" 会被分词成 `["asus", "rog"]`：

```json
// text 类型 brand 实际索引的 term：
// _id=1 的 brand → ["asus", "rog"]
// _id=2 的 brand → ["asus"]
```

然后你写精确筛选：

```http
POST products/_search
{ "query": { "term": { "brand": "ASUS ROG" } } }
```

→ **匹配不到任何文档**，因为索引里根本没有 `"ASUS ROG"` 这个 term，只有 `"asus"` 和 `"rog"`。

### ② 需要聚合/统计，text 默认不支持

```http
# 按品牌统计商品数量 —— keyword 才能聚合
POST products/_search
{
  "size": 0,
  "aggs": {
    "by_brand": {
      "terms": { "field": "brand", "size": 10 }
    }
  }
}
```

返回：
```json
"buckets": [
  { "key": "Apple",    "doc_count": 15 },
  { "key": "Huawei",   "doc_count": 12 },
  { "key": "ASUS ROG", "doc_count": 3  }
]
```

如果 brand 是 text：
```
"Fielddata is disabled on text fields by default"
```

text 字段默认禁用 fielddata（怕内存爆），聚合直接报错。想启用要 `"fielddata": true`，但官方明确说**不要这么干**，会把所有分词后的 term 全加载到内存里。

### ③ 需要排序，text 同样不支持

```http
# 按品牌首字母排序
POST products/_search
{ "sort": [ { "brand": { "order": "asc" } } ] }
```

text 字段排序同样报 `"Fielddata is disabled"`。keyword 可以直接排。

---

## 2. 反例：商品名 name 为什么是 text

`name = "Apple iPhone 17 Pro 5G"`，用户会搜：
- "iPhone 17" → `match` 查询命中
- "5G 手机" → 分词后也能召回
- "Apple Pro" → `match_phrase` 或多个 match 组合

这时候**必须分词**才能让"部分关键词"匹配到"完整商品名"，所以是 text。

---

## 3. 进阶：既要分词搜，又要精确筛选？用 multi-fields

有些字段两头都要，比如 **skuName**（"Apple iPhone 17 Pro 5G 远峰蓝 256G"）：
- 用户可能**搜**"iPhone 17"（需要 text）
- 管理后台可能按 skuName **精确过滤重名**（需要 keyword）

解决办法是**一个主字段 + 一个 `.keyword` 子字段**：

### 带行内标注的完整 mapping

```json
PUT products
{
  "mappings": {                                // ② 映射定义块（相当于 CREATE TABLE 的列定义）
    "properties": {                            // ③ 字段集合
      "skuName": {                             // ④ 主字段名
        "type": "text",                        // ⑤ 主类型：text（会分词，支持全文搜索）
        "analyzer": "ik_max_word",             // ⑥ 索引时分词器：IK 最细粒度切分
        "search_analyzer": "ik_smart",         // ⑦ 搜索时分词器：IK 智能粗粒度切分
        "fields": {                            // ⑧ 子字段集合（multi-fields 核心）
          "keyword": {                         // ⑨ 子字段名 → 完整路径 skuName.keyword
            "type": "keyword",                // ⑩ 子类型：keyword（不分词，原样存储）
            "ignore_above": 256                // ⑪ 超长保护：超过 256 字符的值不索引到 keyword 子字段
          }
        }
      }
    }
  }
}
```

### 逐字段详解

| # | 字段 | 值 | 作用 | 什么时候要注意 |
|---|------|-----|------|---------------|
| ⑤ | `type` | `text` | 告诉 ES：**这个字段要分词**才能存进倒排索引。"iPhone 17 Pro 5G" → `["iphone", "17", "pro", "5g"]` | 要做关键词搜索就用 text；要精确匹配就别用 text |
| ⑥ | `analyzer` | `ik_max_word` | **索引时**用的分词器。文档写入 ES 的那一刻触发 | 用 `ik_max_word` 是因为写索引时希望分得**越细越好**，让每个最小词都能被搜到 |
| ⑦ | `search_analyzer` | `ik_smart` | **搜索时**用的分词器。用户输入查询词的那一刻触发 | 用 `ik_smart` 是因为搜索时希望分词**越少越准**，避免把用户的查询词切得太碎导致误召回 |
| ⑧ | `fields` | 对象 | **multi-fields 入口**：给同一个原始值派生出额外的索引方式 | ES 内置能力，不是第三方插件；可以加多个子字段（如 `pinyin`、`en`） |
| ⑨ | `keyword` | 子字段名 | 自动拼成 `skuName.keyword`，查询时用来**显式走 keyword 路径** | 子字段名是你自己起的，叫 `.keyword` 是业界惯例（因为类型就是 keyword） |
| ⑩ | `type` | `keyword` | 子字段不分词，整个 `"iPhone 17 Pro 5G"` 当作一个 term 存 | keyword 子字段**自动继承主字段的值**，你只写一份 skuName，ES 帮你复制到两边 |
| ⑪ | `ignore_above` | `256` | 安全阈值：如果 skuName 实际超过 256 字符，**keyword 子字段就不索引了**（主字段 text 正常索引） | 默认 256，生产别改太大，长字符串会撑爆 term 字典占内存 |

### 两种分词器实际对比

| 输入文本 | `ik_max_word`（索引时，穷尽切分） | `ik_smart`（搜索时，最少切分） |
|---------|----------------------------------|------------------------------|
| Apple iPhone 17 Pro 5G 远峰蓝 256G | `apple` `iphone` `17` `pro` `5g` `远峰蓝` `256g` （9 个） | `apple iphone` `17 pro` `5g` `远峰蓝 256g` （4 个） |
| 中华人民共和国国歌 | `中华人民共和国` `中华人民` `中华` `华人` `人民共和国` `人民` `共和国` `共和` `国` `国歌` （10 个） | `中华人民共和国` `国歌` （2 个） |

### 索引后实际存储效果

一条 skuName 文档实际被索引成**两份**：
- `skuName`（text，9 个 term）→ `match` 查询、IK 分词
- `skuName.keyword`（keyword，1 个完整值）→ `term` 精确匹配、`terms` 聚合、排序

查询时显式选择路径：

```http
// 路径 A：走主字段 skuName（text，分词搜索）
POST products/_search
{ "query": { "match": { "skuName": "iPhone 5G" } } }
// 内部用 ik_smart 把 "iPhone 5G" 切成 ["iphone", "5g"]，再分别去倒排索引里找

// 路径 B：走子字段 skuName.keyword（keyword，精确匹配）
POST products/_search
{ "query": { "term": { "skuName.keyword": "Apple iPhone 17 Pro 5G 远峰蓝 256G" } } }
// 整个值当作一个 term，精确命中

// 聚合也必须走子字段
POST products/_search
{
  "size": 0,
  "aggs": {
    "group": { "terms": { "field": "skuName.keyword" } }
  }
}
```

### 一句话总结每个字段的存在理由

- **text + ik_max_word**（主字段）→ 让"搜 iPhone 能命中完整 skuName"
- **ik_smart**（search_analyzer）→ 让用户输入的查询词**别被切太碎**导致乱召回
- **fields.keyword**（子字段）→ 让"同一个 skuName 还能被精确筛选、聚合、排序"
- **ignore_above** → 防一把梭，超长字符串直接放弃 keyword 子字段的索引

---

## 4. 选型总结表

| 字段 | 推荐类型 | 原因 |
|------|---------|------|
| name（商品名） | `text` + IK | 需要全文搜索、分词命中 |
| description（详情） | `text` + IK | 全文搜索 |
| brand（品牌） | `keyword` | 枚举值、筛选、聚合、排序 |
| category（分类） | `keyword` | 枚举值、筛选、聚合、排序 |
| price / stock | `double` / `integer` | 数值类型，支持 range 过滤和排序 |
| createTime | `date` | 日期类型，支持 range 过滤 |
| skuName | `text` + `.keyword` 子字段 | 既要搜关键词，又要精确去重/聚合 |
| 标签 tags | `keyword` 数组 | 多值精确匹配，`terms` 查询 |
| status（状态码） | `keyword` | 枚举值（上架/下架/缺货），不会用来全文搜 |

### 具体 mapping 定义对比

下面按类型分组，同一个 `PUT` 里可以看清楚**所有字段长什么样、区别在哪**：

```json
PUT shop_products
{
  "mappings": {
    "properties": {

      // ────────── ① text + IK（需要全文搜索的文本） ──────────
      "name": {
        "type": "text",
        "analyzer": "ik_max_word",
        "search_analyzer": "ik_smart"
      },
      "description": {
        "type": "text",
        "analyzer": "ik_max_word",
        "search_analyzer": "ik_smart"
      },

      // ────────── ② keyword（枚举值 / 标签 / 精确筛选） ──────────
      "brand": {
        "type": "keyword"
      },
      "category": {
        "type": "keyword"
      },
      "status": {
        "type": "keyword"
      },

      // ────────── ③ keyword 数组（多值标签，ES 自动识别数组） ──────────
      "tags": {
        "type": "keyword"
      },

      // ────────── ④ 数值型（range 过滤 + 数值排序） ──────────
      "price": {
        "type": "double"
      },
      "stock": {
        "type": "integer"
      },

      // ────────── ⑤ 日期型 ──────────
      "createTime": {
        "type": "date",
        "format": "yyyy-MM-dd HH:mm:ss||yyyy-MM-dd||epoch_millis"
      },

      // ────────── ⑥ text + .keyword 子字段（既要搜又要筛） ──────────
      "skuName": {
        "type": "text",
        "analyzer": "ik_max_word",
        "search_analyzer": "ik_smart",
        "fields": {
          "keyword": {
            "type": "keyword",
            "ignore_above": 256
          }
        }
      }
    }
  }
}
```

### 关键差异对比

| 字段 | 配置 | 实际索引效果 | 查询时用什么路径 |
|------|------|-------------|-----------------|
| **name**（text + IK） | `"type": "text"` + `ik_max_word` | "iPhone 17 Pro" → `["iphone", "17", "pro"]` 三个 term | `match` / `match_phrase` → `name` |
| **brand**（keyword） | `"type": "keyword"` | "Apple" → `["Apple"]` 一个完整 term | `term` / `terms` / `terms` 聚合 → `brand` |
| **tags**（keyword 数组） | `"type": "keyword"`（ES 自动处理数组） | `["5G","Apple","旗舰"]` → 三个独立 term | `terms` IN 查询 → `tags` |
| **price**（double） | `"type": "double"` | 数值 `8999`，可 range 比较 | `range` gt/lt，`sort` → `price` |
| **createTime**（date） | `"type": "date"` + format | `"2026-12-17"` 存成 long 时间戳 | `range` 按日期区间过滤 → `createTime` |
| **skuName**（text + `.keyword`） | 主字段 text + 子字段 keyword | "Apple iPhone 17 Pro 5G" → 同时存 **9 个 term（text 侧）+ 1 个完整值（keyword 侧）** | 搜关键词走 `skuName`；精确匹配/聚合走 `skuName.keyword` |

### 各类型额外可选参数（进阶）

```json
{
  // keyword 进阶：不参与排序/聚合时关 doc_values 省内存
  "brand_light": {
    "type": "keyword",
    "doc_values": false,
    "ignore_above": 128
  },

  // text 进阶：只参与全文搜，不返回原字段（省存储）
  "description_compact": {
    "type": "text",
    "analyzer": "ik_max_word",
    "store": false
  },

  // date 进阶：自定义多格式兼容不同写法
  "orderDate": {
    "type": "date",
    "format": "yyyy-MM-dd HH:mm:ss||yyyy-MM-dd||epoch_millis||strict_date_optional_time"
  },

  // 数值进阶：price 用 scaled_float 省内存（商品价格场景常用）
  "price_small": {
    "type": "scaled_float",
    "scaling_factor": 100
  }
}
```

> `scaled_float` 把价格 ×100 存成整数，`89.99` → `8999`，比 `double` 省一半内存，查询时自动除回来。商品价格、积分等场景常用。

**简单判断法**：
- 用户会**输入关键词**在这个字段里搜吗？ → 会 → `text` + IK
- 会用来做**筛选条件 / 分组聚合 / 排序**吗？ → 会 → `keyword`
- 两者都要？ → `text` 主字段 + `.keyword` 子字段
- 要**数值比较 / 日期区间**？ → `double` / `integer` / `date`
- 多个枚举值？ → `keyword` 数组（ES 自动识别，声明方式不变）

---

## 5. 查询方式速配

| 字段类型 | 可用查询 | 语义 |
|---------|---------|------|
| text | `match` / `multi_match` | 走分词器，部分关键词命中 |
| text | `match_phrase` | 走分词器，要求词项顺序连续 |
| text | `query_string` | 支持 AND/OR/NOT 高级语法 |
| keyword | `term` | 精确值匹配（不分词） |
| keyword | `terms` | 多个精确值 IN 查询 |
| keyword | `wildcard` | 通配符 `*` `?`（性能差，慎用） |
| keyword | `prefix` | 前缀匹配 |
| 数值型 | `range` | 区间 `gt/gte/lt/lte` |
| keyword / 数值 | `terms` 聚合 | 分组统计 |
| keyword / 数值 | `sort` | 排序 |

---

## 6. 常见坑

| 现象 | 原因 | 解决 |
|------|------|------|
| term 查询 text 字段，值明明存在却搜不到 | text 字段存的是分词后的 term，不是完整值 | 改用 `match` 查询，或用 `.keyword` 子字段 + `term` |
| `"Fielddata is disabled on text fields"` | text 字段拿去做聚合或排序 | 改字段类型为 keyword，或给 text 加 `.keyword` 子字段 |
| 聚合/排序结果顺序不对 | keyword 按字符串字典序排（`1` < `2` < `9` < `10`） | 数值字段用数值类型（integer/double），别定义成 keyword |
| wildcard `*xx*` 查询极慢 | 前置通配符无法走倒排索引 | 避免前置 `*`，或换其他方案 |
| keyword 字段值过长（UUID、hash）占用大量内存 | keyword 会为每个唯一值建一个 term | 加 `ignore_above`，或改用 `keyword` + `"doc_values": false`（不参与排序/聚合时） |
| Spring Boot 实体上 `@Field(type=FieldType.Keyword)` 却被当成 text | 漏加 `type` 属性，或 mapping 已存在未重建 | 删索引重建，确保 `@Field(type=FieldType.Keyword)` 明确声明 |
