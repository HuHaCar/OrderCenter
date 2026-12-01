package com.ordercenter.coupon;

/**
 * 优惠券生命周期状态。
 */
public enum CouponStatus {

    /** 可用 */
    AVAILABLE,

    /** 已被订单预占，等待 MQ 消费确认 */
    RESERVED,

    /** 已最终使用 */
    USED
}
