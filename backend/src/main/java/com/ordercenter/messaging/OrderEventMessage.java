package com.ordercenter.messaging;

import java.time.LocalDateTime;

/**
 * 订单与优惠券关联的 MQ 消息。
 */
public record OrderEventMessage(
        String eventId,
        String eventType,
        Long orderId,
        String orderNo,
        Long couponId,
        LocalDateTime occurredAt,
        String traceId
) {
}
