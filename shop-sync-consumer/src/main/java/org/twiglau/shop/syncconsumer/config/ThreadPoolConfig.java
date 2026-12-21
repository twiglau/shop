package org.twiglau.shop.syncconsumer.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 线程池配置（shop-sync-consumer 专属）。
 *
 * <p>sync-consumer 只需要一个 canal-poll 线程池给 CanalSkuSyncConsumer 用。
 */
@Configuration
public class ThreadPoolConfig {

    /**
     * Canal binlog 消费线程池。
     *
     * <p>配置理由：
     *   corePoolSize=maxPoolSize=1：CanalConnector 非线程安全，只允许单线程 poll
     *   allowCoreThreadTimeOut=false：核心线程空闲时不被回收，保持常驻
     *   （注意：它只负责保活线程，长循环任务异常退出后不会自动重新提交，
     *     pollLoop() 内必须自行 catch 所有异常）
     */
    @Bean("canalExecutor")
    public ThreadPoolTaskExecutor canalExecutor() {
        ThreadPoolTaskExecutor exec = new ThreadPoolTaskExecutor();
        exec.setCorePoolSize(1);
        exec.setMaxPoolSize(1);
        exec.setQueueCapacity(100);
        exec.setThreadNamePrefix("canal-poll-");
        exec.setAllowCoreThreadTimeOut(false);
        exec.setRejectedExecutionHandler(
            new ThreadPoolExecutor.CallerRunsPolicy());
        exec.setWaitForTasksToCompleteOnShutdown(true);
        exec.setAwaitTerminationSeconds(30);
        // ThreadPoolTaskExecutor 实现了 InitializingBean，Spring 会自动调用 initialize()
        return exec;
    }
}
