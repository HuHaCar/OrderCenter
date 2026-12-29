package com.ordercenter.order.log;

import com.ordercenter.auth.AuthPrincipal;
import com.ordercenter.order.Order;
import com.ordercenter.order.log.dto.OrderLogResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class OrderLogService {

    private static final Logger log = LoggerFactory.getLogger(OrderLogService.class);
    private static final String SYSTEM_OPERATOR = "系统";

    private final OrderOperationLogRepository orderOperationLogRepository;

    public OrderLogService(OrderOperationLogRepository orderOperationLogRepository) {
        this.orderOperationLogRepository = orderOperationLogRepository;
    }

    @Transactional
    public void record(Order order, OrderLogAction action, String description) {
        OrderOperationLog operationLog = new OrderOperationLog();
        operationLog.setOrderId(order.getId());
        operationLog.setOrderNo(order.getOrderNo());
        operationLog.setAction(action.name());
        operationLog.setDescription(description);
        operationLog.setOperator(currentOperator());
        // 将请求 traceId 一并写入数据库审计日志
        operationLog.setTraceId(MDC.get("traceId"));
        orderOperationLogRepository.save(operationLog);
        // 关键业务日志：订单操作审计
        log.info("订单操作 action={} orderNo={} operator={} description={}",
                action.name(), order.getOrderNo(), operationLog.getOperator(), description);
    }

    private static String currentOperator() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.getPrincipal() instanceof AuthPrincipal principal) {
            return principal.displayName();
        }
        return SYSTEM_OPERATOR;
    }

    public List<OrderLogResponse> list(Long orderId) {
        return orderOperationLogRepository
                .findByOrderIdOrderByCreatedAtDesc(orderId)
                .stream()
                .map(OrderLogResponse::from)
                .toList();
    }
}
