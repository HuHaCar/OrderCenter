-- 站内信通知
CREATE TABLE user_notifications (
    id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    user_id       BIGINT       NOT NULL COMMENT '接收用户ID',
    type          VARCHAR(40)  NOT NULL COMMENT '通知类型',
    title         VARCHAR(100) NOT NULL COMMENT '通知标题',
    content       VARCHAR(500) NOT NULL COMMENT '通知内容',
    business_type VARCHAR(30)  NULL COMMENT '业务类型，例如 FILE',
    business_id   BIGINT       NULL COMMENT '业务ID',
    read_at       DATETIME(6)  NULL COMMENT '已读时间，NULL 表示未读',
    dedup_key     VARCHAR(100) NULL COMMENT '去重键',
    created_at    DATETIME(6)  NOT NULL COMMENT '创建时间',
    expires_at    DATETIME(6)  NULL COMMENT '过期时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_notifications_dedup (dedup_key),
    KEY idx_notifications_user_read_created (user_id, read_at, created_at),
    CONSTRAINT fk_notifications_user
        FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci
  COMMENT = '用户站内信';

-- 通知消费者的幂等记录，和优惠券消费者的 processed_events 分开
CREATE TABLE processed_notification_events (
    event_id     VARCHAR(36) NOT NULL COMMENT '事件ID',
    event_type   VARCHAR(50) NOT NULL COMMENT '事件类型',
    processed_at DATETIME(6) NOT NULL COMMENT '处理时间',
    PRIMARY KEY (event_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci
  COMMENT = '站内信消费者已处理事件';
