-- 优惠券编号：YHQ + 7 位序号
ALTER TABLE coupons
    ADD COLUMN code VARCHAR(20) NULL COMMENT '优惠券编号' AFTER id;

UPDATE coupons
SET code = CONCAT('YHQ', LPAD(id, 7, '0'))
WHERE code IS NULL;

ALTER TABLE coupons
    MODIFY COLUMN code VARCHAR(20) NOT NULL COMMENT '优惠券编号',
    ADD UNIQUE KEY uk_coupons_code (code),
    ADD COLUMN used_at DATETIME(6) NULL COMMENT '使用时间，NULL 表示未使用' AFTER discount;

-- 订单与优惠券的一对一关联
ALTER TABLE orders
    ADD COLUMN coupon_id BIGINT NULL COMMENT '使用的优惠券ID' AFTER create_by,
    ADD KEY idx_orders_coupon (coupon_id),
    ADD CONSTRAINT fk_orders_coupon
        FOREIGN KEY (coupon_id) REFERENCES coupons (id);
