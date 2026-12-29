-- 订单操作日志增加请求追踪 ID
ALTER TABLE order_operation_logs
    ADD COLUMN trace_id VARCHAR(64) NULL COMMENT '请求追踪ID' AFTER operator,
    ADD KEY idx_order_logs_trace (trace_id);
