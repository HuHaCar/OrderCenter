-- 优惠券有效期：现有数据统一设置从当前时间起 10 天内有效
ALTER TABLE coupons
    ADD COLUMN valid_from DATETIME(6) NULL COMMENT '有效期开始时间' AFTER discount,
    ADD COLUMN valid_to DATETIME(6) NULL COMMENT '有效期结束时间' AFTER valid_from;

UPDATE coupons
SET valid_from = NOW(6),
    valid_to = DATE_ADD(NOW(6), INTERVAL 10 DAY)
WHERE valid_from IS NULL OR valid_to IS NULL;

ALTER TABLE coupons
    MODIFY COLUMN valid_from DATETIME(6) NOT NULL COMMENT '有效期开始时间',
    MODIFY COLUMN valid_to DATETIME(6) NOT NULL COMMENT '有效期结束时间',
    ADD KEY idx_coupons_type_status_validity (coupon_type, status, valid_to);
