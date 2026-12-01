package com.ordercenter.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ordercenter.order.Order;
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

    private void record(String eventType, Long orderId, String orderNo, Long couponId) {
        String eventId = UUID.randomUUID().toString();
        OrderEventMessage message = new OrderEventMessage(
                eventId,
                eventType,
                orderId,
                orderNo,
                couponId,
                LocalDateTime.now()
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

    private String toJson(OrderEventMessage message) {
        try {
            return objectMapper.writeValueAsString(message);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("订单事件序列化失败", exception);
        }
    }
}
