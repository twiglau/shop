# 手动 Thread vs @Async：Spring 长循环任务该用哪个

## 适用场景

Service 层有个 `while(running)` 长循环（比如 Canal Consumer 持续 poll binlog、定时刷数据、MQ Consumer 等），需要在 Spring Boot 启动后异步跑起来。

---

## 两种写法长什么样

### 写法 A：手动 Thread（当前 CanalSkuSyncConsumer 用的）

```java
@Component
public class CanalSkuSyncConsumer {
    private ElasticsearchRestTemplate elasticsearchRestTemplate;

    @PostConstruct
    public void start() {
        // 连接 Canal Server（可能阻塞 Spring Boot 启动几秒）
        this.connector = CanalConnectors.newSingleConnector(...);
        connector.connect();
        connector.subscribe(subscribe);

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
                Thread.sleep(5000);  // 退避重试
            }
        }
    }

    @PreDestroy
    public void stop() {
        this.running = false;  // 让 while 循环退出
        connector.disconnect();
    }
}
```

### 写法 B：@Async + ThreadPoolTaskExecutor（推荐上生产）

```java
// ===== 1. 启动类加 @EnableAsync =====
@SpringBootApplication
@EnableAsync
public class ShopSearchProviderApplication { ... }

// ===== 2. 线程池配置（单独一个类）=====
@Configuration
public class ThreadPoolConfig {
    @Bean("canalExecutor")
    public ThreadPoolTaskExecutor canalExecutor() {
        ThreadPoolTaskExecutor exec = new ThreadPoolTaskExecutor();
        exec.setCorePoolSize(1);              // 核心线程 1 个（pollLoop 只需一个）
        exec.setMaxPoolSize(1);               // 最大也 1 个（禁止并发 poll，CanalConnector 非线程安全）
        exec.setQueueCapacity(100);
        exec.setThreadNamePrefix("canal-poll-");
        exec.setAllowCoreThreadTimeOut(false);  // ⚠️ 核心线程不销毁 → Thread 崩了 Spring 自动补
        exec.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        exec.initialize();
        return exec;
    }
}

// ===== 3. Consumer 类 =====
@Component
public class CanalSkuSyncConsumer {

    // ⚠️ 关键点：@Lazy 注入自己是为了绕过 Spring AOP 代理
    //    Spring @Async / @Transactional 都是基于代理的，同类内部 this.xxx() 调用绕过代理
    //    → @Async 不生效！用 self.pollLoopAsync() 就走代理了
    @Lazy @Autowired
    private CanalSkuSyncConsumer self;

    @PostConstruct
    public void start() {
        // connect + subscribe 不能 @Async（得在 Spring 启动时就建好 Canal 连接）
        this.connector = CanalConnectors.newSingleConnector(...);
        connector.connect();
        connector.subscribe(subscribe);

        // ✅ 走代理调用 @Async 方法（不是 this.pollLoopAsync()！）
        self.pollLoopAsync();
    }

    // @Async 方法必须是 public / protected / default（private 不生效）
    // 必须返回 void 或 Future<T>
    @Async("canalExecutor")
    public void pollLoopAsync() {
        pollLoop();
    }

    private void pollLoop() {
        while (running) {
            try { ... } catch (Exception e) { ... }
        }
    }

    @PreDestroy
    public void stop() {
        this.running = false;
        connector.disconnect();
        // @Async 额外可以优雅关闭线程池：
        // 但 ThreadPoolTaskExecutor Bean 会自动 shutdown，
        // allowCoreThreadTimeOut=false + running=false 循环会退出，线程池自动回收
    }
}
```

---

## 5 维对比

| 维度 | 手动 Thread | @Async |
|------|------------|--------|
| **线程来源** | `new Thread()` 裸线程，不受 Spring 管理 | Spring `ThreadPoolTaskExecutor` |
| **崩了会怎样** | Thread 直接退出，**没人拉起来**，Canal Consumer 悄悄失效，Spring Boot 仍显示 Running | Spring 线程池保持 `corePoolSize=1`，Thread 崩了**自动补一个**（靠 `allowCoreThreadTimeOut=false`）|
| **同类调用问题** | 无（直接 `new Thread(this::pollLoop)`） | 有！`this.pollLoopAsync()` 绕过 AOP 代理，@Async 不生效。必须用 `self.pollLoopAsync()`（@Lazy 自注入）|
| **优雅关闭** | `running=false` → while 退出 → Thread 结束。无法等待队列清空 | 一样靠 `running=false` + `executor.shutdown()` + `awaitTermination(30s)` |
| **监控** | 只能自己打日志 | Actuator `/actuator/metrics` 可看 `executor.pool.size` / `executor.active` / `executor.queue.size` |
| **CanalConnector 非线程安全** | 天然保证单线程（只起一个 Thread） | 靠 `corePoolSize=maxPoolSize=1` 限制，同样单线程 |

---

## @Async 的 4 个硬性规则（不满足就不生效）

| 规则 | 说明 | 你当前代码 |
|------|------|-----------|
| ① 必须加 `@EnableAsync` | 在启动类或 @Configuration 上 | ✅ 要加 |
| ② 方法必须是 `public / protected / default` | `private` 不生效（Spring AOP 只能代理非 private 方法）| ✅ `pollLoopAsync()` 设 public |
| ③ 必须返回 `void` 或 `Future<T>` | 返回普通对象会被吞掉，返回值丢失 | ✅ 返回 void |
| ④ **不能同类内部 this. 调用** | `this.xxx()` 绕过代理，@Async 不生效。必须用：<br>• `@Lazy @Autowired self` 注入自己<br>• 或让另一个 Bean 调这个方法 | ✅ 用 self 注入 |

### 规则 ④ 是新手最容易踩的坑

```java
@Async
public void pollLoopAsync() { ... }

@PostConstruct
public void start() {
    // ❌ 错误：this. 调用绕过代理 → @Async 不生效 → 同步跑在主线程
    this.pollLoopAsync();

    // ✅ 正确：走代理
    self.pollLoopAsync();
}
```

---

## 线程池关键参数（canalExecutor 专属）

| 参数 | 值 | 为什么 |
|------|-----|--------|
| `corePoolSize` | **1** | pollLoop 只需一个线程，CanalConnector 非线程安全 |
| `maxPoolSize` | **1** | 禁止并发 poll，多个线程同时调 `getWithoutAck` 会抛 `Connector is in use` |
| `allowCoreThreadTimeOut` | **false** | ⚠️ 关键！核心线程不销毁，Thread 崩了 Spring 自动补 |
| `threadNamePrefix` | `canal-poll-` | 日志里能一眼区分是哪个线程池的线程 |
| `queueCapacity` | 100 | pollLoop 不提交新任务到队列（while 循环自己拉），队列设大没用 |

### 默认线程池陷阱

如果不加 `@Bean("canalExecutor")`，Spring Boot 会用 `SimpleAsyncTaskExecutor`（不是真线程池，每次调 @Async 都 `new Thread()`）——和手动 Thread 一样没有自动保活。**必须自定义 ThreadPoolTaskExecutor**。

---

## 决策树

```
while(running) 长循环任务？
│
├─ 本地开发 / Demo
│   └─ 手动 Thread 够用（try-catch Exception 兜底）
│
└─ 上生产
    ├─ 必须保活 → @Async + allowCoreThreadTimeOut=false 自动补 Thread
    ├─ 要监控指标 → ThreadPoolTaskExecutor + Actuator
    └─ 需要优雅关闭 → shutdown + awaitTermination
```

---

## 改动清单（从手动 Thread → @Async）

| 步骤 | 做什么 | 改动量 |
|------|--------|--------|
| ① | Application 加 `@EnableAsync` | 1 行 |
| ② | 新建 ThreadPoolConfig（`canalExecutor`）| 约 20 行 |
| ③ | CanalSkuSyncConsumer 加 `@Lazy @Autowired self` | 1 行 |
| ④ | start() 里 `new Thread(...)` → `self.pollLoopAsync()` | 改 3 行 |
| ⑤ | 新增 `public void pollLoopAsync()` 方法标记 `@Async("canalExecutor")` | 约 5 行 |
| ⑥ | 原 `private void pollLoop()` 不变 | 不动 |

**总计改动**：3 个文件，约 30 行新增，8 行修改。
