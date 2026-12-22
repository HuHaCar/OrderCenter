package com.ordercenter.notification;

import com.ordercenter.auth.JwtService;
import com.ordercenter.auth.repository.AppUserRepository;
import com.ordercenter.auth.repository.AuthSessionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * WebSocket 握手鉴权拦截器。
 * 浏览器原生 WebSocket 不能设置 Authorization 请求头，
 * 因此从 query 参数 token 读取 access token，并校验会话与用户状态。
 */
@Component
public class NotificationHandshakeInterceptor implements HandshakeInterceptor {

    private final JwtService jwtService;
    private final AuthSessionRepository sessionRepository;
    private final AppUserRepository userRepository;

    public NotificationHandshakeInterceptor(
            JwtService jwtService,
            AuthSessionRepository sessionRepository,
            AppUserRepository userRepository
    ) {
        this.jwtService = jwtService;
        this.sessionRepository = sessionRepository;
        this.userRepository = userRepository;
    }

    /**
     * 握手前校验 access token，通过后写入用户和会话属性。
     */
    @Override
    public boolean beforeHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Map<String, Object> attributes
    ) {
        String token = UriComponentsBuilder.fromUri(request.getURI())
                .build()
                .getQueryParams()
                .getFirst("token");
        if (!StringUtils.hasText(token)) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }

        try {
            JwtService.AccessTokenClaims claims = jwtService.parse(token);
            var session = sessionRepository.findById(claims.sessionId()).orElse(null);
            if (session == null || !session.isActive(LocalDateTime.now())) {
                response.setStatusCode(HttpStatus.UNAUTHORIZED);
                return false;
            }
            var user = userRepository.findById(claims.userId()).orElse(null);
            if (user == null || !user.isEnabled()) {
                response.setStatusCode(HttpStatus.UNAUTHORIZED);
                return false;
            }

            attributes.put("userId", user.getId());
            attributes.put("sessionId", session.getId());
            attributes.put("username", user.getUsername());
            return true;
        } catch (RuntimeException exception) {
            // token 过期、签名错误或格式异常统一拒绝
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }
    }

    @Override
    public void afterHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Exception exception
    ) {
        // 握手完成后无需处理
    }
}
