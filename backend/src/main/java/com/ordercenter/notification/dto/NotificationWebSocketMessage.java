package com.ordercenter.notification.dto;

import java.time.LocalDateTime;

/**
 * WebSocket 推送消息。
 * type = NOTIFICATION 时携带新通知和最新未读数；
 * type = UNREAD_SYNC 时只同步未读数，用于连接建立或重连后补齐状态。
 */
public record NotificationWebSocketMessage(
        String type,
        long unreadCount,
        Long notificationId,
        String notificationType,
        String title,
        String content,
        LocalDateTime createdAt
) {

    public static NotificationWebSocketMessage unreadSync(long unreadCount) {
        return new NotificationWebSocketMessage(
                "UNREAD_SYNC",
                unreadCount,
                null,
                null,
                null,
                null,
                null
        );
    }

    public static NotificationWebSocketMessage notification(
            long unreadCount,
            Long notificationId,
            String notificationType,
            String title,
            String content,
            LocalDateTime createdAt
    ) {
        return new NotificationWebSocketMessage(
                "NOTIFICATION",
                unreadCount,
                notificationId,
                notificationType,
                title,
                content,
                createdAt
        );
    }
}
