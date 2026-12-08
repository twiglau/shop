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