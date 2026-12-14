-- 将迁移前已使用优惠券的归属订单补齐，保证旧订单删除时仍能按 orderId 释放
UPDATE coupons c
JOIN orders o ON o.coupon_id = c.id
SET c.used_order_id = o.id
WHERE c.status = 'USED'
  AND c.used_order_id IS NULL
  AND o.status <> 'C';
