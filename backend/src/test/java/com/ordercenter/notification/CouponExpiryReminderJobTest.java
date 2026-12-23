package com.ordercenter.notification;

import com.ordercenter.auth.entity.AppUser;
import com.ordercenter.auth.repository.AppUserRepository;
import com.ordercenter.coupon.Coupon;
import com.ordercenter.coupon.CouponRepository;
import com.ordercenter.coupon.CouponStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 优惠券过期提醒定时任务单元测试。
 * 通知服务换成线程安全的记录实现，其余查询用模拟代替，线程池使用真实实现。
 */
@ExtendWith(MockitoExtension.class)
class CouponExpiryReminderJobTest {

    private static final long USER_ID = 7L;
    private static final long OTHER_USER_ID = 8L;

    @Mock
    private CouponRepository couponRepository;
    @Mock
    private AppUserRepository userRepository;

    private RecordingNotificationService notificationService;
    private ThreadPoolTaskExecutor executor;
    private CouponExpiryReminderJob job;

    @BeforeEach
    void setUp() {
        notificationService = new RecordingNotificationService();
        executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setThreadNamePrefix("reminder-test-");
        executor.initialize();
        job = new CouponExpiryReminderJob(couponRepository, userRepository, notificationService, executor);
    }

    @AfterEach
    void tearDown() {
        executor.shutdown();
    }

    @Test
    @DisplayName("没有 24 小时内到期的可用券时不生成提醒")
    void doesNothingWhenNoCouponExpiring() {
        when(couponRepository.findExpiringAvailable(eq(CouponStatus.AVAILABLE), any(), any()))
                .thenReturn(List.of());

        job.remindExpiringCoupons();

        assertThat(notificationService.batches).isEmpty();
        verify(userRepository, never()).findByEnabledTrue();
    }

    @Test
    @DisplayName("查询到期券时使用可用状态和未来 24 小时的时间窗口")
    void queriesWithAvailableStatusAndNextDayWindow() {
        when(couponRepository.findExpiringAvailable(eq(CouponStatus.AVAILABLE), any(), any()))
                .thenReturn(List.of());

        job.remindExpiringCoupons();

        ArgumentCaptor<LocalDateTime> from = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> until = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(couponRepository).findExpiringAvailable(eq(CouponStatus.AVAILABLE), from.capture(), until.capture());
        assertThat(until.getValue()).isEqualTo(from.getValue().plusDays(1));
        // 时间窗口按北京时间计算，与当前时间相差不超过一分钟
        assertThat(from.getValue())
                .isBetween(LocalDateTime.now().minusMinutes(1), LocalDateTime.now().plusMinutes(1));
    }

    @Test
    @DisplayName("没有启用的用户时不生成提醒")
    void doesNothingWhenNoEnabledUser() {
        when(couponRepository.findExpiringAvailable(eq(CouponStatus.AVAILABLE), any(), any()))
                .thenReturn(List.of(coupon(501L)));
        when(userRepository.findByEnabledTrue()).thenReturn(List.of());

        job.remindExpiringCoupons();

        assertThat(notificationService.batches).isEmpty();
    }

    @Test
    @DisplayName("把全部到期券和全部启用用户交给通知服务生成提醒")
    void passesAllCouponsAndEnabledUsers() {
        when(couponRepository.findExpiringAvailable(eq(CouponStatus.AVAILABLE), any(), any()))
                .thenReturn(List.of(coupon(501L), coupon(502L)));
        when(userRepository.findByEnabledTrue()).thenReturn(List.of(user(USER_ID), user(OTHER_USER_ID)));

        job.remindExpiringCoupons();

        assertThat(notificationService.batches).hasSize(1);
        assertThat(notificationService.batches.getFirst().couponIds()).containsExactly(501L, 502L);
        assertThat(notificationService.batches.getFirst().userIds())
                .containsExactlyInAnyOrder(USER_ID, OTHER_USER_ID);
    }

    @Test
    @DisplayName("到期券超过 50 张时按每批 50 张拆分，且不遗漏不重复")
    void splitsCouponsIntoBatchesOfFifty() {
        List<Coupon> coupons = LongStream.rangeClosed(1, 120).mapToObj(CouponExpiryReminderJobTest::coupon).toList();
        when(couponRepository.findExpiringAvailable(eq(CouponStatus.AVAILABLE), any(), any()))
                .thenReturn(coupons);
        when(userRepository.findByEnabledTrue()).thenReturn(List.of(user(USER_ID)));

        job.remindExpiringCoupons();

        List<List<Long>> batches = notificationService.batches.stream().map(Batch::couponIds).toList();
        assertThat(batches).hasSize(3);
        assertThat(batches).extracting(List::size).containsExactlyInAnyOrder(50, 50, 20);
        assertThat(batches.stream().flatMap(List::stream).distinct().count()).isEqualTo(120);
    }

    @Test
    @DisplayName("某一批生成失败不影响其他批次，任务本身不抛异常")
    void continuesWhenOneBatchFails() {
        List<Coupon> coupons = LongStream.rangeClosed(1, 100).mapToObj(CouponExpiryReminderJobTest::coupon).toList();
        when(couponRepository.findExpiringAvailable(eq(CouponStatus.AVAILABLE), any(), any()))
                .thenReturn(coupons);
        when(userRepository.findByEnabledTrue()).thenReturn(List.of(user(USER_ID)));
        notificationService.failOnCouponId = 73L;

        assertThatCode(() -> job.remindExpiringCoupons()).doesNotThrowAnyException();

        // 失败的那一批不会生成任何提醒，另一批正常完成
        assertThat(notificationService.batches).hasSize(1);
        assertThat(notificationService.batches.getFirst().createdCount()).isEqualTo(50);
    }

    private static Coupon coupon(long id) {
        Coupon coupon = new Coupon();
        ReflectionTestUtils.setField(coupon, "id", id);
        return coupon;
    }

    private static AppUser user(long id) {
        AppUser user = new AppUser();
        ReflectionTestUtils.setField(user, "id", id);
        user.setEnabled(true);
        return user;
    }

    private record Batch(List<Long> couponIds, List<Long> userIds, int createdCount) {
    }

    /**
     * 记录调用的通知服务：在任务线程中被并发调用，因此使用线程安全的集合。
     */
    private static final class RecordingNotificationService extends NotificationService {

        private final List<Batch> batches = new CopyOnWriteArrayList<>();
        private volatile long failOnCouponId = -1L;

        private RecordingNotificationService() {
            super(null, null, null);
        }

        @Override
        public int createCouponExpiringBatch(List<Long> couponIds, List<Long> userIds) {
            if (couponIds.contains(failOnCouponId)) {
                throw new IllegalStateException("模拟数据库异常");
            }
            int created = couponIds.size() * userIds.size();
            batches.add(new Batch(List.copyOf(couponIds), List.copyOf(userIds), created));
            return created;
        }
    }
}
