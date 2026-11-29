package com.ordercenter.coupon;

import com.ordercenter.common.PageResult;
import com.ordercenter.coupon.dto.CouponResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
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

        // 优惠券列表只展示未使用的券
        Page<Coupon> result = couponRepository.findByCouponTypeAndUsedAtIsNull(
                couponType,
                PageRequest.of(
                        safePage - 1,
                        safeSize,
                        Sort.by(Sort.Direction.ASC, "id")
                )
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
        // 新建订单下拉框只加载未使用的券
        return couponRepository.findByUsedAtIsNullOrderByIdAsc()
                .stream()
                .map(CouponResponse::from)
                .toList();
    }

    @Transactional
    public CouponUsage consume(Long couponId, BigDecimal subtotal) {
        if (couponId == null) {
            return null;
        }
        if (subtotal == null) {
            throw new IllegalArgumentException("使用优惠券前请先填写数量和单价");
        }

        Coupon coupon = couponRepository.findById(couponId)
                .orElseThrow(() -> new IllegalArgumentException("优惠券不存在"));
        if (coupon.getUsedAt() != null) {
            throw new IllegalArgumentException("优惠券已被使用");
        }

        // 原子占用优惠券，防止并发订单重复使用
        int updated = couponRepository.markUsed(couponId, LocalDateTime.now());
        if (updated == 0) {
            throw new IllegalArgumentException("优惠券已被使用");
        }

        BigDecimal payable;
        if (coupon.getCouponType() == CouponType.CASH) {
            if (coupon.getAmount() == null) {
                throw new IllegalArgumentException("现金券金额配置不正确");
            }
            payable = subtotal.subtract(coupon.getAmount())
                    .max(BigDecimal.ZERO)
                    .setScale(2, RoundingMode.HALF_UP);
        } else {
            if (coupon.getDiscount() == null) {
                throw new IllegalArgumentException("折扣券折扣配置不正确");
            }
            payable = subtotal
                    .multiply(coupon.getDiscount())
                    .divide(BigDecimal.TEN, 2, RoundingMode.HALF_UP);
        }

        return new CouponUsage(coupon, payable);
    }

    @Transactional
    public void release(Long couponId) {
        if (couponId != null) {
            couponRepository.release(couponId);
        }
    }

    public record CouponUsage(Coupon coupon, BigDecimal payableAmount) {
    }
}
