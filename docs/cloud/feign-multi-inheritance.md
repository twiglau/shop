# Feign 多接口继承

`@FeignClient` 接口默认只允许有**一个**父接口。想要"一个客户端同时具备 SKU 和 SPU 两组能力"时，直接写成：

```java
@FeignClient(name = "shop-product-provider", contextId = "productClient")
public interface ProductClient extends SKUClient, SPUClient {
}
```

启动就会失败：

```
IllegalStateException: Only single inheritance supported: ProductClient
```

本文说明原因、三种解法、本项目采用的实现以及使用时的注意事项。

---

## 一、限制从哪来

报错来自 Feign 自身，不是 Spring Cloud：

```text
feign.Contract$BaseContract#parseAndValidateMetadata(Class)
```

它解析客户端接口时会检查父接口数量，超过一个直接抛异常。`SpringMvcContract` 继承了这个方法，所以只要用 `@FeignClient` 就绕不开。

设计初衷：类级别的 `@RequestMapping` 前缀、方法重名、配置继承在多父接口场景下会产生歧义，Feign 索性禁止。

---

## 二、三种解法对比

| 方案 | 做法 | 优点 | 缺点 |
| --- | --- | --- | --- |
| ① 自定义 Contract | 重写解析逻辑，跳过单继承检查 | 保留"一个接口全能力"的调用体验 | 改框架默认行为，全局生效 |
| ② 门面组合 | 一个 `@Component` 持有两个客户端 | 零框架改动，业务不直接依赖 Feign | 多一层转发；组合类需放在消费方 |
| ③ 方法平铺 | 不继承，把方法声明复制到一个接口 | 最简单直接 | 路径声明重复多份，容易漂移 |

本项目实际采用 **① + ③ 混用**（多继承 + 内联），方案②（门面）保留在第四章作为对比思路。

---

## 三、方案①：自定义 Contract（本项目实现）

### 3.1 两个类

**`common/config/HierarchicalContract.java`** —— 继承 `SpringMvcContract`，重写两处：

```java
public class HierarchicalContract extends SpringMvcContract {

    // ① 绕过单继承检查：直接遍历所有方法（含父接口的）
    @Override
    public List<MethodMetadata> parseAndValidateMetadata(Class<?> targetType) {
        checkState(targetType.getTypeParameters().length == 0,
                "Parameterized types unsupported: %s", targetType.getSimpleName());

        final Map<String, MethodMetadata> result = new LinkedHashMap<>();
        for (final Method method : targetType.getMethods()) {
            if (method.getDeclaringClass() == Object.class
                    || (method.getModifiers() & Modifier.STATIC) != 0
                    || Util.isDefault(method)) {
                continue;
            }
            final MethodMetadata metadata = this.parseAndValidateMetadata(targetType, method);
            checkState(!result.containsKey(metadata.configKey()),
                    "Overrides unsupported: %s", metadata.configKey());
            result.put(metadata.configKey(), metadata);
        }
        return new ArrayList<>(result.values());
    }

    // ② 沿继承链向上找类级 @RequestMapping，拼到方法路径前
    @Override
    public MethodMetadata parseAndValidateMetadata(Class<?> targetType, Method method) {
        MethodMetadata md = super.parseAndValidateMetadata(targetType, method);
        LinkedList<Class<?>> hierarchy = new LinkedList<>();
        hierarchy.add(targetType);
        findClass(targetType, method.getDeclaringClass(), hierarchy);
        hierarchy.stream()
                 .map(this::processPathValue)
                 .filter(Optional::isPresent)
                 .map(Optional::get)
                 .findFirst()
                 .ifPresent(path -> md.template().insert(0, path));
        return md;
    }

    // 类级注解交给上面的方法统一处理，这里跳过父类逻辑
    @Override
    protected void processAnnotationOnClass(MethodMetadata data, Class<?> clz) {
        // skip
    }
}
```

关键点：`targetType.getMethods()` 返回的是**包括所有父接口**的方法，因此只要不走父类的"单继承校验"，多继承自然就能被解析。

**`common/config/FeignContractConfig.java`** —— 注册它替换默认实现：

```java
@Configuration
public class FeignContractConfig {

    @Bean
    public Contract feignContract() {
        return new HierarchicalContract();
    }
}
```

替换原理：每个 Feign 客户端子上下文里的 `Contract` Bean 带 `@ConditionalOnMissingBean`，且默认会向父上下文查找，所以父容器注册一个 `Contract` 就能整体生效。

### 3.2 客户端定义

客户端接口放在 `common/feign` 下。本项目采用 **① + ③ 混用**：

- **SKU / SPU** 两组方法多、职责清晰，抽成父接口继承
- **平台属性 / 商品分类** 只有 4 + 3 个方法，直接内联在 `ProductClient` 里，不再单独建客户端

```java
@FeignClient(name = "shop-product-provider", contextId = "skuClient")
public interface SKUClient { /* 8 个 SKU 相关方法 */ }

@FeignClient(name = "shop-product-provider", contextId = "spuClient")
public interface SPUClient { /* 6 个 SPU 相关方法 */ }

@FeignClient(name = "shop-product-provider", contextId = "productClient")
public interface ProductClient extends SKUClient, SPUClient {

    // 平台属性：直接内联，对应 ProductAttrInfoController
    @GetMapping("/shop/product/attrInfoListWithCatalog3Id")
    List<BaseAttrInfo> getAttrByCatalog3Id(@RequestParam("catalog3Id") Integer catalog3Id);

    @PostMapping("/shop/product/saveAttrInfo")
    String saveAttrInfo(@RequestBody BaseAttrInfo baseAttrInfo);

    @PostMapping("/shop/product/getAttrValueListWithAttrId")
    List<BaseAttrValue> getAttrValueList(@RequestParam("attrId") Integer attrId);

    @PostMapping("/shop/product/getAttrByValueIds")
    List<BaseAttrInfo> getAttrByValueIds(@RequestBody List<Integer> valueIds);

    // 商品分类：直接内联，对应 ProductCategoryController（服务端都是 POST）
    @PostMapping("/shop/product/getCatalog1")
    List<BaseCatalog1> getCatalog1();

    @PostMapping("/shop/product/getCatalog2WithCat1Id")
    List<BaseCatalog2> getCatalog2WithCat1Id(@RequestParam("catalog1Id") Integer catalog1Id);

    @PostMapping("/shop/product/getCatalog3WithCat2Id")
    List<BaseCatalog3> getCatalog3WithCat2Id(@RequestParam("catalog2Id") Integer catalog2Id);
}
```

调用方只注一个：

```java
@Autowired
private ProductClient productClient;

productClient.findPriceBySkuId(1L);        // 来自 SKUClient
productClient.productInfoList(6);          // 来自 SPUClient
productClient.getAttrByCatalog3Id(6);      // 内联：平台属性
productClient.getCatalog1();               // 内联：商品分类
```

> 内联方法与父接口之间不能有"同名同路径"，否则解析时报 `Overrides unsupported`。
> 当前四组接口路径互不重叠，实测可正常聚合。



---

## 四、方案②：门面组合

```java
@Component
public class ProductFacade {

    private final SKUClient skuClient;
    private final SPUClient spuClient;

    public ProductFacade(@Qualifier("skuClientFeignClient") SKUClient skuClient,
                         @Qualifier("spuClientFeignClient") SPUClient spuClient) {
        this.skuClient = skuClient;
        this.spuClient = spuClient;
    }

    public BigDecimal getPrice(Long skuId) {
        return skuClient.findPriceBySkuId(skuId);
    }

    public boolean isSkuAvailable(Long skuId) {
        Map<Long, Boolean> stock = skuClient.getSkuStock(Collections.singletonList(skuId));
        return Boolean.TRUE.equals(stock.get(skuId));
    }

    public boolean lockStock(List<OrderItem> items) {
        ResponseData<Order> resp = skuClient.orderLockStock(items);
        return resp != null && Integer.valueOf(200).equals(resp.getCode());
    }
}
```

两个细节：

1. **必须放在消费方模块**（如 `shop-user-consumer`）。门面依赖 Feign Bean，而 provider 虽扫描 `org.twiglau.shop` 却没开 `@EnableFeignClients`，放 common 会让 provider 启动失败。
2. **按 Bean 别名注入**。`ProductClient` 继承了 `SKUClient`，按类型注入会出现两个候选：

   ```text
   NoUniqueBeanDefinitionException: more than one 'primary' bean found among candidates:
   [ProductClient, SKUClient]
   ```

   Feign 客户端的注册规则：

   | 项 | 实际值 |
   | --- | --- |
   | Bean 名 | 接口全限定名，如 `org.twiglau.shop.common.feign.SKUClient` |
   | Bean 别名 | `contextId + "FeignClient"`，如 `skuClientFeignClient` |

   所以 `@Qualifier` 要写别名。

---

## 五、配置前提

**① Feign 扫描范围**

```java
@SpringBootApplication(scanBasePackages = "org.twiglau.shop")
@EnableFeignClients(basePackages = "org.twiglau.shop.common.feign")
```

`basePackages` 让 Feign 扫到 common 里的接口；`scanBasePackages` 让 Spring 扫到 common 里的 `FeignContractConfig`。**缺了后者，自定义 Contract 不生效，多继承依然报错。**

**② 同一服务多个客户端必须写 contextId**

```java
@FeignClient(name = "shop-product-provider", contextId = "skuClient")
```

否则两个客户端的 `FeignClientSpecification` Bean 重名：

```text
BeanDefinitionOverrideException: Invalid bean definition with name
'shop-product-provider.FeignClientSpecification'
```

---

## 六、注意事项

| 注意点 | 说明 |
| --- | --- |
| Contract 是全局的 | 应用扫到 `common.config` 后，**所有** Feign 客户端都用 `HierarchicalContract`。它继承 `SpringMvcContract`，行为一致，只是多了多继承能力 |
| 父接口不要写类级 `@RequestMapping` | Spring 官方不推荐。写了会被当前缀拼到所有方法上，容易路径重复 |
| 方法不能重名 | 两个父接口里同名同路径的方法会触发 `Overrides unsupported: xxx` |
| 别名规则可能变 | `@Qualifier("xxxFeignClient")` 依赖 Spring Cloud 的实现细节，升级大版本时可能失效，报错明确（`NoSuchBeanDefinition`），改值即可 |
| 只适合单服务聚合 | 多继承只能聚合**同一个服务名**的接口。要聚合不同服务，用门面 |

---

## 七、验证技巧：不启 eureka 也能测 Feign

`SimpleDiscoveryClient` 可以把服务名直接指到本地端口：

```java
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.client.simple.instances.shop-product-provider[0].uri=http://127.0.0.1:8082"
})
```

`[0]` 是实例下标，可配多个。这样集成测试无需启动注册中心，能真实发出 HTTP 请求，从而验证**路径、HTTP 方法、参数绑定**是否正确（写错会得到 404/405，而不是等到上线才发现）。

本项目用它验证过：

```text
SKU 侧 findPriceBySkuId(1) = 2499.0
SPU 侧 productInfoList(6) 返回 2 条
```

---

## 八、该选哪个

| 场景 | 建议 |
| --- | --- |
| 学习 Feign 扩展点、想理解 Contract 机制 | 方案①，本项目已实现 |
| 团队规范要求"业务不直接依赖 Feign" | 方案②，门面零魔改、易维护 |
| 只有一两个方法、临时用 | 方案③，平铺最简单 |
| 需要聚合**多个不同服务** | 用门面，多继承不适用 |

现实项目里方案②更常见——多继承本质是在对抗框架约束，一旦接口设计变化（方法重名、路径前缀）就容易踩坑；而门面把所有"不一致"都收敛在一个类里。

---

## 九、相关文档

| 文档 | 内容 |
| --- | --- |
| [eureka.md](./eureka.md) | 注册中心与服务发现 |
| [../linux/microservice-deploy.md](../linux/microservice-deploy.md) | 多机部署与 defaultZone 选型 |
| [../mybatis/foreach.md](../mybatis/foreach.md) | MyBatis 动态 SQL |
