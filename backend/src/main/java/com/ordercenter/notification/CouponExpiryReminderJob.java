package com.ordercenter.notification;

import com.ordercenter.auth.entity.AppUser;
import com.ordercenter.auth.repository.AppUserRepository;
import com.ordercenter.coupon.CouponRepository;
import com.ordercenter.coupon.CouponStatus;
import com.ordercenter.coupon.CouponType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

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
    private final ThreadPoolTaskExecutor notificationExecutor;

    public CouponExpiryReminderJob(
            CouponRepository couponRepository,
            AppUserRepository userRepository,
            NotificationService notificationService,
            @Qualifier("notificationExecutor") ThreadPoolTaskExecutor notificationExecutor
    ) {
        this.couponRepository = couponRepository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
        this.notificationExecutor = notificationExecutor;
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
        List<Long> userIds = users.stream().map(AppUser::getId).toList();

        // 按 100 个用户分片，交给通知线程池批量生成
        List<CompletableFuture<Void>> tasks = new ArrayList<>();
        for (int start = 0; start < userIds.size(); start += 100) {
            List<Long> batch = userIds.subList(
                    start,
                    Math.min(start + 100, userIds.size())
            );
            tasks.add(CompletableFuture.runAsync(
                    () -> notificationService.createCouponExpiringBatch(
                            batch,
                            cashCount,
                            discountCount,
                            reminderDate
                    ),
                    notificationExecutor
            ));
        }
        try {
            CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new)).join();
        } catch (RuntimeException exception) {
            log.error("部分用户优惠券过期提醒生成失败", exception);
        }
        log.info("已发送优惠券即将过期提醒：现金券 {} 张，折扣券 {} 张，用户 {} 个",
                cashCount, discountCount, users.size());
    }
}
