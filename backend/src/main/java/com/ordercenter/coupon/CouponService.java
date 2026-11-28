package com.ordercenter.coupon;

import com.ordercenter.common.PageResult;
import com.ordercenter.coupon.dto.CouponResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
        // 校验类型，并把分页限制在页面允许的范围
        CouponType couponType = CouponType.fromCode(type);
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        // 按 ID 顺序分页，保证券列表稳定
        Page<Coupon> result = couponRepository.findByCouponType(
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
}
