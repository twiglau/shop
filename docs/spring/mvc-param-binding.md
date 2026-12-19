# Spring MVC 参数绑定全解

> Controller 方法参数到底加不加注解？`@RequestParam` / `@RequestBody` / `@PathVariable` / 无注解 各自什么时候用？

---

## 1. 核心对照表

| 场景 | 注解 | 参数类型 | 数据来源 | URL / 请求体形态 |
|------|------|---------|---------|-----------------|
| **GET 查询条件（POJO）** | **无注解**（隐式 `@ModelAttribute`） | 普通 Java Bean | query string | `?keyword=iPhone&currentPage=1&valueIds=252&valueIds=247` |
| GET 单参数 | `@RequestParam` | String / int / Long / List | query string | `?keyword=iPhone` |
| POST JSON Body | `@RequestBody` | 对象 | request body（`application/json`） | `{"keyword":"iPhone","currentPage":1}` |
| RESTful 路径变量 | `@PathVariable` | String / Long | URL 路径段 | `/sku/1001` → `skuId = 1001` |
| Header 值 | `@RequestHeader` | String / String[] | HTTP Header | `X-Token: abc123` |
| Cookie 值 | `@CookieValue` | String | Cookie | `JSESSIONID=xxx` |

---

## 2. 最常用的 3 种

### ✅ 写法 1：GET + 无注解 + POJO（隐式 @ModelAttribute）

**shop-search-provider / shop-product-search-web 的 searchByParams 就是这种**。

```java
@GetMapping("/searchByParams")
public PageResult<SearchSkuInfo> searchByParams(ShopSearchQuery searchQuery) {
    // Spring 自动做这些事：
    //   keyword    → searchQuery.setKeyword("iPhone")
    //   currentPage → searchQuery.setCurrentPage(1)
    //   pageSize   → searchQuery.setPageSize(8)
    //   valueIds=252&valueIds=247 → searchQuery.setValueIds(["252", "247"])
    //   catalog3Id → searchQuery.setCatalog3Id(486)（继承自父类 SearchSkuInfo）
    return searchSkuInfoService.searchByParams(searchQuery);
}
```

URL：
```
GET /shop/product/searchByParams?keyword=iPhone&catalog3Id=486&currentPage=1&pageSize=8&valueIds=252&valueIds=247
```

**机制**：Spring MVC 看到参数是普通 Java Bean 且没有注解，自动按 `@ModelAttribute` 处理——遍历 query string 所有参数，按**字段名匹配**（setter 名），多值参数（同名 query 参数多次出现）自动收集成 `List`。

**配套加 Bean Validation**：
```java
// VO 上
public class ShopSearchQuery {
    @Size(max = 100)
    private String keyword;

    @Min(1) @Max(100)
    private Integer pageSize = 8;
}

// Controller 参数加 @Valid
@GetMapping("/searchByParams")
public PageResult<SearchSkuInfo> searchByParams(@Valid ShopSearchQuery searchQuery) { ... }
```

依赖：pom 必须有 `spring-boot-starter-validation`（Boot 2.2+ 从 starter-web 剥离，子模块通过 common 传递获得）。

---

### ✅ 写法 2：GET + @RequestParam + 单参数

不需要封装 POJO、参数很少时用：

```java
@GetMapping("/sku/byName")
public List<SkuInfo> searchByName(
        @RequestParam String keyword,
        @RequestParam(required = false, defaultValue = "1") int page) {
    // keyword 必填，page 选填默认 1
}
```

URL：
```
GET /sku/byName?keyword=iPhone&page=2
```

属性：

| 属性 | 含义 | 默认值 |
|------|------|--------|
| `required` | 参数是否必填 | `true` |
| `defaultValue` | 没传时的默认值 | 无 |
| `value` / `name` | 绑定的 query 参数名（字段名相同时可省略） | 字段名 |
| `value` + `List<String>` | 同名多值参数 → 自动收集成 List | — |

---

### ✅ 写法 3：POST + @RequestBody + JSON

前端提交 JSON 表单时用（`Content-Type: application/json`）：

```java
@PostMapping("/sku")
public SkuInfo createSku(@RequestBody @Valid SkuCreateRequest request) {
    // Spring 用 Jackson 把 JSON body 反序列化成 SkuCreateRequest
    return skuService.create(request);
}
```

Request body：
```json
{
  "skuName": "Apple iPhone 17 Pro",
  "price": 8999,
  "stock": 100,
  "catalog3Id": 486
}
```

和 `@RequestParam` 的关键区别：

| | @RequestParam | @RequestBody |
|---|---|---|
| HTTP 方法 | GET / POST / 任意 | **POST / PUT / PATCH**（要有 body） |
| Content-Type | 不限（query string 位置） | 必须 `application/json` |
| 数据位置 | URL query string **或** form body (`application/x-www-form-urlencoded`) | request body（JSON 原文） |
| 反序列化 | Spring MVC 自己按 setter 名绑 | Jackson ObjectMapper |

---

## 3. 完整示例（shop-search-provider 的实际代码）

### POJO（ShopSearchQuery）

```java
// GET /shop/product/searchByParams 用这个
// 参数自动从 query string 按字段名绑定
public class ShopSearchQuery extends SearchSkuInfo {
    @Size(max = 100)
    private String keyword;

    @Min(1) @Max(100)
    private Integer pageSize = 8;

    private List<String> valueIds;   // 多值参数自动收集
}
```

### Controller

```java
@Validated
@RestController
@RequestMapping("shop/product")
@RequiredArgsConstructor
public class SearchSkuInfoController {
    private final ISearchSkuInfoService searchSkuInfoService;

    // ✅ 正确：无注解 + POJO + @Valid
    @GetMapping("/searchByParams")
    public PageResult<SearchSkuInfo> searchByParams(@Valid ShopSearchQuery searchQuery) {
        return searchSkuInfoService.searchByParams(searchQuery);
    }

    // ❌ 错误 1：@RequestParam + POJO
    // Spring 会找名为 "shopSearchQuery" 的单个 query 参数，根本不存在 → 400
    @GetMapping("/searchByParams")
    public PageResult<SearchSkuInfo> wrong1(@RequestParam ShopSearchQuery searchQuery) { ... }

    // ❌ 错误 2：@RequestBody + POJO 放在 GET 上
    // GET 没有 body → 400；@RequestBody 也不会读 query string
    @GetMapping("/searchByParams")
    public PageResult<SearchSkuInfo> wrong2(@RequestBody ShopSearchQuery searchQuery) { ... }
}
```

---

## 4. @ModelAttribute 详解（无注解的真身）

当你写：
```java
public PageResult<SearchSkuInfo> searchByParams(ShopSearchQuery searchQuery) { ... }
```
Spring 实际在做的等价于：
```java
public PageResult<SearchSkuInfo> searchByParams(@ModelAttribute ShopSearchQuery searchQuery) { ... }
```

`@ModelAttribute` 的完整能力：

| 来源 | 说明 |
|------|------|
| URL query string | `?keyword=iPhone&page=1` |
| POST form body | `application/x-www-form-urlencoded` 表单数据 |
| 路径变量 | `/sku/{skuId}` 里的 `skuId` 也能绑定到 Bean 字段 |
| multipart file | 表单里的文件字段（`MultipartFile`）也能进 Bean |

**所以 `@ModelAttribute` （无注解）是 Spring MVC 里最通用、覆盖面最广的参数绑定机制**。只在需要区分 JSON body 时才换 `@RequestBody`。

---

## 5. 常见坑

| 现象 | 原因 | 正确做法 |
|------|------|---------|
| `@RequestParam ShopSearchQuery` → 400 找不到参数 | `@RequestParam` 只认单个参数名，不认 POJO | 改成无注解 + POJO |
| GET 方法加 `@RequestBody` → 400 或 500 | GET 没 body，@RequestBody 不会读 query string | GET 请求用无注解 / @RequestParam |
| `currentPage` 是 `int` 基本类型，没传时变 0 触发 `@Min(1)` | 基本类型默认值 0 会进入校验 | 改成 `Integer` 包装类（null 时 @Min 不触发） |
| `pageSize` 是 `int`，URL 不传时 Spring 绑默认值 0 | 基本类型没有 null，Spring 只能用默认值 | 改成 `Integer` + 字段声明 `= 8` 做默认 |
| Controller 参数加了 `@Valid` 但没引 validation starter | Boot 2.2+ validation 从 starter-web 剥离 | pom 加 `spring-boot-starter-validation` |
| `ConstraintViolationException` 直接返回 500 | Spring Boot 默认没这个异常的 handler | 加 `@RestControllerAdvice` 全局异常处理 |
| 多值参数写 `valueId=252&valueId=247`，POJO 字段叫 `valueIds` | 字段名不匹配 | Spring 按 setter 名匹配，query 参数名要和字段名一致；或用 `@RequestParam("valueId") List<String> valueIds` 手动映射 |
| `@PathVariable` 拼错变量名 | `/sku/{skuId}` 要写成 `@PathVariable Long skuId` | 参数名和 `{xxx}` 必须一致，或显式 `@PathVariable("skuId")` |

---

## 6. 决策树：选哪个？

```
Controller 方法参数用什么注解？
│
├── 想从 URL query string 读？
│   ├── 参数多（> 3 个）或有 List 多值？
│   │   └── 无注解 + POJO ✅（隐式 @ModelAttribute）
│   └── 参数少（1-2 个）？
│       └── @RequestParam ✅
│
├── 想从 URL 路径读？（/sku/{skuId}）
│   └── @PathVariable ✅
│
├── 想从 request body 读 JSON？
│   └── @RequestBody ✅
│
└── 想从 Header / Cookie 读？
    └── @RequestHeader / @CookieValue ✅
```

---

## 7. 一句话总结 shop-search-provider 的选择

```java
@GetMapping("/searchByParams")
public PageResult<SearchSkuInfo> searchByParams(@Valid ShopSearchQuery searchQuery) { ... }
```

- **@GetMapping** — 查询操作，用 GET（幂等、可缓存、可收藏、URL 参数天然可见）
- **无注解 + ShopSearchQuery** — 4 个字段（keyword / currentPage / pageSize / valueIds）全从 query string 按字段名绑定，多值参数自动收集成 List
- **@Valid** — 触发 Bean Validation（currentPage ≥ 1、pageSize 1-100、keyword ≤ 100 字）

shop-a 的 [ShopProductSearchController.list](file:///Users/feiya/Desktop/java-project/learning/shop-a/shop-product-search-web/src/main/java/com/xiaoma/controller/ShopProductSearchController.java#L38) 也是完全一样的写法——**无注解 + POJO**。
