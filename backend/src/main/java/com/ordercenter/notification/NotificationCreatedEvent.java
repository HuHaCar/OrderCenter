package com.ordercenter.notification;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 站内信创建事件：事务内写入通知后发布，事务提交后再通过 WebSocket 推送。
 */
public record NotificationCreatedEvent(List<CreatedNotification> items) {

    public record CreatedNotification(
            Long userId,
            Long id,
            String type,
            String title,
            String content,
            LocalDateTime createdAt
    ) {
    }
}
