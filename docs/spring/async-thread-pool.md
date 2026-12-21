# @Async 与线程池：Spring 长循环任务实践（Canal Consumer）

## 1. 适用场景

Service 层有一个 `while (running)` 长循环，需要在 Spring Boot 启动后异步执行，例如：

- Canal Consumer 持续 poll binlog 并同步 ES；
- MQ Consumer 持续拉取消息；
- 定时刷数据、长轮询、后台同步任务。

这类任务和普通 `@Async` 方法有一个关键区别：**它通常是一个长时间不返回的任务**，而不是“提交一次、很快执行完”的短任务。因此线程池参数、异常处理、优雅关闭都要按“长任务”来设计。

当前项目对应实现位于：

- `shop-sync-consumer/src/main/java/org/twiglau/shop/syncconsumer/ShopSyncConsumerApplication.java`
- `shop-sync-consumer/src/main/java/org/twiglau/shop/syncconsumer/config/ThreadPoolConfig.java`
- `shop-sync-consumer/src/main/java/org/twiglau/shop/syncconsumer/sync/CanalSkuSyncConsumer.java`

---

## 2. 先理解 @Async 到底做了什么

`@Async` 不是“自动 new Thread”的魔法，它本质上是 **Spring AOP 代理 + TaskExecutor 线程池**：

```text
调用方
  │  调用代理对象的方法
  ▼
Spring AOP 代理（CGLIB/JDK Proxy）
  │  AsyncExecutionInterceptor 拦截
  ▼
TaskExecutor.execute(() -> 执行原方法)
  │
  ▼
线程池中的线程执行原方法，调用方立即返回
```

由此可以推出 3 个重要结论：

1. **必须经过代理对象调用，`@Async` 才生效**；同类内部 `this.xxx()` 不经过代理，会同步执行。
2. **`@Async` 方法必须能被代理**：`private`、`final`、`static` 方法不能被代理。
3. **`@Async` 只负责“把任务交给线程池”**；线程池里的任务如果异常退出，线程池不会自动重新提交这个任务。

---

## 3. 两种写法对比

### 3.1 手动 `new Thread()`（对比用，不推荐生产长循环）

```java
@Component
public class CanalSkuSyncConsumer {

    private CanalConnector connector;
    private volatile boolean running = true;

    @PostConstruct
    public void start() {
        // 连接 Canal Server（可能阻塞 Spring Boot 启动）
        this.connector = CanalConnectors.newSingleConnector(...);
        connector.connect();
        connector.subscribe();

        // 手动起线程跑长循环
        Thread t = new Thread(this::pollLoop, "canal-sync-loop");
        t.setDaemon(true);
        t.start();
    }

    private void pollLoop() {
        while (running) {
            try {
                // poll binlog → 解析 → 同步 ES → ack
            } catch (Exception e) {
                log.error("Canal poll 循环异常", e);
                sleepQuietly(5000);
            }
        }
    }

    @PreDestroy
    public void stop() {
        running = false;
        connector.disconnect();
    }
}
```

问题：

- 线程完全脱离 Spring 管理，没有线程池监控、没有优雅关闭等待；
- `@PostConstruct` 中连接 Canal 会阻塞应用启动；
- 线程内异常如果没有 catch，线程静默退出，应用仍显示 Running，消费能力悄悄消失。

### 3.2 `@Async` + `ThreadPoolTaskExecutor`（当前项目采用）

#### ① 启动类开启异步

```java
@SpringBootApplication(scanBasePackages = "org.twiglau.shop")
@EnableDiscoveryClient
@EnableAsync   // 启用 @Async，让 pollLoopAsync 交给 ThreadPoolTaskExecutor 执行
public class ShopSyncConsumerApplication {
    public static void main(String[] args) {
        SpringApplication.run(ShopSyncConsumerApplication.class, args);
    }
}
```

#### ② 定义专用线程池

```java
@Configuration
public class ThreadPoolConfig {

    @Bean("canalExecutor")
    public ThreadPoolTaskExecutor canalExecutor() {
        ThreadPoolTaskExecutor exec = new ThreadPoolTaskExecutor();
        exec.setCorePoolSize(1);                  // 核心线程 1 个
        exec.setMaxPoolSize(1);                   // 最大也 1 个：禁止并发 poll
        exec.setQueueCapacity(100);
        exec.setThreadNamePrefix("canal-poll-");  // 日志线程名 canal-poll-1
        exec.setAllowCoreThreadTimeOut(false);    // 核心线程空闲不回收，常驻
        exec.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        exec.setWaitForTasksToCompleteOnShutdown(true);
        exec.setAwaitTerminationSeconds(30);
        // 不需要手动 exec.initialize()：ThreadPoolTaskExecutor 实现了 InitializingBean，
        // Spring 创建完 Bean 后会自动调用 afterPropertiesSet() → initialize()
        return exec;
    }
}
```

#### ③ Consumer 中使用 @Async

```java
@Component
public class CanalSkuSyncConsumer {

    @Lazy @Autowired
    private CanalSkuSyncConsumer self;   // 自注入代理对象，解决同类调用绕过 AOP

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        ensureIndex();                   // 确保 ES 索引及 IK mapping 存在

        // 连接 Canal（失败重试，最多 10 次 × 3 秒）
        this.connector = CanalConnectors.newSingleConnector(...);
        connector.connect();
        connector.subscribe();           // 不传 filter，使用 Canal Server 默认 filter.regex

        // ✅ 通过代理调用，@Async 才会生效
        self.pollLoopAsync();
    }

    @Async("canalExecutor")
    public void pollLoopAsync() {
        log.info("Canal @Async pollLoop 开始，线程={}", Thread.currentThread().getName());
        pollLoop();
    }

    private void pollLoop() {
        while (running) {
            try {
                // 拉取 binlog → 解析 → 批量 upsert/delete ES → ack/rollback
            } catch (Exception e) {
                log.error("Canal poll 循环异常", e);
                // 循环内必须捕获异常，不能让异常把整个任务结束掉
            }
        }
    }

    @PreDestroy
    public void stop() {
        running = false;
        if (connector != null) {
            connector.disconnect();
        }
    }
}
```

---

## 4. 当前实现逐段解释

### 4.1 为什么用 `ApplicationReadyEvent` 而不是 `@PostConstruct`

当前代码：

```java
@EventListener(ApplicationReadyEvent.class)
public void start() {
    ensureIndex();
    ...
    self.pollLoopAsync();
}
```

如果放在 `@PostConstruct` 中：

- `@PostConstruct` 执行时，当前 Bean 还在创建过程中；
- 此时调用 `self.pollLoopAsync()`（`self` 是 `@Lazy` 代理）可能触发 `BeanCurrentlyInCreationException`；
- 而且连接 Canal、创建 ES 索引都是外部 I/O，放在 `@PostConstruct` 会阻塞应用启动。

`ApplicationReadyEvent` 在所有单例 Bean 创建完成、应用完全启动后触发，此时 `self` 代理已经就绪，外部连接失败也只会影响同步消费，不会阻止应用启动。

### 4.2 为什么要 `@Lazy @Autowired self`

```java
@Lazy @Autowired
private CanalSkuSyncConsumer self;
```

- Spring 的 `@Async` 依赖代理对象；同一个类里 `this.pollLoopAsync()` 是原始对象调用，**不经过代理**，`@Async` 会失效，`pollLoop()` 会同步跑在主线程；
- `self.pollLoopAsync()` 调用的是代理对象，才会进入 `AsyncExecutionInterceptor`，把任务提交给 `canalExecutor`；
- `@Lazy` 用于避免“自己依赖自己”时在 Bean 创建早期产生循环依赖问题。

### 4.3 线程池参数为什么这样配

| 参数 | 值 | 原因 |
| --- | --- | --- |
| `corePoolSize` | `1` | 只需要一个线程消费 Canal；`CanalConnector` 非线程安全 |
| `maxPoolSize` | `1` | 禁止多个线程同时 `getWithoutAck()`，否则可能报 `Connector is in use` 或消费乱序 |
| `queueCapacity` | `100` | 本场景只提交一次长任务，队列基本用不到；保留小容量队列即可 |
| `threadNamePrefix` | `canal-poll-` | 日志中能直接看出是 Canal 消费线程，方便排查 |
| `allowCoreThreadTimeOut` | `false` | 核心线程空闲时也不被回收，保持常驻（注意：它不是“线程崩了自动重启”） |
| `rejectedExecutionHandler` | `CallerRunsPolicy` | 队列满时不丢任务，由提交线程执行（本场景几乎不会触发） |
| `waitForTasksToCompleteOnShutdown` | `true` | 关闭时等待已提交任务执行完 |
| `awaitTerminationSeconds` | `30` | 最多等待 30 秒，避免关闭卡死 |

### 4.4 关于“线程崩了自动补”的准确理解

这是容易误解的地方，需要区分两件事：

1. **`allowCoreThreadTimeOut=false` 的作用**
   只是让核心线程在空闲时不被回收，保持线程池里有常驻线程；它**不是**“任务挂了自动重启”。

2. **长循环任务退出后，线程池不会自动重新提交它**
   线程池负责执行“被提交的任务”。`pollLoopAsync()` 只被提交了一次；如果 `pollLoop()` 抛出未捕获异常导致任务结束，线程池不会再次调用 `pollLoop()`。`ThreadPoolExecutor` 在 worker 异常退出时可能会补充空闲 worker 来执行队列里的其他任务，但**不会复活已经结束的长循环**。

因此，真正的“保活”靠的是：

```java
private void pollLoop() {
    while (running) {
        try {
            // 业务逻辑
        } catch (Exception e) {
            // 必须 catch 所有异常，保证 while 循环继续
            log.error("Canal poll 循环异常", e);
            sleepQuietly(5000);   // 退避，避免刷日志/打爆 CPU
        }
    }
}
```

如果 `CanalConnector` 断开，需要在 `catch` 中根据异常做重连（当前实现是在 `pollLoop` 内记录异常并继续下一轮，连接初始化阶段另有 10 次 × 3 秒重试）。

### 4.5 优雅关闭

`@PreDestroy` 中：

```java
this.running = false;
if (connector != null) {
    connector.disconnect();
}
```

配合线程池配置：

- `waitForTasksToCompleteOnShutdown=true`：Spring 关闭线程池时等待任务结束；
- `awaitTerminationSeconds=30`：最多等 30 秒；
- `pollLoop()` 每轮会检查 `running`，退出循环后线程池线程结束；
- `connector.disconnect()` 会让正在阻塞的 `getWithoutAck()` 抛异常/返回，帮助循环尽快退出（异常会被 `pollLoop` 捕获，随后 `running=false` 使循环结束）。

---

## 5. `@Async` 生效规则与常见坑

| 规则 | 说明 |
| --- | --- |
| ① 开启 `@EnableAsync` | 放在启动类或 `@Configuration` 上 |
| ② 必须通过代理调用 | 同类内部 `this.method()` 绕过 AOP，`@Async` 不生效；用 `@Lazy self` 或另一个 Bean 调用 |
| ③ 方法不能是 `private` / `final` / `static` | 这些方法无法被 Spring AOP 代理；推荐 `public` |
| ④ 返回值建议 `void` 或 `Future` / `CompletableFuture` | 返回其他类型时调用方拿不到异步结果，不要依赖返回值 |
| ⑤ 异常处理 | `void` 异步方法的未捕获异常会交给 `AsyncUncaughtExceptionHandler`；长循环更应该在循环内 catch |
| ⑥ 指定线程池 | `@Async("canalExecutor")` 指定 Bean 名；不指定时使用 Spring 默认 `TaskExecutor` |

### 默认线程池的坑

- Spring Boot 2.7 在缺少自定义 `TaskExecutor` 时，会自动配置 `applicationTaskExecutor`（默认核心线程数 8、最大线程数很大、队列无界、允许核心线程超时），并不适合“必须单线程”的 Canal 消费；
- 在没有 Spring Boot 自动配置或没有可用 `TaskExecutor` 的场景，可能退化为 `SimpleAsyncTaskExecutor`（每次调用都新建线程，没有池化）；
- 因此必须显式定义 `canalExecutor`，通过 `@Async("canalExecutor")` 明确指定。

### `@PostConstruct` + `@Async` 自调用的坑

```java
@PostConstruct
public void start() {
    this.pollLoopAsync();   // ❌ 绕过代理，同步执行
    // self.pollLoopAsync(); // ⚠️ 虽走代理，但 @PostConstruct 阶段 self 代理可能尚未就绪
}
```

当前项目使用 `ApplicationReadyEvent` 解决这个问题。

---

## 6. 手动 Thread vs @Async 选型

| 维度 | 手动 `new Thread()` | `@Async` + `ThreadPoolTaskExecutor` |
| --- | --- | --- |
| 线程管理 | 裸线程，脱离 Spring | Spring 管理，可配置、可监控、可优雅关闭 |
| 代理/自调用问题 | 无 | 有，需要 `self` 或独立 Bean 调用 |
| 异常退出 | 线程直接结束，应用无感知 | 循环内 catch 保证不退出；线程池可监控线程数 |
| 优雅关闭 | 只能自己 `running=false` + `join` | `waitForTasksToCompleteOnShutdown` + `awaitTerminationSeconds` |
| 监控指标 | 自己打日志 | 可接入 Actuator/Micrometer 查看线程池指标 |
| 适用场景 | 本地 Demo、一次性后台任务 | 生产环境长驻消费者、需要统一管理线程池的服务 |

> 结论：生产环境的 Canal Consumer 使用 `@Async("canalExecutor")` + 单线程池；但“保活”不能只依赖线程池，必须在 `pollLoop()` 内捕获所有异常并正确退出/重连。

---

## 7. 监控与排查

- 启动日志中确认线程名：

```text
Canal @Async pollLoop 开始，线程=canal-poll-1
```

- 如果加了 `spring-boot-starter-actuator` + Micrometer，可查看线程池指标（不同版本名称略有差异）：

```text
/actuator/metrics/executor.pool.size
/actuator/metrics/executor.active
/actuator/metrics/executor.queue.size
```

- 常见问题：
  - 日志显示 `Canal @Async pollLoop 开始，线程=main` → `@Async` 没生效，检查 `@EnableAsync`、是否 `this.` 调用、方法是否 public；
  - 启动报 `BeanCurrentlyInCreationException` → 把启动逻辑从 `@PostConstruct` 移到 `ApplicationReadyEvent`；
  - 消费线程只有一个但重复报错 → 查看 `pollLoop` 的 catch 日志和 Canal Server 日志，确认不是循环内异常被吞掉。

---

## 8. 小结

1. `@Async` 的核心是 **AOP 代理 + 线程池**，不是自动创建线程；
2. 同类调用必须通过 `self` 代理；启动时机用 `ApplicationReadyEvent` 避免 `@PostConstruct` 循环依赖；
3. Canal 场景线程池 `corePoolSize=maxPoolSize=1`，保证 `CanalConnector` 单线程访问；
4. `allowCoreThreadTimeOut=false` 只保证核心线程常驻，**不等于任务挂了自动重启**；
5. 长循环的保活靠 `while(running)` + `try/catch` + 退避/重连 + 日志告警；
6. 关闭时 `running=false` + `connector.disconnect()`，配合线程池优雅关闭参数。
