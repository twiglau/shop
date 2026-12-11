# 微服务多机部署示例（eureka + provider ×2 + consumer）

四台云服务器的完整配置示例与操作步骤。

> 本文只讲**怎么配**。为什么用内网 IP、VPC / CEN 是什么、安全组为什么不能对 `0.0.0.0/0` 开放等原理，见 [microservice-network.md](./microservice-network.md)。

| 角色 | 服务器 | 端口 | 说明 |
| --- | --- | --- | --- |
| eureka-server | 服务器1 | 8000 | 注册中心，单节点 |
| shop-user-provider | 服务器2、3 | 9000 | 同一服务的两个实例，配置完全相同 |
| shop-user-consumer | 服务器4 | 9001 | 通过 Feign 调用 provider |

示例中使用的内网 IP：

```text
服务器1(eureka)   172.16.0.10
服务器2(provider) 172.16.0.20
服务器3(provider) 172.16.0.21
服务器4(consumer) 172.16.0.30
```

---

## 一、部署前置检查

1. **四台机器同地域 + 同一 VPC**。用元数据服务确认，`vpc-id` 必须一致：

```bash
curl -s http://100.100.100.200/latest/meta-data/vpc-id
curl -s http://100.100.100.200/latest/meta-data/vswitch-id
curl -s http://100.100.100.200/latest/meta-data/region-id
```

2. **安全组按第七章配置**，内网端口放行 VPC 网段，不对 `0.0.0.0/0` 开放
3. **四台机器都安装 JDK（Java Development Kit）8**，路径 `/usr/java/jdk1.8`（与 [readme.md](./readme.md) 一致）
4. **改造前的连通性自测**（在服务器4 上测服务器1）：

```bash
nc -zv 172.16.0.10 8000
```

> 第 1 步与安全组的原理说明见 [microservice-network.md](./microservice-network.md)。

---

## 二、服务器1 · eureka-server

### application.yaml

```yaml
server:
  port: 8000

spring:
  application:
    name: eureka-server

eureka:
  instance:
    hostname: 172.16.0.10          # 内网 IP，与 prefer-ip-address 语义一致
    prefer-ip-address: true
  client:
    # 单机注册中心：不向自己注册、不从自己拉取注册表
    register-with-eureka: false
    fetch-registry: false
    service-url:
      defaultZone: http://172.16.0.10:8000/eureka/
  server:
    # 单机开发可关闭；多台 provider 的正式环境建议改为 true，避免网络抖动误剔除健康实例
    enable-self-preservation: false
```

### 部署目录与 systemd

```bash
mkdir -p /home/demo
# 上传 eureka-server-0.0.1-SNAPSHOT.jar 到 /home/demo/
cp eureka-server.service /etc/systemd/system/
systemctl daemon-reload
systemctl enable --now eureka-server
```

unit 文件见 [eureka-server.service](./eureka-server.service)。

### 验证

```bash
curl -s -o /dev/null -w "%{http_code}\n" http://127.0.0.1:8000/     # 期望 200
curl -s http://127.0.0.1:8000/eureka/apps | head -5                  # 查看注册表
```

---

## 三、服务器2、3 · shop-user-provider

两台机器配置**完全相同**，只有网卡 IP 不同 —— eureka 据此识别为同一服务的两个实例。

### application.yml

```yaml
server:
  port: 9000

spring:
  application:
    name: shop-user-provider       # 两台必须完全一致，否则会被当成两个服务

  datasource:
    druid:
      username: root
      password: 你的数据库密码
      url: jdbc:mysql://172.16.0.40:3306/shop?useUnicode=true&characterEncoding=utf-8&useSSL=false&serverTimezone=Asia/Shanghai
      driver-class-name: com.mysql.cj.jdbc.Driver

mybatis:
  type-aliases-package: org.twiglau.shop.common.pojo
  mapper-locations: classpath*:mapper/*.xml

logging:
  level:
    org.twiglau.shop.common.mapper: debug

eureka:
  client:
    service-url:
      defaultZone: http://172.16.0.10:8000/eureka/   # 服务器1 的内网 IP
  instance:
    prefer-ip-address: true                          # 注册内网 IP，consumer 才能直达
    instance-id: ${spring.application.name}:${server.port}:${spring.cloud.client.ip-address}
```

`instance-id` 必须能区分两个实例，否则注册表里会互相覆盖。用 IP 拼接最稳妥。

### systemd unit

```ini
[Unit]
Description=shop-user-provider
After=network.target

[Service]
User=root
# 内存不足时给 JVM（Java Virtual Machine，Java 虚拟机）限堆：-Xms256m -Xmx512m -jar ...
ExecStart=/bin/sh -c 'exec /usr/java/jdk1.8/bin/java -jar /home/demo/shop-user-provider-0.0.1-SNAPSHOT.jar >> /home/demo/shop-user-provider.log 2>&1'
SuccessExitStatus=143
Restart=on-failure

[Install]
WantedBy=multi-user.target
```

```bash
cp shop-user-provider.service /etc/systemd/system/
systemctl daemon-reload
systemctl enable --now shop-user-provider
```

写入 unit 时注意：`ExecStart` 用 `sh -c 'exec java ...'`，`exec` 让 java 替换 shell，保证 `systemctl stop` 的 SIGTERM 直达 JVM（原因见 [eureka-server.service](./eureka-server.service) 的注释）。

### 验证

```bash
curl -s -o /dev/null -w "%{http_code}\n" http://127.0.0.1:9000/shop/member/10   # 期望 200
# 在服务器1 上看是否两个实例都注册上来
curl -s http://127.0.0.1:8000/eureka/apps/SHOP-USER-PROVIDER
```

---

## 四、服务器4 · shop-user-consumer

消费方不访问数据库，因此 pom 中已排除 `mybatis-spring-boot-starter`，配置里不需要 datasource。

### application.yml

```yaml
server:
  port: 9001

spring:
  application:
    name: shop-user-consumer

eureka:
  client:
    service-url:
      defaultZone: http://172.16.0.10:8000/eureka/
  instance:
    prefer-ip-address: true

feign:
  client:
    config:
      default:
        connect-timeout: 5000    # 默认 1s，首次调用含类加载容易超时
        read-timeout: 5000
```

### systemd unit

```ini
[Unit]
Description=shop-user-consumer
After=network.target

[Service]
User=root
ExecStart=/bin/sh -c 'exec /usr/java/jdk1.8/bin/java -jar /home/demo/shop-user-consumer-0.0.1-SNAPSHOT.jar >> /home/demo/shop-user-consumer.log 2>&1'
SuccessExitStatus=143
Restart=on-failure

[Install]
WantedBy=multi-user.target
```

```bash
cp shop-user-consumer.service /etc/systemd/system/
systemctl daemon-reload
systemctl enable --now shop-user-consumer
```

### 验证

```bash
curl -s http://127.0.0.1:9001/shop/member/10
curl -s http://127.0.0.1:9001/shop/member/findAll | head -c 200
```

---

## 五、启动顺序与验证链路

```text
1. 服务器1  eureka-server   →  8000 就绪
2. 服务器2、3 provider      →  注册到 eureka
3. 服务器4  consumer        →  拉取注册表，Feign 寻址
```

顺序不能反，但也不必严格串行 —— 服务都有重试机制，先启动的会周期性重连。不过 consumer 启动后需要**拉取周期（默认 30s）**才能发现 provider，期间调用会返回 `503 Load balancer does not contain an instance`，等一个周期即可。

### 逐层确认

```bash
# ① 注册表里有哪些服务
curl -s http://172.16.0.10:8000/eureka/apps | grep -o '"name":"[^"]*"' | sort -u

# ② provider 实例数应为 2
curl -s http://172.16.0.10:8000/eureka/apps/SHOP-USER-PROVIDER | grep -c '"instanceId"'

# ③ provider 直连
curl -s -o /dev/null -w "%{http_code}\n" http://172.16.0.20:9000/shop/member/10

# ④ consumer 经 Feign 调用（真正的端到端）
curl -s http://172.16.0.30:9001/shop/member/10
```

第 ④ 步成功，才算整条链路通：`consumer → eureka 注册表 → provider`。

---

## 六、安全组规则表

| 服务器 | 端口 | 源地址（授权对象） | 用途 |
| --- | --- | --- | --- |
| 服务器1 | 8000 | `172.16.0.0/12`（VPC 网段） | 注册/心跳/拉注册表 |
| 服务器1 | 22 | `你的公网IP/32` | SSH |
| 服务器2、3 | 9000 | `172.16.0.0/12` | consumer 调用 |
| 服务器2、3 | 22 | `你的公网IP/32` | SSH |
| 服务器4 | 9001 | 按需（测试期可临时放行你的 IP） | 自己访问接口 |
| 服务器4 | 22 | `你的公网IP/32` | SSH |

**8000、9000 不要对 `0.0.0.0/0` 开放**；服务之间全走内网 IP，源地址只需放行 VPC 网段。

> `0.0.0.0/0` 的含义、为什么不能开、自己需要访问时的替代方案，见 [microservice-network.md](./microservice-network.md) 的安全组章节。

---

## 七、常见坑

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| consumer 一直 503 `Load balancer does not contain an instance` | provider 未注册，或 consumer 注册表未刷新 | 查注册表；等待 30s 拉取周期 |
| 注册表里只有一个 provider 实例 | 两台机器的 `instance-id` 相同，互相覆盖 | 配置 `instance-id` 拼上 IP |
| consumer 调通了但很慢 | `defaultZone` 或 `prefer-ip-address` 配错，走了公网 | 确认注册表里下发的是内网 IP |
| 服务注册成功，但调用报 `Connection refused` | 注册的是 `127.0.0.1` 或 Docker 网桥 IP | 显式配置 `prefer-ip-address` + 内网 `hostname` |
| 主机关机后实例残留在注册表 | 未正常注销，且自我保护开启 | 正常 `systemctl stop`；或等租约过期（默认 90s） |
| 重启机器后服务没起来 | 只 `start` 没 `enable` | `systemctl enable <服务名>` |
| 本机 `curl 127.0.0.1:8000` 返回 200，但外网打不开 | 安全组未放行该端口（机器内部正常） | 查入方向规则；确认端口范围与源地址；从外部访问用 SSH 隧道 |

---

## 八、例外场景

| 场景 | 做法 |
| --- | --- |
| 本机开发，连云端 eureka | `--eureka.client.service-url.defaultZone=http://127.0.0.1:8000/eureka/` + SSH 隧道 |
| 集群跨地域（华东 + 华北） | 内网不通，需 CEN 打通；或用公网 IP + 安全组白名单限制源 IP |
| eureka 多节点集群 | 节点间用内网 IP，`defaultZone` 逗号分隔多个地址；`enable-self-preservation` 改 `true` |

```yaml
# eureka 集群示例
eureka:
  client:
    service-url:
      defaultZone: http://172.16.0.10:8000/eureka/,http://172.16.0.11:8000/eureka/
```

---

## 九、相关文档

| 文档 | 内容 |
| --- | --- |
| [microservice-network.md](./microservice-network.md) | 内网 IP / VPC / CEN / 安全组原理与选型依据 |
| [nat.md](./nat.md) | NAT 原理：公网 IP 为何不在网卡上 |
| [eureka-server.service](./eureka-server.service) | systemd unit 模板与 `exec` 写法说明 |
| [readme.md](./readme.md) | Linux 常用命令：端口查看、JDK 路径、systemctl 用法 |
| [aliyun-ecs.md](./aliyun-ecs.md) | 创建 ECS 实例时的镜像、规格、存储选择 |
