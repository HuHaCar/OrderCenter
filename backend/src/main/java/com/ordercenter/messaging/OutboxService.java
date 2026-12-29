package com.ordercenter.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ordercenter.file.FileAsset;
import com.ordercenter.order.Order;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 订单事务内写入 Outbox，确保 MQ 消息不会先于数据库提交。
 */
@Service
public class OutboxService {

    public static final String EVENT_ORDER_CREATED = "ORDER_CREATED";
    public static final String EVENT_ORDER_DELETED = "ORDER_DELETED";
    public static final String EVENT_FILE_UPLOAD_COMPLETED = "FILE_UPLOAD_COMPLETED";

    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public OutboxService(
            OutboxEventRepository outboxEventRepository,
            ObjectMapper objectMapper
    ) {
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    public void recordOrderCreated(Order order) {
        if (order.getCouponId() == null) {
            return;
        }
        record(
                EVENT_ORDER_CREATED,
                order.getId(),
                order.getOrderNo(),
                order.getCouponId()
        );
    }

    public void recordOrderDeleted(Long orderId, String orderNo, Long couponId) {
        if (couponId == null) {
            return;
        }
        record(EVENT_ORDER_DELETED, orderId, orderNo, couponId);
    }

    public void recordFileUploadCompleted(
            FileAsset asset,
            String uploadId,
            Long uploadedBy
    ) {
        String eventId = UUID.randomUUID().toString();
        FileUploadEventMessage message = new FileUploadEventMessage(
                eventId,
                EVENT_FILE_UPLOAD_COMPLETED,
                asset.getId(),
                uploadId,
                asset.getOriginalName(),
                asset.getFileSize(),
                uploadedBy,
                LocalDateTime.now(),
                MDC.get("traceId")
        );

        OutboxEvent event = new OutboxEvent();
        event.setEventId(eventId);
        event.setEventType(EVENT_FILE_UPLOAD_COMPLETED);
        event.setAggregateType("FILE");
        event.setAggregateId(asset.getId());
        event.setPayload(toJson(message));
        event.setStatus("PENDING");
        outboxEventRepository.save(event);
    }

    private void record(String eventType, Long orderId, String orderNo, Long couponId) {
        String eventId = UUID.randomUUID().toString();
        OrderEventMessage message = new OrderEventMessage(
                eventId,
                eventType,
                orderId,
                orderNo,
                couponId,
                LocalDateTime.now(),
                MDC.get("traceId")
        );

        OutboxEvent event = new OutboxEvent();
        event.setEventId(eventId);
        event.setEventType(eventType);
        event.setAggregateType("ORDER");
        event.setAggregateId(orderId);
        event.setPayload(toJson(message));
        event.setStatus("PENDING");
        outboxEventRepository.save(event);
    }

    private String toJson(Object message) {
        try {
            return objectMapper.writeValueAsString(message);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("事件序列化失败", exception);
        }
    }
}
