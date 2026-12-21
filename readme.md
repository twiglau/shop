# Shop 微服务项目

基于 Spring Boot 2.7 + Spring Cloud 2021 + Eureka + MySQL + Redis + Elasticsearch + Canal 的分布式商城学习项目。

## 模块与端口

| 模块 | 端口 | 依赖 | 说明 |
| --- | --- | --- | --- |
| eureka-server | 8000 | — | 注册中心 |
| shop-user-provider | 8080 | MySQL | 用户写服务 |
| shop-user-consumer | 8087 | Eureka | 用户聚合服务（Feign） |
| shop-product-provider | 8082 | MySQL、Redis | 商品写服务 |
| shop-product-consumer | 9001 | Eureka | 商品聚合服务（Feign） |
| shop-search-provider | 8083 | ES、Eureka | 搜索查询服务（BoolQuery + 高亮 + 分页 + 聚合） |
| shop-product-search-web | 9003 | Eureka、search-provider、product-provider | 搜索前端页面（Thymeleaf + Feign） |
| shop-sync-consumer | 8084 | ES、Canal、Eureka | Canal CDC → ES 同步 |

中间件（Docker）：

| 服务 | 宿主机端口 | 说明 |
| --- | --- | --- |
| MySQL 8.0 | 3307 | 业务库 `shop`，同时作为 Canal binlog 源 |
| Redis | 6379 | 缓存 / 分布式锁 |
| Elasticsearch 7.17 | 9200 / 9300 | 商品搜索索引 `shop` |
| Kibana | 5601 | ES 可视化管理（可选） |
| Canal Server | 11111 / 11112 | 订阅 MySQL binlog |
| Canal Admin | 8089 | Canal 管理后台（admin / 123456） |

## 环境要求

- JDK 8
- Maven 3.6+
- Docker Desktop（含 Docker Compose V2）
- macOS / Linux / Windows 均可

## 快速启动本地环境

在项目根目录执行：

### 1. 启动中间件（MySQL / Redis / ES / Kibana）

```bash
cd deploy/infra
# 可选：需要修改端口/密码时再复制 .env（默认值即可本地运行）
cp .env.example .env
docker compose up -d
```

等待容器健康：

```bash
docker ps
# 确认 shop-mysql、shop-redis、shop-es 状态为 healthy / Up
```

> 首次初始化（`shop-mysql-data` 数据卷为空）会自动执行 `deploy/infra/mysql/init/` 下的 SQL：
> `01-shop.sql`（建库建表）、`02-data.sql`（测试数据）、`03-canal.sql`（创建 canal 账号）。
> 已有数据卷时不会重复执行初始化脚本。

### 2. 启动 Canal（binlog 订阅）

```bash
cd ../canal
# 可选：跨服务器时复制 .env 并修改 MYSQL_HOST / MYSQL_PORT
cp .env.example .env
docker compose up -d
```

验证 Canal 已连接 MySQL：

```bash
docker logs shop-canal-server | tail -20
# 看到 start CannalInstance for 1-shop 即正常
```

### 3. 启动注册中心

```bash
cd /Users/feiya/Desktop/java-project/learning/shop
mvn -pl eureka-server spring-boot:run
```

访问 http://127.0.0.1:8000 可看到 Eureka 控制台。

### 4. 启动业务模块

**每个服务单独开一个终端**，在项目根目录执行（`application.yml` 默认已指向本地中间件端口，无需配置环境变量）：

```bash
# 用户域
mvn -pl shop-user-provider spring-boot:run      # 8080
mvn -pl shop-user-consumer spring-boot:run      # 8087

# 商品域
mvn -pl shop-product-provider spring-boot:run   # 8082
mvn -pl shop-product-consumer spring-boot:run   # 9001

# 搜索域
mvn -pl shop-search-provider spring-boot:run    # 8083
mvn -pl shop-product-search-web spring-boot:run # 9003
mvn -pl shop-sync-consumer spring-boot:run      # 8084
```

启动顺序建议：`eureka-server` → provider → consumer / search-provider / sync-consumer。

### 5. 验证

```bash
# 注册中心
curl http://127.0.0.1:8000/eureka/apps

# 用户服务
curl http://127.0.0.1:8080/shop/member/3
curl http://127.0.0.1:8087/shop/member/1
```

接口测试也可直接使用根目录的 [shop.http](shop.http)。

验证 MySQL → Canal → ES 同步：

```bash
# 向 MySQL 插入/更新一条测试 SKU（重复执行不会报 Duplicate entry）
docker exec shop-mysql mysql -uroot -p'Lzy1990052812@' shop -e "
INSERT INTO sku_info (id, product_id, price, sku_name, sku_desc, catalog3_id, sku_default_img)
VALUES (9999, 1, 7999.00, '本地测试商品', 'Canal E2E', 486, '/images/test.jpg')
ON DUPLICATE KEY UPDATE
  sku_name = VALUES(sku_name),
  sku_desc = VALUES(sku_desc),
  price = VALUES(price),
  catalog3_id = VALUES(catalog3_id),
  sku_default_img = VALUES(sku_default_img);
"

# 等 2~3 秒后查询 ES
curl -s 'http://127.0.0.1:9200/shop/_search?pretty' \
  -H 'Content-Type: application/json' \
  -d '{"query":{"term":{"id":9999}}}'
```

## 停止本地环境

```bash
# 停止业务服务：在对应终端 Ctrl+C

# 停止 Canal
docker compose -f deploy/canal/docker-compose.yml down

# 停止中间件（不加 -v，保留数据卷）
docker compose -f deploy/infra/docker-compose.yml down
```

## 容器化部署单个服务（可选）

每个可部署模块目录下都有独立的 `Dockerfile` 和 `docker-compose.yml`：

```bash
# 构建并启动单个服务
docker compose -f shop-user-provider/docker-compose.yml up -d --build

# 查看日志
docker compose -f shop-user-provider/docker-compose.yml logs -f

# 停止
docker compose -f shop-user-provider/docker-compose.yml down
```

容器内默认通过 `host.docker.internal` 访问宿主机的中间件端口。跨服务器部署时，在对应模块目录下创建 `.env` 覆盖连接地址，例如：

```env
MYSQL_HOST=10.0.0.10
MYSQL_PORT=3306
REDIS_HOST=10.0.0.11
ES_HOST=10.0.0.12
CANAL_HOST=10.0.0.13
EUREKA_URL=http://10.0.0.20:8000/eureka/
EUREKA_PREFER_IP=true
```

## 目录结构

```text
shop/
├── common/                       # 公共模块（POJO / Mapper / Feign / ES 实体）
├── eureka-server/                # 注册中心
├── shop-user-provider/           # 用户写服务
├── shop-user-consumer/           # 用户聚合服务
├── shop-product-provider/        # 商品写服务
├── shop-product-consumer/        # 商品聚合服务
├── shop-search-provider/         # 搜索查询服务（8083）
├── shop-product-search-web/      # 搜索前端页面（9003，Thymeleaf + Feign）
├── shop-sync-consumer/           # Canal → ES 同步服务（8084）
├── deploy/
│   ├── infra/                    # MySQL + Redis + ES + Kibana 编排
│   └── canal/                    # Canal Server + Admin 编排与配置
├── docs/                         # 学习文档
└── shop.http                     # 接口测试文件
```

## 相关文档

- [Dockerfile 使用说明](docs/docker/dockerfile.md)
- [Canal CDC → ES 同步](docs/elastic-search/canal-cdc-to-es.md)
- [Elasticsearch 安装与使用](docs/elastic-search/docker-install.md)
- [Linux 微服务部署](docs/linux/microservice-deploy.md)
- [微服务网络与端口](docs/linux/microservice-network.md)

## 常见问题

- **端口被占用**：本地映射端口为 3307（MySQL）、6379、9200、11111、8000、8080、8087、8082、9001、8083、8084；确认没有旧容器或其他进程占用。
- **Canal 收不到新数据**：Canal Server 重启前会删除 `deploy/canal/conf/shop/meta.dat`，若手动重启过容器，可执行 `rm -f deploy/canal/conf/shop/meta.dat` 后 `docker compose -f deploy/canal/docker-compose.yml restart canal-server`。
- **MySQL 初始化脚本没执行**：只有数据卷为空时才会执行 `deploy/infra/mysql/init/*.sql`；如需重新初始化，先 `docker compose -f deploy/infra/docker-compose.yml down -v`（会删除数据，谨慎操作）再启动。
- **ES 缺少 IK 分词插件**：`deploy/infra` 的 `es-ik-installer` 会在首次启动时自动安装 IK 7.17.24（需要联网）；如果自动安装失败，可按 [docs/elastic-search/docker-install.md](docs/elastic-search/docker-install.md) 手动安装。
