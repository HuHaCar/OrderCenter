package com.ordercenter.config;

import com.ordercenter.notification.NotificationHandshakeInterceptor;
import com.ordercenter.notification.NotificationWebSocketHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistration;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.HandshakeHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * WebSocket 配置单元测试。
 * 用记录型注册对象代替真实的注册表，只验证配置类决定的路径、拦截器和允许的来源。
 */
class WebSocketConfigTest {

    private static final String ENDPOINT = "/ws/notifications";

    private final NotificationWebSocketHandler handler = mock(NotificationWebSocketHandler.class);
    private final NotificationHandshakeInterceptor interceptor = mock(NotificationHandshakeInterceptor.class);

    @Test
    @DisplayName("站内信处理器注册在 /ws/notifications，并挂载握手鉴权拦截器")
    void registersNotificationHandlerWithHandshakeInterceptor() {
        RecordingRegistration registration = register("https://order.example.com");

        assertThat(registration.handler).isSameAs(handler);
        assertThat(registration.paths).containsExactly(ENDPOINT);
        assertThat(registration.interceptors).containsExactly(interceptor);
    }

    @Test
    @DisplayName("允许的来源由配置的前端来源和本地开发来源共同组成")
    void allowsConfiguredAndDevOrigins() {
        RecordingRegistration registration = register("https://order.example.com , https://admin.example.com,");

        List<String> expected = new ArrayList<>(List.of(
                "https://order.example.com",
                "https://admin.example.com"
        ));
        expected.addAll(CorsConfig.DEV_ORIGIN_PATTERNS);
        assertThat(registration.originPatterns).containsExactlyElementsOf(expected);
    }

    @Test
    @DisplayName("配置的来源为空时只允许本地开发来源")
    void allowsOnlyDevOriginsWhenConfigIsEmpty() {
        RecordingRegistration registration = register("  , ");

        assertThat(registration.originPatterns).containsExactlyElementsOf(CorsConfig.DEV_ORIGIN_PATTERNS);
    }

    /**
     * 按指定的前端来源执行一次处理器注册，并返回记录到的注册信息。
     */
    private RecordingRegistration register(String allowedOrigins) {
        WebSocketHandlerRegistry registry = mock(WebSocketHandlerRegistry.class);
        RecordingRegistration registration = new RecordingRegistration();
        when(registry.addHandler(same(handler), any(String[].class))).thenAnswer(invocation -> {
            // 可变参数在调用记录中是展开的，这里重新合并为数组
            String[] registeredPaths = Arrays.copyOfRange(
                    invocation.getArguments(), 1, invocation.getArguments().length, String[].class);
            return registration.addHandler(handler, registeredPaths);
        });

        WebSocketConfig config = new WebSocketConfig(handler, interceptor, allowedOrigins);
        config.registerWebSocketHandlers(registry);

        return registration;
    }

    /**
     * 记录配置类对注册结果写入的内容，仅实现本配置类会调用的方法。
     */
    private static final class RecordingRegistration implements WebSocketHandlerRegistration {

        private WebSocketHandler handler;
        private List<String> paths = List.of();
        private List<HandshakeInterceptor> interceptors = List.of();
        private List<String> originPatterns = List.of();

        @Override
        public WebSocketHandlerRegistration addHandler(WebSocketHandler webSocketHandler, String... paths) {
            this.handler = webSocketHandler;
            this.paths = List.of(paths);
            return this;
        }

        @Override
        public WebSocketHandlerRegistration setHandshakeHandler(HandshakeHandler handshakeHandler) {
            return this;
        }

        @Override
        public WebSocketHandlerRegistration addInterceptors(HandshakeInterceptor... interceptors) {
            this.interceptors = Arrays.asList(interceptors);
            return this;
        }

        @Override
        public WebSocketHandlerRegistration setAllowedOrigins(String... origins) {
            throw new UnsupportedOperationException("配置类应使用来源模式而不是精确来源");
        }

        @Override
        public WebSocketHandlerRegistration setAllowedOriginPatterns(String... originPatterns) {
            this.originPatterns = Arrays.asList(originPatterns);
            return this;
        }

        @Override
        public org.springframework.web.socket.config.annotation.SockJsServiceRegistration withSockJS() {
            throw new UnsupportedOperationException("站内信使用原生 WebSocket，不启用 SockJS");
        }
    }
}
