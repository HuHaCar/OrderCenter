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

    /**
     * 优惠券展示排序：有效券在前，已过期券在后，再按 id 排序。
     */
    @Query("""
            select c
              from Coupon c
             where c.couponType = :couponType
               and c.status = :status
             order by case when c.validTo > :now then 0 else 1 end,
                      c.id asc
            """)
    Page<Coupon> findPageForDisplay(
            @Param("couponType") CouponType couponType,
            @Param("status") CouponStatus status,
            @Param("now") LocalDateTime now,
            Pageable pageable
    );

    List<Coupon> findByStatusAndValidFromLessThanEqualAndValidToAfterOrderByIdAsc(
            CouponStatus status,
            LocalDateTime validFrom,
            LocalDateTime validTo
    );

    /**
     * 查询未来指定时间窗口内即将过期且当前已生效的可用券。
     */
    @Query("""
            select c
              from Coupon c
             where c.status = :status
               and c.validFrom <= :now
               and c.validTo > :now
               and c.validTo <= :until
             order by c.validTo asc, c.id asc
            """)
    List<Coupon> findExpiringAvailable(
            @Param("status") CouponStatus status,
            @Param("now") LocalDateTime now,
            @Param("until") LocalDateTime until
    );

    /**
     * 原子预占优惠券，防止两个订单并发使用同一张券。
     * 返回 0 表示优惠券已经被预占或使用。
     */
    @Modifying
    @Query("""
            update Coupon c
               set c.status = :reserved,
                   c.reservedOrderId = :orderId,
                   c.reservedAt = :reservedAt
             where c.id = :id
               and c.status = :available
               and c.validFrom <= :reservedAt
               and c.validTo > :reservedAt
            """)
    int reserve(
            @Param("id") Long id,
            @Param("orderId") Long orderId,
            @Param("reservedAt") LocalDateTime reservedAt,
            @Param("available") CouponStatus available,
            @Param("reserved") CouponStatus reserved
    );

    /**
     * 消费 ORDER_CREATED 后，将预占状态确认为最终使用。
     */
    @Modifying
    @Query("""
            update Coupon c
               set c.status = :used,
                   c.usedOrderId = :orderId,
                   c.usedAt = :usedAt,
                   c.reservedOrderId = null,
                   c.reservedAt = null
             where c.id = :id
               and c.status = :reserved
               and c.reservedOrderId = :orderId
            """)
    int confirmUsed(
            @Param("id") Long id,
            @Param("orderId") Long orderId,
            @Param("usedAt") LocalDateTime usedAt,
            @Param("reserved") CouponStatus reserved,
            @Param("used") CouponStatus used
    );

    /**
     * 仅释放当前订单占用的优惠券，避免过期消息误释放其他订单的券。
     */
    @Modifying
    @Query("""
            update Coupon c
               set c.status = :available,
                   c.reservedOrderId = null,
                   c.usedOrderId = null,
                   c.reservedAt = null,
                   c.usedAt = null
             where c.id = :id
               and (c.reservedOrderId = :orderId or c.usedOrderId = :orderId)
            """)
    int release(
            @Param("id") Long id,
            @Param("orderId") Long orderId,
            @Param("available") CouponStatus available
    );
}
