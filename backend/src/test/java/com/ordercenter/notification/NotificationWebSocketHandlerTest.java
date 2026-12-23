package com.ordercenter.notification;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.ordercenter.auth.entity.AuthSession;
import com.ordercenter.auth.repository.AuthSessionRepository;
import com.ordercenter.notification.dto.NotificationWebSocketMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 站内信 WebSocket 处理器单元测试。
 * 只模拟 WebSocket 会话和数据库查询，消息按与 Spring Boot 一致的 JSON 配置序列化。
 */
class NotificationWebSocketHandlerTest {

    private static final long USER_ID = 7L;
    private static final long OTHER_USER_ID = 8L;
    private static final long AUTH_SESSION_ID = 42L;
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 22, 10, 30);

    // 与 Spring Boot 默认配置一致：时间输出为 ISO 字符串而不是时间戳数组
    private final ObjectMapper objectMapper = Jackson2ObjectMapperBuilder.json()
            .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();
    private final AuthSessionRepository sessionRepository = mock(AuthSessionRepository.class);
    private final UserNotificationRepository notificationRepository = mock(UserNotificationRepository.class);

    private NotificationWebSocketHandler handler;
    private int sessionCounter;

    @BeforeEach
    void setUp() {
        handler = new NotificationWebSocketHandler(objectMapper, sessionRepository, notificationRepository);
        // 默认登录会话有效，需要失效场景时再单独覆盖
        when(sessionRepository.findById(AUTH_SESSION_ID)).thenReturn(Optional.of(authSession(false)));
    }

    @Test
    @DisplayName("连接未携带用户属性时直接关闭且不登记会话")
    void closesConnectionWithoutUserId() throws Exception {
        WebSocketSession session = newSession(null, AUTH_SESSION_ID);

        handler.afterConnectionEstablished(session);

        verify(session).close(CloseStatus.POLICY_VIOLATION);
        verify(session, never()).sendMessage(any());
        assertThat(handler.hasActiveSession(USER_ID)).isFalse();
        verifyNoInteractions(notificationRepository);
    }

    @Test
    @DisplayName("用户属性类型不是 Long 时按无效连接关闭")
    void closesConnectionWhenUserIdHasWrongType() throws Exception {
        WebSocketSession session = newSession(null, AUTH_SESSION_ID);
        session.getAttributes().put("userId", String.valueOf(USER_ID));

        handler.afterConnectionEstablished(session);

        verify(session).close(CloseStatus.POLICY_VIOLATION);
        verify(session, never()).sendMessage(any());
    }

    @Test
    @DisplayName("连接建立后推送一次未读数同步消息")
    void sendsUnreadSyncOnConnect() throws Exception {
        WebSocketSession session = newSession(USER_ID, AUTH_SESSION_ID);
        doReturn(3L).when(notificationRepository).countByUserIdAndReadAtIsNull(USER_ID);

        handler.afterConnectionEstablished(session);

        List<JsonNode> messages = sentMessages(session);
        assertThat(messages).hasSize(1);
        assertThat(messages.getFirst().path("type").asText()).isEqualTo("UNREAD_SYNC");
        assertThat(messages.getFirst().path("unreadCount").asLong()).isEqualTo(3L);
        assertThat(messages.getFirst().path("notificationId").isNull()).isTrue();
        assertThat(handler.hasActiveSession(USER_ID)).isTrue();
    }

    @Test
    @DisplayName("收到 ping 心跳时回复 pong")
    void repliesPongToPing() throws Exception {
        WebSocketSession session = newSession(USER_ID, AUTH_SESSION_ID);
        handler.afterConnectionEstablished(session);

        handler.handleTextMessage(session, new TextMessage("ping"));

        ArgumentCaptor<TextMessage> captor = ArgumentCaptor.forClass(TextMessage.class);
        verify(session, atLeast(0)).sendMessage(captor.capture());
        assertThat(captor.getAllValues().getLast().getPayload()).isEqualTo("pong");
    }

    @Test
    @DisplayName("心跳内容忽略大小写")
    void repliesPongToPingIgnoringCase() throws Exception {
        WebSocketSession session = newSession(USER_ID, AUTH_SESSION_ID);
        handler.afterConnectionEstablished(session);
        clearSentMessages(session);

        handler.handleTextMessage(session, new TextMessage("PING"));

        assertThat(sentTexts(session)).hasSize(1);
        assertThat(sentTexts(session).getFirst().getPayload()).isEqualTo("pong");
    }

    @Test
    @DisplayName("非心跳消息不做任何回复")
    void ignoresNonPingMessage() throws Exception {
        WebSocketSession session = newSession(USER_ID, AUTH_SESSION_ID);
        handler.afterConnectionEstablished(session);
        clearSentMessages(session);

        handler.handleTextMessage(session, new TextMessage("hello"));

        verify(session, never()).sendMessage(any());
    }

    @Test
    @DisplayName("连接已关闭时收到心跳不再发送")
    void doesNotSendPongToClosedSession() throws Exception {
        WebSocketSession session = newSession(USER_ID, AUTH_SESSION_ID);
        when(session.isOpen()).thenReturn(false);

        handler.handleTextMessage(session, new TextMessage("ping"));

        verify(session, never()).sendMessage(any());
    }

    @Test
    @DisplayName("连接关闭后移除对应会话")
    void removesSessionOnConnectionClosed() throws Exception {
        WebSocketSession session = newSession(USER_ID, AUTH_SESSION_ID);
        handler.afterConnectionEstablished(session);
        assertThat(handler.hasActiveSession(USER_ID)).isTrue();

        handler.afterConnectionClosed(session, CloseStatus.NORMAL);

        assertThat(handler.hasActiveSession(USER_ID)).isFalse();
    }

    @Test
    @DisplayName("传输异常后移除会话并关闭连接")
    void removesSessionOnTransportError() throws Exception {
        WebSocketSession session = newSession(USER_ID, AUTH_SESSION_ID);
        handler.afterConnectionEstablished(session);

        handler.handleTransportError(session, new IOException("连接中断"));

        verify(session).close();
        assertThat(handler.hasActiveSession(USER_ID)).isFalse();
    }

    @Test
    @DisplayName("同一用户移除一个连接不影响其他连接")
    void keepsOtherSessionsOfSameUserWhenOneCloses() throws Exception {
        WebSocketSession first = newSession(USER_ID, AUTH_SESSION_ID);
        WebSocketSession second = newSession(USER_ID, AUTH_SESSION_ID);
        handler.afterConnectionEstablished(first);
        handler.afterConnectionEstablished(second);

        handler.afterConnectionClosed(first, CloseStatus.NORMAL);

        assertThat(handler.hasActiveSession(USER_ID)).isTrue();
    }

    @Test
    @DisplayName("用户的连接全部处于关闭状态时视为不在线")
    void treatsUserWithOnlyClosedSessionsAsOffline() throws Exception {
        WebSocketSession session = newSession(USER_ID, AUTH_SESSION_ID);
        handler.afterConnectionEstablished(session);
        when(session.isOpen()).thenReturn(false);

        assertThat(handler.hasActiveSession(USER_ID)).isFalse();
    }

    @Test
    @DisplayName("用户没有在线连接时推送直接返回，不查询未读数")
    void skipsPushWhenUserHasNoSession() {
        handler.pushToUser(USER_ID, notificationMessage(1));

        verifyNoInteractions(sessionRepository, notificationRepository);
    }

    @Test
    @DisplayName("用户在线且登录有效时推送完整通知消息")
    void pushesNotificationToActiveSession() throws Exception {
        WebSocketSession session = newSession(USER_ID, AUTH_SESSION_ID);
        handler.afterConnectionEstablished(session);
        clearSentMessages(session);

        handler.pushToUser(USER_ID, notificationMessage(5));

        List<JsonNode> messages = sentMessages(session);
        assertThat(messages).hasSize(1);
        assertThat(messages.getFirst().path("type").asText()).isEqualTo("NOTIFICATION");
        assertThat(messages.getFirst().path("unreadCount").asLong()).isEqualTo(5L);
        assertThat(messages.getFirst().path("notificationId").asLong()).isEqualTo(9001L);
        assertThat(messages.getFirst().path("notificationType").asText())
                .isEqualTo(NotificationService.TYPE_COUPON_EXPIRING_SOON);
        assertThat(messages.getFirst().path("title").asText()).isEqualTo("优惠券 A001 即将过期");
        assertThat(messages.getFirst().path("content").asText()).isEqualTo("现金券 A001（¥50） 将于 2026-12-31 18:00 过期");
        // 前端只要求 createdAt 是可解析的 ISO 时间字符串
        assertThat(LocalDateTime.parse(messages.getFirst().path("createdAt").asText()))
                .isEqualTo(CREATED_AT);
    }

    @Test
    @DisplayName("同一用户的多个连接都收到推送")
    void pushesToEverySessionOfUser() throws Exception {
        WebSocketSession first = newSession(USER_ID, AUTH_SESSION_ID);
        WebSocketSession second = newSession(USER_ID, AUTH_SESSION_ID);
        handler.afterConnectionEstablished(first);
        handler.afterConnectionEstablished(second);

        handler.pushToUser(USER_ID, notificationMessage(1));

        assertThat(sentMessages(first)).hasSize(2);
        assertThat(sentMessages(second)).hasSize(2);
    }

    @Test
    @DisplayName("只推送给目标用户，不影响其他用户的连接")
    void doesNotPushToOtherUsers() throws Exception {
        WebSocketSession own = newSession(USER_ID, AUTH_SESSION_ID);
        WebSocketSession other = newSession(OTHER_USER_ID, AUTH_SESSION_ID);
        handler.afterConnectionEstablished(own);
        handler.afterConnectionEstablished(other);
        clearSentMessages(other);

        handler.pushToUser(USER_ID, notificationMessage(1));

        verify(other, never()).sendMessage(any());
        assertThat(handler.hasActiveSession(OTHER_USER_ID)).isTrue();
    }

    @Test
    @DisplayName("用户已退出登录时停止推送并关闭连接")
    void closesSessionWhenAuthSessionRevoked() throws Exception {
        WebSocketSession session = newSession(USER_ID, AUTH_SESSION_ID);
        handler.afterConnectionEstablished(session);
        clearSentMessages(session);
        when(sessionRepository.findById(AUTH_SESSION_ID))
                .thenReturn(Optional.of(authSession(true)));

        handler.pushToUser(USER_ID, notificationMessage(1));

        verify(session, never()).sendMessage(any());
        verify(session).close();
        assertThat(handler.hasActiveSession(USER_ID)).isFalse();
    }

    @Test
    @DisplayName("登录会话已被删除时停止推送并关闭连接")
    void closesSessionWhenAuthSessionMissing() throws Exception {
        WebSocketSession session = newSession(USER_ID, AUTH_SESSION_ID);
        handler.afterConnectionEstablished(session);
        clearSentMessages(session);
        when(sessionRepository.findById(AUTH_SESSION_ID)).thenReturn(Optional.empty());

        handler.pushToUser(USER_ID, notificationMessage(1));

        verify(session, never()).sendMessage(any());
        verify(session).close();
    }

    @Test
    @DisplayName("连接缺少登录会话属性时关闭且不推送")
    void closesSessionWithoutAuthSessionId() throws Exception {
        WebSocketSession session = newSession(USER_ID, null);
        // 未经过握手拦截器的连接，登记时跳过未读数同步
        handler.afterConnectionEstablished(session);
        clearSentMessages(session);

        handler.pushToUser(USER_ID, notificationMessage(1));

        verify(session, never()).sendMessage(any());
        verify(session).close();
    }

    @Test
    @DisplayName("推送时发现连接已关闭则清理该连接")
    void removesClosedSessionOnPush() throws Exception {
        WebSocketSession session = newSession(USER_ID, AUTH_SESSION_ID);
        handler.afterConnectionEstablished(session);
        clearSentMessages(session);
        when(session.isOpen()).thenReturn(false);

        handler.pushToUser(USER_ID, notificationMessage(1));

        verify(session, never()).sendMessage(any());
        verify(session, never()).close();
        assertThat(handler.hasActiveSession(USER_ID)).isFalse();
    }

    @Test
    @DisplayName("单个连接发送失败时只清理该连接，不影响同用户其他连接")
    void removesOnlyFailingSessionOnSendError() throws Exception {
        WebSocketSession failing = newSession(USER_ID, AUTH_SESSION_ID);
        WebSocketSession healthy = newSession(USER_ID, AUTH_SESSION_ID);
        handler.afterConnectionEstablished(failing);
        handler.afterConnectionEstablished(healthy);
        clearSentMessages(healthy);
        doThrow(new IOException("连接已断开")).when(failing).sendMessage(any());

        handler.pushToUser(USER_ID, notificationMessage(1));

        verify(failing).close();
        assertThat(sentMessages(healthy)).hasSize(1);
    }

    @Test
    @DisplayName("消息序列化失败时不发送也不抛异常")
    void skipsSendWhenSerializationFails() throws Exception {
        ObjectMapper brokenMapper = mock(ObjectMapper.class);
        when(brokenMapper.writeValueAsString(any()))
                .thenThrow(new com.fasterxml.jackson.core.JsonProcessingException("序列化失败") {
                });
        NotificationWebSocketHandler handlerWithBrokenMapper = new NotificationWebSocketHandler(
                brokenMapper, sessionRepository, notificationRepository
        );
        WebSocketSession session = newSession(USER_ID, AUTH_SESSION_ID);

        handlerWithBrokenMapper.pushToUser(USER_ID, notificationMessage(1));

        verify(session, never()).sendMessage(any());
        verify(session, never()).close();
    }

    @Test
    @DisplayName("推送时未读数查询不会被触发，未读数由调用方传入")
    void doesNotQueryUnreadCountOnPush() throws Exception {
        WebSocketSession session = newSession(USER_ID, AUTH_SESSION_ID);
        handler.afterConnectionEstablished(session);
        // 连接建立时的未读数同步不计入本次断言
        Mockito.clearInvocations(notificationRepository);

        handler.pushToUser(USER_ID, notificationMessage(9));

        verify(notificationRepository, never()).countByUserIdAndReadAtIsNull(anyLong());
    }

    private static NotificationWebSocketMessage notificationMessage(long unreadCount) {
        return NotificationWebSocketMessage.notification(
                unreadCount,
                9001L,
                NotificationService.TYPE_COUPON_EXPIRING_SOON,
                "优惠券 A001 即将过期",
                "现金券 A001（¥50） 将于 2026-12-31 18:00 过期",
                CREATED_AT
        );
    }

    /**
     * 构造一个处于打开状态的模拟会话，userId 和 sessionId 为 null 时不写入对应属性。
     */
    private WebSocketSession newSession(Long userId, Long sessionId) {
        WebSocketSession session = mock(WebSocketSession.class);
        Map<String, Object> attributes = new HashMap<>();
        if (userId != null) {
            attributes.put("userId", userId);
        }
        if (sessionId != null) {
            attributes.put("sessionId", sessionId);
        }
        when(session.getAttributes()).thenReturn(attributes);
        when(session.getId()).thenReturn("session-" + sessionCounter++);
        when(session.isOpen()).thenReturn(true);
        return session;
    }

    private static AuthSession authSession(boolean revoked) {
        AuthSession authSession = new AuthSession();
        ReflectionTestUtils.setField(authSession, "id", AUTH_SESSION_ID);
        authSession.setUserId(USER_ID);
        authSession.setExpiresAt(LocalDateTime.now().plusDays(1));
        if (revoked) {
            authSession.setRevokedAt(LocalDateTime.now());
        }
        return authSession;
    }

    /**
     * 取出会话收到的全部文本消息并解析为 JSON。
     */
    private List<JsonNode> sentMessages(WebSocketSession session) throws Exception {
        List<JsonNode> messages = new ArrayList<>();
        for (TextMessage message : sentTexts(session)) {
            messages.add(objectMapper.readTree(message.getPayload()));
        }
        return messages;
    }

    /**
     * 取出会话收到的全部文本消息。
     */
    private List<TextMessage> sentTexts(WebSocketSession session) throws Exception {
        ArgumentCaptor<TextMessage> captor = ArgumentCaptor.forClass(TextMessage.class);
        verify(session, atLeast(0)).sendMessage(captor.capture());
        return captor.getAllValues();
    }

    /**
     * 清空之前记录的发送记录，便于只断言后续行为。
     */
    private void clearSentMessages(WebSocketSession session) throws Exception {
        Mockito.clearInvocations(session);
    }

    @Test
    @DisplayName("连接关闭后再次推送不会查询登录会话")
    void doesNotLookupAuthSessionAfterDisconnect() throws Exception {
        WebSocketSession session = newSession(USER_ID, AUTH_SESSION_ID);
        handler.afterConnectionEstablished(session);
        handler.afterConnectionClosed(session, CloseStatus.NORMAL);
        Mockito.clearInvocations(sessionRepository);

        handler.pushToUser(USER_ID, notificationMessage(1));

        verifyNoInteractions(sessionRepository);
    }
}
