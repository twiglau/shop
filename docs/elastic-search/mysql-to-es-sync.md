# MySQL → Elasticsearch 数据同步方案

> 为什么 shop-a 用的一次性 Test 类不是企业级做法、5 种主流方案的架构对比 + shop 项目分阶段落地路径。

---

## 0. shop-a 的做法（不是企业级，不推荐）

shop-a 在 `ImportDataToESTest.java` 里写了一次性手动导入：

```java
@Test
public void importData() {
    List<SkuInfo> skuList = productClient.findAll(486L);  // Feign 拉 MySQL
    searchSkuInfoList.forEach(searchSkuInfoRepository::save);  // 单条 save，不是 bulk
}
```

**4 个问题**：

| # | 问题 | 说明 |
|---|------|------|
| 1 | 只跑一次，后续变更完全不同步 | MySQL 新增 SKU、改价格、删 SKU，ES 都不知道 |
| 2 | 单条 save 不是 bulk | 1 万条商品发 1 万次 HTTP 请求，应该 `saveAll()` |
| 3 | Feign findAll 全量拉 | 数据量大时会 OOM，应该分页 `findByPage(pageable)` |
| 4 | 没有删除同步 | MySQL 删了 SKU，ES 里这条还在，前端会出现"点进去 404"的幽灵数据 |

---

## 1. 5 种企业级方案全景

```
方案 A：双写（应用层同步写两边）
方案 B：Canal / Debezium（监听 binlog 异步同步）  ← 最主流
方案 C：Logstash / Kafka Connect JDBC Connector（定时轮询）
方案 D：Outbox Pattern + CDC（双保险强一致）
方案 E：定时全量/增量任务（最简单）
```

### 方案速查表（一页看懂）

| 方案 | 延迟 | 覆盖 DELETE | 耦合度 | 运维复杂度 | 适用场景 |
|------|------|------------|--------|-----------|---------|
| A 双写（Feign 通知） | 毫秒 | ❌ 要额外处理 | 🔴 高（product 知道 search 存在） | 低 | 小规模起步，后续要重构 |
| B Canal + Kafka CDC | 秒级 | ✅ binlog 自带 | ✅ 低（完全解耦） | 🔴 高 | 生产环境（电商、内容搜索） |
| C Logstash JDBC 轮询 | 分钟 | ⚠️ 靠 update_time 查不到删除 | ✅ 低 | 🟡 中 | 不想改 MySQL 配置的场景 |
| D Outbox + CDC | 秒级 | ✅ binlog 监听 outbox | 🟡 中（要改业务表加 outbox） | 🔴 高 | 多下游消费同一业务事件 |
| E 定时增量任务 | 分钟 | ❌ 查不到删除 | ✅ 低 | 低 | 低 QPS、表有 update_time 字段 |

---

## 2. 方案 A：双写（Synchronous Dual Write）

shop-product-provider 写 MySQL **成功后立刻**调 Feign 通知 shop-search-provider 重建 ES。

### 时序

```
shop-product-provider                    shop-search-provider           ES
       │                                         │                      │
       │ ① INSERT sku_info (MySQL)               │                      │
       │────────────────── commit 成功 ──────────│                      │
       │                                         │                      │
       │ ② Feign：reindexSku(skuId)              │                      │
       │────────────────────────────────────────►│                      │
       │                                         │                      │
       │                                         │ ③ 查完整 SKU 数据    │
       │                                         │   bulk upsert ES     │
       │                                         │─────────────────────►│
```

### 代码骨架

```java
// shop-product-provider — SKUServiceImpl
@Transactional(rollbackFor = Exception.class)
public void saveSkuInfo(SkuInfo skuInfo) {
    skuMapper.insert(skuInfo);                      // ① 写 MySQL
    try {
        searchClient.reindexSku(skuInfo.getId());  // ② Feign 通知（建议异步，别阻塞主链路）
    } catch (Exception e) {
        log.warn("ES 同步失败，稍后重试：skuId={}", skuInfo.getId(), e);
        // 不要把 Feign 异常往上抛！商品保存成功就是成功，ES 同步可以异步补偿
    }
}
```

### shop-search-provider 侧补一个接口

```java
// SearchSkuInfoController 新增
@PostMapping("/reindex/{skuId}")
public void reindexSku(@PathVariable Long skuId) {
    searchSkuInfoService.reindex(skuId);
}
```

### 优缺点

| ✅ | ❌ |
|----|----|
| 实现最简单、零中间件 | **耦合**：product-provider 必须知道 search-provider 存在 |
| 准实时（毫秒级） | **部分失败风险**：MySQL 成功但 Feign 超时 → ES 漏数据 |
| 适合小项目起步 | **写路径变长**：每次写库多一次 Feign 调用 |

---

## 3. 方案 B：Canal / Debezium（CDC）⭐ 最推荐

**监听 MySQL binlog 异步同步**——完全解耦，写库路径一行代码不用改。

### 架构

```
MySQL (binlog, ROW 模式)
  │ 伪装成 slave 拉 binlog
  ▼
Canal Server
  │ 解析成 JSON
  │ { type: INSERT, table: sku_info, data: {id:1001, name:"iPhone..."} }
  ▼
Kafka Topic（shop-binlog-events）
  │ Consumer
  ▼
shop-search-provider（或独立 canal-consumer 服务）
  │ 解析事件 → ShopSearchConverter 转换
  ▼
Elasticsearch (_bulk upsert / delete)
```

### Canal vs Debezium

| 维度 | Canal（阿里开源） | Debezium（红帽开源） |
|------|-----------------|---------------------|
| 支持 DB | MySQL / PostgreSQL / Oracle | MySQL / PG / Oracle / MongoDB / SQL Server |
| 输出 | TCP + Kafka Connector | Kafka Connect / Debezium Server（HTTP/Kafka/Pulsar） |
| 部署 | Canal Server + Canal Admin（可视化） | Kafka Connect 原生支持 |
| 社区 | 国内活跃 | 国际活跃 |
| 选哪个 | MySQL 为主的国内电商，用 Canal | 多 DB 或云原生栈，用 Debezium |

### shop 项目用 Canal 的落地步骤

```bash
# Step 1. MySQL 开 binlog（my.cnf 或 docker-compose 命令行）
#   ⚠️ 必须 ROW 模式，STATEMENT 模式 Canal 解析不了
[mysqld]
log-bin=mysql-bin
binlog-format=ROW
server-id=1

# Step 2. 给 Canal 一个只读账号
CREATE USER 'canal'@'%' IDENTIFIED BY 'canal123';
GRANT REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'canal'@'%';

# Step 3. Docker 起 Canal Server（单节点演示）
docker run -d -p 11111:11111 \
  -e canal.destinations=shop \
  -e canal.mq.topic=shop-binlog \
  --name canal-server canal/canal-server:v1.1.7
```

### shop-search-provider 里写 Canal Consumer

```xml
<!-- pom.xml 加依赖 -->
<dependency>
    <groupId>com.alibaba.otter</groupId>
    <artifactId>canal.client</artifactId>
    <version>1.1.7</version>
</dependency>
```

```java
@Component
@Slf4j
public class CanalSkuSyncConsumer {

    @Value("${canal.host:127.0.0.1}")
    private String canalHost;

    @Value("${canal.port:11111}")
    private int canalPort;

    @Value("${canal.destination:shop}")
    private String destination;

    private Connector connector;

    @PostConstruct
    public void init() {
        // Canal 最简单的直连模式（不用 ZooKeeper）
        this.connector = CanalConnectors.newSingleConnector(
            new InetSocketAddress(canalHost, canalPort),
            destination, "", "");
        connector.connect();
        connector.subscribe("shop\\..*");  // 监听 shop 库所有表
        connector.rollback();               // 从上次 ack 位置继续
        syncLoop();
    }

    private void syncLoop() {
        while (true) {
            Message message = connector.getWithoutAck(100);  // 拉最多 100 条
            long batchId = message.getId();
            int size = message.getEntries().size();

            if (size == 0) {
                sleep(1000); continue;  // 没数据等 1 秒
            }

            try {
                for (CanalEntry.Entry entry : message.getEntries()) {
                    switch (entry.getEntryType()) {
                        case TRANSACTIONBEGIN:
                        case TRANSACTIONEND:
                            continue;
                        case ROWDATA:
                            handleRowData(entry);  // ⭐ 核心：解析 binlog → 同步 ES
                            break;
                    }
                }
                connector.ack(batchId);  // 告诉 Canal：这批我处理完了
            } catch (Exception e) {
                connector.rollback(batchId);  // 失败回滚，下次重放
                log.error("Canal 消费失败，batchId={}", batchId, e);
                sleep(5000);  // 退避
            }
        }
    }

    private void handleRowData(CanalEntry.Entry entry) {
        String tableName = entry.getHeader().getTableName();
        CanalEntry.RowChange change = CanalEntry.RowChange.parseFrom(entry.getStoreValue());

        switch (change.getEventType()) {
            case INSERT:
                // 解析新行 → bulk upsert ES
                break;
            case UPDATE:
                // 解析新行 → bulk upsert ES
                break;
            case DELETE:
                // 解析被删的 id → ES deleteById
                break;
        }
    }
}
```

### 优缺点

| ✅ | ❌ |
|----|----|
| **完全解耦**：product-provider 代码一行不用改 | 多一个中间件（Canal + Kafka）要维护 |
| **覆盖所有变更**：INSERT / UPDATE / DELETE 全覆盖 | MySQL 必须开 ROW 模式 binlog |
| **异步削峰**：写库高峰期不影响 ES | 运维复杂：Canal Server 主备 + Kafka 集群 + 消费组 |
| **可回放**：binlog 可以重放，ES 挂了能补 | 首次全量导入还要跑一次（Canal 只抓增量） |

---

## 4. 方案 C：Logstash / Kafka Connect JDBC Connector

定时轮询 MySQL（不是监听 binlog），适合不想改 MySQL 配置的场景。

### Logstash 配置（MySQL → ES）

```yaml
# logstash-sku.conf
input {
  jdbc {
    jdbc_connection_string => "jdbc:mysql://127.0.0.1:3306/shop"
    jdbc_user => "root"
    jdbc_password => "Lzy1990052812@"
    jdbc_driver_class => "com.mysql.cj.jdbc.Driver"
    jdbc_driver_library => "/opt/logstash/lib/mysql-connector-j-8.2.0.jar"

    # === 全量导入（第一次跑）===
    statement => "SELECT * FROM sku_info"

    # === 增量导入（后续跑）===
    # statement => "SELECT * FROM sku_info WHERE update_time > :sql_last_value"
    # use_column_value => true
    # tracking_column => "update_time"
    # schedule => "*/5 * * * *"    # 每 5 分钟一次
  }
}

output {
  elasticsearch {
    hosts => ["http://127.0.0.1:9200"]
    index => "shop"
    document_id => "%{id}"   # 用 MySQL 主键做 ES _id，确保 upsert 幂等
  }
}
```

### 优缺点

| ✅ | ❌ |
|----|----|
| 不改 MySQL 配置（不需要 binlog） | **轮询延迟**（分钟级） |
| Logstash / Kafka Connect 生态成熟 | **漏数据风险**：轮询间隔内 DELETE + INSERT 同 id 会丢 |
| 可以定时做全量重建（每天凌晨） | 增量靠 `update_time` 字段，业务表必须有 |

---

## 5. 方案 D：Outbox Pattern + CDC（双保险强一致）

在 MySQL 同事务里写一张 outbox 表，CDC 监听 outbox 而不是业务表——解决双写的事务不一致问题。

```
MySQL 业务表 INSERT
    │ 同事务
MySQL outbox 表 INSERT (skuId, operation, payload, created_at)
    │ Canal / Debezium 监听 outbox
Kafka Topic
    │ Consumer
shop-search-provider → ES
```

### 代码骨架

```java
// 表结构（同 MySQL 实例）
CREATE TABLE outbox_event (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    aggregate_id BIGINT NOT NULL,       -- skuId
    aggregate_type VARCHAR(32),          -- "SKU"
    operation   VARCHAR(16),             -- "INSERT" / "UPDATE" / "DELETE"
    payload     JSON,                    -- 完整 SKU 数据
    created_at  DATETIME,
    INDEX idx_created_at (created_at)
);
```

```java
// shop-product-provider — SKUServiceImpl
@Transactional(rollbackFor = Exception.class)
public void saveSkuInfo(SkuInfo skuInfo) {
    skuMapper.insert(skuInfo);                    // ① 业务表
    OutboxEvent event = OutboxEvent.builder()     // ② outbox 表，同事务保证强一致
        .aggregateId(skuInfo.getId())
        .aggregateType("SKU")
        .operation("INSERT")
        .payload(JsonUtils.toJson(skuInfo))
        .createdAt(LocalDateTime.now())
        .build();
    outboxMapper.insert(event);
}
```

### 优缺点

| ✅ | ❌ |
|----|----|
| **强一致**：业务写入和 outbox 在同一个事务 | 多一张 outbox 表要维护 |
| CDC 只监听 outbox，不监听业务表（业务表加字段不影响） | 对已存在的老项目改造量大 |
| 重放简单：outbox 表的行直接扫一遍就能补发 | 国内电商很少用，参考资料少 |

---

## 6. 方案 E：定时全量/增量任务（最简单）

定时任务每 N 分钟查 MySQL `update_time > 上次同步时间` 的记录，bulk upsert ES。

### 代码骨架

```java
@Component
@Slf4j
public class SkuSyncJob {

    @Autowired SKUMapper skuMapper;
    @Autowired SearchSkuAttrMapper skuAttrMapper;
    @Autowired SearchSkuInfoRepository esRepository;

    @Value("${sku.sync.interval:300000}")
    private long interval;  // 5 分钟

    /** 增量同步：每次同步 update_time 比上次新的 */
    @Scheduled(fixedDelayString = "${sku.sync.interval:300000}")
    public void syncIncremental() {
        LocalDateTime lastSync = getLastSyncTime();  // 存 Redis
        List<SkuInfo> changedList = skuMapper.selectUpdateAfter(lastSync);
        int batchSize = 500;

        List<SearchSkuInfo> batch = new ArrayList<>(batchSize);
        for (SkuInfo sku : changedList) {
            List<SkuAttrValue> attrs = skuAttrMapper.findBySkuId(sku.getId());
            batch.add(convert(sku, attrs));
            if (batch.size() >= batchSize) {
                esRepository.saveAll(batch);   // bulk upsert
                log.info("bulk upsert {} 条", batch.size());
                batch.clear();
            }
        }
        if (!batch.isEmpty()) {
            esRepository.saveAll(batch);
        }
        updateLastSyncTime(LocalDateTime.now());
    }

    /** 全量重建（每天凌晨 3 点跑一次兜底） */
    @Scheduled(cron = "0 0 3 * * ?")
    public void syncFull() {
        // 分批拉：skuMapper.selectAllPage(Pageable.ofSize(1000))
        // bulk upsert + 最后删掉"MySQL 里不存在但 ES 里还在"的幽灵数据
    }
}
```

### 优缺点

| ✅ | ❌ |
|----|----|
| **零中间件**，加一个 `@Scheduled` 就完事 | **延迟**（分钟级） |
| 业务表必须有 `update_time` 字段 | **漏删除**：MySQL 删了一条，轮询 update_time 查不到 |
| 代码全在应用内，容易调试 | 全量数据量大时 `select *` + bulk 耗资源 |

---

## 7. shop 项目落地路径（分阶段）

| 阶段 | 方案 | 做什么 | 工作量 |
|------|------|--------|--------|
| **Phase 1（现在）** | ImportData Test 类 | ① 实现 SearchSkuInfoServiceImpl.searchByParams 让接口能查；② 写 ImportDataToESTest 手动灌一次 | 1 天 |
| **Phase 2（可用）** | 定时增量任务（方案 E） | shop-product-provider 加 SKU 同步定时任务（5 分钟轮询 update_time） | 1 天 |
| **Phase 3（生产）** | Canal + Kafka（方案 B） | ① MySQL 开 ROW binlog + 建 canal 账号；② Docker 起 Canal Server；③ shop-search-provider 加 Canal Consumer；④ 写删除同步（binlog DELETE event → ES delete） | 2-3 天 |
| **Phase 4（可选）** | Outbox + CDC（方案 D） | 如果后续有多个下游（不只是 ES，还有推荐系统、埋点系统都要 SKU 变更事件），outbox 把事件发布通用化 | 重构 3-5 天 |

### Phase 1 具体任务清单

| 优先级 | 任务 | 文件 | 说明 |
|--------|------|------|------|
| 🔴 P0 | 实现 ServiceImpl 查询逻辑 | SearchSkuInfoServiceImpl.java | BoolQueryBuilder + 动态 filter 拼装 + 排序 + 高亮 + 分页 + terms 聚合 |
| 🟡 P1 | 建 shop 索引 + 灌数据 | ShopSearchQuery.java / curl | `@Document(indexName="shop")` 会让 SDES 自动建索引，然后跑 ImportData Test |
| 🟡 P2 | ImportDataToESTest | test 目录 | Feign 调 product-provider → BeanUtils.copy → saveAll bulk 写 ES |
| 🟢 P3 | curl 验证查询返回商品 | 终端 | `curl -s 'http://127.0.0.1:9200/shop/_search' -d '{"query":{"match":{"skuName":"iPhone"}}}'` |

---

## 8. bulk 写 ES 的正确姿势（所有方案通用）

不管 Canal、Logstash、还是定时任务，最终写 ES 都要用 bulk——**单条 save() 是新手陷阱**。

```java
// ❌ 新手写法：单条循环，1 万条 = 1 万次 HTTP
for (SearchSkuInfo sku : list) {
    repository.save(sku);
}

// ✅ 正确写法 1：Spring Data Repository saveAll
repository.saveAll(list);   // 内部自动批量，发少量 _bulk 请求

// ✅ 正确写法 2：RestTemplate native bulk（更灵活）
List<IndexQuery> queries = list.stream()
    .map(sku -> new IndexQueryBuilder()
        .withIndexName("shop")
        .withId(String.valueOf(sku.getId()))    // 用 MySQL 主键做 _id，幂等 upsert
        .withObject(sku)
        .build())
    .collect(Collectors.toList());
elasticsearchRestTemplate.bulkIndex(queries);   // 一次 HTTP，N 条文档

// ⚠️ 注意：bulk 有大小限制，单批建议 500-1000 条，超过分批
```

---

## 9. 删除同步的处理

所有方案里**删除是最容易被漏掉**的场景——MySQL 删了 SKU，ES 里还留着 = 前端"幽灵数据"。

| 方案 | 删除同步策略 |
|------|------------|
| A 双写 | Feign 额外调一个 `deleteSku(skuId)` |
| B Canal | binlog 里 `DELETE` event → ES `deleteById` ✅ 自动覆盖 |
| C Logstash | ❌ 查不到删除（没有事件流），靠全量重建兜底 |
| D Outbox | DELETE 行也写 outbox，CDC 统一处理 ✅ |
| E 定时增量 | ❌ 查不到删除（只查 update_time），靠全量重建兜底 |

**通用兜底**：每天凌晨跑一次全量重建 + 删除"MySQL 里不存在但 ES 里还在"的幽灵数据。
