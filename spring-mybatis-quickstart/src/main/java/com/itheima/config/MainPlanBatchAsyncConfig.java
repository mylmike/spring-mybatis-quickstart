package com.itheima.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * 电子主计划批处理的专用线程池（2026-12-02）。
 *
 * 与主请求 Tomcat 线程隔离：批处理一次要跑批量 BOM/SQL、保存和 OA SOAP（最长 30s），
 * 若占用请求线程会让页面查询卡住。核心 2 个线程、队列 20，拒绝策略由调用线程执行（
 * 极端情况下退化为同步，保证任务不会静默丢失）。
 * @EnableAsync 让 MainPlanBatchWorker.execute 上的 @Async("mainPlanBatchExecutor") 生效。
 */
@Configuration
@EnableAsync
public class MainPlanBatchAsyncConfig {

    @Bean(name = "mainPlanBatchExecutor")
    public Executor mainPlanBatchExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(20);
        executor.setThreadNamePrefix("mainplan-batch-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.setRejectedExecutionHandler(new java.util.concurrent.ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }
}
