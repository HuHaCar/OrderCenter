package com.ordercenter.notification;

import com.ordercenter.auth.AuthProperties;
import com.ordercenter.auth.JwtService;
import com.ordercenter.auth.entity.AppUser;
import com.ordercenter.auth.entity.AuthSession;
import com.ordercenter.auth.repository.AppUserRepository;
import com.ordercenter.auth.repository.AuthSessionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.socket.WebSocketHandler;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * WebSocket 握手鉴权拦截器单元测试。
 * 使用真实的 JWT 签发与校验，只模拟登录会话和用户查询。
 */
class NotificationHandshakeInterceptorTest {

    private static final long USER_ID = 7L;
    private static final long SESSION_ID = 42L;
    private static final String USERNAME = "zhangsan";
    private static final String TEST_SECRET = "unit-test-secret-unit-test-secret-unit-test";

    private AuthProperties properties;
    private JwtService jwtService;
    private AuthSessionRepository sessionRepository;
    private AppUserRepository userRepository;
    private NotificationHandshakeInterceptor interceptor;

    @BeforeEach
    void setUp() {
        properties = new AuthProperties();
        properties.setJwtSecret(TEST_SECRET);
        jwtService = new JwtService(properties);
        sessionRepository = mock(AuthSessionRepository.class);
        userRepository = mock(AppUserRepository.class);
        interceptor = new NotificationHandshakeInterceptor(jwtService, sessionRepository, userRepository);
    }

    @Test
    @DisplayName("缺少 token 时拒绝握手并返回 401")
    void rejectsHandshakeWithoutToken() {
        HandshakeResult result = handshake("/ws/notifications");

        assertRejected(result);
        verifyNoInteractions(sessionRepository, userRepository);
    }

    @Test
    @DisplayName("token 为空值时拒绝握手并返回 401")
    void rejectsHandshakeWithBlankToken() {
        HandshakeResult result = handshake("/ws/notifications?token=");

        assertRejected(result);
        verifyNoInteractions(sessionRepository, userRepository);
    }

    @Test
    @DisplayName("token 不是合法 JWT 时拒绝握手并返回 401")
    void rejectsHandshakeWithMalformedToken() {
        HandshakeResult result = handshake("/ws/notifications?token=not-a-jwt");

        assertRejected(result);
        verifyNoInteractions(sessionRepository, userRepository);
    }

    @Test
    @DisplayName("token 签名不匹配时拒绝握手并返回 401")
    void rejectsHandshakeWithWrongSignature() {
        AuthProperties otherProperties = new AuthProperties();
        otherProperties.setJwtSecret("another-secret-key-another-secret-key-another");
        String token = new JwtService(otherProperties).issueAccessToken(enabledUser(), SESSION_ID);

        HandshakeResult result = handshake("/ws/notifications?token=" + token);

        assertRejected(result);
        verifyNoInteractions(sessionRepository, userRepository);
    }

    @Test
    @DisplayName("token 已过期时拒绝握手并返回 401")
    void rejectsHandshakeWithExpiredToken() {
        // 签发一个过期时间早于当前时间的 token
        properties.setAccessTokenTtl(Duration.ofSeconds(-10));
        String expiredToken = jwtService.issueAccessToken(enabledUser(), SESSION_ID);

        HandshakeResult result = handshake("/ws/notifications?token=" + expiredToken);

        assertRejected(result);
        verifyNoInteractions(sessionRepository, userRepository);
    }

    @Test
    @DisplayName("登录会话不存在时拒绝握手并返回 401")
    void rejectsHandshakeWhenSessionMissing() {
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.empty());

        HandshakeResult result = handshakeWithValidToken();

        assertRejected(result);
    }

    @Test
    @DisplayName("用户已退出登录（会话被撤销）时拒绝握手并返回 401")
    void rejectsHandshakeWhenSessionRevoked() {
        AuthSession revoked = activeSession();
        revoked.setRevokedAt(LocalDateTime.now());
        stubSession(revoked);

        HandshakeResult result = handshakeWithValidToken();

        assertRejected(result);
    }

    @Test
    @DisplayName("登录会话已过期时拒绝握手并返回 401")
    void rejectsHandshakeWhenSessionExpired() {
        AuthSession expired = activeSession();
        expired.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        stubSession(expired);

        HandshakeResult result = handshakeWithValidToken();

        assertRejected(result);
    }

    @Test
    @DisplayName("用户不存在时拒绝握手并返回 401")
    void rejectsHandshakeWhenUserMissing() {
        stubSession(activeSession());
        when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

        HandshakeResult result = handshakeWithValidToken();

        assertRejected(result);
    }

    @Test
    @DisplayName("用户已被禁用时拒绝握手并返回 401")
    void rejectsHandshakeWhenUserDisabled() {
        AppUser disabled = enabledUser();
        disabled.setEnabled(false);
        stubSession(activeSession());
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(disabled));

        HandshakeResult result = handshakeWithValidToken();

        assertRejected(result);
    }

    @Test
    @DisplayName("token、会话、用户都有效时允许握手并写入用户和会话属性")
    void allowsHandshakeWithValidToken() {
        stubSession(activeSession());
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(enabledUser()));

        HandshakeResult result = handshakeWithValidToken();

        assertThat(result.allowed()).isTrue();
        assertThat(result.status()).isNull();
        assertThat(result.attributes())
                .containsEntry("userId", USER_ID)
                .containsEntry("sessionId", SESSION_ID)
                .containsEntry("username", USERNAME);
    }

    @Test
    @DisplayName("握手完成后拦截器不做额外处理且不抛异常")
    void afterHandshakeDoesNothing() {
        interceptor.afterHandshake(
                mock(ServerHttpRequest.class),
                mock(ServerHttpResponse.class),
                mock(WebSocketHandler.class),
                null
        );
    }

    private HandshakeResult handshakeWithValidToken() {
        String token = jwtService.issueAccessToken(enabledUser(), SESSION_ID);
        return handshake("/ws/notifications?token=" + token);
    }

    /**
     * 按完整地址执行一次握手，返回是否放行、响应状态码和写入的属性。
     */
    private HandshakeResult handshake(String url) {
        int queryIndex = url.indexOf('?');
        MockHttpServletRequest request = new MockHttpServletRequest(
                "GET",
                queryIndex < 0 ? url : url.substring(0, queryIndex)
        );
        if (queryIndex >= 0) {
            request.setQueryString(url.substring(queryIndex + 1));
        }

        MockHttpServletResponse servletResponse = new MockHttpServletResponse();
        Map<String, Object> attributes = new HashMap<>();
        boolean allowed = interceptor.beforeHandshake(
                new ServletServerHttpRequest(request),
                new ServletServerHttpResponse(servletResponse),
                mock(WebSocketHandler.class),
                attributes
        );
        // 未设置状态码时保持默认的 200
        HttpStatus status = servletResponse.getStatus() == 200
                ? null
                : HttpStatus.valueOf(servletResponse.getStatus());
        return new HandshakeResult(allowed, status, attributes);
    }

    private void assertRejected(HandshakeResult result) {
        assertThat(result.allowed()).isFalse();
        assertThat(result.status()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(result.attributes()).isEmpty();
    }

    private void stubSession(AuthSession authSession) {
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(authSession));
    }

    /**
     * 构造一条仍在有效期内的登录会话。
     */
    private static AuthSession activeSession() {
        AuthSession authSession = new AuthSession();
        ReflectionTestUtils.setField(authSession, "id", SESSION_ID);
        authSession.setUserId(USER_ID);
        authSession.setExpiresAt(LocalDateTime.now().plusDays(1));
        return authSession;
    }

    private static AppUser enabledUser() {
        AppUser user = new AppUser();
        ReflectionTestUtils.setField(user, "id", USER_ID);
        user.setUsername(USERNAME);
        user.setPasswordHash("hash");
        user.setDisplayName("张三");
        user.setRole("USER");
        user.setEnabled(true);
        return user;
    }

    private record HandshakeResult(boolean allowed, HttpStatus status, Map<String, Object> attributes) {
    }
}
