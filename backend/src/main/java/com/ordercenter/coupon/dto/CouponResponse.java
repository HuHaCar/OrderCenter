package com.ordercenter.coupon.dto;

import com.ordercenter.coupon.Coupon;

import java.math.BigDecimal;

public record CouponResponse(
        Long id,
        String code,
        String type,
        BigDecimal amount,
        BigDecimal discount
) {

    public static CouponResponse from(Coupon coupon) {
        return new CouponResponse(
                coupon.getId(),
                coupon.getCode(),
                coupon.getCouponType().getCode(),
                coupon.getAmount(),
                coupon.getDiscount()
        );
    }
}
