package com.ordercenter.coupon;

import java.util.Locale;

/**
 * 优惠券类型编码。
 */
public enum CouponType {

    CASH("现金券"),
    DISCOUNT("折扣券");

    private final String label;

    CouponType(String label) {
        this.label = label;
    }

    public String getCode() {
        return name();
    }

    public String getLabel() {
        return label;
    }

    public static CouponType fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("优惠券类型不能为空");
        }
        try {
            return valueOf(code.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("无效的优惠券类型：" + code);
        }
    }
}
