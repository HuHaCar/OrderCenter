package com.ordercenter.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 后台任务线程池配置。
 * 导出、站内信、文件清理和 Outbox 发布使用各自的有界线程池，
 * 避免无界并发打满 CPU、内存或数据库连接。
 */
@Configuration
public class AsyncConfig {

    @Bean(name = "orderExportExecutor")
    public ThreadPoolTaskExecutor orderExportExecutor() {
        return createExecutor("order-export-", 2, 4, 50);
    }

    @Bean(name = "notificationExecutor")
    public ThreadPoolTaskExecutor notificationExecutor() {
        return createExecutor("notification-", 2, 4, 100);
    }

    @Bean(name = "fileCleanupExecutor")
    public ThreadPoolTaskExecutor fileCleanupExecutor() {
        return createExecutor("file-cleanup-", 2, 4, 100);
    }

    @Bean(name = "outboxExecutor")
    public ThreadPoolTaskExecutor outboxExecutor() {
        return createExecutor("outbox-", 2, 4, 100);
    }

    /**
     * 统一创建有界线程池，避免无界队列和无限制扩容。
     */
    private ThreadPoolTaskExecutor createExecutor(
            String prefix,
            int corePoolSize,
            int maxPoolSize,
            int queueCapacity
    ) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(corePoolSize);
        executor.setMaxPoolSize(maxPoolSize);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix(prefix);
        // 异步线程复制 MDC，保证日志中的 traceId 连续
        executor.setTaskDecorator(new MdcTaskDecorator());
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(60);
        return executor;
    }
}
