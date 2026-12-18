# Elasticsearch CRUD 操作

> 以下示例基于 **ES 7.17.x**，Kibana Dev Tools 或直接 `curl` 均可执行。

---

## 0. 先建索引（Put Mapping）

相当于 MySQL 的 `CREATE TABLE`。

```http
# PUT /索引名
PUT products
{
  "mappings": {
    "properties": {
      "name": {
        "type": "text"
      },
      "brand": {
        "type": "keyword"
      },
      "price": {
        "type": "double"
      },
      "stock": {
        "type": "integer"
      },
      "category": {
        "type": "keyword"
      },
      "createTime": {
        "type": "date"
      }
    }
  }
}
```

> ⚠️ JSON 不允许 `//` 或 `/* */` 注释，写 DSL 时不要加注释，否则 ES 会返回 `parse_exception`。

---

## 1. 新增（Create）

相当于 MySQL 的 `INSERT INTO`。

```http
# POST /索引名/_doc/{文档ID}
# 文档ID 可以自己指定，也可以不传让 ES 自动生成（用 POST /products/_doc 不加 ID）
POST products/_doc/1001
{
  "name": "Apple iPhone 17 Pro",
  "brand": "Apple",
  "price": 8999,
  "stock": 100,
  "category": "手机",
  "createTime": "2026-12-17T10:00:00"
}
```

返回：
```json
{
  "_index": "products",
  "_type": "_doc",
  "_id": "1001",
  "_version": 1,
  "result": "created",
  "_shards": { "total": 2, "successful": 1, "failed": 0 },
  "_seq_no": 0,
  "_primary_term": 1
}
```

### 关键点

- URL 里的 `1001` 是 ES 文档的 **`_id`**（元数据，唯一标识），**不是**文档字段。
- 文档里的字段（如 `name`、`brand`）才会被搜索。可以有一个叫 `id` 的字段，但和 URL 的 `_id` 是两回事。
- 同一个 `_id` 再 POST → 报 `version_conflict_engine_exception`（拒绝重复创建）。要用更新 API 而非重复 POST。

---

## 2. 查询（Read）

### 2.1 按 ID 精确查询

相当于 MySQL 的 `SELECT * FROM products WHERE _id = ?`。

```http
GET products/_doc/1001
```

### 2.2 查询全部（match_all）

> ⚠️ ES 官方推荐 `_search` 用 **POST**（HTTP 规范不建议 GET 带请求体，部分代理会拦截）。GET 也能跑，但写 POST 最稳。

相当于 MySQL 的 `SELECT * FROM products LIMIT 10`。

```http
POST products/_search
{
  "query": {
    "match_all": {}
  }
}
```

返回：
```json
{
  "hits": {
    "total": { "value": 1, "relation": "eq" },
    "hits": [
      {
        "_index": "products",
        "_type": "_doc",
        "_id": "1001",
        "_score": 1.0,
        "_source": {
          "name": "Apple iPhone 17 Pro",
          "brand": "Apple",
          "price": 8999,
          "stock": 100,
          "category": "手机",
          "createTime": "2026-12-17T10:00:00"
        }
      }
    ]
  }
}
```

### 2.3 条件查询

```http
# term：keyword 字段精确匹配
POST products/_search
{
  "query": {
    "term": { "brand": "Apple" }
  }
}

# match：text 字段全文搜索（会走分词器）
POST products/_search
{
  "query": {
    "match": { "name": "iPhone" }
  }
}

# 多条件 bool
POST products/_search
{
  "query": {
    "bool": {
      "must":     [ { "match":  { "name": "iPhone"  } } ],
      "filter":   [ { "term":   { "brand": "Apple"  } },
                    { "range": { "price": { "lte": 10000 } } } ]
    }
  }
}
```

### 2.4 常用参数

```http
# 分页 + 只返回部分字段 + 排序
POST products/_search
{
  "from": 0,
  "size": 10,
  "sort":  [ { "price": { "order": "desc" } } ],
  "_source": ["name", "price", "brand"],
  "query": { "match_all": {} }
}
```

---

## 3. 更新（Update）

### 3.1 部分更新（推荐）

只改指定字段，其他字段保留，版本号 +1。

相当于 MySQL 的 `UPDATE products SET price=?, stock=? WHERE _id=?`。

```http
POST products/_update/1001
{
  "doc": {
    "price": 8599,
    "stock": 80
  }
}
```

返回 `"result": "updated"`。如果字段不存在会自动新增。

### 3.2 全量覆盖（PUT）

⚠️ 这会**覆盖整个 `_source`**，没写的字段会丢失。相当于 MySQL 的 `REPLACE INTO`。

```http
PUT products/_doc/1001
{
  "name": "Apple iPhone 17 Pro",
  "brand": "Apple",
  "price": 8599,
  "category": "手机"
}
```

上面这个请求执行后，`stock` 和 `createTime` 就没了。**慎用**，除非你明确知道自己在做全量替换。

### 3.3 不存在则插入（upsert）

```http
POST products/_update/1001
{
  "doc": { "price": 8599 },
  "upsert": {
    "name": "Apple iPhone 17 Pro",
    "brand": "Apple",
    "price": 8599,
    "stock": 100,
    "category": "手机",
    "createTime": "2026-12-17T10:00:00"
  }
}
```

逻辑：如果 `_id=1001` 已存在，按 `doc` 更新；不存在，按 `upsert` 创建。

---

## 4. 删除（Delete）

### 4.1 按 ID 删除

相当于 MySQL 的 `DELETE FROM products WHERE _id = ?`。

```http
DELETE products/_doc/1001
```

### 4.2 条件批量删除

⚠️ 用 **POST**，不要用 `DELETE` 带 body（HTTP 规范不允许 body，部分代理会丢弃）。

相当于 MySQL 的 `DELETE FROM products WHERE brand = ?`。

```http
POST products/_delete_by_query
{
  "query": {
    "term": { "brand": "Xiaomi" }
  }
}
```

### 4.3 删除整个索引

相当于 MySQL 的 `DROP TABLE`。**删了不可恢复**。

```http
DELETE products
```

### 4.4 清空索引数据（保留 mapping）

```http
POST products/_delete_by_query
{
  "query": { "match_all": {} }
}
```

---

## 5. CRUD 速查表

| 操作 | ES 方法 + 路径 | MySQL 类比 | 特点 |
|------|---------------|-----------|------|
| 建索引 | `PUT /products` | `CREATE TABLE` | 只建 mapping |
| 新增 | `POST /products/_doc/1001` | `INSERT` | 同 ID 重复 POST → 报错 |
| 按 ID 查 | `GET /products/_doc/1001` | `SELECT ... WHERE _id` | 返回 `_source` |
| 条件查 | `POST /products/_search` | `SELECT ... WHERE ...` | `query` + 可选 `from/size/sort` |
| 部分更新 | `POST /products/_update/1001` | `UPDATE ... SET` | 只改 `doc` 内字段，其余保留 |
| 全量覆盖 | `PUT /products/_doc/1001` | `REPLACE INTO` | **整个 `_source` 被替换**，字段可能丢失 |
| 按 ID 删 | `DELETE /products/_doc/1001` | `DELETE WHERE _id` | - |
| 条件批量删 | `POST /products/_delete_by_query` | `DELETE WHERE ...` | **必须 POST**，别用 DELETE 带 body |
| 删索引 | `DELETE /products` | `DROP TABLE` | 连同 mapping 一起没 |
| 清空数据 | `POST /products/_delete_by_query` + `match_all` | `TRUNCATE` | mapping 保留 |

---

## 6. 常见坑

| 现象 | 原因 | 解决 |
|------|------|------|
| `parse_exception` / `Unexpected character '/'` | JSON 里写了 `//` 或 `/* */` 注释 | 删掉注释，ES REST API 不接受带注释的 JSON |
| `version_conflict_engine_exception` 新建时报错 | `_id` 已存在却用了 POST（不是 `_update`） | 用 `_update` 或换个新 `_id` |
| 字段值明明存在却搜不到 | 用错了字段类型：keyword 字段拿去 match 分词，或 text 字段拿去 term 精确匹配 | text 用 `match`，keyword 用 `term` |
| 全量更新后字段丢失 | 误把 `PUT /_doc/{id}` 当成部分更新 | 部分更新必须用 `POST /_update/{id}` + `doc` |
| `_delete_by_query` 执行超时 | 数据量大时一次性删 | 加 `?wait_for_completion=false` 异步执行，或按批次循环 |
| `_id` 和文档里的 `id` 字段混淆 | URL 的 `_id` 是元数据，`_source` 里的 `id` 是普通字段 | 建议 URL 用数字 ID 当主键，文档里另加 `bizId` 之类业务 ID |
