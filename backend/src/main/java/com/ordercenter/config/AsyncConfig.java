package com.ordercenter.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 后台任务线程池配置。
 * Excel 导出是 CPU + 内存密集型任务，需要限制并发，避免打满 JVM 内存。
 */
@Configuration
public class AsyncConfig {

    @Bean(name = "orderExportExecutor")
    public ThreadPoolTaskExecutor orderExportExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("order-export-");
        // 导出队列满时交给请求线程执行，避免静默丢任务
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(60);
        return executor;
    }
}
