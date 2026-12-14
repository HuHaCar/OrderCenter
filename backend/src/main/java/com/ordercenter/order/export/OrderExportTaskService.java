package com.ordercenter.order.export;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 将 Excel 生成交给独立导出线程池。
 * 请求线程只负责提交任务和返回响应，不直接执行 POI 计算。
 * orderExportExecutor自定义的线程池
 */
@Service
public class OrderExportTaskService {

    private final OrderExportService orderExportService;
    private final ThreadPoolTaskExecutor exportExecutor;

    public OrderExportTaskService(
            OrderExportService orderExportService,
            @Qualifier("orderExportExecutor") ThreadPoolTaskExecutor exportExecutor
    ) {
        this.orderExportService = orderExportService;
        this.exportExecutor = exportExecutor;
    }

    public CompletableFuture<ExportedFile> exportAsync(List<Long> ids) {
        // 复制 ID，避免异步线程读取请求对象的可变状态
        // orderExportService.export 业务层：真正的导出实现
        List<Long> distinctIds = ids.stream().distinct().toList();
        return CompletableFuture.supplyAsync(
                () -> orderExportService.export(distinctIds),
                exportExecutor
        );
    }
}
