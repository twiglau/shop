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