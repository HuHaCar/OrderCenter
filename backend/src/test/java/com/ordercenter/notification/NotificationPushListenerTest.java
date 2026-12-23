package com.ordercenter.notification;

import com.ordercenter.notification.NotificationCreatedEvent.CreatedNotification;
import com.ordercenter.notification.dto.NotificationWebSocketMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 站内信 WebSocket 推送监听器单元测试。
 * 只验证“通知创建事件 → 按用户推送”的规则，连接状态和未读数查询用模拟代替。
 */
@ExtendWith(MockitoExtension.class)
class NotificationPushListenerTest {

    private static final long USER_ID = 7L;
    private static final long OTHER_USER_ID = 8L;
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 22, 10, 30);

    @Mock
    private NotificationWebSocketHandler webSocketHandler;
    @Mock
    private UserNotificationRepository notificationRepository;

    @InjectMocks
    private NotificationPushListener listener;

    @Test
    @DisplayName("事件为空时不做任何处理")
    void ignoresNullEvent() {
        listener.handle(null);

        verifyNoInteractions(webSocketHandler, notificationRepository);
    }

    @Test
    @DisplayName("事件中没有通知时不做任何处理")
    void ignoresEventWithoutItems() {
        listener.handle(new NotificationCreatedEvent(null));
        listener.handle(new NotificationCreatedEvent(List.of()));

        verifyNoInteractions(webSocketHandler, notificationRepository);
    }

    @Test
    @DisplayName("用户编号为空的通知被忽略，不影响同一事件中的其他通知")
    void skipsItemsWithoutUserId() {
        stubOnline(USER_ID, true);
        doReturn(1L).when(notificationRepository).countByUserIdAndReadAtIsNull(USER_ID);

        listener.handle(new NotificationCreatedEvent(List.of(item(null, 1L), item(USER_ID, 2L))));

        assertThat(pushedMessagesFor(USER_ID))
                .extracting(NotificationWebSocketMessage::notificationId)
                .containsExactly(2L);
        verify(webSocketHandler, never()).hasActiveSession(null);
    }

    @Test
    @DisplayName("用户不在线时不查询未读数也不推送")
    void skipsOfflineUsers() {
        stubOnline(USER_ID, false);

        listener.handle(new NotificationCreatedEvent(List.of(item(USER_ID, 1L), item(USER_ID, 2L))));

        verify(notificationRepository, never()).countByUserIdAndReadAtIsNull(anyLong());
        verify(webSocketHandler, never()).pushToUser(anyLong(), any());
    }

    @Test
    @DisplayName("用户在线时每条通知推送一条消息，未读数只查询一次")
    void pushesOneMessagePerNotificationWithSingleUnreadQuery() {
        stubOnline(USER_ID, true);
        doReturn(6L).when(notificationRepository).countByUserIdAndReadAtIsNull(USER_ID);

        listener.handle(new NotificationCreatedEvent(List.of(item(USER_ID, 1L), item(USER_ID, 2L))));

        verify(notificationRepository, times(1)).countByUserIdAndReadAtIsNull(USER_ID);
        List<NotificationWebSocketMessage> pushed = pushedMessagesFor(USER_ID);
        assertThat(pushed).hasSize(2);
        assertThat(pushed).extracting(NotificationWebSocketMessage::notificationId)
                .containsExactly(1L, 2L);
        assertThat(pushed).extracting(NotificationWebSocketMessage::unreadCount)
                .containsOnly(6L);
    }

    @Test
    @DisplayName("多个用户时分别按各自的未读数推送")
    void pushesToEachUserWithOwnUnreadCount() {
        stubOnline(USER_ID, true);
        stubOnline(OTHER_USER_ID, true);
        doReturn(2L).when(notificationRepository).countByUserIdAndReadAtIsNull(USER_ID);
        doReturn(9L).when(notificationRepository).countByUserIdAndReadAtIsNull(OTHER_USER_ID);

        listener.handle(new NotificationCreatedEvent(List.of(
                item(USER_ID, 1L),
                item(OTHER_USER_ID, 2L),
                item(USER_ID, 3L)
        )));

        assertThat(pushedMessagesFor(USER_ID))
                .extracting(NotificationWebSocketMessage::unreadCount)
                .containsExactly(2L, 2L);
        assertThat(pushedMessagesFor(OTHER_USER_ID))
                .extracting(NotificationWebSocketMessage::notificationId)
                .containsExactly(2L);
        assertThat(pushedMessagesFor(OTHER_USER_ID))
                .extracting(NotificationWebSocketMessage::unreadCount)
                .containsExactly(9L);
    }

    @Test
    @DisplayName("推送的消息包含通知的编号、类型、标题、内容和创建时间")
    void pushesNotificationDetails() {
        stubOnline(USER_ID, true);
        doReturn(1L).when(notificationRepository).countByUserIdAndReadAtIsNull(USER_ID);

        listener.handle(new NotificationCreatedEvent(List.of(
                item(USER_ID, 9001L)
        )));

        NotificationWebSocketMessage message = pushedMessagesFor(USER_ID).getFirst();
        assertThat(message.type()).isEqualTo("NOTIFICATION");
        assertThat(message.notificationId()).isEqualTo(9001L);
        assertThat(message.notificationType()).isEqualTo(NotificationService.TYPE_COUPON_EXPIRING_SOON);
        assertThat(message.title()).isEqualTo("优惠券 A001 即将过期");
        assertThat(message.content()).isEqualTo("现金券 A001（¥50） 将于 2026-12-31 18:00 过期");
        assertThat(message.createdAt()).isEqualTo(CREATED_AT);
    }

    @Test
    @DisplayName("监听方法声明为事务提交后执行，避免推送未提交的通知")
    void listensAfterCommit() throws Exception {
        TransactionalEventListener annotation = NotificationPushListener.class
                .getMethod("handle", NotificationCreatedEvent.class)
                .getAnnotation(TransactionalEventListener.class);

        assertThat(annotation).isNotNull();
        assertThat(annotation.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
        assertThat(annotation.fallbackExecution()).isTrue();
    }

    private void stubOnline(long userId, boolean online) {
        // 严格桩模式下只为实际会被查询的用户设置在线状态
        lenient().when(webSocketHandler.hasActiveSession(userId)).thenReturn(online);
    }

    private static CreatedNotification item(Long userId, Long id) {
        return new CreatedNotification(
                userId,
                id,
                NotificationService.TYPE_COUPON_EXPIRING_SOON,
                "优惠券 A001 即将过期",
                "现金券 A001（¥50） 将于 2026-12-31 18:00 过期",
                CREATED_AT
        );
    }

    /**
     * 取出推送给指定用户的全部消息。
     */
    private List<NotificationWebSocketMessage> pushedMessagesFor(long userId) {
        ArgumentCaptor<NotificationWebSocketMessage> captor =
                ArgumentCaptor.forClass(NotificationWebSocketMessage.class);
        verify(webSocketHandler, atLeast(0)).pushToUser(eq(userId), captor.capture());
        return captor.getAllValues();
    }
}
