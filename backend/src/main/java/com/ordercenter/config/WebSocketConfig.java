package com.ordercenter.config;

import com.ordercenter.notification.NotificationHandshakeInterceptor;
import com.ordercenter.notification.NotificationWebSocketHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * WebSocket 配置。
 * 端点 /ws/notifications，复用 HTTP CORS 的前端 Origin 配置进行握手校验。
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final NotificationWebSocketHandler notificationWebSocketHandler;
    private final NotificationHandshakeInterceptor handshakeInterceptor;
    private final String allowedOrigins;

    public WebSocketConfig(
            NotificationWebSocketHandler notificationWebSocketHandler,
            NotificationHandshakeInterceptor handshakeInterceptor,
            @Value("${app.cors.allowed-origins}") String allowedOrigins
    ) {
        this.notificationWebSocketHandler = notificationWebSocketHandler;
        this.handshakeInterceptor = handshakeInterceptor;
        this.allowedOrigins = allowedOrigins;
    }

    /**
     * 注册站内信 WebSocket 处理器，并允许配置的前端来源连接。
     */
    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        List<String> allPatterns = new ArrayList<>(
                Arrays.stream(allowedOrigins.split(","))
                        .map(String::trim)
                        .filter(origin -> !origin.isBlank())
                        .toList()
        );
        allPatterns.addAll(CorsConfig.DEV_ORIGIN_PATTERNS);

        registry.addHandler(notificationWebSocketHandler, "/ws/notifications")
                .addInterceptors(handshakeInterceptor)
                .setAllowedOriginPatterns(allPatterns.toArray(String[]::new));
    }
}
