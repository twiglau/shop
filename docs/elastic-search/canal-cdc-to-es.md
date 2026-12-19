# Canal CDC 同步 MySQL → Elasticsearch 完整方案

> 监听 MySQL binlog 异步同步到 ES——完全解耦，覆盖 INSERT / UPDATE / DELETE 所有变更事件。
> 本文聚焦 Canal（阿里开源）+ shop 项目落地，特别解决 DELETE event 的处理。

---

## 0. 架构总览

```
┌─────────────────────────────────────────────────────────────────┐
│  shop 项目 CDC 链路                                              │
├─────────────────────────────────────────────────────────────────┤
│                                                                 │
│  MySQL (ROW binlog)                                            │
│     │                                                           │
│     │ Canal Server 伪装成 MySQL slave，拉取 binlog              │
│     ▼                                                           │
│  Canal Server (port 11111)                                     │
│     │                                                           │
│     │ 解析 binlog 成 CanalEntry（INSERT / UPDATE / DELETE）     │
│     ▼                                                           │
│  shop-search-provider（CanalSkuSyncConsumer）                  │
│     │                                                           │
│     ├── INSERT event  → _bulk upsert ES                         │
│     ├── UPDATE event  → _bulk upsert ES（新行覆盖旧行）         │
│     └── DELETE event  → _delete_by_id （最容易漏！）            │
│                                                                 │
│     ▼                                                           │
│  Elasticsearch (index: shop)                                   │
│                                                                 │
└─────────────────────────────────────────────────────────────────┘
```

**核心优势**：shop-product-provider 写库代码**一行不用改**，所有同步逻辑集中在 shop-search-provider 的 Canal Consumer 里。

---

## 1. 前置条件（MySQL 侧）

### 1.1 安装 MySQL 8.0（按平台分）

#### 🎯 macOS（Homebrew）

你的 Mac 上就是这种——**arm64 芯片 + `/opt/homebrew` 前缀**，和 Linux apt 装的差异很大（cnf 只有一个、默认几乎空、服务管理用 brew services）。

```bash
# 1. 搜索可用版本（Homebrew 支持 mysql / mysql@8.0 / mysql@8.4）
brew search mysql | grep formula
# mysql@8.0 / mysql@8.4 都有，选你要的大版本

# 2. 安装（建议显式指定大版本，避免 brew upgrade 时意外跳级）
brew install mysql@8.4        # 或 brew install mysql@8.0

# 3. 启动（Mac 不用 systemctl，用 brew services）
brew services start mysql@8.4

# 4. 验证
mysql --version
# mysql  Ver 8.4.x for macos26.x on arm64 (Homebrew)

# 5. 看 Homebrew 把 MySQL 装在了哪（关键路径一目了然）
brew info mysql@8.4
# 输出里找：
#   conf:    /opt/homebrew/etc/my.cnf          ← 🎯 改这个
#   data:    /opt/homebrew/var/mysql/
#   plist:   ~/Library/LaunchAgents/homebrew.mxcl.mysql@8.4.plist
```

**⚠️ Homebrew MySQL 和 Linux 有 3 个核心差异**（后面的配置步骤都基于这个理解）：

| 维度 | Homebrew MySQL（Mac） | apt/dnf MySQL（Linux） |
|------|----------------------|----------------------|
| **cnf 数量** | **只有 1 个** `/opt/homebrew/etc/my.cnf`，默认几乎空（只有 `[server]` 一行） | 一堆默认配置文件（`mysqld.cnf` + `conf.d/*.cnf` + `mariadb.conf.d/*.cnf`） |
| **服务管理** | `brew services start/stop/restart mysql@8.4` | `sudo systemctl restart mysql` |
| **data 目录** | `/opt/homebrew/var/mysql/` | `/var/lib/mysql/` |

#### Ubuntu 22.04 / Debian 12

```bash
# 1. 更新源
sudo apt update

# 2. 安装 MySQL Server（官方源自带 8.0）
sudo apt install -y mysql-server

# 3. 启动并设为开机自启
sudo systemctl start mysql
sudo systemctl enable mysql

# 4. 验证
mysql --version      # mysql  Ver 8.0.x
sudo mysql -e "SELECT VERSION();"
```

#### CentOS 7 / Rocky 9 / AlmaLinux 9

```bash
# 1. 装官方 MySQL 8.0 YUM 源（国内镜像：https://mirrors.tuna.tsinghua.edu.cn/mysql/yum/）
# Rocky / AlmaLinux 9 自带的 AppStream 里也有 MySQL 8.0，直接装最简单
sudo dnf install -y mysql-server

# 2. 启动并开机自启
sudo systemctl start mysqld
sudo systemctl enable mysqld

# 3. 验证
mysql --version
sudo mysql -e "SELECT VERSION();"
```

#### 初始化 root 密码（MySQL 8.0 默认没密码）

```sql
sudo mysql
-- MySQL 8.0 默认 root 从 unix_socket 认证，先改密码
ALTER USER 'root'@'localhost' IDENTIFIED BY 'Lzy1990052812@';
FLUSH PRIVILEGES;

-- shop 项目的 MySQL 连接就是 root / Lzy1990052812@ / 127.0.0.1:3306 / shop
```

#### （可选）把 MySQL 本身也用 Docker 跑

如果你和 shop 项目一样 MySQL 是 Docker 跑的，**binlog 配置要放到容器的 my.cnf 里**，不是宿主机：

```yaml
# docker-compose.yml 里 mysql 服务加 command
services:
  mysql:
    image: mysql:8.0
    command:
      - --server-id=1
      - --log-bin=mysql-bin
      - --binlog-format=ROW
      - --binlog-row-image=FULL
      # 保留 7 天 binlog：两个都写上兼容 8.0 和 8.4
      - --expire-logs-days=7
      - --binlog-expire-logs-seconds=604800
      - --bind-address=0.0.0.0          # ⚠️ Docker 也要让容器内外都能连
    environment:
      MYSQL_ROOT_PASSWORD: "Lzy1990052812@"
      MYSQL_DATABASE: shop
    ports: ["3306:3306"]
    volumes:
      - mysql-data:/var/lib/mysql
      - ./mysql.cnf:/etc/mysql/conf.d/custom.cnf    # 也可以用 volume 挂配置
```

```bash
# 验证 MySQL Docker 里的 binlog 设置
docker exec mysql mysql -e "SHOW VARIABLES LIKE 'binlog_format';"
# 应返回 ROW
```

### 1.2 必须开启 binlog + ROW 模式

MySQL 装完之后，**默认 binlog_format 可能是 STATEMENT**（5.7）或 **ROW 但 binlog_row_image 默认 MINIMAL**——这两个 Canal 都要 FULL。

#### 找到 my.cnf

```bash
# 🎯 macOS（Homebrew arm64）— 最常见
ls /opt/homebrew/etc/my.cnf
# ✅ 只有这一个 cnf 文件，默认几乎空，需要什么自己追加

# macOS（Homebrew Intel）— 少数老 Mac
ls /usr/local/etc/my.cnf

# 通用方法（任何平台都能查官方答案）
mysql --verbose --help 2>/dev/null | grep -A1 "Default options"
# 会按优先级列出 4 个路径，最后那个带 ~/.my.cnf 的优先级最低

# Ubuntu / Debian
ls /etc/mysql/mysql.conf.d/
# 主要文件：mysqld.cnf（Debian/Ubuntu）或 50-server.cnf（Debian 12）

# CentOS / RHEL
ls /etc/my.cnf.d/
# 主要文件：server.cnf

# 全局搜索（所有平台通用兜底）
find / -name "*.cnf" 2>/dev/null | grep -E "mysql|my" | head -10
```

#### 编辑 my.cnf

在 `[mysqld]` 段里**追加**（不是覆盖）这些配置：

```ini
# ====== binlog 基本（Canal 必须）======
server-id=1                         # 不能和 Canal Server 的 server-id（默认 1001）冲突
log-bin=mysql-bin                   # 开启 binlog，文件名前缀。Canal 拉 binlog 靠这个识别位点
binlog-format=ROW                   # ⚠️ 必须 ROW！STATEMENT 模式 Canal 解析不了 UPDATE/DELETE 具体行
                                    # MySQL 8.4 会打 Warning（已废弃）但还能跑，别纠结 warning

# ====== ROW 模式配套（Canal 要完整 before + after 列）======
binlog-row-image=FULL               # 默认 MINIMAL 只记录变化列，Canal 要 FULL 才能拿到完整行做 upsert

# ====== binlog 保留 ======
# MySQL 8.0：expire_logs_days=7
# MySQL 8.4：expire_logs_days 已彻底移除，必须换成 binlog_expire_logs_seconds
# 统一写法（两个都写上，8.4 会忽略不认识的那个，8.0 反之）：
expire_logs_days=7                  # 8.0 用（deprecated 但还能跑）
binlog_expire_logs_seconds=604800   # 8.4 用（7 天 = 7×24×3600）
max_binlog_size=100m

# ====== 推荐配套 ======
sync_binlog=1                       # 每事务刷盘，最安全（性能降 10-20%，推荐开）
innodb_flush_log_at_trx_commit=1     # 同上，配合 sync_binlog 实现崩溃不丢数据

# ====== 让 Docker 容器也能连（Canal 跑 Docker 时必须）======
bind-address=0.0.0.0                # 默认 127.0.0.1 只有本机能连
```

> **不要加的变量**：
> - ~~`gtid_mode=ON`~~：MySQL 5.7 不认，会崩
> - ~~`binlog_row_format=ROW`~~：不存在！MySQL 9.0 才引入这个变量
> - ~~`default-authentication-plugin`~~：8.4 废弃，默认就是 mysql_native_password
> - ~~`log_bin`~~（不带连字符）：运行时变量，cnf 里写 `log-bin`（带连字符）

#### 重启 MySQL + 验证

```bash
# 🎯 macOS（Homebrew）
brew services restart mysql@8.4
lsof -iTCP:3306 -sTCP:LISTEN          # 验证监听（应显示 *:mysql）

# Ubuntu / Debian
sudo systemctl restart mysql
sudo ss -tlnp | grep 3306

# CentOS / RHEL
sudo systemctl restart mysqld
sudo ss -tlnp | grep 3306

# ⚠️ 如果重启失败，说明配置有语法问题
# Mac：看 ~/Library/LaunchAgents/homebrew.mxcl.mysql@8.4.plist 日志（Error 原因就是 unknown variable）
# Linux：journalctl -u mysql -e --no-pager | tail -20

# 验证 7 项关键配置（必须全对）
# ⚠️ Mac Homebrew MySQL 默认 root 只有 localhost unix_socket 认证，直接 mysql -uroot 能进
mysql -uroot -e "
  SHOW VARIABLES LIKE 'log_bin';          -- ON ✅
  SHOW VARIABLES LIKE 'binlog_format';    -- ROW ✅（8.4 会打 deprecated Warning 但值是 ROW）
  SHOW VARIABLES LIKE 'binlog_row_image'; -- FULL ✅
  SHOW VARIABLES LIKE 'server_id';        -- 1 ✅
  SHOW VARIABLES LIKE 'bind_address';      -- 0.0.0.0 ✅
"

# binlog 位点验证
# MySQL 8.0：SHOW MASTER STATUS;
# MySQL 8.4+：推荐 SHOW BINARY LOG STATUS（SHOW MASTER STATUS 也还能用）
mysql -uroot -e "SHOW BINARY LOG STATUS\G"
# 期望看到：File: mysql-bin.000001, Position: 158
```

**常见启动失败原因**：

| 报错 | 原因 | 修复 |
|------|------|------|
| `unknown variable 'expire_logs_days'` | **MySQL 8.4 彻底移除了这个变量** | 加 `binlog_expire_logs_seconds=604800`，8.4 只认这个 |
| `unknown variable 'binlog_row_format'` | 这个变量**从来没存在过**（MySQL 9.0 才引入） | 删掉，只有 `binlog-format=ROW` 是对的（虽然 8.4 废弃但还能跑） |
| `unknown variable gtid_mode` | MySQL 5.7 不认这行 | 删掉 `gtid_mode` 相关行 |
| `Permission denied` 写 mysql-bin | `log-bin` 路径在 MySQL 无权写的目录 | 改成 MySQL 数据目录下，或直接用相对路径 `log-bin=mysql-bin`（自动落到 data 目录） |
| `server-id is equal to another server-id` | 同机有多实例 server-id 冲突 | 改唯一值，如 `server-id=101` |
| `Can't connect to ... through socket '/tmp/mysql.sock'`（Mac） | Homebrew MySQL 没跑起来（停了） | `brew services restart mysql@8.4`，如果重启后还是停，看 `~Library/LaunchAgents/...plist` 的 error 日志 |

### 1.2 给 Canal 创建只读账号

```sql
-- 账号（IP 改成 Canal Server 所在机器，或者 % 允许任意）
CREATE USER 'canal'@'%' IDENTIFIED BY 'canal123';

-- 必须的权限：REPLICATION SLAVE（拉 binlog）+ REPLICATION CLIENT（连接）
GRANT REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'canal'@'%';

-- 验证：用这个账号能连上 MySQL
mysql -h 127.0.0.1 -u canal -p canal123 -e "SHOW MASTER STATUS;"
```

### 1.3 ROW binlog 的三种 event 长什么样

Canal 解析 MySQL ROW binlog 后，每条变更变成一个 `CanalEntry`：

| MySQL 操作 | CanalEntryType | CanalEventType | RowChange 里的列 |
|-----------|---------------|----------------|-----------------|
| `INSERT INTO sku_info VALUES (1001, ...)` | `ROWDATA` | `INSERT` | `afterColumnsList`（新值）|
| `UPDATE sku_info SET price=8999 WHERE id=1001` | `ROWDATA` | `UPDATE` | `beforeColumnsList`（旧值）+ `afterColumnsList`（新值） |
| `DELETE FROM sku_info WHERE id=1001` | `ROWDATA` | `DELETE` | `beforeColumnsList`（被删的那行）|

**⚠️ DELETE 只有 beforeColumnsList，没有 afterColumnsList！** 这是代码里处理 DELETE 时最容易踩的坑。

---

## 2. 部署 Canal Server（docker-compose）

### 2.1 完整 docker-compose.yml

**文件位置**：`shop-search-provider/docker-compose-canal.yml`（或 `docker/canal/docker-compose.yml`）

**默认场景**（你的情况）：**MySQL 装在 Linux 宿主机**（已按 §1.1-1.2 装好并开了 ROW binlog），Canal Server 跑 Docker。compose 里**不包含 MySQL 服务**，因为宿主机已经有了。

如果以后想把 MySQL 也放进 compose，末尾注释里有完整片段可以取消注释启用。

```yaml
# docker-compose-canal.yml
# ====== 默认场景（你现在的情况）：MySQL 在 Linux 宿主机，Canal Server 跑 Docker ======
#   1. MySQL 装在宿主机（APT / DNF / RPM），已按 §1.2 开 ROW binlog + FULL
#   2. MySQL 必须 bind-address=0.0.0.0（否则容器连不上宿主机 MySQL）
#      检查：sudo ss -tlnp | grep 3306 → 应该看到 0.0.0.0:3306 或 *:3306
#      修改：my.cnf 加 bind-address=0.0.0.0，重启 MySQL
#   3. Canal Server 的 instance.properties 里 master.address 填宿主机 IP（§2.3 有说明）
#
# ====== 如果你的 MySQL 也想放进 compose ======
#   取消末尾注释的 mysql 服务段即可，Canal address 改成 mysql:3306

version: "3.8"

services:
  # ====== Canal Server（核心：监听 MySQL binlog） ======
  canal-server:
    image: canal/canal-server:v1.1.7
    container_name: canal-server
    restart: unless-stopped
    # ====== 关键：把 Canal 配置目录挂到宿主机 ======
    # 第一次启动前先手动把 example 拷到宿主机：
    #   mkdir -p ./canal/shop
    #   docker run --rm canal/canal-server:v1.1.7 cat /home/admin/canal-server/conf/example/instance.properties > ./canal/shop/instance.properties
    # 然后编辑 ./canal/shop/instance.properties 改 MySQL 连接信息
    volumes:
      - ./canal:/home/admin/canal-server/conf     # 整个 conf 目录挂出来
    ports:
      - "11111:11111"    # Canal TCP 端口（Client 连这个）
      - "11112:11112"    # Canal Admin 连这个（Canal Admin 用）
    environment:
      - canal.destinations=shop                    # ⚠️ 关键：和 conf/shop 目录名一致
      - canal.serverId=1001                        # 不能和 MySQL server-id 冲突（MySQL server-id=1）
      - canal.mq.destination=shop-binlog
      - TZ=Asia/Shanghai
    # ====== MySQL 在宿主机时：不需要 depends_on，Canal 自己连 ======
    # 如果 MySQL 是另一个 compose 服务（见末尾注释），才需要 depends_on

  # ====== Canal Admin（可选：可视化管理，开发用） ======
  # 浏览器访问 http://127.0.0.1:8089，默认 admin / 123456
  canal-admin:
    image: canal/canal-admin:v1.1.7
    container_name: canal-admin
    restart: unless-stopped
    ports:
      - "8089:8089"
    environment:
      - server.port=8089
      - admin.external.net.ip=127.0.0.1
      - TZ=Asia/Shanghai
    depends_on:
      - canal-server

# ====== MySQL 也放进 compose（可选，你的情况不用）======
#services:
#  mysql:
#    image: mysql:8.0
#    container_name: shop-mysql
#    restart: unless-stopped
#    environment:
#      MYSQL_ROOT_PASSWORD: "Lzy1990052812@"
#      MYSQL_DATABASE: shop
#    ports: ["3306:3306"]
#    command: >
#      --server-id=1
#      --log-bin=mysql-bin
#      --binlog-format=ROW
#      --binlog-row-image=FULL
#      --expire-logs-days=7
#      --sync-binlog=1
#    volumes:
#      - mysql-data:/var/lib/mysql
#    healthcheck:
#      test: ["CMD", "mysqladmin", "ping", "-h", "localhost", "-uroot", "-p${MYSQL_ROOT_PASSWORD}"]
#      interval: 10s; timeout: 5s; retries: 10

#volumes:
#  mysql-data:
```

### 2.2 准备 Canal 配置目录（宿主机操作）

compose 里把 `canal-server` 的 `/home/admin/canal-server/conf` 挂到了宿主机 `./canal` 目录。启动前**必须**把默认的 example instance.properties 拷出来改：

```bash
# shop-search-provider 目录下执行
mkdir -p canal/shop

# 从官方镜像里把默认配置拷出来
docker run --rm canal/canal-server:v1.1.7 \
  cat /home/admin/canal-server/conf/example/instance.properties \
  > canal/shop/instance.properties

# 编辑它（推荐用你的 IDE 改，不用 vim）
# ⚠️ MySQL 地址如果用 compose 编排 → 用服务名 mysql:3306
#    MySQL 如果在宿主机 → 用 host.docker.internal:3306（Mac/Windows）或 宿主机IP:3306（Linux）
vi canal/shop/instance.properties
```

### 2.3 instance.properties 改哪些（只改下面这些，其他不动）

```properties
# ====== MySQL 连接（最关键，其他基本用默认）======

# MySQL 地址（选你对应的场景填）：
#   🎯 默认场景（你现在）MySQL 在 Linux 宿主机：填宿主机真实 IP
#      查 IP：ip addr show docker0 | grep "inet " → 取 172.17.0.1 或类似地址
#      或者：ip addr show ens33 | grep "inet " → 取网卡上的外网 IP
#      不能填 127.0.0.1（容器里 127.0.0.1 是容器自己，不是宿主机 MySQL）
canal.instance.master.address=172.17.0.1:3306

#   如果以后 MySQL 也放进 compose → 改成 mysql:3306（服务名）
#   如果 Docker Desktop Mac/Windows → 可以用 host.docker.internal:3306

# binlog 位点（首次启动留空自动拉当前；后续如果要校准手动填）
canal.instance.master.journal.name=
canal.instance.master.position=
canal.instance.master.timestamp=

# Canal 专用账号（§1.3 建的，确保在 MySQL 里能从 Docker 网段连上）
# MySQL 里 CREATE USER 'canal'@'%' 用了 % 允许任意 IP，所以 Docker 容器能通
canal.instance.dbUsername=canal
canal.instance.dbPassword=canal123

# ====== 订阅规则（只关心 shop 库 + 业务表）======
# 监听 shop 库所有表：
canal.instance.filter.regex=shop\\..*

# 只监听特定几张表（性能更好，推荐）：
# canal.instance.filter.regex=shop\\.sku_info,shop\\.sku_sale_attr_value,shop\\.sku_image

# 不监听 sys_ / log_ 开头的表：
canal.instance.filter.black.regex=shop\\.sys_.*,shop\\.log_.*
```

### 2.4 宿主机 MySQL 必须做的额外配置（Canal 容器要连上来）

MySQL 默认只绑 127.0.0.1，Docker 容器在独立网络里**连不上**。必须改成 0.0.0.0。

#### macOS（Homebrew MySQL）

```bash
# 1. 检查当前 MySQL 绑在哪
lsof -iTCP:3306 -sTCP:LISTEN
# 如果显示 127.0.0.1:3306（或 localhost） → 只绑了本地，容器连不上
# 如果显示 *:3306 → ✅ 已经绑所有地址

# 2. 编辑 my.cnf（Homebrew MySQL 只有这一个 cnf）
code /opt/homebrew/etc/my.cnf   # 用 VS Code，或 vim

# 在 [server] 段（或者加一个 [mysqld] 段也行，Homebrew 两个段都认）追加：
#   bind-address=0.0.0.0
#   server-id=1
#   log-bin=mysql-bin
#   binlog-format=ROW
#   binlog-row-image=FULL
#   expire-logs-days=7

# 3. 重启 MySQL（Mac 用 brew services，不是 systemctl）
brew services restart mysql@8.4

# 4. 验证
lsof -iTCP:3306 -sTCP:LISTEN   # 应该显示 *:3306
mysql -uroot -e "SHOW VARIABLES LIKE 'binlog_format';"   # 应该 ROW

# 5. 关键：用 Docker 容器侧工具测连通
#    Mac Docker Desktop 内置 host.docker.internal 网关 → 自动路由到宿主机
docker run --rm mysql:8.0 mysql -h host.docker.internal -uroot -e "SELECT VERSION();"
# 返回 MySQL 版本号 → ✅ Canal 容器将来能连宿主机 MySQL
```

#### Linux（apt / dnf）

```bash
# 1. 检查当前 MySQL 绑在哪
sudo ss -tlnp | grep 3306
# 如果显示 127.0.0.1:3306 → 只绑了本地，容器连不上
# 如果显示 0.0.0.0:3306 或 *:3306 → ✅ 已经绑所有地址

# 2. 修改 my.cnf
# Ubuntu/Debian：sudo vi /etc/mysql/mysql.conf.d/mysqld.cnf
# CentOS/RHEL：  sudo vi /etc/my.cnf.d/server.cnf
sudo sed -i 's/^#*bind-address.*/bind-address=0.0.0.0/' /etc/mysql/mysql.conf.d/mysqld.cnf

# 3. 重启 MySQL
sudo systemctl restart mysql    # Debian/Ubuntu
sudo systemctl restart mysqld   # CentOS/RHEL

# 4. 验证
sudo ss -tlnp | grep 3306             # 应该显示 0.0.0.0:3306
docker run --rm mysql:8.0 mysql -h 宿主机真实IP -uroot -p -e "SELECT 1"
#   宿主机真实IP：ip addr show docker0 | grep "inet " → 取 172.17.0.1
#               或：ip addr show ens33 | grep "inet " → 取外网 IP
```

#### 🎯 Mac Docker Desktop 专属礼物：`host.docker.internal`

Linux 上 Docker 容器想连宿主机 MySQL 很麻烦（要查 `docker0` 网桥 IP 或手动加 `--add-host`），**Mac / Windows Docker Desktop 做了系统级硬编码**：

```
host.docker.internal   →  macOS / Windows 宿主机的 127.0.0.1
gateway.docker.internal →  macOS / Windows 宿主机网关
```

**所以 Mac 上不管 MySQL 是 brew 装的、pkg 装的、还是另一个 Docker 容器，只要在宿主机 3306 端口，Canal Server 容器里直接填 `host.docker.internal:3306` 就能通。不用查宿主机 IP，不用填 172.x.x.x。这是 Mac 用户的专属福利。**

### 2.5 启动 + 验证（MySQL 在宿主机的场景）

```bash
# ⚠️ MySQL 已经在宿主机上跑着了，确保：
#   a) 已按 §1.2 开了 ROW binlog + FULL image
#   b) 已按 §2.4 绑了 0.0.0.0（sudo ss -tlnp | grep 3306 显示 0.0.0.0:3306）
#   c) 已建 canal 账号：mysql -uroot -p -e "CREATE USER 'canal'@'%' IDENTIFIED BY 'canal123'; GRANT REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'canal'@'%'; FLUSH PRIVILEGES;"

# 1. 起 Canal Server（compose 里 MySQL 服务段已注释掉，只有 canal-server + canal-admin）
docker compose -f docker-compose-canal.yml up -d canal-server

# 2. 看日志（没看到 parse failed / disconnect 就是好的）
docker logs -f canal-server | grep -E "parse|subscribe|start|connect|error|fail"
# 期望看到：
#   - "start the canal server now!"
#   - "subscribe: shop\\..*"
#   - 没看到 "disconnect" / "error" / "fail"

# 3. Canal Admin（可选）
docker compose -f docker-compose-canal.yml up -d canal-admin
open http://127.0.0.1:8089   # admin / 123456
```

### 2.6 各种 MySQL 网络场景速查

compose 编排里 MySQL 和 Canal Server 同网络 → `mysql:3306` 直接通。如果 MySQL 是**已有独立容器**或**宿主机进程**：

| 场景 | `canal.instance.master.address` 填什么 | 备注 |
|------|--------------------------------------|------|
| 🎯 **Mac Docker Desktop + MySQL 在宿主机** | `host.docker.internal:3306` | Mac 专属内置网关，永远指向宿主机，不用查 IP |
| Linux Docker + MySQL 在宿主机 | 宿主机真实 IP（`ip addr show docker0` → 172.17.0.1 或 `ens33` 外网 IP） | Linux 没 host-gateway，必须填真实 IP |
| MySQL 和 Canal 都是 compose 编排（同 compose 文件） | `mysql:3306`（服务名） | MySQL 也放进 compose 时用，不需要 bind-address 改动 |
| Windows Docker Desktop + MySQL 在宿主机 | `host.docker.internal:3306` | Windows 同 Mac，内置网关 |
| MySQL 是独立 docker run 容器（不在同 compose） | `host.docker.internal:3306`（Mac/Win）或 真实 IP（Linux） | MySQL 要绑 0.0.0.0 + 开 3306 端口 |
| MySQL 在远程服务器（云服务器） | **优先用内网 IP**（同一 VPC / 同安全组的话内网直连）；没有内网才用公网 IP | MySQL 要 `bind-address=0.0.0.0`；用公网 IP 还要开安全组 3306，用内网 IP 通常不用（同 VPC 默认互通） |

#### 🎯 云服务器场景：优先走内网 IP

云服务器**如果 MySQL 和 Canal Server 部署在同一 VPC / 同一台机器**，用内网 IP 比公网 IP 好太多：

| 维度 | 内网 IP（推荐 ✅） | 公网 IP（兜底） |
|------|------------------|----------------|
| 延迟 | < 1ms（同机房内网） | 几 ms ~ 几十 ms（走公网） |
| 安全 | 同 VPC 默认互通，**不用开安全组 3306** | 要开安全组 3306 端口（被扫端口风险） |
| 费用 | 不消耗公网流量 | 有些云厂商公网流量单独计费 |
| 内网 IP 在哪找 | 阿里云 `10.x.x.x` / 腾讯云 `10.x.x.x` / AWS `10.x.x.x` 或 `172.16-31.x.x` | 云厂商控制台"弹性公网 IP"里看，或 `curl ifconfig.me` |

```bash
# 云服务器上查内网 IP（3 种方式，哪个有输出用哪个）
ip addr | grep -E "inet " | grep -v 127.0.0.1 | head -1
# 或者
hostname -I | awk '{print $1}'
# 或者（Cloudflare 专属查询，但这是公网 IP）
curl -s https://api.ipify.org        # 公网 IP
# 查内网 IP 应该用：
curl -s http://100.100.100.200/latest/meta-data/private-ipv4   # 阿里云 / 腾讯云元数据

# 内网 IP 典型格式：
#   10.0.1.15   （最常见，所有云厂商 VPC 默认）
#   172.16.3.10 （自定义 VPC CIDR）
#   192.168.1.20 （极少见）

# instance.properties 里填：
# canal.instance.master.address=10.0.1.15:3306    ← 内网 IP
# 不用填公网 IP，不用开安全组
```

### 2.7 挂载配置后常见坑

| 坑 | 现象 | 原因 | 修复 |
|----|------|------|------|
| 挂载空目录覆盖了镜像自带配置 | Canal 启动报找不到 `canal.properties` | 第一次挂载 ./canal 是空的，把镜像自带 config 遮没了 | 第一次用 `docker run --rm canal/canal-server:v1.1.7 cat /home/admin/canal-server/conf/example/instance.properties > canal/shop/instance.properties` 拷出来 |
| instance.properties 改了但 Canal 没用 | 订阅规则还是旧的 | 没重启 Canal | `docker compose -f ... restart canal-server` |
| MySQL 地址填了 127.0.0.1 但 Canal 连不上 | `disconnect to 127.0.0.1:3306` | 容器里的 127.0.0.1 是容器自己，不是宿主机 MySQL | 用宿主机 IP（Linux）/ host.docker.internal（Mac/Win）/ 服务名（compose 编排） |
| `access denied for user 'canal'` | Canal 日志里显示 | Canal 账号权限不够或 host 匹配不上 | MySQL 里 `CREATE USER 'canal'@'%'`（% 允许任意 Docker 网段 IP）+ GRANT |
| Canal Server 和 MySQL server-id 相同 | `ER-REPLICATION SLAVE INIT` | 两者 server-id 冲突 | 保持 MySQL server-id=1，Canal compose 配 canal.serverId=1001（已配） |
| MySQL 只绑了 127.0.0.1 | Canal 连不上 MySQL（Canal 容器 ping 不通 3306） | 默认 my.cnf 里 bind-address=127.0.0.1 | `my.cnf` 加 `bind-address=0.0.0.0` + `sudo systemctl restart mysql`（见 §2.4）|
| `connect timed out` | Canal 连不上 MySQL | 宿主机防火墙 / 云服务器安全组没开 3306 | Linux：`sudo ufw allow 3306` / `sudo firewall-cmd --add-port=3306/tcp --permanent` |
| 🎯 Mac：brew services restart 后 MySQL 没起来 | `brew services list` 显示 error | cnf 改了语法错误，Homebrew 启动时静默失败 | 看 plist 日志：`~/Library/LaunchAgents/homebrew.mxcl.mysql@8.4.plist` → 改对 cnf 再重启 |
| 🎯 Mac：`host.docker.internal` 解析失败 | Canal 日志报 UnknownHostException | 极老版本 Docker Desktop（< 2.2）没有这个内置 DNS | 升级 Docker Desktop，或临时用 `--add-host host.docker.internal:宿主机IP` |
| 🎯 Mac：MySQL root 从容器侧连不上 | `Access denied for user 'root'@'xxx'` | Homebrew MySQL root 默认只有 `root@localhost`，没 `root@'%'` | `mysql -uroot -e "CREATE USER 'root'@'%'; GRANT ALL ON *.* TO 'root'@'%'; FLUSH PRIVILEGES;"` |

---

## 3. shop-search-provider 代码实现

### 3.1 pom.xml 加 Canal 依赖

```xml
<!-- shop-search-provider/pom.xml 加 -->
<dependency>
    <groupId>com.alibaba.otter</groupId>
    <artifactId>canal.client</artifactId>
    <version>1.1.7</version>
</dependency>

<dependency>
    <groupId>org.projectlombok</groupId>
    <artifactId>lombok</artifactId>
    <scope>provided</scope>
</dependency>
```

### 3.2 application.yml 加 Canal 配置

```yaml
canal:
  host: 127.0.0.1
  port: 11111
  destination: shop           # 和 Canal Server 的 canal.destinations 一致
  username: ""                # 直连模式（不用 ZooKeeper）下用户名留空
  password: ""
  subscribe: "shop\\..*"      # 监听 shop 库所有表
  poll-batch-size: 100        # 每次拉多少条
  poll-interval-ms: 1000      # 没数据时等多久再拉
  ack-on-success: true        # 处理完才 ack，确保不丢
  retry-delay-ms: 5000        # 消费失败后等多久重试
```

### 3.3 核心类 1：CanalSkuSyncConsumer

**文件位置**：`shop-search-provider/src/main/java/org/twiglau/shop/searchprovider/sync/CanalSkuSyncConsumer.java`

```java
package org.twiglau.shop.searchprovider.sync;

import com.alibaba.otter.canal.client.CanalConnector;
import com.alibaba.otter.canal.client.CanalConnectors;
import com.alibaba.otter.canal.protocol.CanalEntry;
import com.alibaba.otter.canal.protocol.Message;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.elasticsearch.core.ElasticsearchRestTemplate;
import org.springframework.data.elasticsearch.core.document.Document;
import org.springframework.data.elasticsearch.core.query.IndexQuery;
import org.springframework.data.elasticsearch.core.query.IndexQueryBuilder;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.twiglau.shop.common.pojo.SearchSkuInfo;
import org.twiglau.shop.common.pojo.SkuAttrValue;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Canal → ES 同步消费者。
 *
 * <p>设计要点：
 *   1. 启动时连接 Canal Server，subscribe shop 库所有表
 *   2. poll 拉 CanalEntry，按 EventType 分发到 upsert / delete 处理
 *   3. 处理完才 ack（✅ on success），失败则 rollback 让 Canal 重放
 *   4. bulk 写 ES（saveAll / bulkIndex），单批不超 500 条
 *
 * <p>特别处理 DELETE event：
 *   Canal 的 DELETE event 只有 beforeColumnsList，没有 afterColumnsList
 *   → 从 beforeColumnsList 拿到被删行的 id
 *   → ES deleteById(id)
 *
 * @param SearchSkuInfo          ES 索引 POJO（@Document(indexName = "shop")）
 * @param ElasticsearchRestTemplate  Spring Boot 自动配置的 ES Template
 */
@Slf4j
@Component
public class CanalSkuSyncConsumer {

    @Value("${canal.host:127.0.0.1}")
    private String canalHost;

    @Value("${canal.port:11111}")
    private int canalPort;

    @Value("${canal.destination:shop}")
    private String destination;

    @Value("${canal.subscribe:shop\\..*}")
    private String subscribe;

    @Value("${canal.poll-batch-size:100}")
    private int pollBatchSize;

    @Value("${canal.poll-interval-ms:1000}")
    private long pollIntervalMs;

    private final ElasticsearchRestTemplate elasticsearchRestTemplate;

    private CanalConnector connector;
    private volatile boolean running = true;

    public CanalSkuSyncConsumer(ElasticsearchRestTemplate elasticsearchRestTemplate) {
        this.elasticsearchRestTemplate = elasticsearchRestTemplate;
    }

    /** 启动时连接 Canal Server 并开始消费 */
    @PostConstruct
    public void start() {
        try {
            // 直连模式（最简单，不用 ZooKeeper / Canal Admin）
            // 如果 Canal Server 配了 Canal Admin，可以改用 CanalConnectors.newClusterConnector
            this.connector = CanalConnectors.newSingleConnector(
                new InetSocketAddress(canalHost, canalPort),
                destination, "", "");
            connector.connect();
            connector.subscribe(subscribe);
            connector.rollback();   // 从上次 ack 的位置继续，确保断点续传不丢数据

            log.info("Canal 连接成功，订阅规则={}, pollBatchSize={}", subscribe, pollBatchSize);

            // 启一个线程持续消费（@PostConstruct 里做长循环，建议 @Async 另开线程）
            Thread t = new Thread(this::pollLoop, "canal-sync-loop");
            t.setDaemon(true);
            t.start();
        } catch (Exception e) {
            log.error("Canal 初始化失败", e);
            // 不阻塞应用启动，Canal Consumer 挂了可以后续重启
        }
    }

    /** 优雅关闭 */
    @PreDestroy
    public void stop() {
        this.running = false;
        if (connector != null) {
            connector.disconnect();
            log.info("Canal 连接已断开");
        }
    }

    /** ⭐ 核心循环：持续 poll → 解析 → 同步 ES → ack */
    private void pollLoop() {
        while (running) {
            try {
                // 拉一批（最多 pollBatchSize 条 Entry）
                Message message = connector.getWithoutAck(pollBatchSize);
                long batchId = message.getId();
                int size = message.getEntries().size();

                if (size == 0) {
                    Thread.sleep(pollIntervalMs);
                    continue;
                }

                // 分桶：哪些表的什么 event 要处理
                List<CanalEntry.RowData> upsertBucket = new ArrayList<>();
                List<CanalEntry.RowData> deleteBucket = new ArrayList<>();

                for (CanalEntry.Entry entry : message.getEntries()) {
                    switch (entry.getEntryType()) {
                        case TRANSACTIONBEGIN:
                        case TRANSACTIONEND:
                            continue;   // 事务边界，跳过
                        case ROWDATA:
                            dispatch(entry, upsertBucket, deleteBucket);
                            break;
                        default:
                            continue;
                    }
                }

                // 分别处理
                boolean allOK = true;
                if (!upsertBucket.isEmpty()) {
                    allOK &= handleUpsert(upsertBucket);
                }
                if (!deleteBucket.isEmpty()) {
                    allOK &= handleDelete(deleteBucket);
                }

                if (allOK) {
                    connector.ack(batchId);   // ✅ 成功才 ack，告诉 Canal 这批消费完了
                    log.debug("Canal ack batchId={}, upsert={}, delete={}",
                              batchId, upsertBucket.size(), deleteBucket.size());
                } else {
                    connector.rollback(batchId);  // ❌ 失败 rollback，Canal 会重放这批
                    log.warn("Canal rollback batchId={}", batchId);
                    Thread.sleep(5000);  // 退避 5 秒，别疯狂重试
                }

            } catch (Exception e) {
                log.error("Canal poll 循环异常", e);
                try { Thread.sleep(5000); } catch (InterruptedException ignored) {}
            }
        }
    }

    /** 按 EntryType 分发到 upsert / delete 桶 */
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

        // ==== 只关心 shop 业务表，跳过字典表 / 系统表 ====
        if (!isSkuRelatedTable(tableName)) {
            return;
        }

        // ==== 按 EventType 分发 ====
        switch (eventType) {
            case INSERT:
            case UPDATE:
                // INSERT 和 UPDATE 都走 upsert（ES 里 _id 相同自动覆盖）
                upsertBucket.addAll(change.getRowDatasList());
                break;

            case DELETE:
                // ⭐⭐⭐ DELETE 是最容易漏的！单独放 delete 桶
                deleteBucket.addAll(change.getRowDatasList());
                break;

            default:
                // ERASE / CREATE / ALTER ... 等 DDL 忽略
                log.debug("忽略 EventType={}, table={}", eventType, tableName);
                break;
        }
    }

    /** 判断是否 SKU 相关的表（按需扩展） */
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

    /**
     * INSERT / UPDATE → ES bulk upsert
     *
     * <p>Canal 的 RowData.afterColumnsList 存了 UPDATE 后的新值
     * （DELETE 事件的 RowData 没有 afterColumnsList，别调这个！）
     */
    private boolean handleUpsert(List<CanalEntry.RowData> rows) {
        try {
            List<IndexQuery> queries = new ArrayList<>(rows.size());

            for (CanalEntry.RowData rowData : rows) {
                // ⚠️ INSERT/UPDATE 才有 afterColumnsList
                List<CanalEntry.Column> after = rowData.getAfterColumnsList();

                // 解析成 SearchSkuInfo POJO
                SearchSkuInfo esDoc = convertColumnsToSearchSkuInfo(after);
                if (esDoc == null) continue;

                // 用 MySQL 主键做 ES _id → 天然幂等 upsert
                IndexQuery query = new IndexQueryBuilder()
                    .withIndexName("shop")
                    .withId(String.valueOf(esDoc.getId()))
                    .withObject(esDoc)
                    .build();
                queries.add(query);
            }

            if (!queries.isEmpty()) {
                elasticsearchRestTemplate.bulkIndex(queries);
                log.info("ES bulk upsert {} 条", queries.size());
            }
            return true;

        } catch (Exception e) {
            log.error("ES upsert 失败", e);
            return false;
        }
    }

    /**
     * DELETE event → ES deleteById / _bulk delete
     *
     * <p>⭐ 这是最关键的方法！
     * Canal DELETE event 的 RowData 只有 beforeColumnsList，没有 afterColumnsList！
     * 所以：
     *   ❌ 别调 rowData.getAfterColumnsList() → 得到空 list → 解析出 null
     *   ✅ 必须调 rowData.getBeforeColumnsList() → 拿到被删的那行的完整列
     */
    private boolean handleDelete(List<CanalEntry.RowData> rows) {
        try {
            // 收集所有被删行的 id
            List<Long> ids = new ArrayList<>(rows.size());

            for (CanalEntry.RowData rowData : rows) {
                // ⚠️ DELETE event 只有 beforeColumnsList！
                List<CanalEntry.Column> before = rowData.getBeforeColumnsList();
                if (before == null || before.isEmpty()) continue;

                // 找到 id 列
                Long id = findIdColumn(before);
                if (id != null) ids.add(id);
            }

            if (ids.isEmpty()) return true;

            // 批量 delete（逐个 deleteById 简单直接，量级大时可改 _bulk delete API）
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

    // ====== 辅助方法 ======

    /** 从 Canal Column 列表里解析出 SearchSkuInfo */
    private SearchSkuInfo convertColumnsToSearchSkuInfo(List<CanalEntry.Column> columns) {
        if (columns == null || columns.isEmpty()) return null;

        SearchSkuInfo doc = new SearchSkuInfo();
        for (CanalEntry.Column col : columns) {
            String name = col.getName();
            String val  = col.getValue();
            if (val == null || val.isEmpty()) continue;

            switch (name) {
                case "id":           doc.setId(Long.parseLong(val)); break;
                case "price":        doc.setPrice(Double.parseDouble(val)); break;
                case "sku_name":     doc.setSkuName(val); break;
                case "sku_desc":     doc.setSkuDesc(val); break;
                case "catalog3_id":  doc.setCatalog3Id(Long.parseLong(val)); break;
                case "sku_default_img": doc.setSkuDefaultImg(val); break;
                // skuAttrValueList 需要关联 sku_sale_attr_value 表再查，
                // 这里演示简化：实际项目要在一个 Canal Consumer 里攒齐两张表的数据再批量 upsert
                default: break;
            }
        }
        return doc.getId() != null ? doc : null;
    }

    /** 从 Column 列表里找 id 列（DELETE event 专用） */
    private Long findIdColumn(List<CanalEntry.Column> columns) {
        for (CanalEntry.Column col : columns) {
            if ("id".equals(col.getName()) || "sku_id".equals(col.getName())) {
                try { return Long.parseLong(col.getValue()); }
                catch (NumberFormatException e) { return null; }
            }
        }
        return null;
    }
}
```

### 3.4 事务：批量攒齐多张表再 upsert（进阶）

真实项目里 `sku_attr_value_list` 数据在**另一张表**（`sku_sale_attr_value`）里。Canal 监听两张表的 binlog 后，需要**在同一个 Consumer 里攒齐两张表的同一 skuId 的数据，再一起 upsert ES**。

```
sku_info binlog INSERT
sku_sale_attr_value binlog INSERT × N（同一个 skuId 的多条属性值）
          ↓
Canal Consumer 收到 M+1 条 Entry
          ↓
攒 sku_info + 所有 attr_value（同一 skuId）
          ↓
一次 SearchSkuInfoRepository.saveAll() → ES bulk upsert
```

代码里用 `Map<Long, SearchSkuInfo> buffer` 暂存，攒够 500ms 或 M+1 条触发一次 upsert。

### 3.5 首次全量导入 + Canal 增量的结合

```
1. 停 Canal（或让 Canal 订阅规则先为空，避免增量混入全量）
2. curl -X DELETE shop → 清空 ES
3. 跑全量导入：Feign 拉 MySQL sku_info + sku_sale_attr_value → saveAll bulk 写 ES
4. 记录 MySQL 位点：SHOW MASTER STATUS → (File, Position)
5. Canal 启动，设置从这个位点开始拉（instance.properties 里的 master.journal.name + master.position）
6. 验证：改一条 MySQL sku_info → Canal 立即收到 → ES 更新
```

---

## 4. 测试：用 Canal 验证 DELETE 真的生效

```bash
# === 1. MySQL 里造一条数据 ===
mysql -u root -p shop -e "
  INSERT INTO sku_info (id, sku_name, price, catalog3_id)
  VALUES (9999, 'DELETE-TEST iPhone', 9999.00, 486);
"

# === 2. 观察 ES ===
curl -s 'http://127.0.0.1:9200/shop/_doc/9999' | jq '._source.skuName'
# 应该有 "DELETE-TEST iPhone"

# === 3. MySQL 删掉这条 ===
mysql -u root -p shop -e "DELETE FROM sku_info WHERE id = 9999;"

# === 4. 观察 Canal 日志 ===
docker logs -f canal-server 2>&1 | grep -i "9999\|delete"
# 应该看到一条 DELETE event

# === 5. 观察 ES ===
curl -s 'http://127.0.0.1:9200/shop/_doc/9999' | jq '.found'
# 应该是 false —— ✅ Canal DELETE event → ES deleteById 生效了
```

---

## 5. 常见坑（shop 项目可能遇到）

| # | 坑 | 根因 | 解决方案 |
|---|-----|------|---------|
| 1 | Canal 解析失败 `Could not find full before columns` | binlog 不是 ROW 模式或 `binlog_row_image != FULL` | MySQL 改 `binlog-format=ROW` + `binlog_row_image=FULL`，重启 MySQL |
| 2 | Canal 收不到任何 event | `subscribe` 规则没匹配上目标表 | `instance.properties` 的 `canal.instance.filter.regex` 改成 `shop\\..*` 或精确表名 |
| 3 | DELETE 事件抛 NPE | 调了 `afterColumnsList()` 但 DELETE 没有 after 列 | **DELETE 必须用 `beforeColumnsList()`** |
| 4 | ES 里 SKU 没更新 | upsert 时没把 MySQL 主键设为 ES `_id`，导致每次插入新文档而不是覆盖 | `IndexQueryBuilder.withId(String.valueOf(sku.getId()))` 必须加 |
| 5 | Canal Consumer 启动时阻塞 Spring Boot | @PostConstruct 里做长 while 循环 | 启守护线程，或用 `@Async` 异步执行 pollLoop |
| 6 | ack 时机错导致数据丢失 | 先 ack 再处理 ES → ES 写失败但 Canal 认为已消费 | **正确顺序**：处理完所有 upsert + delete 才 ack；ES 失败则 rollback |
| 7 | ES bulk 太大 OOM | 单批 500 条没问题，5000 条就可能爆 | 每 500 条分一批；或者用 `ElasticsearchRestTemplate.bulkIndex` 自动分批（默认 500） |
| 8 | 监听到不该监听的表 | Canal 的 filter.regex 写太宽 | 用 `filter.black.regex` 排除 sys_/log_/history_ 等表 |
| 9 | MySQL 没给 REPLICATION 权限 | Canal 账号权限不够 | `GRANT REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'canal'@'%';` |
| 10 | Canal Server 和 MySQL server-id 冲突 | 两者 server-id 都是 1 | Canal Server 配 `canal.serverId=1001`，MySQL 保持 `server-id=1` |

---

## 6. 监控 & 运维

### Canal 监控

```bash
# Canal Server 状态（看订阅规则 + 位点）
curl http://127.0.0.1:11111/destination/shop
# 返回 JSON 里能看到 binlog 位点、积压条数、订阅规则

# Canal Admin 可视化（浏览器看）
open http://127.0.0.1:8089
```

### 核心指标（建议接入 Prometheus + Grafana）

| 指标 | 告警阈值 | 含义 |
|------|---------|------|
| `canal_consumer_lag_seconds` | > 60 秒 | Canal 消费滞后 MySQL 超过 1 分钟 |
| `canal_consumer_ack_fail_rate` | > 5% | ES 写入失败导致 rollback 频繁 |
| `es_bulk_index_duration_ms` | > 2000ms | bulk 写 ES 太慢 |
| `es_delete_miss_rate` | > 1% | Canal DELETE event 到达但 ES 没对应文档（通常是全量和增量不一致） |

### 日常运维命令

```bash
# 重启 Canal（配置改了要重启）
docker restart canal-server

# 清空位点 + 重新订阅（改了 subscribe 规则）
# 在 Canal Admin UI 里对 shop instance 点 "Reset"
# 或直接删除 Canal Server 的 meta.dat 文件 + 重启
docker exec -it canal-server bash
rm -f /home/admin/canal-server/conf/shop/meta.dat
docker restart canal-server

# 强制让 Canal 从指定位点重新开始（手动校准）
# instance.properties 里改：
#   canal.instance.master.journal.name=mysql-bin.000003
#   canal.instance.master.position=154
# 重启 Canal
```

---

## 7. shop 项目落地 Checklist

| # | 步骤 | 命令 / 文件 | 完成标记 |
|---|------|-----------|---------|
| 1 | MySQL 开 ROW binlog + 建 canal 账号 | my.cnf + CREATE USER | [ ] |
| 2 | Docker 起 Canal Server + 配 instance.properties | docker run + vi conf/shop/instance.properties | [ ] |
| 3 | pom.xml 加 canal.client 依赖 | shop-search-provider/pom.xml | [ ] |
| 4 | application.yml 加 canal.* 配置 | shop-search-provider/application.yml | [ ] |
| 5 | 写 CanalSkuSyncConsumer.java | sync/CanalSkuSyncConsumer.java | [ ] |
| 6 | ES 开 IK plugin + 建 shop 索引 | `elasticsearch-plugin install analysis-ik` + Spring Boot 启动自动建 | [ ] |
| 7 | 首次全量导入 | ImportDataToESTest（Test 类） | [ ] |
| 8 | 验证 INSERT / UPDATE / DELETE 三个 event 链路 | curl MySQL + curl ES 对比 | [ ] |
| 9 | 加监控（Prometheus + Grafana 可选） | 暴露指标端点 + 仪表盘 | [ ] |
| 10 | 写删除同步兜底（全量重建定时任务） | @Scheduled cron=0 0 3 * * ? | [ ] |
