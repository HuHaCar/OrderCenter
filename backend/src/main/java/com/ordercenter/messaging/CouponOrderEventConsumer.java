package com.ordercenter.messaging;

import com.ordercenter.coupon.CouponService;
import com.ordercenter.order.Order;
import com.ordercenter.order.OrderRepository;
import com.ordercenter.order.OrderStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 优惠券事件消费者：
 * ORDER_CREATED：把预占券确认为 USED；
 * ORDER_DELETED：释放订单占用的券。
 */
@Component
public class CouponOrderEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(CouponOrderEventConsumer.class);

    private final ProcessedEventRepository processedEventRepository;
    private final OrderRepository orderRepository;
    private final CouponService couponService;

    public CouponOrderEventConsumer(
            ProcessedEventRepository processedEventRepository,
            OrderRepository orderRepository,
            CouponService couponService
    ) {
        this.processedEventRepository = processedEventRepository;
        this.orderRepository = orderRepository;
        this.couponService = couponService;
    }

    /**
     * 监听订单事件队列，处理优惠券预占确认和释放。
     * 消费时把消息里的 traceId 写入 MDC，保证异步日志可以串联原请求。
     */
    @RabbitListener(queues = RabbitConfig.COUPON_QUEUE)
    @Transactional
    public void handle(OrderEventMessage message) {
        String traceId = message == null ? null : message.traceId();
        if (StringUtils.hasText(traceId)) {
            MDC.put("traceId", traceId);
        }
        try {
            if (message == null || message.eventId() == null) {
                return;
            }
            // 同一事件重复投递时直接跳过----做幂等
            if (processedEventRepository.existsById(message.eventId())) {
                return;
            }
            processedEventRepository.save(new ProcessedEvent(message.eventId(), message.eventType()));

            Order order = orderRepository.findById(message.orderId()).orElse(null);
            if (order == null || message.couponId() == null) {
                return;
            }

            switch (message.eventType()) {
                case OutboxService.EVENT_ORDER_CREATED -> {
                    // 订单已经被删除时，创建事件不能再把券改成已使用
                    if (order.getStatus() != OrderStatus.DELETED) {
                        couponService.confirmUsed(message.couponId(), message.orderId());
                    }
                }
                case OutboxService.EVENT_ORDER_DELETED -> {
                    if (order.getStatus() == OrderStatus.DELETED) {
                        couponService.release(message.couponId(), message.orderId());
                    }
                }
                default -> log.debug("忽略未知订单事件：{}", message.eventType());
            }
        } finally {
            MDC.remove("traceId");
        }
    }
}
