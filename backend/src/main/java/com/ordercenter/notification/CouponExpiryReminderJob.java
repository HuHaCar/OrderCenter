package com.ordercenter.notification;

import com.ordercenter.auth.entity.AppUser;
import com.ordercenter.auth.repository.AppUserRepository;
import com.ordercenter.coupon.Coupon;
import com.ordercenter.coupon.CouponRepository;
import com.ordercenter.coupon.CouponStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 优惠券即将过期提醒任务。
 * 每 5 分钟检查未来 24 小时内到期的可用券，每张券分别为启用用户生成一条站内信。
 */
@Component
public class CouponExpiryReminderJob {

    private static final Logger log = LoggerFactory.getLogger(CouponExpiryReminderJob.class);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TRACE_TIME =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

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

    /**
     * 定时任务：扫描即将过期优惠券并按券逐张生成提醒。
     */
    @Scheduled(
            fixedDelayString = "${app.coupon.expiry-reminder-interval-ms:300000}",
            initialDelayString = "${app.coupon.expiry-reminder-initial-delay-ms:10000}"
    )
    public void remindExpiringCoupons() {
        String traceId = "job-coupon-expiry-" + LocalDateTime.now(ZONE).format(TRACE_TIME)
                + "-" + UUID.randomUUID().toString().substring(0, 8);
        MDC.put("traceId", traceId);
        try {
            LocalDateTime now = LocalDateTime.now(ZONE);
            LocalDateTime until = now.plusDays(1);

            // 查询未来 24 小时内到期且当前已生效的可用券
            List<Coupon> expiringCoupons = couponRepository.findExpiringAvailable(
                    CouponStatus.AVAILABLE,
                    now,
                    until
            );
            if (expiringCoupons.isEmpty()) {
                log.debug("没有 24 小时内到期的可用优惠券");
                return;
            }

            // 当前优惠券通知发给所有启用用户
            List<Long> userIds = userRepository.findByEnabledTrue()
                    .stream()
                    .map(AppUser::getId)
                    .toList();
            if (userIds.isEmpty()) {
                return;
            }

            // 每 50 张券一批，交给通知线程池并行生成
            List<Long> couponIds = expiringCoupons.stream()
                    .map(Coupon::getId)
                    .toList();
            List<CompletableFuture<Integer>> tasks = new ArrayList<>();
            for (int start = 0; start < couponIds.size(); start += 50) {
                List<Long> batch = couponIds.subList(
                        start,
                        Math.min(start + 50, couponIds.size())
                );
                tasks.add(CompletableFuture.supplyAsync(
                        () -> notificationService.createCouponExpiringBatch(batch, userIds),
                        notificationExecutor
                ));
            }

            int created = 0;
            for (CompletableFuture<Integer> task : tasks) {
                try {
                    created += task.join();
                } catch (RuntimeException exception) {
                    log.error("部分优惠券过期提醒生成失败", exception);
                }
            }
            log.info("优惠券即将过期提醒检查完成：即将过期 {} 张，新增提醒 {} 条，用户 {} 个",
                    expiringCoupons.size(), created, userIds.size());
        } finally {
            MDC.remove("traceId");
        }
    }
}
