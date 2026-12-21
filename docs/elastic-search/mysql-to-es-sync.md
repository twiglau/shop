# MySQL → Elasticsearch 数据同步方案

> 为什么 shop-a 用的一次性 Test 类不是企业级做法、5 种主流方案的架构对比 + shop 项目分阶段落地路径。
>
> **当前项目已落地方案 B（Canal 直连 TCP，无 Kafka）**：`deploy/infra`（MySQL 8.0 + ES 7.17 + IK）+ `deploy/canal`（Canal Server / Admin）+ `shop-sync-consumer`（8084）。本文方案对比仍然适用，第 3、7、8 节已按当前实现修正。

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
MySQL 8.0（deploy/infra: shop-mysql，宿主机映射 3307）
  │ binlog（ROW / FULL）
  │ Canal Server 伪装成 MySQL slave 拉取 binlog
  ▼
Canal Server（deploy/canal: shop-canal-server，TCP 11111）
  │ 解析成 CanalEntry（当前直连 TCP，未经过 Kafka）
  ▼
shop-sync-consumer（端口 8084，CanalSkuSyncConsumer）
  │ INSERT / UPDATE → _bulk upsert
  │ DELETE → deleteById（beforeColumnsList）
  ▼
Elasticsearch（deploy/infra: shop-es，index: shop，IK 分词器）
  ▲
  │ 只读查询
shop-search-provider（端口 8083）
```

> 完整配置与代码说明见 [canal-cdc-to-es.md](canal-cdc-to-es.md)。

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
# Step 1. 启动 MySQL 8.0（binlog 配置已写在 deploy/infra/docker-compose.yml 的 command 中）
cd deploy/infra && docker compose up -d
#   --server-id=1 --log-bin=mysql-bin --binlog-format=ROW
#   --binlog-row-image=FULL --binlog_expire_logs_seconds=604800
#   --sync-binlog=1 --bind-address=0.0.0.0
#   宿主机映射 3307 -> 容器 3306
#   ⚠️ 不要用 MySQL 8.4：已移除 SHOW MASTER STATUS，Canal 1.1.7 不兼容

# Step 2. 创建 Canal 账号（首次初始化由 deploy/infra/mysql/init/03-canal.sql 自动执行）
CREATE USER IF NOT EXISTS 'canal'@'%' IDENTIFIED WITH mysql_native_password BY 'Canal123321@';
GRANT SELECT, REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'canal'@'%';
FLUSH PRIVILEGES;
#   ⚠️ 必须用 mysql_native_password：MySQL 8.0 默认 caching_sha2_password，Canal 1.1.7 驱动不支持

# Step 3. 启动 Canal Server + Canal Admin
cd deploy/canal
cp .env.example .env
docker compose up -d
#   容器：shop-canal-server（11111/11112）、shop-canal-admin（8089）
#   配置：deploy/canal/conf/shop/instance.properties
#     master.address=host.docker.internal:3307（启动脚本按 MYSQL_HOST/MYSQL_PORT 重写）
#     dbUsername=canal / dbPassword=Canal123321@
#     filter.regex=.*\..*、tsdb.enable=false
#   启动脚本会自动删除 conf/shop/meta.dat，避免旧 binlog 位点阻塞
```

### shop-sync-consumer 里写 Canal Consumer（当前实现）

当前 Canal 消费逻辑在**独立模块 `shop-sync-consumer`** 中（`shop-search-provider` 只负责 ES 查询）：

```xml
<!-- shop-sync-consumer/pom.xml 关键依赖 -->
<dependency>
    <groupId>com.alibaba.otter</groupId>
    <artifactId>canal.client</artifactId>
    <version>1.1.7</version>
</dependency>
<!-- ⚠️ canal.client 把 canal.protocol 声明为 optional=true，Maven 不传递，必须显式加 -->
<dependency>
    <groupId>com.alibaba.otter</groupId>
    <artifactId>canal.protocol</artifactId>
    <version>1.1.7</version>
</dependency>
```

`shop-sync-consumer/src/main/resources/application.yml` 关键配置：

```yaml
server:
  port: ${SERVER_PORT:8084}
spring:
  application:
    name: shop-sync-consumer
  elasticsearch:
    uris: http://${ES_HOST:127.0.0.1}:${ES_PORT:9200}
canal:
  host: ${CANAL_HOST:127.0.0.1}
  port: ${CANAL_PORT:11111}
  destination: ${CANAL_DESTINATION:shop}
  poll-batch-size: ${CANAL_POLL_BATCH_SIZE:100}
  poll-interval-ms: ${CANAL_POLL_INTERVAL_MS:1000}
```

`shop-sync-consumer/src/main/java/org/twiglau/shop/syncconsumer/sync/CanalSkuSyncConsumer.java` 核心流程：

```java
@Slf4j
@Component
public class CanalSkuSyncConsumer {

    @Value("${canal.host:127.0.0.1}") private String canalHost;
    @Value("${canal.port:11111}") private int canalPort;
    @Value("${canal.destination:shop}") private String destination;
    @Value("${canal.poll-batch-size:100}") private int pollBatchSize;
    @Value("${canal.poll-interval-ms:1000}") private long pollIntervalMs;

    private final ElasticsearchRestTemplate elasticsearchRestTemplate;

    /** @Lazy 自注入：让 self.pollLoopAsync() 走 AOP 代理，否则 @Async 不生效 */
    @Lazy @Autowired
    private CanalSkuSyncConsumer self;

    private CanalConnector connector;
    private volatile boolean running = true;

    /** ApplicationReadyEvent：所有 Bean 就绪后再启动；避免 @PostConstruct + @Lazy 的循环依赖 */
    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        ensureIndex();   // 索引不存在时按 @Field 创建 mapping（IK 分词）

        for (int attempt = 1; attempt <= 10; attempt++) {
            try {
                connector = CanalConnectors.newSingleConnector(
                        new InetSocketAddress(canalHost, canalPort), destination, "", "");
                connector.connect();
                // 不传 filter！用 Canal Server instance.properties 的 filter.regex，
                // 传 filter 会触发 subscribe filter change → binlog dump 断开
                connector.subscribe();
                self.pollLoopAsync();
                return;
            } catch (CanalClientException e) {
                cleanupConnector();
                sleepQuietly(3000);
            }
        }
    }

    @Async("canalExecutor")   // ThreadPoolConfig 中 core=max=1（CanalConnector 非线程安全）
    public void pollLoopAsync() { pollLoop(); }

    private void pollLoop() {
        while (running) {
            try {
                Message message = connector.getWithoutAck(pollBatchSize);
                long batchId = message.getId();
                if (message.getEntries().size() == 0) {
                    Thread.sleep(pollIntervalMs);
                    continue;
                }

                List<CanalEntry.RowData> upsertBucket = new ArrayList<>();
                List<CanalEntry.RowData> deleteBucket = new ArrayList<>();
                for (CanalEntry.Entry entry : message.getEntries()) {
                    switch (entry.getEntryType()) {
                        case TRANSACTIONBEGIN:
                        case TRANSACTIONEND:
                            continue;
                        case ROWDATA:
                            dispatch(entry, upsertBucket, deleteBucket);
                            break;
                        default:
                            continue;
                    }
                }

                boolean allOK = true;
                if (!upsertBucket.isEmpty()) allOK &= handleUpsert(upsertBucket);
                if (!deleteBucket.isEmpty()) allOK &= handleDelete(deleteBucket);

                if (allOK) {
                    connector.ack(batchId);       // 处理完所有 upsert + delete 才 ack
                } else {
                    connector.rollback(batchId);  // 失败回滚，Canal 重放
                    Thread.sleep(5000);
                }
            } catch (Exception e) {
                log.error("Canal poll 循环异常", e);
            }
        }
    }

    // dispatch：只处理 sku_info / sku_sale_attr_value / sku_image
    //   INSERT / UPDATE → upsertBucket（使用 afterColumnsList）
    //   DELETE → deleteBucket（使用 beforeColumnsList）
    // handleUpsert：IndexQueryBuilder.withId(id) + bulkIndex(queries, SearchSkuInfo.class)
    // handleDelete：elasticsearchRestTemplate.delete(id, SearchSkuInfo.class)
}
```

> 完整代码与逐行说明见 [canal-cdc-to-es.md](canal-cdc-to-es.md)。

### 优缺点

| ✅ | ❌ |
|----|----|
| **完全解耦**：product-provider 代码一行不用改 | 多一个中间件 Canal 要维护（当前单节点 Docker，直连 TCP，未用 Kafka） |
| **覆盖所有变更**：INSERT / UPDATE / DELETE 全覆盖 | MySQL 必须开 ROW 模式 binlog（8.0；8.4 不兼容 Canal 1.1.7） |
| **异步削峰**：写库高峰期不影响 ES | 生产高可用需 Canal 主备；如需多下游可再接 Kafka |
| **可回放**：binlog 可以重放，ES 挂了能补 | 首次全量导入还要单独做一次（Canal 只抓增量） |

---

## 4. 方案 C：Logstash / Kafka Connect JDBC Connector

定时轮询 MySQL（不是监听 binlog），适合不想改 MySQL 配置的场景。

> 当前项目实际采用的是方案 B（Canal CDC），`deploy/infra/docker-compose.yml` 中**没有** Logstash / Kafka Connect 服务。下面给出如果采用方案 C 时完整的文件落点与配置，方便后续扩展或对比。

### 4.1 Logstash 数据流

- Logstash 是 Elastic Stack 的实时数据采集引擎，可以采集不同数据源的数据，经过处理后输出到多种目标；
- 数据处理过程主要包括 `Inputs`、`Filters`、`Outputs` 三部分，`Inputs` / `Outputs` 中还可以使用 `Codecs` 处理数据格式；
- 这些能力都以插件形式存在，用户通过编写 pipeline 配置文件（`.conf`），设置 input / filter / output 插件完成采集、转换、输出；
  - Inputs：`jdbc` 插件定时执行 SQL 查询 MySQL；
  - Filters：`mutate` 把 MySQL 下划线列名转换成 `SearchSkuInfo` 的驼峰字段名；
  - Outputs：`elasticsearch` 插件写入 ES `shop` 索引，`document_id => "%{id}"` 保证按主键幂等 upsert。

### 4.2 配置文件放在哪里（重点）

如果采用 Logstash，建议在 `deploy/infra/` 下新增 `logstash/` 目录：

```text
deploy/infra/
├── docker-compose.yml                    # 追加 logstash 服务（见 4.5）
└── logstash/
    ├── pipeline/
    │   └── logstash-sku.conf             # 核心：input / filter / output 管道配置
    ├── config/
    │   └── logstash.yml                  # 可选：Logstash 自身配置
    └── lib/
        └── mysql-connector-j-8.2.0.jar   # MySQL JDBC 驱动（不提交二进制，部署时放入）
```

宿主机文件与容器内读取路径对应关系：

| 宿主机文件 | 容器内路径 | 谁读取 | 是否必须 |
| --- | --- | --- | --- |
| `deploy/infra/logstash/pipeline/logstash-sku.conf` | `/usr/share/logstash/pipeline/logstash-sku.conf` | Logstash 启动时自动加载 `/usr/share/logstash/pipeline/*.conf` | ✅ 必须 |
| `deploy/infra/logstash/config/logstash.yml` | `/usr/share/logstash/config/logstash.yml` | Logstash 进程配置（日志级别、data 目录、HTTP 端口等） | 可选 |
| `deploy/infra/logstash/lib/mysql-connector-j-8.2.0.jar` | `/usr/share/logstash/logstash-core/lib/jars/mysql-connector-j-8.2.0.jar` | `jdbc` 插件加载 `com.mysql.cj.jdbc.Driver` | ✅ 必须（镜像默认不带 MySQL 驱动） |

说明：

- 官方 `docker.elastic.co/logstash/logstash:7.17.24` 镜像会自动执行 `/usr/share/logstash/pipeline/` 下所有 `.conf`，只需挂载目录，不需要额外指定 `-f`；
- 用 `docker run` 单独启动时，可显式挂载：`-v $(pwd)/deploy/infra/logstash/pipeline/logstash-sku.conf:/usr/share/logstash/pipeline/logstash-sku.conf:ro`；
- `config/logstash.yml` 默认可以不建，镜像已有默认配置；需要持久化 `last_run_metadata_path` 时，建议把 `/usr/share/logstash/data` 挂载到命名卷；
- 多 pipeline 场景才需要 `config/pipelines.yml`（容器内 `/usr/share/logstash/config/pipelines.yml`），单管道不需要；
- JDBC 驱动从 MySQL 官网下载 `mysql-connector-j-8.2.0.jar` 放到 `deploy/infra/logstash/lib/`，不要提交到 Git（可加入 `.gitignore`）。

### 4.3 `pipeline/logstash-sku.conf`

```ruby
# 文件：deploy/infra/logstash/pipeline/logstash-sku.conf
# 容器内：/usr/share/logstash/pipeline/logstash-sku.conf
# 注意：这是 Logstash 配置语法，不是 YAML；注释用 #

input {
  jdbc {
    # 在 deploy/infra compose 内用服务名 mysql:3306；
    # 如果 Logstash 单独跑在宿主机/另一台服务器，改成 MySQL 内网 IP:3306 或 host.docker.internal:3307
    jdbc_connection_string => "jdbc:mysql://mysql:3306/shop?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true"
    jdbc_user => "root"
    jdbc_password => "${MYSQL_PASSWORD}"   # 实际可用环境变量/密钥管理，不要把真实密码提交到 Git
    jdbc_driver_class => "com.mysql.cj.jdbc.Driver"
    jdbc_driver_library => "/usr/share/logstash/logstash-core/lib/jars/mysql-connector-j-8.2.0.jar"

    # 首次全量导入：先执行一次
    statement => "SELECT id, product_id, price, sku_name, sku_desc, catalog3_id, sku_default_img FROM sku_info"

    # 增量示例（注意：当前 sku_info 表没有 update_time 字段！）
    # 方案 1：给表加 update_time 字段并建索引，再用下面配置：
    # statement => "SELECT id, product_id, price, sku_name, sku_desc, catalog3_id, sku_default_img FROM sku_info WHERE update_time > :sql_last_value ORDER BY update_time"
    # use_column_value => true
    # tracking_column => "update_time"
    # tracking_column_type => "timestamp"
    # schedule => "*/5 * * * *"

    # 方案 2：不改表结构，按主键增量只能捕获新增，捕获不到 UPDATE/DELETE：
    # statement => "SELECT id, product_id, price, sku_name, sku_desc, catalog3_id, sku_default_img FROM sku_info WHERE id > :sql_last_value ORDER BY id"
    # use_column_value => true
    # tracking_column => "id"
    # tracking_column_type => "numeric"
    # schedule => "*/5 * * * *"

    # 记录上次执行位置；挂载 data 卷后容器重启不会从头再跑
    last_run_metadata_path => "/usr/share/logstash/data/logstash_jdbc_last_run"
    clean_run => false
  }
}

filter {
  mutate {
    # MySQL 列名 → SearchSkuInfo 驼峰字段名（与 ES 索引 shop 的 mapping 对齐）
    rename => {
      "sku_name" => "skuName"
      "sku_desc" => "skuDesc"
      "catalog3_id" => "catalog3Id"
      "sku_default_img" => "skuDefaultImg"
    }
    remove_field => ["@version", "@timestamp", "product_id"]
  }

  # 可选：补充 skuAttrValueList，供搜索页 valueId 过滤/聚合使用
  # jdbc_streaming {
  #   jdbc_connection_string => "jdbc:mysql://mysql:3306/shop?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true"
  #   jdbc_user => "root"
  #   jdbc_password => "${MYSQL_PASSWORD}"
  #   jdbc_driver_class => "com.mysql.cj.jdbc.Driver"
  #   jdbc_driver_library => "/usr/share/logstash/logstash-core/lib/jars/mysql-connector-j-8.2.0.jar"
  #   statement => "SELECT attr_id AS attrId, value_id AS valueId, sku_id AS skuId FROM sku_attr_value WHERE sku_id = :id"
  #   target => "skuAttrValueList"
  # }
}

output {
  elasticsearch {
    # 同 compose 网络用 elasticsearch:9200；宿主机/跨服务器改成实际 IP:9200
    hosts => ["http://elasticsearch:9200"]
    index => "shop"
    document_id => "%{id}"   # 用 MySQL 主键做 ES _id，保证 upsert 幂等
    # 如果 ES 开了安全认证，补上 user / password 或 api_key
  }
}
```

> 注意：
> - `logstash-sku.conf` 使用 Logstash 配置语法（不是 YAML），文件后缀必须是 `.conf`；
> - 当前 `shop` 索引 mapping 由 `shop-sync-consumer` 的 `ensureIndex()` 创建（含 IK 分词）；如果单独用 Logstash 且索引尚未创建，需先创建索引，否则 ES 动态映射不会使用 IK 分词器；
> - 当前 `sku_info` 表没有 `update_time` 字段，原示例 `WHERE update_time > :sql_last_value` 不能直接运行；要么加字段，要么接受只能按 `id` 捕获新增。

### 4.4 `config/logstash.yml`（可选）

```yaml
# 文件：deploy/infra/logstash/config/logstash.yml
# 容器内：/usr/share/logstash/config/logstash.yml
http.host: "0.0.0.0"
http.port: 9600
log.level: info
path.data: /usr/share/logstash/data
```

### 4.5 在 `deploy/infra/docker-compose.yml` 中追加 logstash 服务

当前项目未启用方案 C；如果要采用，把下面的服务追加到 `deploy/infra/docker-compose.yml` 的 `services:` 下：

```yaml
  logstash:
    image: docker.elastic.co/logstash/logstash:7.17.24
    container_name: shop-logstash
    restart: unless-stopped
    depends_on:
      - elasticsearch
    ports:
      - "${LOGSTASH_HTTP_PORT:-9600}:9600"
    volumes:
      - ./logstash/pipeline:/usr/share/logstash/pipeline:ro
      - ./logstash/config/logstash.yml:/usr/share/logstash/config/logstash.yml:ro
      - ./logstash/lib/mysql-connector-j-8.2.0.jar:/usr/share/logstash/logstash-core/lib/jars/mysql-connector-j-8.2.0.jar:ro
      - logstash-data:/usr/share/logstash/data
    environment:
      LS_JAVA_OPTS: "-Xms256m -Xmx256m"

volumes:
  logstash-data:
```

启动与验证：

```bash
mkdir -p deploy/infra/logstash/{pipeline,config,lib}
# 把 mysql-connector-j-8.2.0.jar 放到 deploy/infra/logstash/lib/
cd deploy/infra
docker compose up -d logstash
docker logs -f shop-logstash

# 查看 Logstash 管道是否加载成功
curl http://127.0.0.1:9600/_node/pipelines?pretty

# 查询 ES 文档数
curl -s http://127.0.0.1:9200/shop/_count
```

> 如果 `deploy/infra` 的 MySQL 端口映射是 3307，而 Logstash 也在同一个 compose 网络里，`jdbc_connection_string` 必须用 `mysql:3306`，不能用 `127.0.0.1:3307`（容器里的 `127.0.0.1` 指 Logstash 自己）。

### 4.6 Kafka Connect JDBC Connector 的配置文件位置

如果改用 Kafka Connect，不需要写 Logstash pipeline，配置分三部分：

```text
deploy/infra/
└── kafka-connect/
    ├── connect-distributed.properties    # Kafka Connect 进程配置
    ├── plugins/                          # JDBC source + ES sink connector 插件 jar
    │   ├── confluentinc-kafka-connect-jdbc-*.jar
    │   └── confluentinc-kafka-connect-elasticsearch-*.jar
    └── connectors/
        ├── sku-source.json               # JDBC Source Connector 配置（MySQL → Kafka）
        └── es-sink.json                  # ES Sink Connector 配置（Kafka → ES）
```

- `connect-distributed.properties` 挂载到容器内 `/etc/kafka-connect/connect-distributed.properties`（或官方镜像的 `/etc/kafka/connect-distributed.properties`），启动时通过 `CONNECT_CONFIGURATION=/etc/kafka-connect/connect-distributed.properties` 指定；其中 `plugin.path=/opt/connectors`，宿主机 `./kafka-connect/plugins` 挂载到 `/opt/connectors`；
- Connector 的 JSON 配置**不是容器启动时自动读取的**，而是通过 Kafka Connect REST API 提交：
  ```bash
  curl -X POST http://127.0.0.1:8083/connectors \
    -H 'Content-Type: application/json' \
    -d @deploy/infra/kafka-connect/connectors/sku-source.json
  ```
  提交后配置保存在 Kafka Connect 内部 topic（`config.storage.topic`），重启不会丢；
- 还需要 Kafka broker 和 Schema Registry（若使用 Avro）；本项目目前没有 Kafka，若采用方案 C 需要在 `deploy/infra` 中额外增加 Kafka、Kafka Connect（及可选 Schema Registry）服务。

### 优缺点

| ✅ | ❌ |
|----|----|
| 不改 MySQL 配置（不需要 binlog） | **轮询延迟**（分钟级） |
| Logstash / Kafka Connect 生态成熟 | **漏数据风险**：轮询间隔内 DELETE + INSERT 同 id 会丢 |
| 可以定时做全量重建（每天凌晨） | 增量靠 `update_time` 字段，当前 `sku_info` 没有该字段 |
| 配置独立于业务代码，可单独部署 | 字段需从下划线转驼峰，`skuAttrValueList` 需额外 `jdbc_streaming` 或 JOIN 聚合 |

---

## 5. 方案 D：Outbox Pattern + CDC（双保险强一致）

在 MySQL 同事务里写一张 outbox 表，CDC 监听 outbox 而不是业务表——解决双写的事务不一致问题。

```
MySQL 业务表 INSERT
    │ 同事务
MySQL outbox 表 INSERT (skuId, operation, payload, created_at)
    │ Canal / Debezium 监听 outbox
Kafka Topic（可选，当前项目未使用）
    │ Consumer
shop-sync-consumer → ES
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

## 7. shop 项目当前落地情况

| 阶段 | 方案 | 当前状态 |
|------|------|----------|
| 基础设施 | MySQL 8.0 + ES 7.17 + IK 分词器 | ✅ `deploy/infra/docker-compose.yml`：MySQL 映射 3307、ES 9200；`es-ik-installer` 自动安装 IK 7.17.24 |
| CDC 采集 | Canal 1.1.7 直连 TCP（未用 Kafka） | ✅ `deploy/canal/docker-compose.yml`：`shop-canal-server`（11111）、`shop-canal-admin`（8089） |
| 同步消费者 | `shop-sync-consumer`（8084） | ✅ 已实现：启动创建 `shop` 索引 mapping、INSERT/UPDATE upsert、DELETE deleteById、ack/rollback、重试、单线程池 |
| 搜索查询 | `shop-search-provider`（8083） | 🟡 `SearchSkuInfoServiceImpl.searchByParams` 仍是 stub（返回 null），待实现 |
| 首次全量导入 | — | ⬜ 当前仅有增量 CDC，历史数据全量导入待实现 |
| 监控 / 高可用 | — | ⬜ 可选：Canal 主备、Kafka、Prometheus |

### 接下来待办（按优先级）

| 优先级 | 任务 | 文件 / 位置 | 说明 |
|--------|------|-------------|------|
| 🔴 P0 | 实现 `searchByParams` 查询逻辑 | `shop-search-provider/.../SearchSkuInfoServiceImpl.java` | BoolQueryBuilder + filter（catalog3Id / keyword / valueIds）+ 排序 + 高亮 + 分页 + terms 聚合 |
| 🟡 P1 | 首次全量导入 | 待新增 Test / 任务类 | 从 MySQL 分页读取 `sku_info` / `sku_sale_attr_value`，用 `saveAll` 或 `bulkIndex(queries, SearchSkuInfo.class)` 写入 ES |
| 🟢 P2 | 中文搜索验证 | curl / Kibana | 验证 `ik_max_word` / `ik_smart` 分词与查询结果 |
| ⚪ P3 | 生产增强 | `deploy/canal`、监控 | Canal 主备、保留 `meta.dat` 位点（当前启动会删除）、Kafka 多下游（可选） |

> 当前项目尚未添加 `ImportDataToESTest`；索引 mapping 由 `shop-sync-consumer` 启动时的 `ensureIndex()` 创建。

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

// ✅ 正确写法 2：ElasticsearchRestTemplate bulk（SDES 4.x）
List<IndexQuery> queries = list.stream()
    .map(sku -> new IndexQueryBuilder()
        // ❌ 不要写 .withIndexName("shop")：SDES 4.x 已移除，编译报错
        .withId(String.valueOf(sku.getId()))    // 用 MySQL 主键做 _id，幂等 upsert
        .withObject(sku)
        .build())
    .collect(Collectors.toList());
// ✅ 必须传 Class：索引名从 @Document(indexName="shop") 自动解析
// ❌ 单参数 bulkIndex(queries) 在 SDES 4.x 已删除
elasticsearchRestTemplate.bulkIndex(queries, SearchSkuInfo.class);

// ⚠️ 注意：bulk 有大小限制，单批建议 500-1000 条，超过分批
// ⚠️ 索引 mapping 需提前按 @Field 创建（如 shop-sync-consumer 的 ensureIndex()），
//    否则 ES 动态映射不会使用 ik_max_word / ik_smart 分词器
```

---

## 9. 删除同步的处理

所有方案里**删除是最容易被漏掉**的场景——MySQL 删了 SKU，ES 里还留着 = 前端"幽灵数据"。

| 方案 | 删除同步策略 |
|------|------------|
| A 双写 | Feign 额外调一个 `deleteSku(skuId)` |
| B Canal | binlog 里 `DELETE` event → 从 `beforeColumnsList` 取被删行 id → ES `deleteById` ✅ 自动覆盖 |
| C Logstash | ❌ 查不到删除（没有事件流），靠全量重建兜底 |
| D Outbox | DELETE 行也写 outbox，CDC 统一处理 ✅ |
| E 定时增量 | ❌ 查不到删除（只查 update_time），靠全量重建兜底 |

**通用兜底**：每天凌晨跑一次全量重建 + 删除"MySQL 里不存在但 ES 里还在"的幽灵数据。
