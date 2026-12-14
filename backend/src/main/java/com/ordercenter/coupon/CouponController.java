package com.ordercenter.coupon;

import com.ordercenter.common.ApiResponse;
import com.ordercenter.common.PageResult;
import com.ordercenter.coupon.dto.CouponResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "优惠券接口")
@RestController
@RequestMapping("/api")
public class CouponController {

    private final CouponService couponService;

    public CouponController(CouponService couponService) {
        this.couponService = couponService;
    }

    @Operation(summary = "查询可用优惠券")
    @GetMapping("/availableCoupons")
    public ApiResponse<java.util.List<CouponResponse>> available() {
        return ApiResponse.ok(couponService.available());
    }

    @Operation(summary = "分页查询优惠券")
    @GetMapping("/queryCoupons")
    public ApiResponse<PageResult<CouponResponse>> page(
            @Parameter(description = "类型：CASH / DISCOUNT")
            @RequestParam(defaultValue = "CASH") String type,

            @Parameter(description = "页码，从 1 开始")
            @RequestParam(defaultValue = "1") int page,

            @Parameter(description = "每页条数，最大 50")
            @RequestParam(defaultValue = "10") int size
    ) {
        return ApiResponse.ok(couponService.page(type, page, size));
    }
}
