# Elasticsearch 分词器 & 查询 DSL

> 分词是将文本转换成一系列单词(Term or Token)的过程，也可以叫文本分析，在ES里面成为Analysis
> 文本在索引/查询时如何被分词、倒排索引里存了什么、以及怎么写查询把它找回来——全部用 shop 商品场景举例。

---

## 1. 为什么分词器这么重要

Elasticsearch 存的不是原始字符串，而是**分词后的 term**。
一个 analyzer（分词器管线）把 `"Apple iPhone 17 Pro 5G 远峰蓝"` 切成 `["apple", "iphone", "17", "pro", "5g", "远峰蓝"]`
——或者，换一个 analyzer，只切成 `["apple iphone 17 pro 5g 远峰蓝"]`（整个当一个 term）。

选哪个分词器直接决定：
- **用户搜不搜得到** —— 如果"远峰蓝"被切成 `["远", "峰", "蓝"]` 三个字，只搜一个"峰"字就能命中（召回率高，精确率低）。
- **查询速度** —— term 越多倒排索引越大、占内存越多。
- **聚合/排序正确性** —— `text` 字段默认禁用 `fielddata`，聚合要在 `.keyword` 子字段上做。

---

## 2. 分词器的三段式结构

每个 analyzer 最多由 3 个组件按顺序执行：

```
Character Filters  →  Tokenizer  →  Token Filters
     (0+)              (1)          (0+)
```

| 组件 | 作用 | 举例 |
|------|------|------|
| Character Filter | **分词前**预处理原始文本（去 HTML、替换字符） | `html_strip`（去标签）、`mapping`（把 `&` 换成 `and`）、`pattern_replace`（正则替换） |
| Tokenizer | **必须有且只有一个**。把文本切成 token | `standard` / `keyword` / `whitespace` / `ik_max_word`（自定义） |
| Token Filter | **分词后**加工 token（小写、去停用词、加同义词） | `lowercase` / `stop` / `synonym` / `porter_stem` |

### ES 内置 analyzer

| Analyzer | Tokenizer | Token Filter | 什么时候用 |
|----------|-----------|--------------|----------|
| `standard` | Standard（按语法切分） | lowercase + 英文停用词 | 默认，英文场景够用 |
| `simple` | Letter（按非字母切分） | lowercase | 无空格语言（但中文还是单字） |
| `whitespace` | Whitespace（按空格切分） | 无 | 想保留 `iPhone5G` 这种特殊字符连写的词 |
| `keyword` | Keyword（**整个字段值当一个 token**） | 无 | ID、枚举、标签——**需要精确匹配**的字段 |
| `stop` | Letter | lowercase + 英文停用词 | 和 simple 差不多，但额外去掉 the/a/and |

### `type: keyword` 背后是什么

你在 mapping 里写 `"type": "keyword"`，ES 内部用的就是 `keyword` analyzer——**整个字段值原样存成一个 term**。

### `.keyword` 子字段存在规则（重要！）

| 字段类型 | 有没有 `.keyword` 子字段 | 查询写法 |
|---------|------------------------|---------|
| `type: keyword`（原生） | ❌ **没有** —— 它自己就是 keyword，不需要再来一个 | `term: { "brand": "Apple" }` |
| `type: text` + `"fields": { "keyword": {...} }` | ✅ **有** —— 主字段 text 分词，子字段 keyword 原样存 | text 走 match；keyword 子字段走 `term: { "skuName.keyword": "..." }` |
| `type: text`（没声明 fields） | ❌ **没有** —— 只有分词后的 term，无法精确匹配 | 只能用 match / match_phrase |

所以文档里的 brand / category / tags（全部原生 keyword 类型）**直接用字段名**查询和聚合；只有 skuName / skuDesc（text + fields.keyword）才需要走 `.keyword` 子字段。

---

## 3. IK —— 电商场景专用中文分词器

ES 内置的 `standard` 对中文是灾难级的——`"中华人民共和国"` 会切成 `["中", "华", "人", "民", "共", "和", "国"]`，每个字都是一个 term。社区标准做法是装 [IK Analysis](https://github.com/infinilabs/analysis-ik)。

### Docker 安装 IK

```bash
# 进入正在跑的 ES 容器
docker exec -it es /bin/bash

# 装匹配版本（7.17.24 对应你的 ES 镜像 tag）
elasticsearch-plugin install https://get.infini.cloud/elasticsearch/analysis-ik/7.17.24

# 重启容器
docker restart es
```

### ik_max_word vs ik_smart

| Analyzer | 策略 | 输入 `"Apple iPhone 17 Pro 5G 远峰蓝 256G"` | Term 数量 |
|----------|------|----------------------------------------------|-----------|
| `ik_max_word` | **穷尽切分** —— 从词典里把所有可能的词都切出来 | `["apple", "iphone", "17", "pro", "5g", "远峰蓝", "256g"]` | ~7–9 |
| `ik_smart`    | **最粗切分** —— 贪心最长匹配优先 | `["apple iphone", "17 pro", "5g", "远峰蓝 256g"]` | ~2–4 |

### 电商场景铁律

- **索引时 → `ik_max_word`** —— 多切几个 term 召回率高。你存 `"iPhone 17 Pro"`，用户搜 `"iphone 17"` 也能命中。
- **查询时 → `ik_smart`** —— 少切几个 term 避免噪声。用户敲 `"iphone pro"`，不希望 `"iphone"` 和 `"pro"` 各自独立匹配到一堆 iPhone 系列 + Pro 系列。

### 带双分词器的 mapping

```http
PUT shop_products
{
  "mappings": {
    "properties": {
      "skuName": {
        "type": "text",
        "analyzer": "ik_max_word",
        "search_analyzer": "ik_smart",
        "fields": {
          "keyword": { "type": "keyword", "ignore_above": 256 }
        }
      },
      "brand":      { "type": "keyword" },
      "price":      { "type": "scaled_float", "scaling_factor": 100.0 },
      "createTime": { "type": "date", "format": "yyyy-MM-dd||yyyy-MM-dd'T'HH:mm:ss||epoch_millis" }
    }
  }
}
```

| 字段 | 什么时候用哪个 analyzer | 实际存多少 term |
|------|------------------------|----------------|
| skuName（索引时） | `ik_max_word` | IK 能切出的所有词 |
| skuName（查询时） | `ik_smart` | 用户查询串切成更少、更长的词 |
| skuName.keyword（查询时） | `keyword`（内置） | 1 个 term = 原始完整值 |

### `ignore_above: 256` 为什么要设

keyword 子字段存的是**整个值当一个 term**。如果有人往 skuName 里塞一个 5000 字的描述，那一个 term 会把 term 字典撑爆、占满 JVM 堆内存。`ignore_above` 超过阈值直接不索引 keyword 子字段——text 主字段照索引不误。

---

## 4. Query DSL 核心 9 种查询

以下示例都针对上面的 `shop_products` 索引。

### 4.1 match —— 全文搜索（会分词）

`match` 会**对查询串和目标字段都跑 analyzer**，然后对产生的 term 做布尔 AND/OR 合并。

```http
POST shop_products/_search
{
  "query": {
    "match": {
      "skuName": {
        "query": "iPhone 5G",
        "operator": "and"
      }
    }
  }
}
```

| 文档 skuName | 索引后的 terms | 查询 `"iPhone 5G"` 经 ik_smart 分词 | 命中？ |
|-------------|---------------|-------------------------------------|--------|
| `"Apple iPhone 17 Pro 5G 远峰蓝"` | `["apple", "iphone", "17", "pro", "5g", "远峰蓝"]` | `["iphone", "5g"]` | ✅ 两个 term 都在 |
| `"Huawei Pura 70 Pro"` | `["huawei", "pura", "70", "pro"]` | `["iphone", "5g"]` | ❌ 一个都不在 |

### 4.2 match_phrase —— 短语匹配（分词 + 相邻）

`match_phrase` 也分词，但**强制要求 term 相邻**。适合精确产品线。

```http
POST shop_products/_search
{
  "query": {
    "match_phrase": {
      "skuName": "iPhone 17 Pro"
    }
  }
}
```

- ✅ 匹配 `"Apple iPhone 17 Pro 5G"` —— `"iphone"`, `"17"`, `"pro"` 连续出现
- ❌ 不匹配 `"iPhone Pro Max 17"` —— term 都在但不相邻
- ✅ 加 `"slop": 1` 允许隔 1 个词 —— `"iPhone 17 Pro"` 带 slop=1 能匹配 `"iPhone 17 Ultra Pro"`

### 4.3 term —— 精确值（**不分词**）

`term` **不跑任何 analyzer**，它在倒排索引里直接找你传入的**原始值**。

```http
POST shop_products/_search
{
  "query": {
    "term": {
      "brand": "Apple"
    }
  }
}
```

| 查询 | 目标字段 | 命中？ | 原因 |
|------|---------|--------|------|
| `"term": { "brand": "Apple" }` | brand 是 keyword ✅ | ✅ | keyword 字段存了 `"Apple"` 一个 term；term 查询找 `"Apple"` 精确值 |
| `"term": { "skuName": "iPhone 17" }` | skuName 是 text ❌ | ❌ | text 字段存了 `["iphone", "17"]` 两个 term；根本不存在 `"iPhone 17"` 这个 term |
| `"term": { "skuName.keyword": "Apple iPhone 17 Pro 5G" }` | skuName.keyword ✅ | ✅ | keyword 子字段把整个字符串当一个 term 存 |

**黄金法则**：`term` / `terms` **只用在 keyword 字段或 keyword 子字段上**。text 字段用 `match` / `match_phrase`。

### 4.4 terms —— 精确值 IN 查询

```http
POST shop_products/_search
{
  "query": {
    "terms": {
      "brand": ["Apple", "Huawei", "Xiaomi"]
    }
  }
}
```

返回 brand 等于三个值中**任意一个**的文档。用户勾多个复选框（多选平台、多选品牌）时用这个。

### 4.5 bool —— 组合多个查询

`bool` 让你把多个子句自由组合。这是实际电商搜索里最常用的——关键词 + 品牌筛选 + 价格区间 + 分类。
**只有当一个文档满足布尔查询的所有子查询条件时，ElasticSearch引擎才认为该文档满足查询条件**

| 子句 | 语义                                                   |
|------|------------------------------------------------------|
| `must` | 必须全部命中（逻辑 **AND**），**影响相关性分数**                       |
| `should` | 至少命中一个（逻辑 **OR**），影响分数;当没有指定must子句的时候，should至少满足一个条件 |
| `filter` | 必须命中但**不影响分数**（ES 会缓存，速度更快）                          |
| `must_not` | 必须**不**命中，不影响分数                                      |

```http
POST shop_products/_search
{
  "query": {
    "bool": {
      "must": [
        { "match": { "skuName": { "query": "iPhone 5G", "operator": "and" } } }
      ],
      "filter": [
        { "term":  { "brand": "Apple" } },
        { "range": { "price": { "gte": 5000, "lte": 10000 } } },
        { "term":  { "catalog3Id": 486 } }
      ],
      "must_not": [
        { "term": { "skuName.keyword": "iPhone 16" } }
      ]
    }
  }
}
```

### 4.6 multi_match —— 多 text 字段搜索

用户敲 `"iPhone"`，你想同时搜 skuName 和 skuDesc：

```http
POST shop_products/_search
{
  "query": {
    "multi_match": {
      "query": "iPhone",
      "fields": ["skuName^3", "skuDesc"],
      "type": "best_fields"
    }
  }
}
```

- `skuName^3` —— **boost 权重**：skuName 里命中值 3 倍于 skuDesc 里命中
- `best_fields` —— 取最高分之字段的分数（默认）；其他类型：`most_fields`（求和）、`cross_fields`（把多字段当一个大字段搜，适合 author + title 组合搜）

### 4.7 highlight —— 返回命中片段

```http
POST shop_products/_search
{
  "query": { "match": { "skuName": "iPhone" } },
  "highlight": {
    "fields": {
      "skuName": { "number_of_fragments": 0 }
    }
  }
}
```

返回：
```json
{
  "hits": {
    "hits": [{
      "_source":  { "skuName": "Apple iPhone 17 Pro 5G 远峰蓝" },
      "highlight": { "skuName": ["Apple <em>iPhone</em> 17 Pro 5G 远峰蓝"] }
    }]
  }
}
```

`number_of_fragments: 0` 返回**完整字段**用 `<em>` 包裹命中词，不是只截一小段 snippet。商品列表场景刚好需要完整商品名 + 关键词高亮。

### 4.8 range —— 数值/区间过滤

```http
POST shop_products/_search
{
  "query": {
    "range": {
      "price": { "gte": 100, "lte": 500 }
    }
  }
}
```

| 操作符 | 含义 |
|--------|------|
| `gte` | >= |
| `gt`  | >  |
| `lte` | <= |
| `lt`  | <  |

### 4.9 aggregations —— 分组统计

聚合**必须**在 keyword 字段（或数值/日期字段）上做，text 字段默认禁用 fielddata。

#### 示例 1：by_brand —— terms 按品牌分组计数

商品列表页左边栏的品牌筛选计数就用这个——返回每个品牌有多少个 SKU，前端根据它决定哪些品牌复选框可选。

```http
POST shop_products/_search
{
  "size": 0,
  "aggs": {
    "by_brand": {                           // ← 自定义名称，随便起
      "terms": {
        "field": "brand",                   // keyword 字段，直接用 brand（不是 brand.keyword）
        "size": 10                          // 最多返回 10 个 bucket，超过部分合并进 sum_other_doc_count
      }
    }
  }
}
```

**实际返回**（shop_products 12 条数据）：

```json
{
  "hits": { "hits": [] },
  "aggregations": {
    "by_brand": {
      "doc_count_error_upper_bound": 0,     // 跨分片聚合可能不准，单分片（我们的场景）一定是 0
      "sum_other_doc_count": 0,             // 超过 size=10 的 bucket 被合并的文档数
      "buckets": [
        { "key": "Apple",  "doc_count": 6 },  // ← Apple 6 条（手机 4 + 耳机 1 + 电脑 1）
        { "key": "Huawei", "doc_count": 2 },
        { "key": "Xiaomi", "doc_count": 2 },
        { "key": "ASUS",   "doc_count": 1 },
        { "key": "Sony",   "doc_count": 1 }
      ]
    }
  }
}
```

| bucket 字段 | 含义 |
|-------------|------|
| `key` | 分组值（brand 的实际值） |
| `doc_count` | 该组文档数 |
| `doc_count_error_upper_bound` | 分片间合并的误差上限，单分片时为 0 |
| `sum_other_doc_count` | 超过 `"size"` 参数的 bucket 被合并的总数 |

#### 示例 2：price_buckets —— range 按价格区间分档

商品页价格滑块的区间计数——前端直接用 buckets 渲染滑块下方的"1999 以下 / 2000-8000 / 8000 以上"三档文案。

```http
POST shop_products/_search
{
  "size": 0,
  "aggs": {
    "price_buckets": {                      // ← 自定义名称
      "range": {
        "field": "price",                   // 数值字段，scaled_float 自动还原成原始价格
        "ranges": [
          { "to": 2000 },                   // 0 ~ 2000
          { "from": 2000, "to": 8000 },     // 2000 ~ 8000（左闭右开）
          { "from": 8000 }                  // 8000 ~ ∞
        ]
      }
    }
  }
}
```

**实际返回**（shop_products 12 条数据）：

```json
{
  "aggregations": {
    "price_buckets": {
      "buckets": [
        { "key": "*-2000.0",   "to": 2000.0,           "doc_count": 2 },
        { "key": "2000.0-8000.0", "from": 2000.0, "to": 8000.0, "doc_count": 6 },
        { "key": "8000.0-*",   "from": 8000.0,         "doc_count": 4 }
      ]
    }
  }
}
```

| 区间 | 命中哪几条 | 数量 |
|------|-----------|------|
| `*-2000` | 2001 AirPods 1899、1008 Redmi Note 1999 | 2 |
| `2000-8000` | 1003 iPhone 17 5999、1004 iPhone 16 Pro 7999、1005 Pura 70 Pro 6999、1006 Mate 60 Pro 6499、1007 小米 15 Pro 4999、2002 Sony XM6 2899 | 6 |
| `8000-*` | 1001/1002 iPhone 17 Pro 8999/9999、3001 ASUS ROG 14999、3002 MacBook Pro 27999 | 4 |

#### 示例 3：嵌套聚合 —— 每个品牌的平均价 + 最便宜的 SKU

复杂统计：按品牌分组后，每个 bucket 内再做两件事——算该品牌的**平均价格**、找出该品牌**最便宜的一条**（top_hits + sort asc）。

```http
POST shop_products/_search
{
  "size": 0,
  "aggs": {
    "by_brand": {
      "terms": { "field": "brand", "size": 5 },
      "aggs": {                              // ← 嵌套子聚合，每个 bucket 内跑
        "avg_price": {                       // ← 自定义名称：平均价
          "avg": { "field": "price" }
        },
        "top_sku": {                         // ← 自定义名称：最便宜的一条
          "top_hits": {
            "size": 1,
            "sort": [{ "price": { "order": "asc" } }],
            "_source": ["skuName", "price"]  // ← 只返回这两个字段，省带宽
          }
        }
      }
    }
  }
}
```

**实际返回**（部分摘 Apple / Huawei 两个品牌）：

```json
{
  "aggregations": {
    "by_brand": {
      "buckets": [
        {
          "key": "Apple",                     // 按 brand 分组
          "doc_count": 6,                     // Apple 共 6 条
          "avg_price": { "value": 10482.33 }, // ← Apple 6 条平均价 ≈ 10482
          "top_sku": {                        // ← Apple 最便宜的一条
            "hits": { "hits": [{
              "_id": "2001",
              "_source": {
                "skuName": "Apple AirPods Pro 3代 主动降噪",
                "price": 1899.0
              },
              "sort": [1899.0]
            }]}
          }
        },
        {
          "key": "Huawei",
          "doc_count": 2,
          "avg_price": { "value": 6749.0 },   // (6999 + 6499) / 2
          "top_sku": { "hits": { "hits": [{
            "_id": "1006",
            "_source": {
              "skuName": "Huawei Mate 60 Pro 5G",
              "price": 6499.0
            },
            "sort": [6499.0]
          }]}}
        }
      ]
    }
  }
}
```

**嵌套聚合的返回结构**：子聚合用它自己的**自定义名称**作为 key（`avg_price` / `top_sku`），和外层 `by_brand` 是完全独立的名字空间。

---

| 聚合 | 返回什么 | 典型用途 |
|------|---------|---------|
| `terms` | 每个 distinct 值的文档数 | 品牌筛选、分类筛选（商品页左边栏） |
| `range` | 每个数值区间的文档数 | 价格滑块分档（100 以下 / 100-500 / 500 以上） |
| `avg` / `min` / `max` / `sum` | 单一数值 | 某个分类下的价格统计 |
| `cardinality` | 近似 distinct 数量 | "这个分类下有多少种品牌？" |
| `top_hits` | 每个 bucket 的 top N | "每个品牌最便宜的 2 个 SKU" |

### 聚合名称规则（重要！可随便写）

DSL 里的 `by_brand`、`price_buckets` 是**你自己起的名称**，可以任意取——英文、中文、数字都行，ES 不做任何限制。它的作用只有两个：

1. **标识返回值**——ES 原样把这个名字放进 response JSON 里
2. **客户端解析用**——Java 代码里 `response.getAggregations().get("by_brand")` 必须和 DSL 里的名字一致

```json
"aggs": {
  "by_brand": { ... }     // ← by_brand 是你起的，改成 hello / a1 / "这是中文" 都能跑
}
```

#### 三层结构

```
aggs                    ← ES 保留字，固定不能改
  ├── <自定义名称>      ← 你起的，任意
  │     ├── <聚合类型>  ← ES 内置枚举（terms / range / avg / top_hits / ...）
  │     └── <配置>
  └── <自定义名称>      ← 另一个，也是任意
        └── ...
```

#### 和 SQL 的类比

```sql
SELECT brand AS by_brand,
       COUNT(*) AS cnt
FROM shop_products
GROUP BY brand
--            ^^^^^^^^^^
--   AS 后的别名 = ES 里的自定义名称
```

#### 嵌套聚合（名字层级也是自己定）

```json
"aggs": {
  "by_brand": {                         // 第 1 层：自定义
    "terms": { "field": "brand" },
    "aggs": {                            // 每个 bucket 内再聚合
      "top_sku": { "top_hits": {} },     // 第 2 层：自定义
      "avg_price": { "avg": {} }         // 第 2 层：自定义
    }
  }
}
```

返回结构：
```json
"aggregations": {
  "by_brand": {
    "buckets": [{
      "key": "Apple",
      "avg_price": { "value": 9133.0 },   // ← 用它自己的名字
      "top_sku": { "_source": {...} }
    }]
  }
}
```

#### 命名约定（不是强制，业界习惯）

| 聚合类型 | 推荐 | 反例（能跑但难读） |
|---------|------|------------------|
| terms 按 brand | `by_brand` / `brand_terms` | `hello` / `a1` |
| range 价格区间 | `price_buckets` / `price_range` | `abc` |
| avg 平均价格 | `avg_price` | `p1` |

### 4.10 准备测试数据（_bulk）

> 想在本地跑通 §4 和 §5 所有查询？按下面三步建好 `shop_products` 索引 + 灌 12 条商品，每个查询示例都已实测命中正确。

**前提**：ES 容器在跑 + IK 插件已装。如果还没装 IK，回看 §3。

#### Step 1：删旧索引（如果存在）

```bash
curl -s -X DELETE 'http://127.0.0.1:9200/shop_products'
```

#### Step 2：建索引 + mapping

```http
PUT shop_products
{
  "settings": {
    "number_of_shards": 1,
    "number_of_replicas": 0
  },
  "mappings": {
    "properties": {
      "skuId":        { "type": "long" },
      "skuName":      { "type": "text", "analyzer": "ik_max_word", "search_analyzer": "ik_smart", "fields": { "keyword": { "type": "keyword", "ignore_above": 256 } } },
      "skuDesc":      { "type": "text", "analyzer": "ik_max_word", "search_analyzer": "ik_smart" },
      "brand":        { "type": "keyword" },
      "category":     { "type": "keyword" },
      "catalog3Id":   { "type": "long" },
      "price":        { "type": "scaled_float", "scaling_factor": 100.0 },
      "stock":        { "type": "integer" },
      "tags":         { "type": "keyword" },
      "createTime":   { "type": "date", "format": "yyyy-MM-dd||yyyy-MM-dd'T'HH:mm:ss||epoch_millis" }
    }
  }
}
```

#### Step 3：_bulk 灌入 12 条商品

```bash
curl -s -X POST 'http://127.0.0.1:9200/_bulk' \
  -H 'Content-Type: application/x-ndjson' \
  -d '
{"index":{"_index":"shop_products","_id":"1001"}}
{"skuId":1001,"skuName":"Apple iPhone 17 Pro 5G 远峰蓝 256G","skuDesc":"苹果最新旗舰，A19 Pro 芯片，钛金属机身，支持 5G 网络","brand":"Apple","category":"手机","catalog3Id":486,"price":8999.00,"stock":50,"tags":["新品","5G","旗舰"],"createTime":"2026-12-01T10:00:00"}
{"index":{"_index":"shop_products","_id":"1002"}}
{"skuId":1002,"skuName":"Apple iPhone 17 Pro 5G 远峰蓝 512G","skuDesc":"苹果最新旗舰，大内存版本","brand":"Apple","category":"手机","catalog3Id":486,"price":9999.00,"stock":30,"tags":["新品","5G","旗舰","大内存"],"createTime":"2026-12-01T10:00:00"}
{"index":{"_index":"shop_products","_id":"1003"}}
{"skuId":1003,"skuName":"Apple iPhone 17 5G 粉色 128G","skuDesc":"iPhone 17 标准版，5G 网络，粉色外观","brand":"Apple","category":"手机","catalog3Id":486,"price":5999.00,"stock":80,"tags":["新品","5G"],"createTime":"2026-12-01T10:00:00"}
{"index":{"_index":"shop_products","_id":"1004"}}
{"skuId":1004,"skuName":"Apple iPhone 16 Pro Max 5G","skuDesc":"上一代旗舰，iPhone 16 Pro Max，5G 支持","brand":"Apple","category":"手机","catalog3Id":486,"price":7999.00,"stock":120,"tags":["5G","旗舰"],"createTime":"2026-09-01T10:00:00"}
{"index":{"_index":"shop_products","_id":"1005"}}
{"skuId":1005,"skuName":"Huawei Pura 70 Pro 5G 墨黑","skuDesc":"华为影像旗舰，超感知影像系统","brand":"Huawei","category":"手机","catalog3Id":486,"price":6999.00,"stock":60,"tags":["5G","影像旗舰"],"createTime":"2026-04-01T10:00:00"}
{"index":{"_index":"shop_products","_id":"1006"}}
{"skuId":1006,"skuName":"Huawei Mate 60 Pro 5G","skuDesc":"华为 Mate 60 Pro，卫星通信","brand":"Huawei","category":"手机","catalog3Id":486,"price":6499.00,"stock":45,"tags":["5G","卫星通信"],"createTime":"2025-10-01T10:00:00"}
{"index":{"_index":"shop_products","_id":"1007"}}
{"skuId":1007,"skuName":"Xiaomi 15 Pro 5G 钛合金版","skuDesc":"小米 15 系列旗舰，徕卡影像","brand":"Xiaomi","category":"手机","catalog3Id":486,"price":4999.00,"stock":100,"tags":["5G","徕卡"],"createTime":"2026-02-01T10:00:00"}
{"index":{"_index":"shop_products","_id":"1008"}}
{"skuId":1008,"skuName":"Xiaomi Redmi Note 14 Pro 5G","skuDesc":"红米性价比之选，5G 手机","brand":"Xiaomi","category":"手机","catalog3Id":486,"price":1999.00,"stock":200,"tags":["5G","性价比"],"createTime":"2026-06-01T10:00:00"}
{"index":{"_index":"shop_products","_id":"2001"}}
{"skuId":2001,"skuName":"Apple AirPods Pro 3代 主动降噪","skuDesc":"苹果最新降噪耳机，USB-C 接口","brand":"Apple","category":"耳机","catalog3Id":487,"price":1899.00,"stock":300,"tags":["降噪","无线"],"createTime":"2026-11-01T10:00:00"}
{"index":{"_index":"shop_products","_id":"2002"}}
{"skuId":2002,"skuName":"Sony WH-1000XM6 头戴式降噪耳机","skuDesc":"索尼顶级降噪头戴耳机，续航 40 小时","brand":"Sony","category":"耳机","catalog3Id":487,"price":2899.00,"stock":150,"tags":["降噪","头戴"],"createTime":"2026-08-01T10:00:00"}
{"index":{"_index":"shop_products","_id":"3001"}}
{"skuId":3001,"skuName":"ASUS ROG 玩家国度游戏本 240Hz","skuDesc":"华硕 ROG 游戏本，RTX 4070，240Hz 高刷屏","brand":"ASUS","category":"电脑","catalog3Id":488,"price":14999.00,"stock":20,"tags":["游戏本","高刷"],"createTime":"2026-03-01T10:00:00"}
{"index":{"_index":"shop_products","_id":"3002"}}
{"skuId":3002,"skuName":"Apple MacBook Pro 16寸 M4 Max","skuDesc":"苹果顶级笔记本，M4 Max 芯片","brand":"Apple","category":"电脑","catalog3Id":488,"price":27999.00,"stock":15,"tags":["旗舰","移动工作站"],"createTime":"2026-10-01T10:00:00"}
'
```

#### Step 4：验证

```bash
# 文档总数应该是 12
curl -s 'http://127.0.0.1:9200/shop_products/_count'

# 跑 §5 的完整搜索
curl -s 'http://127.0.0.1:9200/shop_products/_search' \
  -H 'Content-Type: application/json' \
  -d '{"query":{"bool":{"must":[{"match":{"skuName":{"query":"iPhone 5G","operator":"and"}}}],"filter":[{"term":{"catalog3Id":486}},{"range":{"price":{"gte":5000,"lte":12000}}}]}},"sort":[{"price":{"order":"asc"}}],"highlight":{"fields":{"skuName":{"number_of_fragments":0}}},"aggs":{"brands":{"terms":{"field":"brand","size":10}}}}'
```

如果返回 `"errors":false` + `"hits":` 有数据，说明数据就绪，可以跑 §4 的所有查询示例。

### 12 条数据一览

| _id | 品牌 | 分类 | catalog3Id | 价格 | 设计目的 |
|-----|------|------|-----------|------|---------|
| 1001 | Apple | 手机 | 486 | 8999 | match "iPhone 5G" AND 命中 / term brand 命中 / bool filter + highlight |
| 1002 | Apple | 手机 | 486 | 9999 | 同上 |
| 1003 | Apple | 手机 | 486 | 5999 | 同上 + price 区间边界 5000-12000 |
| 1004 | Apple | 手机 | 486 | 7999 | must_not 排除 iPhone 16 的反例 |
| 1005 | Huawei | 手机 | 486 | 6999 | terms brand [Apple,Huawei,Xiaomi] + bool filter |
| 1006 | Huawei | 手机 | 486 | 6499 | 同上 |
| 1007 | Xiaomi | 手机 | 486 | 4999 | 同上 + range price 边界 5000 |
| 1008 | Xiaomi | 手机 | 486 | 1999 | range 100-500 应 0 命中的低价位 |
| 2001 | Apple | 耳机 | 487 | 1899 | multi_match "降噪" 命中 + 不同 catalog3Id |
| 2002 | Sony | 耳机 | 487 | 2899 | 同上 |
| 3001 | ASUS | 电脑 | 488 | 14999 | aggs range 8000+ 档 / 不同 category |
| 3002 | Apple | 电脑 | 488 | 27999 | 同上 + 最高价位 |

---

## 5. 完整商品搜索示例

> **前提**：已按 §4.10 Step 2+3 建好索引 + 灌好 12 条测试数据。

### 搜索：关键词 + 筛选 + 高亮 + 聚合（商品列表页全链路）

```http
POST shop_products/_search
{
  "query": {
    "bool": {
      "must": [{ "match": { "skuName": { "query": "iPhone 5G", "operator": "and" } } }],
      "filter": [
        { "term":  { "catalog3Id": 486 } },
        { "range": { "price": { "gte": 5000, "lte": 12000 } } }
      ]
    }
  },
  "sort":    [{ "price": { "order": "asc" } }],
  "from": 0, "size": 8,
  "highlight": { "fields": { "skuName": { "number_of_fragments": 0 } } },
  "aggs": {
    "brands": { "terms": { "field": "brand", "size": 10 } }
  }
}
```

### 拆解

| 部分 | 作用 |
|------|------|
| `must` match skuName | 关键词搜索——IK 分词，AND 操作符两个 term 都要命中 |
| `filter` catalog3Id + price | 结构化筛选——可缓存、不影响分数 |
| `sort` price asc | 按价格升序 |
| `from` / `size` | 分页（默认 from=0, size=10；ES 限制 from+size ≤ 10000，深翻页用 `search_after`） |
| `highlight` skuName | 给返回结果的完整商品名包 `<em>` |
| `aggs` brands | 左栏品牌计数——前端根据它展示哪些品牌复选框可选 |

---

## 6. 常见坑

| # | 现象 | 根因 | 修复 |
|---|------|------|------|
| 1 | term 查 text 字段 → 0 条命中 | text 字段存的是**分词后的 term**，不是你传入的原始字符串 | text 用 `match`，keyword 字段 / `.keyword` 子字段用 `term` |
| 2 | `Fielddata is disabled on text fields` | 在 text 字段上做聚合或排序 | 聚合 / 排序在 `.keyword` 子字段上做，别碰 text 主字段 |
| 3 | `Could not find analyzer [ik_max_word]` | IK 插件没装或版本不对 | 装和 ES 镜像 tag 匹配的 IK 版本，重启容器 |
| 4 | `ignore_above` 静默没索引 keyword 子字段 | 字段值超过 256 字符 | 调大 `ignore_above` 或反思这个长字符串是否真的需要 keyword 索引 |
| 5 | 深翻页（第 10001 页）→ `Result window is too large` | ES 把 from+size 范围的全部 hits 加载进内存 | 换 `search_after`（游标式翻页） |
| 6 | `minimum_should_match` 不生效 | 只有 should 没有 must/filter 时，ES 把所有 should 默认当成 OR（至少命中 1 个） | 加 `"minimum_should_match": "2"`，或 should 必须和 must/filter 配对 |
| 7 | `_delete_by_query` 用 DELETE 方法 | ES 要求带 body 的操作必须 POST，DELETE body 被静默忽略 | 一律用 `POST /index/_delete_by_query` |

---

## 7. 速查表

### 查询选型表

| 我想…… | 字段类型 | 用 |
|--------|---------|-----|
| 全文搜用户关键词 | `text` | `match` / `multi_match` |
| 精确短语匹配（相邻才命中） | `text` | `match_phrase` |
| 精确值匹配一个 | `keyword` | `term` |
| 精确值匹配多个（IN） | `keyword` | `terms` |
| 区间过滤（价格、日期） | `numeric` / `date` | `range` |
| 组合多条件 | 任意 | `bool` + `must` / `filter` / `should` / `must_not` |
| 分组计数 | `keyword` / 数值 | `aggs.terms` / `aggs.range` |
| 返回命中高亮片段 | `text`（只能在 must/should 里，filter 不生效） | `highlight` |

### Mapping 里三个 analyzer 属性

| 属性 | 什么时候跑 | 什么时候改 |
|------|-----------|-----------|
| `analyzer` | **索引时**（写入） | 中文 text 字段设成 `ik_max_word` |
| `search_analyzer` | **查询时**（读取） | 中文 text 字段设成 `ik_smart` |
| `search_quote_analyzer` | **match_phrase 内部** | 默认就是 `search_analyzer`，一般不用改 |
