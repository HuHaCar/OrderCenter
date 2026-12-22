package com.ordercenter.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ordercenter.auth.repository.AuthSessionRepository;
import com.ordercenter.notification.dto.NotificationWebSocketMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 站内信 WebSocket 处理器。
 * 维护用户在线会话，连接建立时同步未读数，通知创建后直接推送完整消息。
 */
@Component
public class NotificationWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(NotificationWebSocketHandler.class);

    private final ObjectMapper objectMapper;
    private final AuthSessionRepository sessionRepository;
    private final UserNotificationRepository notificationRepository;
    private final Map<Long, Set<WebSocketSession>> sessionsByUser = new ConcurrentHashMap<>();

    public NotificationWebSocketHandler(
            ObjectMapper objectMapper,
            AuthSessionRepository sessionRepository,
            UserNotificationRepository notificationRepository
    ) {
        this.objectMapper = objectMapper;
        this.sessionRepository = sessionRepository;
        this.notificationRepository = notificationRepository;
    }

    /**
     * 连接建立后登记会话，并通过 WebSocket 同步一次未读数，避免断线期间漏消息。
     */
    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        Long userId = userIdOf(session);
        if (userId == null) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        sessionsByUser.computeIfAbsent(userId, key -> ConcurrentHashMap.newKeySet())
                .add(session);

        long unreadCount = notificationRepository.countByUserIdAndReadAtIsNull(userId);
        sendPayload(session, NotificationWebSocketMessage.unreadSync(unreadCount));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        removeSession(session);
    }

    /**
     * 处理客户端心跳，收到 ping 返回 pong，避免连接空闲断开。
     */
    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message)
            throws IOException {
        if ("ping".equalsIgnoreCase(message.getPayload())) {
            synchronized (session) {
                if (session.isOpen()) {
                    session.sendMessage(new TextMessage("pong"));
                }
            }
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.warn("站内信 WebSocket 传输异常，sessionId={}", session.getId(), exception);
        removeSession(session);
        closeQuietly(session);
    }

    public boolean hasActiveSession(Long userId) {
        Set<WebSocketSession> sessions = sessionsByUser.get(userId);
        if (sessions == null || sessions.isEmpty()) {
            return false;
        }
        for (WebSocketSession session : sessions) {
            if (session.isOpen()) {
                return true;
            }
        }
        return false;
    }

    /**
     * 向用户的全部在线会话推送新通知。
     */
    public void pushToUser(Long userId, NotificationWebSocketMessage message) {
        Set<WebSocketSession> sessions = sessionsByUser.get(userId);
        if (sessions == null || sessions.isEmpty()) {
            return;
        }

        for (WebSocketSession session : sessions) {
            // 推送前确认登录会话仍有效，退出登录后停止推送
            if (!session.isOpen() || !isSessionActive(session)) {
                removeSession(session);
                closeQuietly(session);
                continue;
            }
            sendPayload(session, message);
        }
    }

    private void sendPayload(WebSocketSession session, NotificationWebSocketMessage message) {
        String payload;
        try {
            payload = objectMapper.writeValueAsString(message);
        } catch (JsonProcessingException exception) {
            log.warn("站内信 WebSocket 消息序列化失败，sessionId={}", session.getId(), exception);
            return;
        }

        synchronized (session) {
            try {
                if (session.isOpen()) {
                    session.sendMessage(new TextMessage(payload));
                }
            } catch (IOException exception) {
                log.warn("站内信 WebSocket 推送失败，sessionId={}", session.getId(), exception);
                removeSession(session);
                closeQuietly(session);
            }
        }
    }

    private boolean isSessionActive(WebSocketSession session) {
        Long sessionId = (Long) session.getAttributes().get("sessionId");
        if (sessionId == null) {
            return false;
        }
        return sessionRepository.findById(sessionId)
                .map(authSession -> authSession.isActive(LocalDateTime.now()))
                .orElse(false);
    }

    private void removeSession(WebSocketSession session) {
        Long userId = userIdOf(session);
        if (userId == null) {
            return;
        }
        Set<WebSocketSession> sessions = sessionsByUser.get(userId);
        if (sessions != null) {
            sessions.remove(session);
            if (sessions.isEmpty()) {
                sessionsByUser.remove(userId, sessions);
            }
        }
    }

    private static Long userIdOf(WebSocketSession session) {
        Object value = session.getAttributes().get("userId");
        return value instanceof Long userId ? userId : null;
    }

    private static void closeQuietly(WebSocketSession session) {
        try {
            if (session.isOpen()) {
                session.close();
            }
        } catch (IOException ignored) {
            // 关闭失败时忽略
        }
    }
}
