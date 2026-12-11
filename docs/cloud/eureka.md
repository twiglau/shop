# Eureka 配置

## @EnableDiscoveryClient 需要显示配置吗？

@EnableDiscoveryClient 从 Spring Cloud Commons 3.x 开始就是可选的，官方文档明确写了不再需要添加。

机制上： 自动配置类是通过 META-INF/spring.factories (或新版的 AutoConfiguration.imports) 注册的，
跟注解无关。

也就是说：只要starter在 classpath 上，配了 spring.application.name 和 defaultZone, 就会自动注册，注解
只是旧版本的遗留习惯。

| 注解 | 需要吗 | 说明 |
|------|-------|-----|
|@EnableFeignClients | 必须 | Feign 接口扫描没有自动配置，不写就不会生成代理Bean |
| @EnableDiscoveryClient | 可选 | 不写也能发现/注册；只在多注册中心需要选实现时才有意义 |
| @EnableEurekaClient | 已废弃 | 功能被@EnableDiscoveryClient包含，不要再用了 |

### 什么时候需要

只有这两种场景：

1. classpath 上有多个 DiscoveryClient 实现(比如同时引了 eureka 和 consul/nacos), 需要用注解显式选一个实现；
2. 需要@EnableDiscoveryClient(autoRegister = false) 关掉自动注册，自己控制注册时机