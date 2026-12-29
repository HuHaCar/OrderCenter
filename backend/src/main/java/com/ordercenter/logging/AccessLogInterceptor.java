package com.ordercenter.logging;

import com.ordercenter.auth.AuthPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 访问日志拦截器：只记录请求结果摘要，不打印异常堆栈。
 * 异常根因和堆栈由 GlobalExceptionHandler 记录，两者通过 traceId 关联。
 */
@Component
public class AccessLogInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(AccessLogInterceptor.class);
    private static final String START_TIME_ATTRIBUTE = "accessStartNanos";

    @Override
    public boolean preHandle(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler
    ) {
        request.setAttribute(START_TIME_ATTRIBUTE, System.nanoTime());
        return true;
    }

    @Override
    public void afterCompletion(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler,
            Exception exception
    ) {
        String uri = request.getRequestURI();
        if (shouldSkip(uri)) {
            return;
        }

        Object start = request.getAttribute(START_TIME_ATTRIBUTE);
        long durationMs = start instanceof Long startNanos
                ? (System.nanoTime() - startNanos) / 1_000_000
                : -1;
        String traceId = MDC.get(RequestTraceFilter.TRACE_ID);
        if (traceId == null) {
            traceId = (String) request.getAttribute(RequestTraceFilter.TRACE_ID);
        }
        Long userId = currentUserId();
        String clientIp = resolveClientIp(request);
        int status = response.getStatus();
        String exceptionName = exception == null ? "-" : exception.getClass().getSimpleName();

        if (status >= 500) {
            log.error("ACCESS traceId={} userId={} ip={} method={} uri={} status={} durationMs={} exception={}",
                    traceId, userId, clientIp, request.getMethod(), uri, status, durationMs, exceptionName);
        } else if (status >= 400) {
            log.warn("ACCESS traceId={} userId={} ip={} method={} uri={} status={} durationMs={} exception={}",
                    traceId, userId, clientIp, request.getMethod(), uri, status, durationMs, exceptionName);
        } else {
            log.info("ACCESS traceId={} userId={} ip={} method={} uri={} status={} durationMs={}",
                    traceId, userId, clientIp, request.getMethod(), uri, status, durationMs);
        }
    }

    private static boolean shouldSkip(String uri) {
        // 只记录业务接口，跳过健康检查和文档接口，避免部署期间刷屏
        return !uri.startsWith("/api/")
                || "/api/health".equals(uri)
                || uri.startsWith("/swagger")
                || uri.startsWith("/v3/api-docs");
    }

    private static Long currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.getPrincipal() instanceof AuthPrincipal principal) {
            return principal.userId();
        }
        return null;
    }

    private static String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }
}
