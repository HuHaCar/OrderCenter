package com.ordercenter.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 扫描 Outbox 并发布到 RabbitMQ。
 * 发送成功后标记 PUBLISHED；发送失败保留 PENDING 等待重试。
 */
@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final int MAX_RETRY = 5;

    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;
    private final RabbitTemplate rabbitTemplate;
    private final ThreadPoolTaskExecutor outboxExecutor;

    public OutboxPublisher(
            OutboxEventRepository outboxEventRepository,
            ObjectMapper objectMapper,
            RabbitTemplate rabbitTemplate,
            @Qualifier("outboxExecutor") ThreadPoolTaskExecutor outboxExecutor
    ) {
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
        this.rabbitTemplate = rabbitTemplate;
        this.outboxExecutor = outboxExecutor;
    }
    // Scheduled是 Spring 框架提供的一个注解，用来把一个普通方法标记为“定时任务”，让 Spring 容器按照你设定的时间规则自动、周期性地调用它。
    @Scheduled(
            fixedDelayString = "${app.outbox.publish-interval-ms:1000}",
            initialDelayString = "2000"
    )
    public void publishPendingEvents() {
        List<OutboxEvent> events =
                outboxEventRepository.findTop50ByStatusOrderByIdAsc("PENDING");

        for (OutboxEvent event : events) {
            if (event.getNextRetryAt() != null
                    && event.getNextRetryAt().isAfter(LocalDateTime.now())) {
                continue;
            }
            // 交给发布线程池并行发送；claim 负责防止重复发送
            outboxExecutor.execute(() -> publish(event));
        }
    }

    private void publish(OutboxEvent event) {
        String traceId = extractTraceId(event.getPayload());
        if (StringUtils.hasText(traceId)) {
            MDC.put("traceId", traceId);
        }
        try {
            // 只有成功把 PENDING 改成 PROCESSING 的线程才允许发送
            if (outboxEventRepository.claim(event.getId()) == 0) {
                return;
            }
            try {
                if (OutboxService.EVENT_FILE_UPLOAD_COMPLETED.equals(event.getEventType())) {
                    FileUploadEventMessage message = objectMapper.readValue(
                            event.getPayload(),
                            FileUploadEventMessage.class
                    );
                    rabbitTemplate.convertAndSend(
                            RabbitConfig.FILE_EXCHANGE,
                            RabbitConfig.FILE_UPLOADED_ROUTING_KEY,
                            message
                    );
                } else {
                    OrderEventMessage message = objectMapper.readValue(
                            event.getPayload(),
                            OrderEventMessage.class
                    );
                    rabbitTemplate.convertAndSend(
                            RabbitConfig.ORDER_EXCHANGE,
                            routingKey(event.getEventType()),
                            message
                    );
                }
                event.setStatus("PUBLISHED");
                event.setPublishedAt(LocalDateTime.now());
                outboxEventRepository.save(event);
            } catch (Exception exception) {
                int retryCount = event.getRetryCount() + 1;
                event.setRetryCount(retryCount);
                event.setNextRetryAt(LocalDateTime.now().plusSeconds(Math.min(60, retryCount * 2L)));
                if (retryCount >= MAX_RETRY) {
                    event.setStatus("FAILED");
                } else {
                    // claim 后状态是 PROCESSING，失败时恢复为 PENDING 等待重试
                    event.setStatus("PENDING");
                }
                outboxEventRepository.save(event);
                log.warn("Outbox 事件发布失败，eventId={}, retry={}",
                        event.getEventId(), retryCount, exception);
            }
        } finally {
            MDC.remove("traceId");
        }
    }

    private String extractTraceId(String payload) {
        try {
            return objectMapper.readTree(payload).path("traceId").asText(null);
        } catch (Exception exception) {
            return null;
        }
    }

    private static String routingKey(String eventType) {
        return switch (eventType) {
            case OutboxService.EVENT_ORDER_CREATED -> RabbitConfig.ORDER_CREATED_ROUTING_KEY;
            case OutboxService.EVENT_ORDER_DELETED -> RabbitConfig.ORDER_DELETED_ROUTING_KEY;
            default -> "order.unknown";
        };
    }
}
