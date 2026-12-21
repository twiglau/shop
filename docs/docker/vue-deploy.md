# 后台管理（Vue）部署

用 Docker 跑 Node 容器，把 Vue 前端放在宿主机目录里，容器内执行安装与启动。

---

## 一、拉取镜像

```shell
docker pull node:alpine
# node      官方 Node.js 镜像（Docker Hub 的 node 仓库）
# alpine    tag，基于 Alpine Linux，体积只有 50MB 左右（官方 Debian 版约 900MB）
#           注意：Alpine 用 musl libc 而不是 glibc，且没有 bash，只有 sh
```

## 二、创建并启动容器

```shell
docker run -itd --name=management -v /home/share/nodejs:/home/nodejs -p 9000:9000 node:alpine
# -i  interactive  保持标准输入【stdin】打开
# -t  tty          分配一个伪终端，让容器像交互式终端一样工作
# -d  detach       后台运行，打印容器 ID 后把终端还给你
#                   -itd 连写：容器常驻。node:alpine 默认命令是 node（REPL），没有 tty 会立刻退出
# --name=management  给容器起名，后面 exec / stop / rm 都用这个名字，比容器 ID 稳定
# -v /home/share/nodejs:/home/nodejs
#                   目录挂载（bind mount）：宿主机目录 : 容器内目录
#                   前端代码放宿主机，容器里直接改；删容器数据不丢
# -p 9000:9000     端口映射：宿主机 9000 → 容器 9000
#                   默认绑定 0.0.0.0，即对外可访问
# node:alpine      镜像名；容器启动后跑默认命令 node
```

```shell
docker ps -a
# -a  --all  显示所有容器（含已退出/停止的）
#             不加 -a 只显示运行中的
# 重点看三列：
#   STATUS  是 Up 才算跑着，Exited 说明已退出
#   PORTS   显示映射结果，如 0.0.0.0:9000->9000/tcp
#   NAMES   容器名，对应 --name 参数
```

## 三、在宿主机准备前端产物

```shell
cd /home/share/nodejs/
# 进入宿主机挂载目录，也就是容器内的 /home/nodejs

unzip mangement.zip
# 注意文件名拼写：这里解压的是 mangement.zip，下一步却进 management 目录
# 确认压缩包内的顶层目录名到底叫什么，不一致会 cd 失败

rm -rf management.zip
# 删除压缩包，-r 递归 -f 强制不提示
```

## 四、进入容器安装并启动前端

```shell
docker exec -it management sh
# exec        在【运行中】的容器里启动一个新进程（不是 attach 到主进程，退出不影响容器）
# -i -t       同上：保持 stdin + 分配伪终端
# management  容器名
# sh          执行 sh。alpine 没有 bash，写 bash 会报 not found

ls
cd /home/nodejs/management
# 容器内路径 /home/nodejs 对应宿主机 /home/share/nodejs
# 所以这里看到的 management 目录就是宿主机 /home/share/nodejs/management
```

> 原文到此为止。继续跑起来还需要（原文未写）：
>
> ```shell
> npm install          # 安装依赖，产物在 node_modules
> npm run dev          # 或 npm run serve，看 package.json 的 scripts
> ```
>
> `npm run dev` 会占住当前终端，此时 `exit` 退出后进程会被杀掉，需要用 `nohup ... &` 或按下面「注意点⑥」的方式作为容器主进程运行。

---

## docker 参数速查

| 参数 | 全称 | 作用 |
| --- | --- | --- |
| `-i` | `--interactive` | 保持标准输入打开，容器不会立即关闭输入流 |
| `-t` | `--tty` | 分配伪终端，让容器表现成交互式终端 |
| `-d` | `--detach` | 后台运行，终端立即返回 |
| `--name` | `--name` | 指定容器名，替代随机名 |
| `-v` | `--volume` | 挂载。`宿主机路径:容器路径`，也支持命名卷 `卷名:容器路径` |
| `-p` | `--publish` | 端口映射。`宿主机端口:容器端口`，前面可加 IP 限定来源 |
| `-e` | `--env` | 传环境变量，如 `-e NODE_ENV=production` |
| `--rm` | `--rm` | 容器退出后自动删除，适合一次性命令 |
| `--restart` | `--restart` | 重启策略，如 `always`、`on-failure` |
| `-a` | `--all`（`docker ps`） | 列出所有容器，含已停止的 |
| `exec` | `docker exec` | 在运行中的容器内执行命令 |
| `-it` | `-i -t` 连写 | 进入交互式 shell 的标准写法 |

---

## 注意点

**① 宿主机目录要先建好，否则是 root 权限**

`-v /home/share/nodejs:/home/nodejs` 中，宿主机目录不存在时 Docker 会自动创建，但属主是 `root`，普通用户后续解压/写文件会 `Permission denied`。建议先手动建好并赋权：

```shell
mkdir -p /home/share/nodejs
chown -R $(id -u):$(id -g) /home/share/nodejs
```

**② 9000 端口可能已被占用**

本项目的 `shop-user-provider` 默认使用 8080。如果两者在同一台机器且端口冲突，容器会启动失败（`port is already allocated`）。改映射即可：

```shell
-p 9001:9000     # 宿主机 9001 → 容器 9000
```

**③ 应用必须监听 `0.0.0.0`**

`-p` 只能把流量送到容器内**对外监听**的端口。如果前端 dev server 配成 `host: '127.0.0.1'`，宿主机照样访问不到，需要在 `vite.config.js` / `vue.config.js` 里改成 `0.0.0.0` 或 `host: true`。

**④ `node:alpine` 是浮动 tag，版本会变**

不写小版本号，拉到的永远是最新 Node。老项目用 `node-sass` 这类原生模块时，新版本 Node 编译大概率失败（`gyp ERR!`）。建议锁版本：

```shell
docker pull node:14-alpine     # 或 16-alpine，按项目实际要求
```

**⑤ Alpine 没有 bash**

容器内 `sh` 是 BusyBox 的实现。`#!/bin/bash` 的脚本、`source`、`[[ ]]` 等语法在 Alpine 里都可能失败。确实需要就换 `node:14-slim`（Debian 系）或 `apk add bash`。

**⑥ 容器重启后前端进程不会自动恢复**

和 `docker/readme.md` 里跑 jar 的问题一样：`docker restart` 只会重跑容器的启动命令（这里是 `node`），手动 `nohup` 起的 dev server 不会回来。根治办法是让进程作为容器主进程：

```shell
docker run -d --name=management \
  -v /home/share/nodejs:/home/nodejs \
  -p 9000:9000 -w /home/nodejs/management \
  node:alpine sh -c "npm install && npm run dev"
```

`-w` 指定工作目录，`sh -c "..."` 让 shell 成为 PID 1，进程退出容器即退出，日志也能用 `docker logs management` 看到。

**⑦ 生产环境不要用 `npm run dev`**

dev server 只适合开发：会占用较多内存、不做压缩、有热更新开销，且默认暴露源码。上线应先 `npm run build` 产出 `dist/`，再交给 nginx 托管：

```nginx
location / {
    root /usr/share/nginx/html;
    try_files $uri $uri/ /index.html;   # 前端路由刷新不 404 的关键
}
```

**⑧ `node_modules` 被宿主机目录覆盖**

如果宿主机 `/home/share/nodejs/management` 里也有 `node_modules`（比如从别人机器拷来的），容器会用宿主机的，可能和容器内 Node 版本不匹配。清理后重装：

```shell
rm -rf /home/share/nodejs/management/node_modules
```

或者在容器内装完后不要在宿主机上动它。
