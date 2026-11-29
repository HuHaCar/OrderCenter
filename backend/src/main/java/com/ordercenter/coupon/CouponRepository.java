package com.ordercenter.coupon;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface CouponRepository extends JpaRepository<Coupon, Long> {

    Page<Coupon> findByCouponTypeAndUsedAtIsNull(CouponType couponType, Pageable pageable);

    List<Coupon> findByUsedAtIsNullOrderByIdAsc();

    /**
     * 原子占用优惠券，防止两个订单并发使用同一张券。
     * 返回 0 表示优惠券已经被其他订单使用。
     */
    @Modifying
    @Query("""
            update Coupon c
               set c.usedAt = :usedAt
             where c.id = :id
               and c.usedAt is null
            """)
    int markUsed(
            @Param("id") Long id,
            @Param("usedAt") LocalDateTime usedAt
    );

    /**
     * 释放优惠券，重新变为可用。
     * 实际执行 SQL：
        UPDATE coupons
        SET used_at = NULL
        WHERE id = ?
        AND used_at IS NOT NULL;
     */
    @Modifying
    @Query("""
            update Coupon c
               set c.usedAt = null
             where c.id = :id
               and c.usedAt is not null
            """)
    int release(@Param("id") Long id);
}
