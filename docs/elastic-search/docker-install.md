# Elasticsearch Docker 安装与配置

> 适配当前项目：**Spring Boot 2.7.18** + **Spring Data Elasticsearch 4.4.x** → **Elasticsearch 7.17.x**
>
> Spring Data Elasticsearch 与 ES 服务端必须**主版本一致**（7.x 对 7.x，8.x 对 8.x）。

---

## 1. 版本对应关系

| Spring Boot | Spring Data ES | ES 服务端镜像 | Kibana 镜像 |
|-------------|---------------|--------------|-------------|
| 2.7.x       | 4.4.x         | **7.17.x**   | **7.17.x**  |
| 2.6.x       | 4.3.x         | 7.10 ~ 7.17  | 同左        |
| 3.0/3.1/3.2 | 5.x ~ 6.x     | 8.x          | 8.x         |

本项目锁定 **`7.17.24`**（ES 7 最终稳定版）。

> 当前项目的中间件编排已统一在 `deploy/infra/docker-compose.yml`（MySQL + Redis + ES + Kibana），下文以独立的 `docker-compose-es.yml` 为例讲解，配置片段可直接对应到 `deploy/infra/docker-compose.yml` 的 `elasticsearch` / `kibana` 服务。

---

## 2. 平台差异速查表（先看这个）

| 差异项 | macOS (Docker Desktop / Colima) | Linux (Ubuntu / CentOS / 阿里云) |
|--------|----------------------------------|----------------------------------|
| Docker 安装 | Homebrew 装 Docker Desktop 或 Colima | apt/yum 源安装 docker-ce |
| `vm.max_map_count` | ✅ 自动处理，**不用管** | ❌ **必须手动设 262144**，否则容器秒退 |
| ulimits（memlock/nofile） | ✅ Docker Desktop 自动处理 | ⚠️ 建议在 compose 里显式加，命令行需手动 `--ulimit` |
| 其他容器访问宿主机 | ✅ 用 `host.docker.internal` | ❌ **不认识这个域名**，要用 `--add-host` 或写宿主机局域网 IP |
| 挂载本地目录权限 | ✅ Docker Desktop 做了用户映射，通常不用 | ❌ **必须 `chown -R 1000:1000`**，否则 `AccessDenied` |
| docker compose 命令 | 新版用 `docker compose`（插件），旧版可能是 `docker-compose` | 新版同左；CentOS 7 常用独立 `docker-compose` 命令 |
| 安全模块 | 无 | ⚠️ SELinux / AppArmor 可能拦挂载，`setenforce 0` 或加 `--security-opt` |
| 默认资源 | Docker Desktop 默认给 2GB 内存，ES 需手动调 JVM | 物理机一般资源充足 |

---

## 3. Docker 安装（各平台）

### macOS

```bash
# 方式 A：Docker Desktop（官方推荐，带 GUI）
brew install --cask docker
open -a Docker
# 菜单栏看到鲸鱼图标即启动成功

# 方式 B：Colima（轻量，纯命令行，M1/M2/M3 友好）
brew install colima docker
colima start --cpu 2 --memory 4 --disk 20
# 验证
docker version
```

### Linux（Ubuntu / Debian）

```bash
# 官方源安装（避免 apt 自带旧版）
sudo apt-get update
sudo apt-get install -y ca-certificates curl gnupg lsb-release
sudo install -m 0755 -d /etc/apt/keyrings
curl -fsSL https://download.docker.com/linux/ubuntu/gpg | sudo gpg --dearmor -o /etc/apt/keyrings/docker.gpg
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.gpg] \
  https://download.docker.com/linux/ubuntu $(lsb_release -cs) stable" \
  | sudo tee /etc/apt/sources.list.d/docker.list > /dev/null
sudo apt-get update
sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-compose-plugin

# 免 sudo（可选，重新登录后生效）
sudo usermod -aG docker $USER
newgrp docker

# 验证
docker version && docker compose version
```

### Linux（CentOS / 阿里云 Linux）

```bash
sudo yum install -y yum-utils
sudo yum-config-manager --add-repo https://download.docker.com/linux/centos/docker-ce.repo
sudo yum install -y docker-ce docker-ce-cli containerd.io docker-compose-plugin
sudo systemctl enable --now docker

# CentOS 7 老版本可能要装独立 docker-compose：
# sudo curl -L "https://github.com/docker/compose/releases/latest/download/docker-compose-$(uname -s)-$(uname -m)" \
#   -o /usr/local/bin/docker-compose && sudo chmod +x /usr/local/bin/docker-compose
```

---

## 4. 平台专属前置配置

### 🖥️ macOS —— 不需要额外配置

Docker Desktop 和 Colima 自动处理了：
- `vm.max_map_count`（内部 VM 里已调到 262144）
- 文件句柄 / 内存锁定
- `host.docker.internal` DNS 解析

⚠️ 只一件事：**调大 Docker Desktop 内存**
> Docker Desktop → Settings → Resources → Memory，建议至少 4GB，否则 ES + Redis + MySQL 三个同时跑容易 OOM。ES JVM 堆 512m，Redis 256m，MySQL 1g，加起来就接近 2g 了。

Colima 用户：启动时 `colima start --memory 4` 已包含。

### 🐧 Linux —— 必须做 2 件事

#### ① vm.max_map_count（**不加 ES 根本起不来**）

ES 需要至少 262144 个内存映射区域，Linux 默认只有 65536。容器日志会出现：
```
max virtual memory areas vm.max_map_count [65536] is too low, increase to at least [262144]
```

```bash
# 临时（重启失效，快速验证）
sudo sysctl -w vm.max_map_count=262144

# 永久
echo "vm.max_map_count=262144" | sudo tee /etc/sysctl.d/99-es.conf
sudo sysctl --system

# 验证
sysctl vm.max_map_count
# vm.max_map_count = 262144
```

#### ② 文件句柄 + 内存锁定

docker-compose 里写了 `ulimits` 会自动生效；如果用 `docker run` 命令行，手动加：
```bash
--ulimit memlock=-1:-1 --ulimit nofile=65536:65536
```

#### ③ （可选）SELinux 关闭

CentOS / RHEL 默认开 SELinux，可能拦数据目录挂载。临时关掉测试：
```bash
sudo setenforce 0
# 永久
sudo sed -i 's/SELINUX=enforcing/SELINUX=disabled/' /etc/selinux/config
```

---

## 5. 启动 ES

### 方式 A：单命令快速启动（两个平台通用）

```bash
docker run -d --name es \
  -p 9200:9200 -p 9300:9300 \
  -e "discovery.type=single-node" \
  -e "ES_JAVA_OPTS=-Xms512m -Xmx512m" \
  -v es-data:/usr/share/elasticsearch/data \
  docker.elastic.co/elasticsearch/elasticsearch:7.17.24
```

- `discovery.type=single-node`：**必须加**，跳过集群发现（否则容器重启循环）
- `-v es-data`：Docker 命名卷，两平台都免权限处理
- 两平台 `docker run` 参数完全一样 ✅

命令行版 Linux 可选加 ulimits：
```bash
docker run -d --name es \
  --ulimit memlock=-1:-1 --ulimit nofile=65536:65536 \
  -p 9200:9200 -p 9300:9300 \
  -e "discovery.type=single-node" \
  -e "ES_JAVA_OPTS=-Xms512m -Xmx512m" \
  -v es-data:/usr/share/elasticsearch/data \
  docker.elastic.co/elasticsearch/elasticsearch:7.17.24
```

### 方式 B：docker-compose（推荐）

新建 `docker-compose-es.yml`。⚠️ **两个平台有一处差异**：容器内访问宿主机 ES 的地址。

#### macOS 版

```yaml
version: '3.8'

services:
  elasticsearch:
    image: docker.elastic.co/elasticsearch/elasticsearch:7.17.24
    container_name: es
    environment:
      - discovery.type=single-node
      - ES_JAVA_OPTS=-Xms512m -Xmx512m
      - xpack.security.enabled=false
      - TZ=Asia/Shanghai
    ports:
      - "9200:9200"
      - "9300:9300"
    volumes:
      - es-data:/usr/share/elasticsearch/data
      - es-plugins:/usr/share/elasticsearch/plugins

  kibana:
    image: docker.elastic.co/kibana/kibana:7.17.24
    container_name: kibana
    depends_on:
      - elasticsearch
    environment:
      # 👇 Mac 容器内访问宿主机服务用 host.docker.internal
      - ELASTICSEARCH_HOSTS=http://host.docker.internal:9200
      - TZ=Asia/Shanghai
    ports:
      - "5601:5601"

volumes:
  es-data:
  es-plugins:
```

#### Linux 版

```yaml
version: '3.8'

services:
  elasticsearch:
    image: docker.elastic.co/elasticsearch/elasticsearch:7.17.24
    container_name: es
    environment:
      - discovery.type=single-node
      - ES_JAVA_OPTS=-Xms512m -Xmx512m
      - xpack.security.enabled=false
      - TZ=Asia/Shanghai
    ulimits:
      memlock:
        soft: -1
        hard: -1
      nofile:
        soft: 65536
        hard: 65536
    ports:
      - "9200:9200"
      - "9300:9300"
    volumes:
      - es-data:/usr/share/elasticsearch/data
      - es-plugins:/usr/share/elasticsearch/plugins

  kibana:
    image: docker.elastic.co/kibana/kibana:7.17.24
    container_name: kibana
    depends_on:
      - elasticsearch
    environment:
      # 👇 Linux 没有 host.docker.internal，用服务名（同 compose 网络内自动解析）
      - ELASTICSEARCH_HOSTS=http://elasticsearch:9200
      - TZ=Asia/Shanghai
    ports:
      - "5601:5601"

volumes:
  es-data:
  es-plugins:
```

> 💡 如果 Linux 下其他容器需要访问宿主机 ES（而非同 compose 网络），在 compose 顶层加：
> ```yaml
> extra_hosts:
>   - "host.docker.internal:host-gateway"
> ```
> 然后容器内也能用 `host.docker.internal`。

#### 启动命令（两个平台通用）

```bash
# 新版 Docker（插件模式）
docker compose -f docker-compose-es.yml up -d

# 旧版 Docker（独立二进制）
docker-compose -f docker-compose-es.yml up -d

# 停止 / 删除数据
docker compose -f docker-compose-es.yml down          # 保留数据
docker compose -f docker-compose-es.yml down -v       # 连卷一起清
```

#### `docker compose` 命令参数速查

以 `docker compose -f docker-compose-es.yml down -v` 为例，拆解每一个 flag：

```
docker compose    -f  docker-compose-es.yml    down    -v
     │                │         │                │       │
     │                │         │                │       └─ flag，附加到 down 子命令上
     │                │         │                └─ 子命令
     │                │         └─ -f 的值（指定 compose 文件名）
     │                └─ flag
     └─ 插件（子命令在 compose 后面）
```

| 参数 | 全称 | 作用 | 举例 |
|------|------|------|------|
| `-f FILE` | `--file FILE` | 指定 compose 配置文件路径（默认自动找 `docker-compose.yml`） | `-f docker-compose-es.yml` |
| `-d` | `--detach` | 后台运行容器（detached mode），不加则当前终端被占用 | `up -d` |
| `-v` | `--volumes` | **down 子命令专用**——额外移除 compose 里定义的全部命名卷 | `down -v` |
| `-a` | `--all` | `ps` 子命令专用——显示已停止的容器（默认只显示运行中的） | `compose ps -a` |
| `--build` | — | `up` 子命令专用——启动前强制重新 build 镜像 | `up -d --build` |
| `-p NAME` | `--project-name NAME` | 指定项目名（默认用目录名），避免同名容器互相冲突 | `-p shop-es up` |
| `-t SECONDS` | `--timeout SECONDS` | `down` 时容器优雅停止的超时时间（默认 10s） | `down -t 30` |

#### 常用命令对照表

| 你想做什么 | 命令 |
|-----------|------|
| 后台启动 | `compose -f xxx.yml up -d` |
| 前台启动（看日志） | `compose -f xxx.yml up` |
| 重启（配置改了之后） | `compose -f xxx.yml up -d`（重复 up 会自动重建容器） |
| 停掉（保留数据） | `compose -f xxx.yml down` |
| 停掉 + 清空数据卷 | `compose -f xxx.yml down -v` |
| 看运行中容器状态 | `compose -f xxx.yml ps` |
| 看实时日志 | `compose -f xxx.yml logs -f` |
| 进容器 shell | `docker exec -it es /bin/bash` |

---

## 6. 开启 xpack.security 认证（可选，生产必开）

默认 `xpack.security.enabled=false`，ES REST API 直接裸奔——开发阶段省事，**部署到云服务器必须开**，否则任何人都能读写你的索引。

### 决策建议

| 场景 | 建议 |
|------|------|
| 本地开发 | `false`，省事，不用每次输密码 |
| 内网测试 / 单节点有公网 IP | **必须 `true`**，否则被扫到直接删库 |
| 生产环境 | `true` + 再开 SSL + 角色隔离 |

### 步骤 1：改 docker-compose-es.yml

把两处 compose 里 `xpack.security.enabled=false` 改成 `true`，Kibana 也要加认证配置：

```yaml
# Elasticsearch 服务
environment:
  - discovery.type=single-node
  - ES_JAVA_OPTS=-Xms512m -Xmx512m
  # 🔴 改这里
  - xpack.security.enabled=true
  # - xpack.security.http.ssl.enabled=true   # 生产环境建议再开 SSL（本地先不用）
  - TZ=Asia/Shanghai

# Kibana 服务 —— 也要加认证
environment:
  - ELASTICSEARCH_HOSTS=http://elasticsearch:9200   # 或 host.docker.internal（Mac）
  - ELASTICSEARCH_USERNAME=elastic
  - ELASTICSEARCH_PASSWORD=${ES_ELASTIC_PASSWORD:changeme}
  - TZ=Asia/Shanghai
```

### 步骤 2：删旧数据 + 首次启动

⚠️ **关键**：如果 ES 之前用 `security=false` 跑过，**必须删掉旧数据卷**——开启 security 后旧索引格式不兼容，容器会报 `failed to start node`：

```bash
cd shop-search-provider

# 停掉旧容器 + 删数据卷（⚠️ 会清空所有索引数据）
docker compose -f docker-compose-es.yml down -v

# 重新启动（这次 security=true）
docker compose -f docker-compose-es.yml up -d

# 等 ES 完全启动（约 20-30 秒）
# 日志里出现 "started" 字样就是好了
docker logs -f es
```

### 步骤 3：初始化内置用户密码（🔴 必做，否则全 401）

ES 开启 security 后**首次启动强制要求设置密码**，否则所有 REST API 返回 401 Unauthorized。

#### 方式 A：自动生成随机密码（生产推荐）

```bash
docker exec -it es /bin/bash
elasticsearch-setup-passwords auto
```

会输出 5 个内置用户 + 各自的随机密码，**保存好输出**（一次性！）：
```
Changed password for user [apm_system]
Changed password for user [kibana]
Changed password for user [logstash_system]
Changed password for user [beats_system]
Changed password for user [elastic]

APM user password:     xK8zL2mQ7wR9vN4bTcYx6F3aJ5dH1sU8
Kibana user password:  pR4wM9nQ2vB7cY5fJ8hL3aD6sU1eZ0x
...
```

#### 方式 B：手动指定密码（开发推荐，记不住完蛋）

```bash
docker exec -it es /bin/bash
elasticsearch-setup-passwords interactive
# 依次输入 5 个用户的密码，重复确认
# elastic 用户建议设成 changeme（开发省事）
```

### 步骤 4：Spring Boot application.yml 加密码

```yaml
spring:
  elasticsearch:
    uris: http://127.0.0.1:9200
    username: elastic           # 👈 打开注释
    password: changeme          # 👈 填步骤 3 拿到的密码
```

Spring Boot 的 RestHighLevelClient / RestClient 自动带 Basic Auth，**不需要额外写配置类**。

### 验证密码生效

```bash
# 没带密码 → 401 Unauthorized
curl http://127.0.0.1:9200
# {"error":{"root_cause":[...],"status":401},"status":401}

# 带密码 → 正常返回
curl -u elastic:changeme http://127.0.0.1:9200
# {"name":"...","cluster_name":"docker-cluster","version":{"number":"7.17.24",...},"tagline":"You Know, for Search"}

# 集群健康（带认证）
curl -u elastic:changeme http://127.0.0.1:9200/_cluster/health?pretty
```

Kibana 浏览器访问 `http://127.0.0.1:5601` 会弹登录页，用 `elastic` + 密码登录。

### 5 个内置用户分别干嘛

| 用户 | 用途 | 谁在用 | 我们需要 |
|------|------|--------|---------|
| `elastic` | 超级管理员，能做任何事 | Spring Boot RestHighLevelClient | ✅ 开发阶段直接用 |
| `kibana` | Kibana 后端进程连 ES | Kibana 环境变量里配的那个 | ✅ compose 已配 |
| `logstash_system` | Logstash 写 ES 用 | Logstash 管道 | ❌ 暂不需要 |
| `beats_system` | Filebeat/Metricbeat 采集日志 | Beats 代理 | ❌ 暂不需要 |
| `apm_system` | APM 链路追踪上报 | APM Server | ❌ 暂不需要 |

### 生产环境进阶（开发阶段不用搞）

#### 角色隔离

别让 Spring Boot 用 elastic 超级管理员。新建只读账号：

```json
// 1. 建角色（只有读权限）
curl -u elastic:changeme -X POST http://127.0.0.1:9200/_security/role/read_only_role \
  -H 'Content-Type: application/json' -d '{
    "cluster": ["monitor"],
    "indices": [{
      "names": ["shop*"],
      "privileges": ["read", "view_index_metadata"]
    }]
  }'

// 2. 建用户 + 绑定角色
curl -u elastic:changeme -X POST http://127.0.0.1:9200/_security/user/app_user \
  -H 'Content-Type: application/json' -d '{
    "password": "my_strong_pw_123",
    "roles": ["read_only_role"]
  }'
```

然后 Spring Boot yml 里 `username: app_user` + `password: my_strong_pw_123`。

#### 开 SSL 加密传输

compose 里加：
```yaml
environment:
  - xpack.security.enabled=true
  - xpack.security.http.ssl.enabled=true
  - xpack.security.http.ssl.certificate_authorities=/usr/share/elasticsearch/config/certs/ca.crt
  - xpack.security.http.ssl.certificate=/usr/share/elasticsearch/config/certs/es.crt
  - xpack.security.http.ssl.key=/usr/share/elasticsearch/config/certs/es.key
  - ELASTICSEARCH_USERNAME=elastic
  - ELASTICSEARCH_PASSWORD=${ES_ELASTIC_PASSWORD:changeme}
volumes:
  - ./certs:/usr/share/elasticsearch/config/certs
```

Spring Boot 改成 `https://` URI，本地自签证书还要配 truststore。

---

## 7. 挂载自定义本地目录（可选）

不想用 Docker 命名卷、想把数据落到宿主机指定目录时：

### macOS

```bash
mkdir -p ~/docker/es/data ~/docker/es/plugins

# Docker Desktop 做了用户 ID 映射，**直接挂就行，不用 chown**
```

compose volumes 改成：
```yaml
volumes:
  - ~/docker/es/data:/usr/share/elasticsearch/data
  - ~/docker/es/plugins:/usr/share/elasticsearch/plugins
```

### Linux

```bash
sudo mkdir -p /opt/es/data /opt/es/plugins

# 👇 ES 容器以 uid=1000 运行，**必须赋权**，否则 AccessDeniedException
sudo chown -R 1000:1000 /opt/es/data /opt/es/plugins

# 或者赋 777（开发阶段省事，但生产别用）
# sudo chmod -R 777 /opt/es/data /opt/es/plugins
```

compose volumes 改成：
```yaml
volumes:
  - /opt/es/data:/usr/share/elasticsearch/data
  - /opt/es/plugins:/usr/share/elasticsearch/plugins
```

### 跨平台统一写法

用环境变量或 `.env` 文件可以让同一个 compose 文件两平台通用：

```bash
# .env 文件
ES_DATA_PATH_MAC=~/docker/es/data
ES_DATA_PATH_LINUX=/opt/es/data
```

或者干脆统一用 Docker 命名卷（`es-data`），两平台零差异——**这也是最推荐的做法**。

---

## 8. 验证启动（两平台相同）

```bash
# 健康检查
curl http://127.0.0.1:9200

# 期望：{ "version":{ "number":"7.17.24", ... }, "tagline":"You Know, for Search" }

# 集群健康
curl http://127.0.0.1:9200/_cluster/health?pretty
# "status" : "green" →  OK（单节点也是 green，别追求 yellow）

# 插件列表
curl http://127.0.0.1:9200/_cat/plugins?v
```

Kibana 控制台：<http://127.0.0.1:5601>

---

## 9. 安装 IK 中文分词器（强烈推荐）

两平台命令相同。版本号**必须跟 ES 镜像完全一致**。

> 当前项目使用 `deploy/infra/docker-compose.yml` 部署 ES 时，已内置一次性任务 `es-ik-installer`：首次 `docker compose up -d` 会自动把 IK 7.17.24 安装到 `shop-es-plugins` 数据卷（需要联网），装好后再次启动会自动跳过。下面手动步骤用于单独部署 ES 或自动安装失败时兜底。

```bash
docker exec -it es /bin/bash
# 容器内执行
elasticsearch-plugin install https://get.infini.cloud/elasticsearch/analysis-ik/7.17.24
exit
docker restart es
```

验证：
```bash
curl -X POST http://127.0.0.1:9200/_analyze -H 'Content-Type: application/json' -d '{
  "analyzer": "ik_max_word",
  "text":     "华为新款5G手机"
}'
# tokens 应拆成：华为、新款、5G、手机
```

| 模式 | 说明 | 适用 |
|------|------|------|
| `ik_max_word` | 最细粒度切分 | 索引时用 |
| `ik_smart`    | 智能粗粒度 | 搜索时用 |

---

## 10. Spring Boot 集成

```xml
<!-- pom.xml：Boot 2.7.18 自带 Spring Data ES 4.4.x，已适配 ES 7.17 -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-elasticsearch</artifactId>
</dependency>
```

`application.yml`（两平台相同，都是通过宿主机端口访问；Boot 2.7.x 正确写法是扁平的 `uris`，无 `rest:` 子层级）：
```yaml
spring:
  elasticsearch:
    uris: http://127.0.0.1:9200
    # 开 xpack.security 后加两行：
    # username: elastic
    # password: changeme
```

实体 + Repository：
```java
@Document(indexName = "sku-info")
public class SkuInfoDoc {
    @Id
    private Long skuId;

    @Field(type = FieldType.Text, analyzer = "ik_max_word", searchAnalyzer = "ik_smart")
    private String skuName;

    @Field(type = FieldType.Keyword)
    private String skuDefaultImg;

    @Field(type = FieldType.Double)
    private Double price;

    @Field(type = FieldType.Long)
    private Long category3Id;
}

public interface SkuInfoSearchRepository
        extends ElasticsearchRepository<SkuInfoDoc, Long> {
    List<SkuInfoDoc> findBySkuNameContaining(String keyword);
}
```

---

## 11. 常用运维命令

```bash
docker logs -f es              # 实时日志
docker exec -it es /bin/bash   # 进容器
docker restart es              # 重启

# 索引操作
curl http://127.0.0.1:9200/_cat/indices?v          # 所有索引
curl http://127.0.0.1:9200/sku-info/_mapping       # 索引映射
curl -X DELETE http://127.0.0.1:9200/sku-info      # 删索引
curl -X POST http://127.0.0.1:9200/sku-info/_delete_by_query \
  -H 'Content-Type: application/json' -d '{"query":{"match_all":{}}}'   # 清空数据
```

---

## 12. 常见坑排查（分平台）

### 🐧 Linux 独有

| 现象 | 原因 | 解决 |
|------|------|------|
| 容器 10 秒内反复退出，日志 `vm.max_map_count [65536] is too low` | 没设 sysctl | `sudo sysctl -w vm.max_map_count=262144` + 写入 sysctl.d |
| `mkdir Permission denied` / `AccessDeniedException` | 本地 data 目录没赋权 | `sudo chown -R 1000:1000` 目录，或改用命名卷 |
| Kibana 容器连不上 ES，报 `connect: network is unreachable` | ES hostname 用了 `host.docker.internal` | 改成服务名 `elasticsearch` 或加 `extra_hosts` |
| `port is already allocated` 但没进程占用 | 之前容器没彻底删 | `docker ps -a` 找旧容器，`docker rm -f` 清掉 |
| 容器能启动但 curl 9200 超时 | 云服务器安全组没放行 | 阿里云/腾讯云控制台安全组入方向加 9200 |
| SELinux 拦挂载 | `enforcing` 模式 | `setenforce 0` 临时关，或 `semanage fcontext -a -t container_file_t '/opt/es(/.*)?'` |

### 🖥️ macOS 独有

| 现象 | 原因 | 解决 |
|------|------|------|
| 容器启动但 ES 日志 `Killed` / 频繁 OOM | Docker Desktop 分配内存不够 | Settings → Resources → Memory 调到 4GB+ |
| 启动极慢，日志卡 `initializing discovery` | 忘了加 `discovery.type=single-node` | 加环境变量后重启 |
| Kibana 访问慢 / 白屏 | Elasticsearch 还在启动中 | 等 15-30 秒再访问，看容器日志 `started` 字样 |
| 挂载目录文件权限乱跳 | Docker Desktop 文件共享映射问题 | 高级设置里勾选使用 `gRPC FUSE`，或改用命名卷 |
| 旧终端 `docker-compose: command not found` | 新版 Docker Desktop 用 `docker compose`（无横杠） | 试 `docker compose version`，不行就装独立包 `brew install docker-compose` |

### 两平台共性

| 现象 | 原因 | 解决 |
|------|------|------|
| Spring Boot 报 `NoNodeAvailableException` | ES 没起来 或 uris 端口错 | `curl 127.0.0.1:9200` 验证；yml 端口写 9200 不是 9300 |
| `version_conflict_engine_exception` / `Invalid indexName` | ES 镜像版本与 Spring Boot 不匹配 | Boot 2.7.x 必须用 **ES 7.x** 镜像，别上 8.x |
| 中文搜不到，每个字单独命中 | 用了默认标准分词器 | 装 IK 分词器，mapping 指定 `analyzer=ik_max_word` |
| 删索引后 Spring Boot 报 `index_not_found_exception` | Spring Data 不会自动重建 | 手动 PUT 空索引，或加 `@Document(createIndex = true)`（默认就是） |

---

## 13. 网络诊断速查

```bash
# 宿主机自测
curl -s http://127.0.0.1:9200/_cluster/health
nc -zv 127.0.0.1 9200

# 其他容器访问 ES
# Mac：
docker run --rm curlimages/curl curl -s http://host.docker.internal:9200
# Linux：
docker run --rm --add-host=host.docker.internal:host-gateway curlimages/curl \
  curl -s http://host.docker.internal:9200
# 或同 compose 网络：
docker run --rm --network docker_default curlimages/curl curl -s http://es:9200

# Spring Boot 异常关键字
# "Connection refused" → ES 没启动 / 端口不对
# "NoHttpResponseException" → ES 还在启动，等 15 秒
# "version_conflict" → ES 版本与 Spring Boot 不匹配
```
