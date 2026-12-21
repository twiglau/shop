# Canal CDC 同步 MySQL → Elasticsearch 完整方案

> 监听 MySQL binlog 异步同步到 ES——完全解耦，覆盖 INSERT / UPDATE / DELETE 所有变更事件。
> 本文按**当前项目实际配置**整理：MySQL 8.0 + Canal 1.1.7 + `shop-sync-consumer`（端口 8084）+ Elasticsearch 7.17。

---

## 0. 架构总览

```text
┌─────────────────────────────────────────────────────────────────┐
│  shop 项目 CDC 链路                                              │
├─────────────────────────────────────────────────────────────────┤
│                                                                 │
│  MySQL 8.0（Docker: shop-mysql，宿主机映射 3307）               │
│     │                                                           │
│     │ Canal Server 伪装成 MySQL slave，拉取 binlog              │
│     ▼                                                           │
│  Canal Server（Docker: shop-canal-server，端口 11111）          │
│     │                                                           │
│     │ 解析 binlog 成 CanalEntry（INSERT / UPDATE / DELETE）     │
│     ▼                                                           │
│  shop-sync-consumer（CanalSkuSyncConsumer，端口 8084）          │
│     │                                                           │
│     ├── INSERT event  → _bulk upsert ES                         │
│     ├── UPDATE event  → _bulk upsert ES（新行覆盖旧行）         │
│     └── DELETE event  → deleteById（最容易漏！）                │
│                                                                 │
│     ▼                                                           │
│  Elasticsearch（Docker: shop-es，index: shop）                  │
│     ▲                                                           │
│     │ 只读查询                                                  │
│  shop-search-provider（端口 8083）                              │
│                                                                 │
└─────────────────────────────────────────────────────────────────┘
```

**模块职责**：

| 模块 | 端口 | 职责 |
| --- | --- | --- |
| `shop-search-provider` | 8083 | 只读查询 ES，不连接 Canal |
| `shop-sync-consumer` | 8084 | 只做 Canal → ES 写入，不提供业务 HTTP API |

**核心优势**：`shop-product-provider` 写库代码一行不用改，所有同步逻辑集中在 `shop-sync-consumer` 的 `CanalSkuSyncConsumer` 里。

---

## 1. 前置条件（MySQL 侧）

### 1.1 为什么用 Docker MySQL 8.0，而不是本机 MySQL 8.4

Canal 1.1.7 在初始化订阅位点时依赖 `SHOW MASTER STATUS` 命令，而 **MySQL 8.4 已移除该命令**，会导致 Canal 启动失败。

因此当前项目统一使用：

- `deploy/infra/docker-compose.yml` 中的 **MySQL 8.0.36**（容器名 `shop-mysql`）
- 宿主机映射端口 **3307 → 容器 3306**（避免和本机已有 MySQL 冲突）
- 数据卷：`shop-mysql-data`
- 初始化脚本：`deploy/infra/mysql/init/01-shop.sql`（建表）、`02-data.sql`（测试数据）、`03-canal.sql`（Canal 账号）

> 不要用本机 Homebrew MySQL 8.4 作为 Canal 的 binlog 源库。

### 1.2 MySQL binlog 配置（已写在 compose 的 command 里）

`deploy/infra/docker-compose.yml` 中 MySQL 服务的启动参数：

```yaml
mysql:
  image: mysql:8.0.36
  container_name: shop-mysql
  ports:
    - "${MYSQL_HOST_PORT:-3307}:3306"
  command: >
    --server-id=1
    --log-bin=mysql-bin
    --binlog-format=ROW
    --binlog-row-image=FULL
    --binlog_expire_logs_seconds=604800
    --sync-binlog=1
    --bind-address=0.0.0.0
    --character-set-server=utf8mb4
    --collation-server=utf8mb4_unicode_ci
  volumes:
    - mysql-data:/var/lib/mysql
    - ./mysql/init:/docker-entrypoint-initdb.d:ro
```

各项含义：

| 参数 | 作用 |
| --- | --- |
| `--server-id=1` | MySQL 实例 ID，不能与 Canal 的 `canal.serverId`（1001）冲突 |
| `--log-bin=mysql-bin` | 开启 binlog |
| `--binlog-format=ROW` | Canal 解析 ROW 模式 binlog；STATEMENT 模式拿不到具体行 |
| `--binlog-row-image=FULL` | 记录完整的前后列，Canal upsert / delete 需要完整行 |
| `--binlog_expire_logs_seconds=604800` | binlog 保留 7 天 |
| `--sync-binlog=1` | 每个事务刷盘，保证 binlog 不丢 |
| `--bind-address=0.0.0.0` | 允许容器内外连接 |

验证：

```bash
docker exec shop-mysql mysql -uroot -p'Lzy1990052812@' -e "
  SHOW VARIABLES LIKE 'log_bin';
  SHOW VARIABLES LIKE 'binlog_format';
  SHOW VARIABLES LIKE 'binlog_row_image';
  SHOW VARIABLES LIKE 'server_id';
  SHOW VARIABLES LIKE 'bind_address';
"
# 期望：log_bin=ON，binlog_format=ROW，binlog_row_image=FULL，server_id=1，bind_address=0.0.0.0

docker exec shop-mysql mysql -uroot -p'Lzy1990052812@' -e "SHOW MASTER STATUS\G"
```

### 1.3 Canal 账号

由 `deploy/infra/mysql/init/03-canal.sql` 在 MySQL 首次初始化时自动创建：

```sql
CREATE USER IF NOT EXISTS 'canal'@'%' IDENTIFIED WITH mysql_native_password BY 'Canal123321@';
GRANT SELECT, REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'canal'@'%';
FLUSH PRIVILEGES;
```

注意：

- **必须用 `mysql_native_password`**：MySQL 8.0 默认认证插件是 `caching_sha2_password`，Canal 1.1.7 使用的 MySQL 驱动不兼容；
- 账号密码：`canal` / `Canal123321@`，与 `deploy/canal/conf/shop/instance.properties` 保持一致；
- 权限：`REPLICATION SLAVE`（拉 binlog）+ `REPLICATION CLIENT`（查询位点）。

验证 canal 账号可连接：

```bash
docker exec shop-mysql mysql -ucanal -p'Canal123321@' -e "SHOW MASTER STATUS\G"
```

> 已有 `shop-mysql-data` 数据卷时，MySQL 不会再次执行 init 脚本。如账号不存在，可手动在容器里执行上面的 SQL，或使用 `docker compose -f deploy/infra/docker-compose.yml down -v` 重新初始化（会清空数据，谨慎操作）。

### 1.4 ROW binlog 的三种 event

| MySQL 操作 | CanalEntryType | CanalEventType | RowData 里的列 |
| --- | --- | --- | --- |
| `INSERT INTO sku_info ...` | `ROWDATA` | `INSERT` | `afterColumnsList`（新值） |
| `UPDATE sku_info SET price=... WHERE id=...` | `ROWDATA` | `UPDATE` | `beforeColumnsList`（旧值）+ `afterColumnsList`（新值） |
| `DELETE FROM sku_info WHERE id=...` | `ROWDATA` | `DELETE` | `beforeColumnsList`（被删的那行） |

**⚠️ DELETE 只有 `beforeColumnsList`，没有 `afterColumnsList`！** 这是代码里处理 DELETE 时最容易踩的坑。

---

## 2. 部署 Canal Server

### 2.1 当前 docker-compose 配置

**文件位置**：`deploy/canal/docker-compose.yml`

```yaml
services:
  canal-server:
    image: canal/canal-server:v1.1.7
    container_name: shop-canal-server
    restart: unless-stopped
    volumes:
      - ./conf:/home/admin/canal-server/conf
    ports:
      - "${CANAL_PORT:-11111}:11111"
      - "${CANAL_METRICS_PORT:-11112}:11112"
    environment:
      - canal.destinations=${CANAL_DESTINATION:-shop}
      - canal.serverId=${CANAL_SERVER_ID:-1001}
      - canal.mq.destination=shop-binlog
      - MYSQL_HOST=${MYSQL_HOST:-host.docker.internal}
      - MYSQL_PORT=${MYSQL_PORT:-3307}
      - TZ=Asia/Shanghai
    entrypoint: ["sh", "-c"]
    command:
      - |
        set -e
        CONF=/home/admin/canal-server/conf
        sed -i "s|^canal.instance.master.address=.*|canal.instance.master.address=$${MYSQL_HOST}:$${MYSQL_PORT}|" "$$CONF/shop/instance.properties"
        rm -f "$$CONF/shop/meta.dat"
        exec /alidata/bin/main.sh /home/admin/app.sh
    extra_hosts:
      - "host.docker.internal:host-gateway"
    healthcheck:
      test: ["CMD-SHELL", "nc -z 127.0.0.1 11111"]
      interval: 5s
      timeout: 5s
      retries: 20

  canal-admin:
    image: canal/canal-admin:v1.1.7
    container_name: shop-canal-admin
    restart: unless-stopped
    ports:
      - "${CANAL_ADMIN_PORT:-8089}:8089"
    environment:
      - server.port=8089
      - admin.external.net.ip=${CANAL_ADMIN_EXTERNAL_IP:-127.0.0.1}
      - TZ=Asia/Shanghai
    depends_on:
      canal-server:
        condition: service_healthy
```

关键点：

- 容器名是 **`shop-canal-server` / `shop-canal-admin`**；
- 配置目录挂载到 `deploy/canal/conf`；
- 启动脚本会：
  1. 用环境变量 `MYSQL_HOST` / `MYSQL_PORT` 重写 `conf/shop/instance.properties` 的 `canal.instance.master.address`；
  2. 删除 `conf/shop/meta.dat`（重置位点，避免旧位点卡住）；
  3. 执行镜像原始入口 `/alidata/bin/main.sh /home/admin/app.sh`；
- `extra_hosts` 让 Linux 下也能使用 `host.docker.internal`；
- `canal-admin` 依赖 `canal-server` 健康后启动。

环境变量可通过 `deploy/canal/.env` 覆盖（复制 `.env.example`）：

```env
MYSQL_HOST=host.docker.internal
MYSQL_PORT=3307
CANAL_DESTINATION=shop
CANAL_SERVER_ID=1001
CANAL_PORT=11111
CANAL_METRICS_PORT=11112
CANAL_ADMIN_PORT=8089
CANAL_ADMIN_EXTERNAL_IP=127.0.0.1
```

跨服务器部署时把 `MYSQL_HOST` 改成 MySQL 服务器 IP、`MYSQL_PORT` 改成 3306（MySQL 实际监听端口）。

### 2.2 Canal 配置目录

`deploy/canal/conf` 是从 `canal/canal-server:v1.1.7` 镜像完整拷出来的，包含：

```text
deploy/canal/conf/
├── canal.properties          # 全局配置，已设置 canal.destinations = shop
├── canal_local.properties
├── logback.xml
├── metrics/
├── spring/                   # instance 的 Spring XML 定义
└── shop/
    └── instance.properties   # shop 实例配置
```

> 如果挂载空目录，会把镜像自带的 `canal.properties`、`spring/` 等遮住，导致 Canal 启动失败。当前仓库里已经包含完整配置，不需要再手动拷贝。

`canal.properties` 关键配置：

```properties
canal.destinations = shop
canal.metrics.pull.port = 11112
```

`shop/instance.properties` 当前内容：

```properties
canal.instance.gtidon=false
canal.instance.master.address=host.docker.internal:3307
canal.instance.master.journal.name=
canal.instance.master.position=
canal.instance.master.timestamp=
canal.instance.master.gtid=
canal.instance.tsdb.enable=false
canal.instance.dbUsername=canal
canal.instance.dbPassword=Canal123321@
canal.instance.connectionCharset=UTF-8
canal.instance.enableDruid=false
canal.instance.filter.regex=.*\\..*
canal.instance.filter.black.regex=mysql\\.slave_.*
canal.mq.partition=0
canal.instance.multi.stream.on=false
```

说明：

- `master.address` 本地为 `host.docker.internal:3307`（容器访问宿主机映射的 MySQL 端口），compose 启动时会用 `MYSQL_HOST` / `MYSQL_PORT` 覆盖；
- `journal.name` / `position` 留空，表示由 Canal 自行从当前/上次位点开始；
- `tsdb.enable=false`，不启用 TSDB 位点存储；
- `filter.regex=.*\\..*` 监听所有库表，具体只处理 `sku_info` / `sku_sale_attr_value` / `sku_image` 由 Java 代码里的 `isSkuRelatedTable()` 过滤；
- **不要在 `connector.subscribe(filter)` 里传 filter**：传了会触发 Canal Server 的 `subscribe filter change`，导致 EventParser 重置、binlog dump 断开。当前代码调用的是无参 `connector.subscribe()`。

### 2.3 启动与验证

```bash
# 启动中间件（如果还没启动）
cd deploy/infra
docker compose up -d

# 启动 Canal Server + Canal Admin
cd ../canal
docker compose up -d

# 查看容器状态
docker ps --format 'table {{.Names}}\t{{.Status}}\t{{.Ports}}'
# 期望：shop-canal-server healthy，shop-canal-admin Up
```

查看 Canal Server 实例日志：

```bash
docker exec shop-canal-server sh -c 'tail -50 /home/admin/canal-server/logs/shop/shop.log'
```

期望看到：

- `start CannalInstance for 1-shop`
- `find start position successfully ... binlog dump`
- 没有 `disconnect` / `Access denied` / `parse failed`

验证 Canal 账号能读取 MySQL binlog 位点：

```bash
docker exec shop-mysql mysql -ucanal -p'Canal123321@' -e "SHOW MASTER STATUS\G"
```

### 2.4 网络地址速查

| 场景 | `MYSQL_HOST:MYSQL_PORT`（Canal 容器视角） | 说明 |
| --- | --- | --- |
| 本机 Docker Desktop（当前默认） | `host.docker.internal:3307` | 宿主机映射的 MySQL 端口 |
| Linux Docker + MySQL 在宿主机 | `host.docker.internal:3307` 或宿主机 IP:3307 | compose 已配 `extra_hosts: host-gateway` |
| MySQL 和 Canal 在同一个 compose 网络 | `mysql:3306` | 用 compose 服务名和容器端口 |
| MySQL 在另一台服务器 | `<MySQL服务器内网IP>:3306` | 需保证 MySQL 监听 0.0.0.0 且端口可达 |

### 2.5 关于 meta.dat 的注意事项

`deploy/canal/docker-compose.yml` 的启动脚本每次启动都会删除 `conf/shop/meta.dat`，也就是**每次启动从 MySQL 当前最新 binlog 位点开始消费**。

- 本地开发：方便，避免旧位点（旧 binlog 文件已清理）导致卡住；
- 生产环境：如果要求停机期间的数据不丢，应去掉删除 `meta.dat` 的逻辑，保留位点文件，让 Canal 从上次消费位置继续。

---

## 3. shop-sync-consumer 代码实现

> Canal 相关代码已从 `shop-search-provider` 拆分到独立模块 `shop-sync-consumer`。
> `shop-search-provider` 只做 ES 查询，不再依赖 Canal。

### 3.1 模块与 pom.xml

模块路径：`shop-sync-consumer/`

```text
shop-sync-consumer/
├── pom.xml
└── src/main/
    ├── java/org/twiglau/shop/syncconsumer/
    │   ├── ShopSyncConsumerApplication.java
    │   ├── config/ThreadPoolConfig.java
    │   └── sync/CanalSkuSyncConsumer.java
    └── resources/application.yml
```

`shop-sync-consumer/pom.xml` 关键依赖：

```xml
<!-- shop-common：SearchSkuInfo 等公共类；排除不需要的 MyBatis -->
<dependency>
    <groupId>org.twiglau</groupId>
    <artifactId>shop-common</artifactId>
    <exclusions>
        <exclusion>
            <groupId>org.mybatis.spring.boot</groupId>
            <artifactId>mybatis-spring-boot-starter</artifactId>
        </exclusion>
    </exclusions>
</dependency>

<!-- Web：让 Spring Boot 应用能启动（虽不对外提供业务 API） -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-web</artifactId>
</dependency>

<!-- Eureka Client -->
<dependency>
    <groupId>org.springframework.cloud</groupId>
    <artifactId>spring-cloud-starter-netflix-eureka-client</artifactId>
</dependency>

<!-- Spring Data Elasticsearch -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-elasticsearch</artifactId>
</dependency>

<!-- Canal Client -->
<dependency>
    <groupId>com.alibaba.otter</groupId>
    <artifactId>canal.client</artifactId>
    <version>1.1.7</version>
</dependency>

<!-- ⚠️ 必须显式加！canal.client 把 canal.protocol 声明为 optional=true，Maven 不传递 -->
<dependency>
    <groupId>com.alibaba.otter</groupId>
    <artifactId>canal.protocol</artifactId>
    <version>1.1.7</version>
</dependency>

<dependency>
    <groupId>org.projectlombok</groupId>
    <artifactId>lombok</artifactId>
    <scope>provided</scope>
</dependency>
```

> **Canal Maven optional 机制**：`canal.client:1.1.7` 的 pom 把 `canal.protocol`、`rocketmq-client`、`kafka-clients`、`pulsar-client`、`amqp-client` 都声明为 `optional=true`。TCP 模式下虽然不需要 MQ 客户端，但 `canal.protocol` 是核心（`CanalEntry` / `Message` / `RowData` / `Column` 都在里面），所以必须手动补一条。

### 3.2 application.yml（当前配置）

`shop-sync-consumer/src/main/resources/application.yml`：

```yaml
server:
  port: ${SERVER_PORT:8084}

spring:
  application:
    name: shop-sync-consumer

  # ES（本地默认 127.0.0.1:9200，即 infra compose 映射到宿主机的端口）
  elasticsearch:
    uris: http://${ES_HOST:127.0.0.1}:${ES_PORT:9200}

# 注册到 eureka
eureka:
  client:
    service-url:
      defaultZone: ${EUREKA_URL:http://127.0.0.1:8000/eureka/}
  instance:
    prefer-ip-address: ${EUREKA_PREFER_IP:false}
    hostname: ${EUREKA_HOSTNAME:127.0.0.1}
    instance-id: ${EUREKA_INSTANCE_ID:${spring.cloud.client.ip-address}:${spring.application.name}:${server.port}}

# Canal（本地默认 127.0.0.1:11111，即 deploy/canal compose 映射到宿主机的端口）
canal:
  host: ${CANAL_HOST:127.0.0.1}
  port: ${CANAL_PORT:11111}
  destination: ${CANAL_DESTINATION:shop}
  poll-batch-size: ${CANAL_POLL_BATCH_SIZE:100}
  poll-interval-ms: ${CANAL_POLL_INTERVAL_MS:1000}
```

注意：

- 当前配置里**没有** `canal.username`、`canal.password`、`canal.subscribe`、`canal.ack-on-success`、`canal.retry-delay-ms` 这些项；
- `subscribe` 使用无参 `connector.subscribe()`，由 Canal Server 的 `instance.properties` 决定订阅规则；
- 容器部署时由 `shop-sync-consumer/docker-compose.yml` 注入 `ES_HOST`、`CANAL_HOST`、`EUREKA_URL` 等环境变量。

### 3.3 启动类与线程池

`ShopSyncConsumerApplication`：

```java
@SpringBootApplication(scanBasePackages = "org.twiglau.shop")
@EnableDiscoveryClient
@EnableAsync
public class ShopSyncConsumerApplication {
    public static void main(String[] args) {
        SpringApplication.run(ShopSyncConsumerApplication.class, args);
    }
}
```

`config/ThreadPoolConfig.java`：

```java
@Configuration
public class ThreadPoolConfig {

    @Bean("canalExecutor")
    public ThreadPoolTaskExecutor canalExecutor() {
        ThreadPoolTaskExecutor exec = new ThreadPoolTaskExecutor();
        exec.setCorePoolSize(1);
        exec.setMaxPoolSize(1);
        exec.setQueueCapacity(100);
        exec.setThreadNamePrefix("canal-poll-");
        exec.setAllowCoreThreadTimeOut(false);
        exec.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        exec.setWaitForTasksToCompleteOnShutdown(true);
        exec.setAwaitTerminationSeconds(30);
        exec.initialize();
        return exec;
    }
}
```

- `corePoolSize = maxPoolSize = 1`：`CanalConnector` **不是线程安全的**，只允许单线程 poll；
- `@EnableAsync` + `@Async("canalExecutor")`：让 poll 循环在独立线程运行，不阻塞应用启动。

### 3.4 核心类 CanalSkuSyncConsumer

**文件位置**：`shop-sync-consumer/src/main/java/org/twiglau/shop/syncconsumer/sync/CanalSkuSyncConsumer.java`

核心流程：

```java
@Slf4j
@Component
public class CanalSkuSyncConsumer {

    @Value("${canal.host:127.0.0.1}")
    private String canalHost;

    @Value("${canal.port:11111}")
    private int canalPort;

    @Value("${canal.destination:shop}")
    private String destination;

    @Value("${canal.poll-batch-size:100}")
    private int pollBatchSize;

    @Value("${canal.poll-interval-ms:1000}")
    private long pollIntervalMs;

    private final ElasticsearchRestTemplate elasticsearchRestTemplate;

    /**
     * @Lazy 自注入：让 self.pollLoopAsync() 走 Spring AOP 代理。
     * 同类内部 this.pollLoopAsync() 会绕过代理，导致 @Async 不生效。
     */
    @Lazy @Autowired
    private CanalSkuSyncConsumer self;

    private CanalConnector connector;
    private volatile boolean running = true;

    public CanalSkuSyncConsumer(ElasticsearchRestTemplate elasticsearchRestTemplate) {
        this.elasticsearchRestTemplate = elasticsearchRestTemplate;
    }

    /**
     * ApplicationReadyEvent：所有 Bean 创建完成后再启动 Canal 消费循环。
     * 不用 @PostConstruct：此时 self 代理 Bean 还在创建中，
     * 调 self.pollLoopAsync() 会触发 BeanCurrentlyInCreationException。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        // 先确保 ES 索引存在且 mapping 正确（IK 分词等），再连接 Canal
        ensureIndex();

        int maxAttempts = 10;
        int intervalMs = 3000;
        CanalClientException lastEx = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                this.connector = CanalConnectors.newSingleConnector(
                        new InetSocketAddress(canalHost, canalPort),
                        destination, "", "");
                connector.connect();
                // 不传 filter，直接用 Canal Server instance.properties 的默认 filter.regex
                // 传 filter 会触发 subscribe filter change → EventParser 重置 → binlog dump 断开
                connector.subscribe();

                log.info("Canal 连接成功，destination={}, pollBatchSize={}", destination, pollBatchSize);

                self.pollLoopAsync();
                return;
            } catch (CanalClientException e) {
                lastEx = e;
                log.warn("Canal 连接失败（第 {}/{} 次）：{}，{}ms 后重试...",
                        attempt, maxAttempts, e.getMessage(), intervalMs);
                cleanupConnector();
                sleepQuietly(intervalMs);
            } catch (Exception e) {
                cleanupConnector();
                log.error("Canal 初始化未知异常", e);
                return;
            }
        }

        log.error("Canal 连接失败（已重试 {} 次），sync-consumer 将不消费 binlog。" +
                  "启动 Canal Server 后重启 sync-consumer 即可恢复。", maxAttempts, lastEx);
    }

    private void ensureIndex() {
        try {
            IndexOperations indexOps = elasticsearchRestTemplate.indexOps(SearchSkuInfo.class);
            if (!indexOps.exists()) {
                indexOps.createWithMapping();
                log.info("ES 索引 {} 创建成功（含 @Field 映射）", indexOps.getIndexCoordinates().getIndexName());
            }
        } catch (Exception e) {
            log.error("ES 索引初始化失败", e);
        }
    }

    @Async("canalExecutor")
    public void pollLoopAsync() {
        log.info("Canal @Async pollLoop 开始，线程={}", Thread.currentThread().getName());
        pollLoop();
    }

    @PreDestroy
    public void stop() {
        this.running = false;
        if (connector != null) {
            connector.disconnect();
            log.info("Canal 连接已断开");
        }
    }

    private void pollLoop() {
        while (running) {
            try {
                Message message = connector.getWithoutAck(pollBatchSize);
                long batchId = message.getId();
                int size = message.getEntries().size();

                if (size == 0) {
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
                if (!deleteBucket.isEmpty())   allOK &= handleDelete(deleteBucket);

                if (allOK) {
                    connector.ack(batchId);
                } else {
                    connector.rollback(batchId);
                    Thread.sleep(5000);
                }
            } catch (Exception e) {
                log.error("Canal poll 循环异常", e);
                try { Thread.sleep(5000); } catch (InterruptedException ignored) {}
            }
        }
    }
```

#### 分发逻辑

```java
private void dispatch(CanalEntry.Entry entry,
                      List<CanalEntry.RowData> upsertBucket,
                      List<CanalEntry.RowData> deleteBucket) {
    CanalEntry.RowChange change;
    try {
        change = CanalEntry.RowChange.parseFrom(entry.getStoreValue());
    } catch (Exception e) {
        log.error("解析 RowChange 失败", e);
        return;
    }

    CanalEntry.EventType eventType = change.getEventType();
    String tableName = entry.getHeader().getTableName();

    if (!isSkuRelatedTable(tableName)) return;

    switch (eventType) {
        case INSERT:
        case UPDATE:
            upsertBucket.addAll(change.getRowDatasList());
            break;
        case DELETE:
            deleteBucket.addAll(change.getRowDatasList());
            break;
        default:
            break;
    }
}

private boolean isSkuRelatedTable(String tableName) {
    switch (tableName) {
        case "sku_info":
        case "sku_sale_attr_value":
        case "sku_image":
            return true;
        default:
            return false;
    }
}
```

#### INSERT / UPDATE → ES bulk upsert

```java
private boolean handleUpsert(List<CanalEntry.RowData> rows) {
    try {
        List<IndexQuery> queries = new ArrayList<>(rows.size());
        for (CanalEntry.RowData rowData : rows) {
            // INSERT/UPDATE 才有 afterColumnsList
            List<CanalEntry.Column> after = rowData.getAfterColumnsList();
            SearchSkuInfo esDoc = convertColumnsToSearchSkuInfo(after);
            if (esDoc == null) continue;

            // 用 MySQL 主键做 ES _id → 天然幂等 upsert
            IndexQuery query = new IndexQueryBuilder()
                    .withId(String.valueOf(esDoc.getId()))
                    .withObject(esDoc)
                    .build();
            queries.add(query);
        }

        if (!queries.isEmpty()) {
            // SDES 4.x：必须传 Class，索引名从 @Document(indexName="shop") 读取
            elasticsearchRestTemplate.bulkIndex(queries, SearchSkuInfo.class);
            log.info("ES bulk upsert {} 条", queries.size());
        }
        return true;
    } catch (Exception e) {
        log.error("ES upsert 失败", e);
        return false;
    }
}
```

#### DELETE → ES deleteById

```java
private boolean handleDelete(List<CanalEntry.RowData> rows) {
    try {
        List<Long> ids = new ArrayList<>(rows.size());
        for (CanalEntry.RowData rowData : rows) {
            // ⚠️ DELETE event 只有 beforeColumnsList，没有 afterColumnsList
            List<CanalEntry.Column> before = rowData.getBeforeColumnsList();
            Long id = findIdColumn(before);
            if (id != null) ids.add(id);
        }

        if (ids.isEmpty()) return true;
        for (Long id : ids) {
            elasticsearchRestTemplate.delete(String.valueOf(id), SearchSkuInfo.class);
        }
        log.info("ES delete {} 条，ids={}", ids.size(), ids);
        return true;
    } catch (Exception e) {
        log.error("ES delete 失败", e);
        return false;
    }
}
```

#### 列解析

```java
private SearchSkuInfo convertColumnsToSearchSkuInfo(List<CanalEntry.Column> columns) {
    if (columns == null || columns.isEmpty()) return null;
    SearchSkuInfo doc = new SearchSkuInfo();
    for (CanalEntry.Column col : columns) {
        String name = col.getName();
        String val  = col.getValue();
        if (val == null || val.isEmpty()) continue;
        switch (name) {
            case "id":              doc.setId(Long.parseLong(val)); break;
            case "price":           doc.setPrice(Double.parseDouble(val)); break;
            case "sku_name":        doc.setSkuName(val); break;
            case "sku_desc":        doc.setSkuDesc(val); break;
            case "catalog3_id":     doc.setCatalog3Id(Long.parseLong(val)); break;
            case "sku_default_img": doc.setSkuDefaultImg(val); break;
            default: break;
        }
    }
    return doc.getId() != null ? doc : null;
}

private Long findIdColumn(List<CanalEntry.Column> columns) {
    for (CanalEntry.Column col : columns) {
        if ("id".equals(col.getName()) || "sku_id".equals(col.getName())) {
            try { return Long.parseLong(col.getValue()); }
            catch (NumberFormatException e) { return null; }
        }
    }
    return null;
}
```

> 当前实现只同步 `sku_info` 的基础字段；`skuAttrValueList`（在 `sku_sale_attr_value` 表）尚未做关联聚合，后续可在 Consumer 内按 `skuId` 缓存多表数据后再统一 upsert。

### 3.5 首次全量导入 + Canal 增量

当前项目还没有全量导入的测试/任务类。如果需要初始化 ES 数据：

1. 暂停 `shop-sync-consumer` 或让 Canal 暂不消费；
2. 清空 ES 的 `shop` 索引并重新创建 mapping；
3. 从 MySQL 读取 `sku_info`（以及 `sku_sale_attr_value`）批量写入 ES；
4. 启动 `shop-sync-consumer`，后续变更由 Canal 增量同步。

> 因为 `deploy/canal` 启动时会删除 `meta.dat`，Canal 会从当前最新位点开始；如需指定历史位点，可去掉删除 `meta.dat` 的逻辑，并在 `instance.properties` 中设置 `canal.instance.master.journal.name` / `position`。

---

## 4. 测试验证

### 4.1 准备

确保以下服务已启动：

```bash
docker ps --format 'table {{.Names}}\t{{.Status}}'
# 需要：shop-mysql、shop-es、shop-canal-server
```

启动 `shop-sync-consumer`：

```bash
mvn -pl shop-sync-consumer spring-boot:run
# 日志应出现：ES 索引 shop 创建成功（含 @Field 映射）
#             Canal 连接成功，destination=shop, pollBatchSize=100
#             Canal @Async pollLoop 开始，线程=canal-poll-1
```

> 如果启动日志没有 `ES 索引 shop 创建成功`，先执行 `curl http://127.0.0.1:9200/_cat/indices?v` 确认 `shop` 索引是否已存在；索引不存在且没有消费到任何 binlog 事件时，ES 查询会返回 `index_not_found_exception`，这是正常现象，写入一条测试数据后即可创建。

### 4.2 INSERT 测试

```bash
# 1. MySQL 插入或更新一条 SKU（重复执行不会报 Duplicate entry）
docker exec shop-mysql mysql -uroot -p'Lzy1990052812@' shop -e "
  INSERT INTO sku_info (id, product_id, price, sku_name, sku_desc, catalog3_id, sku_default_img)
  VALUES (9999, 1, 7999.00, 'DELETE-TEST iPhone', 'Canal E2E', 486, '/images/test.jpg')
  ON DUPLICATE KEY UPDATE
    sku_name = VALUES(sku_name),
    sku_desc = VALUES(sku_desc),
    price = VALUES(price),
    catalog3_id = VALUES(catalog3_id),
    sku_default_img = VALUES(sku_default_img);
"

# 2. 查看 sync-consumer 日志，应出现：ES bulk upsert 1 条
# 3. 查 ES
curl -s 'http://127.0.0.1:9200/shop/_doc/9999?pretty' | grep -E 'skuName|found'
# 应看到 "skuName" : "DELETE-TEST iPhone"
```

> 如果 INSERT 报 `Duplicate entry '9999' for key 'sku_info.PRIMARY'`，说明 9999 已存在于 MySQL，本次 SQL 没有产生新的 binlog 事件；使用上面的 `ON DUPLICATE KEY UPDATE`，或先删掉 9999 再插入，或换一个新 id。
>
> 如果 ES 查询报 `index_not_found_exception`，说明还没有任何数据写入 ES：确认 `shop-sync-consumer` 已启动且连接 Canal 成功，然后执行一次成功的 INSERT / UPDATE。

### 4.3 DELETE 测试（验证 beforeColumnsList 处理）

```bash
# 1. MySQL 删除这条数据
docker exec shop-mysql mysql -uroot -p'Lzy1990052812@' shop -e "
  DELETE FROM sku_info WHERE id = 9999;
"

# 2. 查看 sync-consumer 日志，应出现：ES delete 1 条，ids=[9999]
# 3. 查 ES
curl -s 'http://127.0.0.1:9200/shop/_doc/9999?pretty' | grep found
# 应看到 "found" : false
```

### 4.4 UPDATE 测试

```bash
docker exec shop-mysql mysql -uroot -p'Lzy1990052812@' shop -e "
  UPDATE sku_info SET price = 8888.00 WHERE id = 9999;
"
# 等 1~2 秒后查 ES，_source.price 应为 8888.0
curl -s 'http://127.0.0.1:9200/shop/_doc/9999?pretty' | grep price
```

---

## 5. 常见坑与排查

| # | 问题 | 根因 | 解决方案 |
| --- | --- | --- | --- |
| 1 | Canal 启动失败 / `SHOW MASTER STATUS` 报错 | MySQL 8.4 移除了 `SHOW MASTER STATUS`，Canal 1.1.7 不兼容 | 使用 `deploy/infra` 的 MySQL 8.0.36 容器作为 binlog 源 |
| 2 | `Access denied for user 'canal'` | 账号不存在、密码不一致，或认证插件是 `caching_sha2_password` | 用 `03-canal.sql` 创建账号：`IDENTIFIED WITH mysql_native_password BY 'Canal123321@'`，并授权 `REPLICATION SLAVE, REPLICATION CLIENT` |
| 3 | Canal 解析失败 `Could not find full before columns` | binlog 不是 ROW 模式或 `binlog_row_image != FULL` | 检查 compose 中 `--binlog-format=ROW --binlog-row-image=FULL` |
| 4 | Canal 收不到任何 event | `instance.properties` 的 filter 规则没匹配上，或 `subscribe(filter)` 触发了 filter change | 保持 `filter.regex=.*\\..*`，Java 侧用 `connector.subscribe()` 不传 filter，由 `isSkuRelatedTable()` 过滤 |
| 5 | 订阅后只收到空事务（TRANSACTIONBEGIN/END） | `subscribe(filter)` 触发 Canal Server filter change → EventParser 重置 → binlog dump 断开 | 改为无参 `connector.subscribe()` |
| 6 | Canal 卡在旧位点不推进 | `conf/shop/meta.dat` 持久化了旧位点，而 MySQL binlog 已滚动 | 删除 `deploy/canal/conf/shop/meta.dat` 后重启；当前 compose 启动脚本已自动删除 |
| 7 | DELETE 事件抛 NPE / 删不掉 ES 文档 | 调用了 `afterColumnsList()`，但 DELETE 只有 `beforeColumnsList` | DELETE 必须用 `beforeColumnsList()`（见 `handleDelete`） |
| 8 | ES 里文档重复/不更新 | 没有用 MySQL 主键作为 ES `_id` | `IndexQueryBuilder.withId(String.valueOf(id))` |
| 9 | ack 时机错误导致数据丢失 | 先 ack 再处理 ES，ES 失败时 Canal 已认为消费完成 | 处理完所有 upsert + delete 后再 `ack(batchId)`；失败则 `rollback(batchId)` |
| 10 | 编译报 `程序包 com.alibaba.otter.canal.protocol 不存在` | `canal.client` 将 `canal.protocol` 声明为 optional，Maven 不传递 | `pom.xml` 显式加入 `canal.protocol:1.1.7` |
| 11 | 编译报 `bulkIndex 找不到合适的方法` | Spring Data ES 4.x 删除了 `bulkIndex(List<IndexQuery>)` | 使用 `bulkIndex(queries, SearchSkuInfo.class)` |
| 12 | 编译报 `IndexQueryBuilder.withIndexName 找不到` | SDES 4.x 移除了 `withIndexName` | 不设置索引名，由 `bulkIndex(queries, Class)` 从 `@Document(indexName="shop")` 解析 |
| 13 | `BeanCurrentlyInCreationException` | `@PostConstruct` 阶段调用 `@Lazy self` 代理，Bean 尚未创建完成 | 改用 `@EventListener(ApplicationReadyEvent.class)` 启动消费 |
| 14 | `@Async` 不生效，poll 阻塞主线程 | 同类内部 `this.pollLoopAsync()` 绕过 Spring AOP 代理 | 自注入 `@Lazy @Autowired private CanalSkuSyncConsumer self`，调用 `self.pollLoopAsync()` |
| 15 | 多个线程同时 poll 报错/数据错乱 | `CanalConnector` 非线程安全 | `ThreadPoolConfig` 中 `corePoolSize=maxPoolSize=1` |
| 16 | 容器名冲突 `Conflict. The container name ... already in use` | Docker 容器名全局唯一，旧容器未删除 | `docker rm -f shop-canal-server shop-canal-admin` 后重新 `up -d` |
| 17 | 容器内连不上宿主机 MySQL | 容器里的 `127.0.0.1` 是容器自己 | 本机用 `host.docker.internal`（compose 已配 `extra_hosts`）；跨服务器填 MySQL 内网 IP:3306 |
| 18 | ES 搜索中文报 `ik_max_word` / `ik_smart` 找不到 | ES 插件卷没有安装 IK 分词插件 | `deploy/infra` 的 `es-ik-installer` 会自动安装 IK 7.17.24；也可手动执行 `docker exec shop-es bin/elasticsearch-plugin install --batch https://get.infini.cloud/elasticsearch/analysis-ik/7.17.24` 后重启 ES |
| 19 | `CanalClientException: end of stream when reading header` | Spring Boot 启动时 Canal Server 还没就绪 | 当前 `CanalSkuSyncConsumer` 已内置 10 次 × 3 秒重试 |

### SDES 3.x → 4.x API 变化速查

| 写法 | SDES 3.x（Boot 2.5 及更早） | SDES 4.x（Boot 2.6/2.7） |
| --- | --- | --- |
| 指定索引名 | `IndexQueryBuilder.withIndexName("shop")` ✅ | ❌ 方法已删，编译报错 |
| bulk 写 | `bulkIndex(queries)` ✅ | ❌ 只有 List 参数的版本已删 |
| 正确做法 | 两者都 OK | `bulkIndex(queries, SearchSkuInfo.class)`，索引名自动读 `@Document(indexName="shop")` |

---

## 6. 运维命令

```bash
# 查看容器状态
docker ps --format 'table {{.Names}}\t{{.Status}}'

# 查看 Canal Server 实例日志
docker exec shop-canal-server sh -c 'tail -50 /home/admin/canal-server/logs/shop/shop.log'

# 重启 Canal Server（会重新执行 entrypoint：重写 master.address + 删除 meta.dat）
docker compose -f deploy/canal/docker-compose.yml restart canal-server

# 查看 Canal Admin
open http://127.0.0.1:8089    # admin / 123456

# 手动清理位点文件（compose 启动时会自动清理，一般不需要手动执行）
rm -f deploy/canal/conf/shop/meta.dat

# 查看 MySQL binlog 位点
docker exec shop-mysql mysql -uroot -p'Lzy1990052812@' -e "SHOW MASTER STATUS\G"
```

> Canal Server 的 11111 端口是自定义 TCP 协议端口，不是 HTTP 接口，不能直接用 `curl http://127.0.0.1:11111/...` 访问；请查看日志或使用 Canal Admin。

---

## 7. 当前项目落地 Checklist

| # | 步骤 | 文件 / 命令 | 状态 |
| --- | --- | --- | --- |
| 1 | MySQL 8.0 开启 ROW binlog + FULL image | `deploy/infra/docker-compose.yml` | ✅ |
| 2 | 创建 canal 账号（mysql_native_password） | `deploy/infra/mysql/init/03-canal.sql` | ✅ |
| 3 | 部署 Canal Server + Canal Admin | `deploy/canal/docker-compose.yml`、`deploy/canal/conf/` | ✅ |
| 4 | `shop-sync-consumer` 引入 canal.client + canal.protocol | `shop-sync-consumer/pom.xml` | ✅ |
| 5 | 配置 Canal 连接参数 | `shop-sync-consumer/src/main/resources/application.yml` | ✅ |
| 6 | 实现 Canal 消费与 ES 写入 | `shop-sync-consumer/.../sync/CanalSkuSyncConsumer.java` | ✅ |
| 7 | ES 安装 IK 插件并创建 `shop` 索引 | `deploy/infra/docker-compose.yml` + `docs/elastic-search/docker-install.md` | ✅ |
| 8 | 验证 INSERT / UPDATE / DELETE 同步 | 见第 4 节 | ✅ |
| 9 | 首次全量导入 | 待实现（当前仅支持增量同步） | ⬜ |
| 10 | 监控（Prometheus / Grafana 可选） | 待接入 | ⬜ |
