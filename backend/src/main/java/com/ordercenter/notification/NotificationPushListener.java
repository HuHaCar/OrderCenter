package com.ordercenter.notification;

import com.ordercenter.notification.NotificationCreatedEvent.CreatedNotification;
import com.ordercenter.notification.dto.NotificationWebSocketMessage;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 站内信 WebSocket 推送监听器。
 * 监听通知创建事件，在数据库事务提交后推送未读数和通知内容。
 */
@Component
public class NotificationPushListener {

    private final NotificationWebSocketHandler webSocketHandler;
    private final UserNotificationRepository notificationRepository;

    public NotificationPushListener(
            NotificationWebSocketHandler webSocketHandler,
            UserNotificationRepository notificationRepository
    ) {
        this.webSocketHandler = webSocketHandler;
        this.notificationRepository = notificationRepository;
    }

    /**
     * 事务提交后监听通知创建事件，按用户聚合后推送 WebSocket。
     */
    @TransactionalEventListener(
            phase = TransactionPhase.AFTER_COMMIT,
            fallbackExecution = true
    )
    public void handle(NotificationCreatedEvent event) {
        if (event == null || event.items() == null || event.items().isEmpty()) {
            return;
        }

        // 同一用户一次可能生成多条通知，按用户聚合只查询一次未读数，但每条通知都单独推送
        Map<Long, List<CreatedNotification>> notificationsByUser = new LinkedHashMap<>();
        for (CreatedNotification item : event.items()) {
            if (item.userId() != null) {
                notificationsByUser
                        .computeIfAbsent(item.userId(), key -> new ArrayList<>())
                        .add(item);
            }
        }

        for (Map.Entry<Long, List<CreatedNotification>> entry : notificationsByUser.entrySet()) {
            Long userId = entry.getKey();
            if (!webSocketHandler.hasActiveSession(userId)) {
                continue;
            }
            long unreadCount = notificationRepository.countByUserIdAndReadAtIsNull(userId);
            for (CreatedNotification item : entry.getValue()) {
                webSocketHandler.pushToUser(
                        userId,
                        NotificationWebSocketMessage.notification(
                                unreadCount,
                                item.id(),
                                item.type(),
                                item.title(),
                                item.content(),
                                item.createdAt()
                        )
                );
            }
        }
    }
}
