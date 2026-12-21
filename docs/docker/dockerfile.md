# Dockerfile 使用说明

> 本文说明本项目 Dockerfile 的用途、写法、构建流程、运行方式，以及本地开发与服务器部署时的区别。

---

## 1. Dockerfile 是什么

Dockerfile 是**构建 Docker 镜像的脚本**，描述“如何把一个服务打包成可运行的镜像”。

关键点：

- 它只在**构建镜像**时被用到：`docker build` 或 `docker compose up --build`；
- 本地开发用 `mvn -pl <模块> spring-boot:run` 直接运行源码，**不使用 Dockerfile**；
- 中间件（MySQL、Redis、Elasticsearch、Canal）使用官方镜像，没有自己的 Dockerfile；
- 本项目只有自己的 Spring Boot 模块需要 Dockerfile。

### 执行链路

```text
Dockerfile
   │  docker build / docker compose up --build
   ▼
镜像（image）
   │  docker run / docker compose up -d
   ▼
容器（container）
```

构建完镜像后，不会自动启动容器，也不会占用端口。

---

## 2. 本项目 Dockerfile 清单

| 模块 | 容器端口 | Dockerfile | 独立 compose |
| --- | --- | --- | --- |
| eureka-server | 8000 | `eureka-server/Dockerfile` | `eureka-server/docker-compose.yml` |
| shop-user-provider | 8080 | `shop-user-provider/Dockerfile` | `shop-user-provider/docker-compose.yml` |
| shop-user-consumer | 8087 | `shop-user-consumer/Dockerfile` | `shop-user-consumer/docker-compose.yml` |
| shop-product-provider | 8082 | `shop-product-provider/Dockerfile` | `shop-product-provider/docker-compose.yml` |
| shop-product-consumer | 9001 | `shop-product-consumer/Dockerfile` | `shop-product-consumer/docker-compose.yml` |
| shop-search-provider | 8083 | `shop-search-provider/Dockerfile` | `shop-search-provider/docker-compose.yml` |
| shop-sync-consumer | 8084 | `shop-sync-consumer/Dockerfile` | `shop-sync-consumer/docker-compose.yml` |

中间件编排（官方镜像，无 Dockerfile）：

- `deploy/infra/docker-compose.yml`：MySQL 8.0、Redis、Elasticsearch 7.17、Kibana
- `deploy/canal/docker-compose.yml`：Canal Server、Canal Admin

目录结构：

```text
shop/
├── .dockerignore
├── eureka-server/
│   ├── Dockerfile
│   └── docker-compose.yml
├── shop-user-provider/
│   ├── Dockerfile
│   └── docker-compose.yml
├── shop-user-consumer/
│   ├── Dockerfile
│   └── docker-compose.yml
├── shop-product-provider/
│   ├── Dockerfile
│   └── docker-compose.yml
├── shop-product-consumer/
│   ├── Dockerfile
│   └── docker-compose.yml
├── shop-search-provider/
│   ├── Dockerfile
│   └── docker-compose.yml
├── shop-sync-consumer/
│   ├── Dockerfile
│   └── docker-compose.yml
└── deploy/
    ├── infra/docker-compose.yml
    └── canal/docker-compose.yml
```

---

## 3. Dockerfile 逐行说明

以 `shop-user-provider/Dockerfile` 为例：

```dockerfile
# 构建上下文为项目根目录：
#   docker build -f shop-user-provider/Dockerfile -t shop-user-provider .
FROM maven:3.9-eclipse-temurin-8 AS build
WORKDIR /workspace
COPY . .
RUN mvn -q -pl shop-user-provider -am package -DskipTests

FROM eclipse-temurin:8-jre
WORKDIR /app
COPY --from=build /workspace/shop-user-provider/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app.jar"]
```

### 3.1 第一阶段：Maven 编译

| 指令 | 说明 |
| --- | --- |
| `FROM maven:3.9-eclipse-temurin-8 AS build` | 使用自带 Maven + JDK 8 的镜像，命名构建阶段为 `build` |
| `WORKDIR /workspace` | 构建容器内的工作目录 |
| `COPY . .` | 把构建上下文（项目根目录）复制到 `/workspace` |
| `RUN mvn -q -pl shop-user-provider -am package -DskipTests` | 只打包指定模块及其依赖（`-am` 会一起构建 `common`），跳过测试 |

### 3.2 第二阶段：生成运行镜像

| 指令 | 说明 |
| --- | --- |
| `FROM eclipse-temurin:8-jre` | 运行阶段只需要 JRE，不需要 JDK / Maven，镜像更小 |
| `WORKDIR /app` | 容器工作目录 |
| `COPY --from=build /workspace/shop-user-provider/target/*.jar app.jar` | 从第一阶段只拷贝最终 jar |
| `EXPOSE 8080` | 声明容器监听端口（只是元数据，真正映射靠 `-p` / compose 的 `ports`） |
| `ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app.jar"]` | 容器启动命令；支持通过 `JAVA_OPTS` 传 JVM 参数 |

### 3.3 为什么用多阶段构建

- 最终镜像不包含源码、Maven、依赖缓存；
- 只保留 JRE + jar，镜像体积小、启动快；
- 构建环境与运行环境隔离。

### 3.4 为什么构建上下文是项目根目录

本项目是 Maven 多模块工程：

- 子模块依赖父 `pom.xml`；
- `shop-*` 模块依赖 `common` 模块；
- `mvn -pl <模块> -am` 需要从根目录执行。

所以 `docker build` 的最后一个参数 `.` 必须是**项目根目录**，`docker-compose.yml` 里的 `build.context` 也写成 `..`。

### 3.5 `.dockerignore`

根目录的 `.dockerignore` 用于排除不需要发送给 Docker 的内容：

```text
.git
.idea
.DS_Store
.screenshots
.workbuddy
docs
deploy
**/target
*.md
shop.http
```

这样构建上下文更小，也避免把本地编译产物或无关文件打进镜像。

---

## 4. 构建镜像

### 4.1 基本命令

在**项目根目录**执行：

```bash
docker build -f shop-user-provider/Dockerfile -t shop-user-provider .
```

参数说明：

| 参数 | 含义 |
| --- | --- |
| `-f shop-user-provider/Dockerfile` | 指定 Dockerfile 路径 |
| `-t shop-user-provider` | 给镜像打标签，等价于 `shop-user-provider:latest` |
| `-t shop-user-provider:v1` | 指定版本标签 |
| `.` | 构建上下文，必须是项目根目录 |

### 4.2 执行过程

以 `eureka-server` 为例：

```bash
docker build -f eureka-server/Dockerfile -t eureka-server .
```

执行过程：

1. 客户端把项目根目录作为构建上下文发送给 Docker 守护进程（遵守 `.dockerignore`）；
2. 拉取 `maven:3.9-eclipse-temurin-8`（首次）；
3. 执行 `COPY . .`；
4. 执行 Maven 打包，在 `eureka-server/target/` 生成 jar；
5. 拉取 `eclipse-temurin:8-jre`；
6. 只把 jar 复制到最终镜像的 `/app/app.jar`；
7. 输出镜像 `eureka-server:latest`。

构建完成后：

```bash
docker images | grep eureka-server
```

此时只是镜像就绪，**没有容器在运行**。

### 4.3 重新构建

```bash
# 普通构建，尽量复用缓存
docker build -f shop-user-provider/Dockerfile -t shop-user-provider .

# 强制不使用缓存（排查依赖/构建问题时用）
docker build --no-cache -f shop-user-provider/Dockerfile -t shop-user-provider .
```

缓存说明：

- `pom.xml` 没变、代码没变时，Maven 构建层可复用；
- 修改源码后，`COPY . .` 之后的层会重新执行；
- 修改 `pom.xml` 依赖后，Maven 的 `RUN` 层会重新执行。

### 4.4 查看与删除镜像

```bash
docker images                    # 查看所有镜像
docker history eureka-server     # 查看镜像分层
docker rmi eureka-server         # 删除镜像（需先删除使用它的容器）
```

---

## 5. 运行容器

### 5.1 使用 docker run

```bash
docker run -d \
  --name shop-user-provider \
  -p 8080:8080 \
  -e MYSQL_HOST=host.docker.internal \
  -e MYSQL_PORT=3307 \
  -e MYSQL_DB=shop \
  -e MYSQL_USER=root \
  -e MYSQL_PASSWORD='Lzy1990052812@' \
  -e EUREKA_URL=http://host.docker.internal:8000/eureka/ \
  --add-host host.docker.internal:host-gateway \
  shop-user-provider
```

> `-p 宿主机端口:容器端口`；`EXPOSE` 本身不会发布端口。

### 5.2 使用 docker compose（推荐）

每个模块目录下都有独立的 `docker-compose.yml`：

```bash
# 构建并启动某个服务
docker compose -f shop-user-provider/docker-compose.yml up -d --build

# 只构建不启动
docker compose -f shop-user-provider/docker-compose.yml build

# 查看日志
docker compose -f shop-user-provider/docker-compose.yml logs -f

# 停止并删除容器（保留镜像）
docker compose -f shop-user-provider/docker-compose.yml down
```

compose 文件里已经配置好：

- `build.context: ..`：使用仓库根目录作为构建上下文；
- `build.dockerfile: <模块>/Dockerfile`；
- 端口映射；
- MySQL / Redis / ES / Canal / Eureka 的连接地址环境变量；
- `extra_hosts: host.docker.internal:host-gateway`，让容器能访问宿主机上的中间件。

### 5.3 容器常用命令

```bash
docker ps                                    # 查看运行中的容器
docker ps -a                                 # 查看所有容器
docker logs -f shop-user-provider            # 查看日志
docker exec -it shop-user-provider sh        # 进入容器
docker stop shop-user-provider               # 停止
docker start shop-user-provider              # 启动
docker rm -f shop-user-provider              # 删除容器
```

---

## 6. 环境变量

`application.yml` 中使用 `${变量:默认值}` 占位符，本地开发不配环境变量也能运行：

| 环境变量 | 默认值 | 说明 |
| --- | --- | --- |
| `SERVER_PORT` | 各模块默认端口 | 容器内监听端口 |
| `JAVA_OPTS` | 空 | JVM 参数，如 `-Xms256m -Xmx512m` |
| `MYSQL_HOST` | `127.0.0.1`（容器 compose 默认 `host.docker.internal`） | MySQL 地址 |
| `MYSQL_PORT` | `3307` | MySQL 端口（本地宿主机映射端口） |
| `MYSQL_DB` | `shop` | 数据库名 |
| `MYSQL_USER` | `root` | 数据库用户 |
| `MYSQL_PASSWORD` | `Lzy1990052812@` | 数据库密码 |
| `REDIS_HOST` | `127.0.0.1`（容器默认 `host.docker.internal`） | Redis 地址 |
| `REDIS_PORT` | `6379` | Redis 端口 |
| `ES_HOST` | `127.0.0.1`（容器默认 `host.docker.internal`） | ES 地址 |
| `ES_PORT` | `9200` | ES 端口 |
| `CANAL_HOST` | `127.0.0.1`（容器默认 `host.docker.internal`） | Canal Server 地址 |
| `CANAL_PORT` | `11111` | Canal Server 端口 |
| `CANAL_DESTINATION` | `shop` | Canal destination |
| `EUREKA_URL` | `http://127.0.0.1:8000/eureka/` | 注册中心地址 |
| `EUREKA_PREFER_IP` | `false`（本地）/ `true`（容器 compose） | 是否用 IP 注册 |
| `EUREKA_HOSTNAME` | `127.0.0.1` | 注册主机名 |
| `EUREKA_INSTANCE_ID` | 自动生成 | 实例 ID，多实例部署时可显式指定 |
| `TZ` | 镜像默认 | 时区，如 `Asia/Shanghai` |

### `.env.example` 与 `.env`

- `.env.example` 是**模板文件**，不会被自动读取，可提交到 Git；
- Compose 会自动读取 **compose 文件同目录**下的 `.env`，用于替换 `${变量:-默认值}`；
- `.env` 已加入 `.gitignore`，用于存放真实密码 / 服务器 IP。

```bash
# 中间件层
cd deploy/infra
cp .env.example .env

# Canal
cd ../canal
cp .env.example .env
```

模块目录同理，例如 `shop-user-provider/.env`：

```env
MYSQL_HOST=10.0.0.10
MYSQL_PORT=3306
EUREKA_URL=http://10.0.0.20:8000/eureka/
```

---

## 7. 本地开发 vs 容器运行

### 7.1 本地开发（推荐）

中间件跑 Docker，Spring Boot 模块在宿主机用 Maven 运行：

```bash
# 1. 启动中间件与 Canal（当前已在运行）
cd deploy/infra && docker compose up -d
cd ../canal && docker compose up -d

# 2. 启动注册中心
mvn -pl eureka-server spring-boot:run

# 3. 启动业务模块（开多个终端）
mvn -pl shop-user-provider spring-boot:run
mvn -pl shop-user-consumer spring-boot:run
mvn -pl shop-product-provider spring-boot:run
mvn -pl shop-product-consumer spring-boot:run
mvn -pl shop-search-provider spring-boot:run
mvn -pl shop-sync-consumer spring-boot:run
```

这种方式**不会用到任何 Dockerfile**，`application.yml` 的默认值直接连宿主机映射端口。

### 7.2 容器化运行

```bash
# 中间件
cd deploy/infra && docker compose up -d
cd ../canal && docker compose up -d

# 注册中心
docker compose -f eureka-server/docker-compose.yml up -d --build

# 业务服务（每个服务独立部署）
docker compose -f shop-user-provider/docker-compose.yml up -d --build
docker compose -f shop-user-consumer/docker-compose.yml up -d --build
docker compose -f shop-product-provider/docker-compose.yml up -d --build
docker compose -f shop-product-consumer/docker-compose.yml up -d --build
docker compose -f shop-search-provider/docker-compose.yml up -d --build
docker compose -f shop-sync-consumer/docker-compose.yml up -d --build
```

容器内默认通过 `host.docker.internal` 访问宿主机的 MySQL(3307) / Redis(6379) / ES(9200) / Canal(11111) / Eureka(8000)。

---

## 8. 跨服务器部署

由于 Dockerfile 的构建上下文是**项目根目录**，不能只把单个模块目录拷到服务器上构建。三种方式：

### 方式 A：服务器 clone 整个仓库后构建

```bash
git clone <仓库地址> shop
cd shop
docker build -f shop-user-provider/Dockerfile -t shop-user-provider .
docker run -d --name shop-user-provider -p 8080:8080 \
  -e MYSQL_HOST=10.0.0.10 -e MYSQL_PORT=3306 \
  -e EUREKA_URL=http://10.0.0.20:8000/eureka/ \
  -e EUREKA_PREFER_IP=true \
  shop-user-provider
```

### 方式 B：本地构建镜像，导出后传到服务器

```bash
# 本地构建
docker build -f shop-user-provider/Dockerfile -t shop-user-provider:1.0 .

# 导出镜像
docker save -o shop-user-provider-1.0.tar shop-user-provider:1.0

# 传到服务器
scp shop-user-provider-1.0.tar root@10.0.0.30:/opt/

# 服务器上导入并运行
docker load -i /opt/shop-user-provider-1.0.tar
docker run -d --name shop-user-provider -p 8080:8080 \
  -e MYSQL_HOST=10.0.0.10 -e MYSQL_PORT=3306 \
  -e EUREKA_URL=http://10.0.0.20:8000/eureka/ \
  -e EUREKA_PREFER_IP=true \
  shop-user-provider:1.0
```

### 方式 C：推送镜像仓库

```bash
docker tag shop-user-provider:1.0 registry.example.com/shop/shop-user-provider:1.0
docker push registry.example.com/shop/shop-user-provider:1.0
```

服务器上把 compose 里的 `build:` 换成 `image:`：

```yaml
services:
  shop-user-provider:
    image: registry.example.com/shop/shop-user-provider:1.0
```

---

## 9. 新增模块如何添加 Dockerfile

以 `shop-gateway`（端口 8081）为例：

### 9.1 新增 `shop-gateway/Dockerfile`

```dockerfile
FROM maven:3.9-eclipse-temurin-8 AS build
WORKDIR /workspace
COPY . .
RUN mvn -q -pl shop-gateway -am package -DskipTests

FROM eclipse-temurin:8-jre
WORKDIR /app
COPY --from=build /workspace/shop-gateway/target/*.jar app.jar
EXPOSE 8081
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app.jar"]
```

### 9.2 新增 `shop-gateway/docker-compose.yml`

```yaml
services:
  shop-gateway:
    build:
      context: ..
      dockerfile: shop-gateway/Dockerfile
    container_name: shop-gateway
    restart: unless-stopped
    ports:
      - "${SERVER_PORT:-8081}:8081"
    environment:
      - SERVER_PORT=8081
      - EUREKA_URL=${EUREKA_URL:-http://host.docker.internal:8000/eureka/}
      - EUREKA_PREFER_IP=${EUREKA_PREFER_IP:-true}
      - JAVA_OPTS=${JAVA_OPTS:-}
    extra_hosts:
      - "host.docker.internal:host-gateway"
```

### 9.3 启动

```bash
docker compose -f shop-gateway/docker-compose.yml up -d --build
```

---

## 10. 常见问题

### Q1：`COPY --from=build ... target/*.jar` 报 no files matched

说明 Maven 没有生成 jar。检查：

- `mvn -q -pl <模块> -am package -DskipTests` 是否能成功；
- 模块名和 `Dockerfile` 中的 `-pl` 参数是否一致；
- 模块 `pom.xml` 是否有 `spring-boot-maven-plugin`。

### Q2：第一次构建很慢

首次需要拉取 `maven` 镜像和下载 Maven 依赖；之后会复用缓存。可以给 Docker 配置镜像加速，或在公司环境使用内部 Maven 仓库。

### Q3：`EXPOSE` 了端口但访问不到

`EXPOSE` 只是声明，必须在 `docker run` 加 `-p 8080:8080`，或在 compose 里配置 `ports`。

### Q4：容器里连不上宿主机的 MySQL

- macOS / Windows Docker Desktop：默认可用 `host.docker.internal`；
- Linux：需要 `--add-host host.docker.internal:host-gateway`，compose 里已配置 `extra_hosts`；
- 跨服务器：在 `.env` 中把 `MYSQL_HOST` 改成 MySQL 服务器的内网 IP，端口用实际监听端口（通常 3306）。

### Q5：如何调整 JVM 内存

```bash
docker run -d --name shop-user-provider -p 8080:8080 \
  -e JAVA_OPTS="-Xms256m -Xmx512m" \
  shop-user-provider
```

或在 `docker-compose.yml` 的 `environment` 中设置 `JAVA_OPTS`。

### Q6：Apple Silicon（M 系列 Mac）构建平台不匹配

如遇镜像架构问题，可显式指定平台：

```bash
docker build --platform linux/amd64 -f shop-user-provider/Dockerfile -t shop-user-provider .
```

### Q7：修改代码后容器里还是旧代码

重新构建：

```bash
docker compose -f shop-user-provider/docker-compose.yml up -d --build
```

或手动 `docker build` 后再 `docker compose up -d`。

### Q8：容器日志在哪看

日志输出到标准输出，直接：

```bash
docker logs -f shop-user-provider
# 或
docker compose -f shop-user-provider/docker-compose.yml logs -f
```

---

## 11. 快速命令速查

| 目的 | 命令 |
| --- | --- |
| 构建单个模块镜像 | `docker build -f <模块>/Dockerfile -t <模块> .` |
| 构建并启动单个模块 | `docker compose -f <模块>/docker-compose.yml up -d --build` |
| 只构建不启动 | `docker compose -f <模块>/docker-compose.yml build` |
| 查看日志 | `docker logs -f <模块>` |
| 查看运行容器 | `docker ps` |
| 停止并删除容器 | `docker compose -f <模块>/docker-compose.yml down` |
| 查看镜像 | `docker images` |
| 删除镜像 | `docker rmi <镜像名>` |
| 启动中间件 | `cd deploy/infra && docker compose up -d` |
| 启动 Canal | `cd deploy/canal && docker compose up -d` |
| 本地启动模块 | `mvn -pl <模块> spring-boot:run` |
