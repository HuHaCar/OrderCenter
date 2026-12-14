package com.ordercenter.notification.dto;

import com.ordercenter.notification.UserNotification;

import java.time.LocalDateTime;

public record NotificationSummaryResponse(
        Long id,
        String title,
        boolean read,
        LocalDateTime createdAt
) {

    public static NotificationSummaryResponse from(UserNotification notification) {
        return new NotificationSummaryResponse(
                notification.getId(),
                notification.getTitle(),
                notification.getReadAt() != null,
                notification.getCreatedAt()
        );
    }
}
