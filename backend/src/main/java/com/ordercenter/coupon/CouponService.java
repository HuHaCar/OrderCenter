package com.ordercenter.coupon;

import com.ordercenter.common.PageResult;
import com.ordercenter.coupon.dto.CouponResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class CouponService {

    private static final int MAX_PAGE_SIZE = 50;

    private final CouponRepository couponRepository;

    public CouponService(CouponRepository couponRepository) {
        this.couponRepository = couponRepository;
    }

    public PageResult<CouponResponse> page(String type, int page, int size) {
        // 校验类型，并限制页面允许的分页大小
        CouponType couponType = CouponType.fromCode(type);
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        // 可用券在前、过期券在后；分页在数据库层完成，保证跨页顺序正确
        Page<Coupon> result = couponRepository.findPageForDisplay(
                couponType,
                CouponStatus.AVAILABLE,
                LocalDateTime.now(),
                PageRequest.of(safePage - 1, safeSize)
        );

        List<CouponResponse> records = result.getContent().stream()
                .map(CouponResponse::from)
                .toList();

        return new PageResult<>(
                records,
                result.getTotalElements(),
                safePage,
                safeSize
        );
    }

    public List<CouponResponse> available() {
        // 新建订单下拉框只加载当前有效期内且可用的券
        LocalDateTime now = LocalDateTime.now();
        return couponRepository
                .findByStatusAndValidFromLessThanEqualAndValidToAfterOrderByIdAsc(
                        CouponStatus.AVAILABLE,
                        now,
                        now
                )
                .stream()
                .map(CouponResponse::from)
                .toList();
    }

    /**
     * 下单前先校验券状态并计算实付金额，不修改数据库。
     * 真正占用券由 {@link #reserve(Long, Long)} 在订单已保存后执行。
     */
    public CouponUsage preview(Long couponId, BigDecimal subtotal) {
        if (couponId == null) {
            return null;
        }
        if (subtotal == null) {
            throw new IllegalArgumentException("使用优惠券前请先填写数量和单价");
        }

        Coupon coupon = couponRepository.findById(couponId)
                .orElseThrow(() -> new IllegalArgumentException("优惠券不存在"));
        if (coupon.getStatus() != CouponStatus.AVAILABLE) {
            throw new IllegalArgumentException("优惠券已被使用");
        }

        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(coupon.getValidFrom())) {
            throw new IllegalArgumentException("优惠券尚未生效");
        }
        if (!now.isBefore(coupon.getValidTo())) {
            throw new IllegalArgumentException("优惠券已过期");
        }

        return new CouponUsage(coupon, calculatePayable(coupon, subtotal));
    }

    /**
     * 订单落库后原子预占优惠券，保证并发下单不会使用同一张券。
     */
    @Transactional
    public void reserve(Long couponId, Long orderId) {
        if (couponId == null || orderId == null) {
            return;
        }
        int updated = couponRepository.reserve(
                couponId,
                orderId,
                LocalDateTime.now(),
                CouponStatus.AVAILABLE,
                CouponStatus.RESERVED
        );
        if (updated == 0) {
            throw new IllegalArgumentException("优惠券已被其他订单使用");
        }
    }

    /**
     * MQ 消费者确认订单创建事件后，将预占状态改为最终使用。
     */
    @Transactional
    public void confirmUsed(Long couponId, Long orderId) {
        if (couponId == null || orderId == null) {
            return;
        }
        couponRepository.confirmUsed(
                couponId,
                orderId,
                LocalDateTime.now(),
                CouponStatus.RESERVED,
                CouponStatus.USED
        );
    }

    /**
     * 删除订单时释放该订单占用的优惠券。
     * 同时供订单事务和 MQ 消费者调用，重复调用是幂等的。
     */
    @Transactional
    public void release(Long couponId, Long orderId) {
        if (couponId == null || orderId == null) {
            return;
        }
        couponRepository.release(couponId, orderId, CouponStatus.AVAILABLE);
    }

    private static BigDecimal calculatePayable(Coupon coupon, BigDecimal subtotal) {
        if (coupon.getCouponType() == CouponType.CASH) {
            if (coupon.getAmount() == null) {
                throw new IllegalArgumentException("现金券金额配置不正确");
            }
            return subtotal.subtract(coupon.getAmount())
                    .max(BigDecimal.ZERO)
                    .setScale(2, RoundingMode.HALF_UP);
        }

        if (coupon.getDiscount() == null) {
            throw new IllegalArgumentException("折扣券折扣配置不正确");
        }
        return subtotal.multiply(coupon.getDiscount())
                .divide(BigDecimal.TEN, 2, RoundingMode.HALF_UP);
    }

    public record CouponUsage(Coupon coupon, BigDecimal payableAmount) {
    }
}
