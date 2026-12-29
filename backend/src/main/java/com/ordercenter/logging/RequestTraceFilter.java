package com.ordercenter.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 请求追踪过滤器：为每个请求生成或复用 traceId，写入 MDC 和响应头。
 * traceId 用于串联访问日志、业务日志、异常日志和数据库审计日志。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestTraceFilter extends OncePerRequestFilter {

    public static final String TRACE_ID = "traceId";
    public static final String TRACE_HEADER = "X-Trace-Id";
    private static final Pattern VALID_TRACE_ID = Pattern.compile("^[A-Za-z0-9_-]{8,64}$");

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        // 异步请求重新分发时复用同一个 traceId
        return false;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String traceId = (String) request.getAttribute(TRACE_ID);
        if (traceId == null) {
            String header = request.getHeader(TRACE_HEADER);
            traceId = header != null && VALID_TRACE_ID.matcher(header).matches()
                    ? header
                    : UUID.randomUUID().toString().replace("-", "");
            request.setAttribute(TRACE_ID, traceId);
        }

        MDC.put(TRACE_ID, traceId);
        response.setHeader(TRACE_HEADER, traceId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(TRACE_ID);
        }
    }
}
