# 代码推送（git@github.com:twiglau/shop.git）

git config http.proxy 对 SSH 地址完全无效（它只作用于HTTPS的remote）, 这是最常见的抗：
配置了本地代理，提交依然超时，因为 Git 把 SSH 交给系统 ssh 客户端处理，压根不读 http.proxy.

## SSH地址 + SSH 自身代理

- 新建或编辑 ~/.ssh/config

```text
Host github.com
     HostName github.com
     User git
     ProxyCommand /usr/bin/nc -X 5 -x 127.0.0.1:7897 %h %p
```

| 片段 | 含义 |
|------|-----|
| Host githb.com | 只对 github.com 生效，不影响内网 GitLab/Gitee |
| ProxyCommand | 让 ssh 通过指定程序建立 TCP 连接， 而不是直连 |
| nc -X 5 | -X 5 表示用 SOCKS5 协议 |
| -x 127.0.0.1:7897 | SOCKS5 代理地址 |
| %h %p | ssh 自动替换为目标主机和端口 |


## 验证：

```shell
ssh -T git@github.com
```

