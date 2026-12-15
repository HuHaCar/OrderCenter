package com.ordercenter.coupon.dto;

import com.ordercenter.coupon.Coupon;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;

public record CouponResponse(
        Long id,
        String code,
        String type,
        BigDecimal amount,
        BigDecimal discount,
        String validFrom,
        String validTo,
        boolean expired
) {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    public static CouponResponse from(Coupon coupon) {
        return new CouponResponse(
                coupon.getId(),
                coupon.getCode(),
                coupon.getCouponType().getCode(),
                coupon.getAmount(),
                coupon.getDiscount(),
                toUtc(coupon.getValidFrom()),
                toUtc(coupon.getValidTo()),
                !coupon.getValidTo().isAfter(LocalDateTime.now(BUSINESS_ZONE))
        );
    }

    /**
     * 数据库中的有效期是业务本地时间（Asia/Shanghai），
     * 接口统一返回带 Z 的 UTC ISO 字符串，交给前端按时区展示。
     */
    private static String toUtc(LocalDateTime value) {
        if (value == null) {
            return null;
        }
        return value.atZone(BUSINESS_ZONE).toInstant().toString();
    }
}
