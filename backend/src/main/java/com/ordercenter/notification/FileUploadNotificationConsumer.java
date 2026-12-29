package com.ordercenter.notification;

import com.ordercenter.file.FileAsset;
import com.ordercenter.file.FileAssetRepository;
import com.ordercenter.messaging.FileUploadEventMessage;
import com.ordercenter.messaging.RabbitConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 大文件上传完成事件监听器。
 *
 * 监听 notification.file.queue，消费 FILE_UPLOAD_COMPLETED 事件，
 * 先通过 processed_notification_events 做消费幂等，再为上传者写入站内信。
 */
@Component
public class FileUploadNotificationConsumer {

    private static final Logger log = LoggerFactory.getLogger(FileUploadNotificationConsumer.class);

    private final ProcessedNotificationEventRepository processedEventRepository;
    private final NotificationService notificationService;
    private final FileAssetRepository fileAssetRepository;

    public FileUploadNotificationConsumer(
            ProcessedNotificationEventRepository processedEventRepository,
            NotificationService notificationService,
            FileAssetRepository fileAssetRepository
    ) {
        this.processedEventRepository = processedEventRepository;
        this.notificationService = notificationService;
        this.fileAssetRepository = fileAssetRepository;
    }

    /**
     * 监听文件通知队列并处理上传完成事件。
     * 消费失败时由 Spring AMQP 重试，最终进入死信队列。
     */
    @RabbitListener(queues = RabbitConfig.FILE_NOTIFICATION_QUEUE)
    @Transactional
    public void handle(FileUploadEventMessage message) {
        String traceId = message == null ? null : message.traceId();
        if (StringUtils.hasText(traceId)) {
            MDC.put("traceId", traceId);
        }
        try {
            log.info("收到文件上传通知事件：fileId={}, eventId={}",
                    message == null ? null : message.fileId(),
                    message == null ? null : message.eventId());
            // 消息可能重复投递，必须按 eventId 做幂等
            if (message == null || message.eventId() == null) {
                return;
            }
            if (processedEventRepository.existsById(message.eventId())) {
                return;
            }
            processedEventRepository.save(
                    new ProcessedNotificationEvent(message.eventId(), message.eventType())
            );

            // 文件元数据在合并成功时已经落库，这里只负责生成通知
            FileAsset asset = fileAssetRepository.findById(message.fileId()).orElse(null);
            if (asset == null) {
                log.warn("文件不存在，忽略上传通知：fileId={}", message.fileId());
                return;
            }
            notificationService.createFileUploadCompleted(
                    asset,
                    message.uploadId(),
                    message.uploadedBy()
            );
        } finally {
            MDC.remove("traceId");
        }
    }
}
