# linux 常用命令


## 查看端口使用情况

```shell
lsof -i TCP:8000
# -t TCP,查看TCP连接
# -t UDP,查看UDP连接
# -n Numeric,数字形式显示端口 【不转换名称，直接显示数字】
# -l Listening,只看监听状态 【只看正在监听的端口】
# -p Process,显示对应进程信息【显示占用端口的进程】
ss -tunlp | grep 8000

# -s --silent, 静默模式，不显示进度条和错误信息
# -o /dev/null, --output, 把响应正文丢到空设备，不在屏幕上打印
# -w "..."  --write-out, 输出自定义信息，%{http_code}就是 HTTP 状态吗
curl -s -o /dev/null -w "%{http_code}\n" http://127.0.0.1:8000/  # 本机自测，应返回 200
```

## 查看包安装在哪里

```shell
which java
# /usr/java/jdk1.8/bin/java

# readlink 用户 获取文件或命令真实路径
# -f, Follow, 沿着路径解析软链接，输出最终绝对路径
readlink -f $(which java)
# /usr/java/jdk1.8/bin/java

echo $JAVA_HOME
# /usr/java/jdk1.8

java -version
```

## 使用systemctl 跑jar包

```shell
# 1. 上传到 /etc/systemd/system/
cp eureka-server.service /etc/systemd/system/

# 2. 重载并启动
systemctl daemon-reload
systemctl start eureka-server

# 3. 看状态和日志
systemctl status eureka-server
tail -f /home/demo/eureka-server-0.0.1-SNAPSHOT.log

# 4. 验证
curl -s -o /dev/null -w "%{http_code}\n" http://127.0.0.1:8000

# 5. 更新包，重启服务
systemctl stop eureka-server
systemctl restart eureka-server

# 6. 开机自启动
systemctl enable eureka-server
```

## 服务运行正常，但通过http://47.76.240.160:8000/ 访问不了，问题分析

### 查看端口号是否正常

```shell
# 查看监听地址
ss -lntp | grep 8000
# LISTEN 0  100  *:8000  users:(("java",pid=221215,fd=23))
# - 1. Recv-Q=0, 说明没有连接积压，Tomcat 在正常 accept,线程池也没被打满。
# - 2. Send-Q=100, 是backlog大小，正常值。
# - 3. *：8000 是 IPv6通配地址；Linux 默认 net.ipv6.bindv6only=0, 同一个socket同时接受 IPv4 和 IPv6 连接。监听范围没有问题。
```

### 本机防火墙检验

```shell
# 防火墙是否未关闭
systemctl is-active firewalld
# 如果防火墙未关闭，查看有没有 8000/tcp
firewall-cmd --list-ports
finewall-cmd --list-all | head -30

# 1. 如果firewalld 是 active, 但 --list-ports 里没有 8000:
firewall-cmd --add-port=8000/tcp --permanent
firewall-cmd --reload

# 2. 如果firewalld 是 inactive，查看 iptables:
iptables -L INPUT -n --line-numbers | head -20
```