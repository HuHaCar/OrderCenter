package com.ordercenter.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {

    public static final String ORDER_EXCHANGE = "order.events";
    public static final String COUPON_QUEUE = "coupon.order.queue";
    public static final String ORDER_CREATED_ROUTING_KEY = "order.created";
    public static final String ORDER_DELETED_ROUTING_KEY = "order.deleted";

    public static final String FILE_EXCHANGE = "file.events";
    public static final String FILE_NOTIFICATION_QUEUE = "notification.file.queue";
    public static final String FILE_UPLOADED_ROUTING_KEY = "file.uploaded";

    public static final String DEAD_LETTER_EXCHANGE = "order.events.dlx";
    public static final String COUPON_DEAD_LETTER_QUEUE = "coupon.order.dlq";
    public static final String DEAD_LETTER_ROUTING_KEY = "coupon.order.dlq";

    public static final String FILE_DEAD_LETTER_EXCHANGE = "file.events.dlx";
    public static final String FILE_DEAD_LETTER_QUEUE = "notification.file.dlq";
    public static final String FILE_DEAD_LETTER_ROUTING_KEY = "notification.file.dlq";

    @Bean
    public TopicExchange orderEventsExchange() {
        return new TopicExchange(ORDER_EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange orderEventsDeadLetterExchange() {
        return new DirectExchange(DEAD_LETTER_EXCHANGE, true, false);
    }

    @Bean
    public Queue couponOrderQueue() {
        return QueueBuilder.durable(COUPON_QUEUE)
                .deadLetterExchange(DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(DEAD_LETTER_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue couponOrderDeadLetterQueue() {
        return QueueBuilder.durable(COUPON_DEAD_LETTER_QUEUE).build();
    }

    @Bean
    public Binding couponOrderCreatedBinding() {
        return BindingBuilder.bind(couponOrderQueue())
                .to(orderEventsExchange())
                .with(ORDER_CREATED_ROUTING_KEY);
    }

    @Bean
    public Binding couponOrderDeletedBinding() {
        return BindingBuilder.bind(couponOrderQueue())
                .to(orderEventsExchange())
                .with(ORDER_DELETED_ROUTING_KEY);
    }

    @Bean
    public Binding couponOrderDeadLetterBinding() {
        return BindingBuilder.bind(couponOrderDeadLetterQueue())
                .to(orderEventsDeadLetterExchange())
                .with(DEAD_LETTER_ROUTING_KEY);
    }

    @Bean
    public TopicExchange fileEventsExchange() {
        return new TopicExchange(FILE_EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange fileEventsDeadLetterExchange() {
        return new DirectExchange(FILE_DEAD_LETTER_EXCHANGE, true, false);
    }

    @Bean
    public Queue fileNotificationQueue() {
        return QueueBuilder.durable(FILE_NOTIFICATION_QUEUE)
                .deadLetterExchange(FILE_DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(FILE_DEAD_LETTER_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue fileNotificationDeadLetterQueue() {
        return QueueBuilder.durable(FILE_DEAD_LETTER_QUEUE).build();
    }

    @Bean
    public Binding fileUploadedBinding() {
        return BindingBuilder.bind(fileNotificationQueue())
                .to(fileEventsExchange())
                .with(FILE_UPLOADED_ROUTING_KEY);
    }

    @Bean
    public Binding fileNotificationDeadLetterBinding() {
        return BindingBuilder.bind(fileNotificationDeadLetterQueue())
                .to(fileEventsDeadLetterExchange())
                .with(FILE_DEAD_LETTER_ROUTING_KEY);
    }

    @Bean
    public MessageConverter rabbitMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }
}
