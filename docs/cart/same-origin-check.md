# 购物车写接口同源校验规则

> 适用范围：`shop-product-cart-web`（9005）下所有 `/shop/cart/**` 的非只读请求。
> 实现位置：`shop-product-cart-web/src/main/java/org/twiglau/shop/productcartweb/interceptor/SameOriginInterceptor.java`，注册在 `config/InterceptorConfig.java` 中（位于 `CartInterceptor` 之前）。
> 配套约束：Cookie `user-key` 已带 `HttpOnly; SameSite=Lax`（`COOKIE_SECURE=true` 时追加 `Secure`）；有副作用的接口一律 `POST`。

---

## 1. 目的

浏览器在跨站发起写请求时**不会**受同源策略阻止，且会自动带上目标站的 Cookie。为防 CSRF，本模块在服务端再加一层**同源校验**：

- 浏览器正常页面发起的同源 POST，会自带 `Origin`（或 `Referer`），其地址与当前请求 `Host` 一致 → 放行；
- 跨站页面伪造的表单 / fetch 请求，`Origin` 一定是恶意站点地址，或带 `Sec-Fetch-Site: cross-site` → 拒绝 403。

它是 `SameSite=Lax` 之后的第二道防线，不依赖 session、不需要服务端存 token，对所有写接口统一生效。

---

## 2. 判定规则总览

```mermaid
flowchart TD
    A["请求进入 /shop/cart/**"] --> B{"方法是 GET / HEAD / OPTIONS？"}
    B -- "是" --> P1["放行（不校验来源）"]
    B -- "否" --> C{"URI 以 /getCheckedCartItems 结尾？"}
    C -- "是" --> P2["放行（Feign 内部调用）"]
    C -- "否" --> D{"Sec-Fetch-Site 为 cross-site？"}
    D -- "是" --> R1["拒绝 403"]
    D -- "否" --> E{"取 Origin，缺失取 Referer；两者都缺失或为 null？"}
    E -- "是" --> R2["拒绝 403"]
    E -- "否" --> F{"来源 authority == 请求 Host？"}
    F -- "否" --> R3["拒绝 403"]
    F -- "是" --> P3["放行，进入 CartInterceptor 解析身份"]
```

| 序号 | 检查项 | 通过条件 | 不通过 |
| --- | --- | --- | --- |
| R1 | 请求方法 | `GET` / `HEAD` / `OPTIONS` 直接放行（无副作用，不校验） | 继续下一步 |
| R2 | Feign 例外 | URI 以 `/getCheckedCartItems` 结尾，直接放行 | 继续下一步 |
| R3 | `Sec-Fetch-Site` | 不存在，或值不是 `cross-site` | 403 |
| R4 | 来源头 | `Origin` 非空，或缺失时 `Referer` 非空，且不为字面量 `null`、可被 `URI.create` 解析出 authority | 403 |
| R5 | 同源比较 | 来源的 `authority` 与请求 `Host` 头忽略大小写相等 | 403 |

---

## 3. 字段与概念

| 名称 | 示例 | 说明 |
| --- | --- | --- |
| `Origin` | `http://127.0.0.1:8081` | 浏览器自动添加，仅 `scheme://host[:port]`，无路径。页面 JS 无法伪造。表单 POST 和 `fetch`/XHR 都会带 |
| `Referer` | `http://127.0.0.1:8081/shop/cart/index` | 完整页面地址；`Origin` 缺失时的回退来源。页面设置 `Referrer-Policy: no-referrer` 时可能被剥离 |
| `Host` | `127.0.0.1:8081` | 浏览器请求的目标主机端口；经网关且开启 `PreserveHostHeader` 后，转发到 9005 的 `Host` 仍保持网关地址 |
| `Sec-Fetch-Site` | `same-origin` / `same-site` / `cross-site` / `none` | 现代浏览器自动附加的请求元数据；为 `cross-site` 时直接判定跨站 |
| authority | `127.0.0.1:8081` | URL 中 `host[:port]` 部分，通过 `URI.create(source).getAuthority()` 获取 |

**边界处理约定**：

- `Origin: null`（沙箱 iframe、`file://`、部分重定向）视为非法来源，拒绝；
- `Host` 头为空、`authority` 为空、`URI.create` 抛 `IllegalArgumentException` → 均拒绝；
- 比较忽略大小写（域名不区分大小写），端口按字符串严格比较；
- 当前**不比较 scheme**（http / https 均可用），本地 HTTP 与线上 HTTPS 共用一套规则。

---

## 4. 为什么网关与直连都能通过

```text
浏览器地址栏: http://127.0.0.1:8081          Origin: http://127.0.0.1:8081
        │
        ▼
网关 8081（PreserveHostHeader 透传 Host）  转发到 9005 时 Host: 127.0.0.1:8081
        │                                    authority 127.0.0.1:8081 == Host 127.0.0.1:8081 ✓
        ▼
cart-web 9005  SameOriginInterceptor 放行 → CartInterceptor 解析身份

直连 9005: Origin: http://127.0.0.1:9005，Host: 127.0.0.1:9005 ✓
```

- 网关若不透传 Host，9005 收到的 `Host` 是内部实例地址（如 `192.168.1.3:9005`），与浏览器 `Origin` 不一致，所有写请求都会 403；因此网关必须保留 `default-filters: [PreserveHostHeader]`。
- `/getCheckedCartItems` 是订单模块通过 Feign 调用的服务间请求，**没有浏览器来源头**，按 R2 例外放行；该接口只读购物车、不改数据，无 CSRF 风险。

---

## 5. 各场景结果对照

| 场景 | 请求特征 | 结果 |
| --- | --- | --- |
| 同源表单 POST（加购、勾选、删除） | `Origin`、`Referer` 均为当前站点 | 放行 |
| 同源 AJAX（`$.post` 改数量） | 同源 `Origin` | 放行 |
| 仅带同源 `Referer`（无 Origin） | `Referer` 的 authority 与 Host 一致 | 放行 |
| 跨站表单 POST / 跨站 fetch | `Origin: http://evil.example.com`，`Sec-Fetch-Site: cross-site` | 403 |
| 跨站 GET（`<img>`、`<a>`） | 方法为 GET | 拦截器放行，但写接口只接受 POST，返回 405 |
| 页面 GET 访问、刷新 | GET，无来源头 | 放行 |
| curl / Postman 调写接口 | 默认无来源头 | 403；测试时需手动加 `-H 'Origin: http://127.0.0.1:8081'` 或同源 `Referer` |
| Feign 调 `/getCheckedCartItems` | 无来源头 | 放行（R2 例外） |
| `Origin: null`（沙箱 iframe / `file://`） | 来源为 `null` | 403 |
| 页面设置 `Referrer-Policy: no-referrer` 且浏览器未发 `Origin` | 两者缺失 | 403 |

---

## 6. 响应规范

校验失败统一返回 HTTP **403**，按请求类型区分响应体：

| 请求 | Content-Type | 响应体 |
| --- | --- | --- |
| `/shop/cart/changeNumberAjax`（AJAX） | `application/json` | `{"message":"非法请求来源"}`，前端 `$.post` 的 `.fail` 读取 `responseJSON.message` 弹 toast |
| 其他写接口（表单 POST） | `text/plain` | `非法请求来源，请从购物车页面操作` |

同时会打印一条 WARN 日志，包含 `method / uri / origin / referer / host / secFetchSite`，便于排查：

```text
拒绝非同源写请求: method=POST, uri=/shop/cart/checkCartItem, origin=http://evil.example.com, referer=null, host=127.0.0.1:8081, secFetchSite=cross-site
```

---

## 7. 与前端及路由的配合

- **写接口全部 POST**（`ProductCartController`）：`/addToCart`、`/checkCartItem`、`/changeNumber`、`/changeNumberAjax`、`/deleteCartItem` 均为 `@PostMapping`；`/getCheckedCartItems` 为 Feign 专用 `@PostMapping`。
- **购物车页 JS**（`templates/index.html`）：
  - 勾选、删除通过 `postCart(url, params)` 动态构造隐藏表单并 `submit()`；
  - 数量步进器通过 `$.post("/shop/cart/changeNumberAjax", ..., "json")` 调用；
  - 不再使用 `window.location.href` 或 `$.getJSON` 调写接口。
- **详情页加购**仍是原生 `<form method="post" action="${baseUrl}/shop/cart/addToCart">`，浏览器会自动带同源 `Origin`/`Referer`。
- **拦截器顺序**（`InterceptorConfig`）：先 `SameOriginInterceptor`，再 `CartInterceptor`；非法写请求在解析身份、生成 `user-key` 之前就返回 403。

---

## 8. 验证命令

```bash
BASE=http://127.0.0.1:9005
ORIGIN="Origin: http://127.0.0.1:9005"

# 1) GET 访问写接口 → 405
curl -s -o /dev/null -w "GET -> %{http_code}\n" -H 'userId: 99' \
  "$BASE/shop/cart/checkCartItem?skuId=1&check=0"

# 2) POST 无来源头 → 403 纯文本
curl -s -w ' | %{http_code}\n' -H 'userId: 99' -X POST -d 'skuId=1&check=0' \
  "$BASE/shop/cart/checkCartItem"

# 3) POST 跨源 → 403；AJAX 接口返回 JSON
curl -s -w ' | %{http_code}\n' -H 'userId: 99' -H 'Origin: http://evil.example.com' \
  -X POST -d 'skuId=1&number=2' "$BASE/shop/cart/changeNumberAjax"

# 4) Sec-Fetch-Site: cross-site → 403（即使 Origin 同源也拒绝）
curl -s -w ' | %{http_code}\n' -H 'userId: 99' -H "$ORIGIN" \
  -H 'Sec-Fetch-Site: cross-site' -X POST -d 'skuId=1&check=0' \
  "$BASE/shop/cart/checkCartItem"

# 5) 同源 Origin → 正常
curl -s -o /dev/null -w "addToCart -> %{http_code} %{redirect_url}\n" \
  -H 'userId: 99' -H "$ORIGIN" -X POST -d 'skuId=1&num=1' \
  "$BASE/shop/cart/addToCart"

# 6) Feign 结算接口无 Origin → 200
curl -s -w '\n%{http_code}\n' -X POST -H 'Content-Type: application/json' \
  -d '{"userId":"99"}' "$BASE/shop/cart/getCheckedCartItems"
```

经网关验证时把 `BASE` 换成 `http://127.0.0.1:8081`、`ORIGIN` 换成 `Origin: http://127.0.0.1:8081`；用 `http://127.0.0.1:9005` 作为 `Origin` 经网关调用应返回 403（Host 不匹配）。

---

## 9. 边界与演进

| 项 | 现状 | 说明 / 后续方向 |
| --- | --- | --- |
| scheme 比较 | 只比较 `authority`（host:port） | 如需更严可同时比较 scheme |
| 非浏览器客户端 | 一律 403，需手动带同源 `Origin`/`Referer` | 第三方开放接入时应改用带签名的 API 凭证，而不是放宽来源校验 |
| 同站子域 | `Origin` 与 `Host` 不同即拒绝 | 子域共享购物车时需改为白名单子域，或改用 CSRF token |
| XSS | 同源校验防不住（脚本本就在同源内） | 需要输出转义、CSP 等手段 |
| 与 CSRF token 对比 | 无状态、零页面改造、统一生效 | 拆子域或对安全性要求更高时，再引入服务端 token + 表单隐藏字段/请求头校验 |
| 反向代理 | 依赖 `PreserveHostHeader` 保持 `Host` 为外部访问地址 | 新增代理/网关层时需确认 Host 透传配置 |

---

## 10. 相关代码索引

| 文件 | 作用 |
| --- | --- |
| `shop-product-cart-web/.../interceptor/SameOriginInterceptor.java` | 同源判定与 403 响应 |
| `shop-product-cart-web/.../config/InterceptorConfig.java` | 注册顺序：同源校验 → 身份解析 |
| `shop-product-cart-web/.../controller/ProductCartController.java` | 写接口 `@PostMapping` |
| `shop-product-cart-web/src/main/resources/templates/index.html` | `postCart` 表单 POST、`$.post` 改数量 |
| `shop-gateway/src/main/resources/application.yml` | `default-filters: [PreserveHostHeader]` |
| `docs/cart/README.md` §6.1 | 接口清单与同源校验摘要 |
