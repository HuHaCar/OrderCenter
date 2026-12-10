package com.ordercenter.notification;

import com.ordercenter.auth.entity.AppUser;
import com.ordercenter.auth.repository.AppUserRepository;
import com.ordercenter.coupon.CouponRepository;
import com.ordercenter.coupon.CouponStatus;
import com.ordercenter.coupon.CouponType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 优惠券即将过期提醒任务。
 *
 * 每小时检查未来 24 小时内到期的可用券，按现金券/折扣券统计后，
 * 给所有启用用户写入一条按天去重的站内信。
 */
@Component
public class CouponExpiryReminderJob {

    private static final Logger log = LoggerFactory.getLogger(CouponExpiryReminderJob.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final CouponRepository couponRepository;
    private final AppUserRepository userRepository;
    private final NotificationService notificationService;

    public CouponExpiryReminderJob(
            CouponRepository couponRepository,
            AppUserRepository userRepository,
            NotificationService notificationService
    ) {
        this.couponRepository = couponRepository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
    }

    @Scheduled(
            fixedDelayString = "${app.coupon.expiry-reminder-interval-ms:3600000}",
            initialDelayString = "60000"
    )
    public void remindExpiringCoupons() {
        LocalDateTime now = LocalDateTime.now(ZONE);
        LocalDateTime until = now.plusDays(1);
        // 按券类型分别统计状态为 AVAILABLE 的现金券（CASH）有多少张即将过期
        int cashCount = Math.toIntExact(
                couponRepository.countByStatusAndCouponTypeAndValidToAfterAndValidToLessThanEqual(
                        CouponStatus.AVAILABLE,
                        CouponType.CASH,
                        now,
                        until
                )
        );
        // 按券类型分别统计状态为 AVAILABLE 的折扣券（DISCOUNT）有多少张即将过期
        int discountCount = Math.toIntExact(
                couponRepository.countByStatusAndCouponTypeAndValidToAfterAndValidToLessThanEqual(
                        CouponStatus.AVAILABLE,
                        CouponType.DISCOUNT,
                        now,
                        until
                )
        );
        if (cashCount + discountCount == 0) {
            return;
        }

        List<AppUser> users = userRepository.findByEnabledTrue();
        LocalDate reminderDate = LocalDate.now(ZONE);
        // 查出所有 enabled = true 的用户，逐个调用 notificationService.createCouponExpiringSoon(...) 
        // 创建一条“优惠券即将过期”的通知，带上现金券数、折扣券数和提醒日期。
        for (AppUser user : users) {
            notificationService.createCouponExpiringSoon(
                    user.getId(),
                    cashCount,
                    discountCount,
                    reminderDate
            );
        }
        log.info("已发送优惠券即将过期提醒：现金券 {} 张，折扣券 {} 张，用户 {} 个",
                cashCount, discountCount, users.size());
    }
}
