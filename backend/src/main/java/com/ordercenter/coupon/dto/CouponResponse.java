package com.ordercenter.coupon.dto;

import com.ordercenter.coupon.Coupon;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CouponResponse(
        Long id,
        String code,
        String type,
        BigDecimal amount,
        BigDecimal discount,
        LocalDateTime validFrom,
        LocalDateTime validTo,
        boolean expired
) {

    public static CouponResponse from(Coupon coupon) {
        return new CouponResponse(
                coupon.getId(),
                coupon.getCode(),
                coupon.getCouponType().getCode(),
                coupon.getAmount(),
                coupon.getDiscount(),
                coupon.getValidFrom(),
                coupon.getValidTo(),
                !coupon.getValidTo().isAfter(LocalDateTime.now())
        );
    }
}
