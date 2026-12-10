# Docker 使用

## 创建mysql容器

```shell
docker pull mysql:5.7.31

# -i interactive (保持标准输入【stdin】打开，容器不立即关闭输入流)
# -t tty (分配一个伪终端，让容器像交互式终端一样工作)
# -d --detach (后台运行容器，打印容器ID后，把终端还给你)
# 启动mysql, 通过-e 指定 root 用户密码，
docker run -itd --name=mysql-5.7.31 -p 3307:3306 -e MYSQL_ROOT_PASSWORD=123456 mysql:5.7.31

# 关闭防火墙
systemctl stop firewalld.service
```

## docker中运行jar包

```shell
# 1. 拉取 Java 8 镜像（基于 Debian，自带 JDK，约 600MB）
docker pull java:8

# 2. 创建并后台启动容器
#    -i 保持标准输入打开；-t 分配伪终端；-d 后台运行（三者连写 -itd）
#    --name=eureka-server  给容器起名，后面 exec/stop/restart 都用它
#    -p 8000:8000          端口映射：宿主机 8000 → 容器 8000
#    -v /home/share/jdk/project:/home/project
#                          目录挂载：宿主机目录映射进容器，jar 和日志都放这，删容器数据不丢
#    java:8                镜像名；容器启动后默认跑 /bin/bash 常驻，所以需要 exec 进去手动启动
docker run -itd --name=eureka-server -p 8000:8000 -v /home/share/jdk/project:/home/project java:8

# 3. 进入容器（用容器名比 ID 稳，ID 每次重建都会变）
docker exec -it eureka-server /bin/bash

# 4. 进入挂载目录，确认 jar 已在宿主机放好
cd /home/project/
ls
# eureka-server-0.0.1-SNAPSHOT.jar

# 5. 后台启动 jar
#    nohup  忽略挂断信号，exit 退出后进程不被杀
#    >>     追加写日志（> 是覆盖）
#    2>&1   把 stderr 也重定向进同一文件
#    目录已挂载，所以宿主机 /home/share/jdk/project/eureka-server.log 能直接看
nohup java -jar eureka-server-0.0.1-SNAPSHOT.jar >> eureka-server.log 2>&1

# 6. 退出容器（只退出这个 bash，容器本身仍在后台运行）
exit

# 7. 查看容器状态，STATUS 显示 Up 才算跑着
docker ps -a
```

### 注意点

**① 容器重启后 jar 不会自动起来**

`docker restart eureka-server` 只会重跑容器的启动命令（`/bin/bash`），`nohup` 起的 java 进程不会恢复，需要再 `exec` 进去手动启动一次。容器一重启服务就没了。

根治办法：让 java 直接作为容器主进程，不用进容器

```shell
docker run -d --name=eureka-server -p 8000:8000 \
  -v /home/share/jdk/project:/home/project \
  java:8 java -jar /home/project/eureka-server-0.0.1-SNAPSHOT.jar
```

这样 java 是 PID 1，容器停/启会自动带起，也不用 `docker exec`。

**② `docker logs` 看不到日志**

因为重定向到文件了，`docker logs eureka-server` 会是空的。看日志要去宿主机 `/home/share/jdk/project/eureka-server.log`，或者：

```shell
docker exec eureka-server tail -f /home/project/eureka-server.log
```

**③ `java:8` 镜像已停更**

Docker 官方的 `java` / `openjdk` 镜像 2022 年起陆续废弃，不再出补丁。学习够用，正式部署建议换 `eclipse-temurin:8-jre`（体积更小、仍在维护），把镜像名换掉即可。