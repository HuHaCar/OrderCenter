-- 优惠券状态：AVAILABLE / RESERVED / USED
ALTER TABLE coupons
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE' COMMENT '优惠券状态' AFTER coupon_type,
    ADD COLUMN reserved_order_id BIGINT NULL COMMENT '预占订单ID' AFTER status,
    ADD COLUMN used_order_id BIGINT NULL COMMENT '最终使用订单ID' AFTER reserved_order_id,
    ADD COLUMN reserved_at DATETIME(6) NULL COMMENT '预占时间' AFTER used_at,
    ADD KEY idx_coupons_status_id (status, id);

-- 兼容已有数据：已有 used_at 的优惠券视为已使用
UPDATE coupons
SET status = CASE WHEN used_at IS NULL THEN 'AVAILABLE' ELSE 'USED' END,
    used_order_id = NULL;

-- 事务 Outbox：订单事务内写事件，事务提交后由发布器发送 MQ
CREATE TABLE outbox_events (
    id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    event_id       VARCHAR(36)  NOT NULL COMMENT '事件ID，用于消费幂等',
    event_type     VARCHAR(50)  NOT NULL COMMENT '事件类型',
    aggregate_type VARCHAR(30)  NOT NULL COMMENT '聚合类型',
    aggregate_id   BIGINT       NOT NULL COMMENT '聚合ID',
    payload        TEXT         NOT NULL COMMENT '事件内容 JSON',
    status         VARCHAR(20)  NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PUBLISHED/FAILED',
    retry_count    INT          NOT NULL DEFAULT 0 COMMENT '发布重试次数',
    next_retry_at  DATETIME(6)  NULL COMMENT '下次重试时间',
    created_at     DATETIME(6)  NOT NULL COMMENT '创建时间',
    published_at   DATETIME(6)  NULL COMMENT '发布时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_outbox_event_id (event_id),
    KEY idx_outbox_status_id (status, id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci
  COMMENT = '事务消息 Outbox';

-- MQ 消费幂等表
CREATE TABLE processed_events (
    event_id     VARCHAR(36) NOT NULL COMMENT '事件ID',
    event_type   VARCHAR(50) NOT NULL COMMENT '事件类型',
    processed_at DATETIME(6) NOT NULL COMMENT '处理时间',
    PRIMARY KEY (event_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci
  COMMENT = '已处理 MQ 事件';
