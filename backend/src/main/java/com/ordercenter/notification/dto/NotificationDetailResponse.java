package com.ordercenter.notification.dto;

import com.ordercenter.notification.UserNotification;

import java.time.LocalDateTime;

public record NotificationDetailResponse(
        Long id,
        String title,
        String content,
        boolean read,
        LocalDateTime createdAt
) {

    public static NotificationDetailResponse from(UserNotification notification) {
        return new NotificationDetailResponse(
                notification.getId(),
                notification.getTitle(),
                notification.getContent(),
                notification.getReadAt() != null,
                notification.getCreatedAt()
        );
    }
}
