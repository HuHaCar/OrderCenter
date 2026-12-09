package com.ordercenter.notification;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedNotificationEventRepository
        extends JpaRepository<ProcessedNotificationEvent, String> {
}
