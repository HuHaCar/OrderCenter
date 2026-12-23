package com.ordercenter.notification;

import com.ordercenter.coupon.Coupon;
import com.ordercenter.coupon.CouponRepository;
import com.ordercenter.coupon.CouponType;
import com.ordercenter.file.FileAsset;
import com.ordercenter.notification.NotificationCreatedEvent.CreatedNotification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 站内信服务单元测试。
 * 覆盖本次需求新增的通知创建事件发布，以及按券生成过期提醒的规则。
 */
@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    private static final long USER_ID = 7L;
    private static final long OTHER_USER_ID = 8L;
    private static final LocalDateTime EXPIRES_AT = LocalDateTime.of(2026, 12, 31, 18, 0, 0);

    @Mock
    private UserNotificationRepository notificationRepository;
    @Mock
    private CouponRepository couponRepository;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private NotificationService service;

    @Nested
    @DisplayName("文件上传完成通知")
    class FileUploadCompleted {

        @Test
        @DisplayName("首次上传完成时保存通知并发布创建事件")
        void savesAndPublishesEvent() {
            stubSaveAssigningId(1001L);
            FileAsset asset = asset(500L, "报价单.xlsx", 2048L);

            service.createFileUploadCompleted(asset, "upload-1", USER_ID);

            UserNotification saved = savedNotifications().getFirst();
            assertThat(saved.getUserId()).isEqualTo(USER_ID);
            assertThat(saved.getType()).isEqualTo(NotificationService.TYPE_FILE_UPLOAD_COMPLETED);
            assertThat(saved.getTitle()).isEqualTo("大文件上传完成");
            assertThat(saved.getContent()).isEqualTo("报价单.xlsx 已上传完成，文件大小 2.0 KB");
            assertThat(saved.getBusinessType()).isEqualTo("FILE");
            assertThat(saved.getBusinessId()).isEqualTo(500L);
            assertThat(saved.getDedupKey()).isEqualTo("FILE_UPLOAD_COMPLETED:500");

            List<CreatedNotification> items = publishedItems();
            assertThat(items).hasSize(1);
            assertThat(items.getFirst().userId()).isEqualTo(USER_ID);
            assertThat(items.getFirst().id()).isEqualTo(1001L);
            assertThat(items.getFirst().type()).isEqualTo(NotificationService.TYPE_FILE_UPLOAD_COMPLETED);
            assertThat(items.getFirst().title()).isEqualTo("大文件上传完成");
            assertThat(items.getFirst().createdAt()).isNotNull();
        }

        @Test
        @DisplayName("同一文件重复通知时不再保存也不发布事件")
        void skipsWhenDedupKeyExists() {
            when(notificationRepository.existsByDedupKey("FILE_UPLOAD_COMPLETED:500")).thenReturn(true);

            service.createFileUploadCompleted(asset(500L, "报价单.xlsx", 2048L), "upload-1", USER_ID);

            verify(notificationRepository, never()).save(any());
            verifyNoInteractions(eventPublisher);
        }

        @Test
        @DisplayName("文件大小不足 1KB 时按字节展示")
        void formatsSmallSizeInBytes() {
            stubSaveAssigningId(1001L);

            service.createFileUploadCompleted(asset(1L, "a.txt", 512L), "upload-1", USER_ID);

            assertThat(savedNotifications().getFirst().getContent())
                    .isEqualTo("a.txt 已上传完成，文件大小 512 B");
        }

        @Test
        @DisplayName("文件大小达到 1MB 时按 MB 展示")
        void formatsLargeSizeInMegabytes() {
            stubSaveAssigningId(1001L);
            long threeMegabytes = 3L * 1024 * 1024;

            service.createFileUploadCompleted(asset(1L, "video.mp4", threeMegabytes), "upload-1", USER_ID);

            assertThat(savedNotifications().getFirst().getContent())
                    .isEqualTo("video.mp4 已上传完成，文件大小 3.0 MB");
        }
    }

    @Nested
    @DisplayName("优惠券即将过期提醒")
    class CouponExpiringSoon {

        @Test
        @DisplayName("优惠券编号或用户编号为空时返回 0")
        void returnsZeroForEmptyInput() {
            assertThat(service.createCouponExpiringBatch(null, List.of(USER_ID))).isZero();
            assertThat(service.createCouponExpiringBatch(List.of(501L), null)).isZero();
            assertThat(service.createCouponExpiringBatch(List.of(), List.of(USER_ID))).isZero();
            assertThat(service.createCouponExpiringBatch(List.of(501L), List.of())).isZero();

            verifyNoInteractions(notificationRepository, couponRepository, eventPublisher);
        }

        @Test
        @DisplayName("每张券为每个用户各生成一条提醒")
        void createsOneNotificationPerCouponPerUser() {
            when(couponRepository.findAllById(anyList())).thenReturn(List.of(
                    coupon(501L, CouponType.CASH, "A001"),
                    coupon(502L, CouponType.DISCOUNT, "B002")
            ));
            stubSaveAllAssigningIds(2001L);

            int created = service.createCouponExpiringBatch(List.of(501L, 502L), List.of(USER_ID, OTHER_USER_ID));

            assertThat(created).isEqualTo(4);
            assertThat(savedNotifications())
                    .extracting(UserNotification::getUserId, UserNotification::getBusinessId)
                    .containsExactlyInAnyOrder(
                            tuple(USER_ID, 501L),
                            tuple(OTHER_USER_ID, 501L),
                            tuple(USER_ID, 502L),
                            tuple(OTHER_USER_ID, 502L)
                    );
            assertThat(publishedItems()).hasSize(4);
        }

        @Test
        @DisplayName("现金券和折扣券分别生成对应文案")
        void buildsContentByCouponType() {
            when(couponRepository.findAllById(anyList())).thenReturn(List.of(
                    coupon(501L, CouponType.CASH, "A001"),
                    coupon(502L, CouponType.DISCOUNT, "B002")
            ));
            stubSaveAllAssigningIds(2001L);

            service.createCouponExpiringBatch(List.of(501L, 502L), List.of(USER_ID));

            List<UserNotification> saved = savedNotifications();
            assertThat(saved.get(0).getTitle()).isEqualTo("优惠券 A001 即将过期");
            assertThat(saved.get(0).getContent()).isEqualTo("现金券 A001（¥50） 将于 2026-12-31 18:00 过期");
            assertThat(saved.get(1).getTitle()).isEqualTo("优惠券 B002 即将过期");
            assertThat(saved.get(1).getContent()).isEqualTo("折扣券 B002（8.5折） 将于 2026-12-31 18:00 过期");
            assertThat(saved).allSatisfy(notification -> {
                assertThat(notification.getType()).isEqualTo(NotificationService.TYPE_COUPON_EXPIRING_SOON);
                assertThat(notification.getBusinessType()).isEqualTo("COUPON");
            });
        }

        @Test
        @DisplayName("去重键由用户、优惠券和到期时间组成，已提醒过的组合不再生成")
        void skipsExistingDedupKeys() {
            when(couponRepository.findAllById(anyList())).thenReturn(List.of(
                    coupon(501L, CouponType.CASH, "A001"),
                    coupon(502L, CouponType.CASH, "A002")
            ));
            // 先设置默认未提醒，再单独指定已提醒过的组合
            when(notificationRepository.existsByDedupKey(anyString())).thenReturn(false);
            when(notificationRepository.existsByDedupKey(
                    "COUPON_EXPIRING_SOON:" + USER_ID + ":501:20261231180000")).thenReturn(true);
            stubSaveAllAssigningIds(2001L);

            int created = service.createCouponExpiringBatch(List.of(501L, 502L), List.of(USER_ID));

            assertThat(created).isEqualTo(1);
            assertThat(savedNotifications()).extracting(UserNotification::getBusinessId).containsExactly(502L);
            assertThat(savedNotifications().getFirst().getDedupKey())
                    .isEqualTo("COUPON_EXPIRING_SOON:7:502:20261231180000");
        }

        @Test
        @DisplayName("全部组合都已提醒过时返回 0，不保存也不发布事件")
        void returnsZeroWhenAllDeduplicated() {
            when(couponRepository.findAllById(anyList())).thenReturn(List.of(coupon(501L, CouponType.CASH, "A001")));
            when(notificationRepository.existsByDedupKey(anyString())).thenReturn(true);

            int created = service.createCouponExpiringBatch(List.of(501L), List.of(USER_ID));

            assertThat(created).isZero();
            verify(notificationRepository, never()).saveAll(anyList());
            verifyNoInteractions(eventPublisher);
        }

        @Test
        @DisplayName("发布的创建事件包含全部已保存的通知及其编号")
        void publishesAllSavedNotifications() {
            when(couponRepository.findAllById(anyList())).thenReturn(List.of(coupon(501L, CouponType.CASH, "A001")));
            stubSaveAllAssigningIds(3001L);

            service.createCouponExpiringBatch(List.of(501L), List.of(USER_ID, OTHER_USER_ID));

            assertThat(publishedItems())
                    .extracting(CreatedNotification::id, CreatedNotification::userId)
                    .containsExactly(
                            tuple(3001L, USER_ID),
                            tuple(3002L, OTHER_USER_ID)
                    );
        }
    }

    @Nested
    @DisplayName("已读标记（回归）")
    class MarkRead {

        @Test
        @DisplayName("未读通知标记已读后保存")
        void marksUnreadNotification() {
            UserNotification notification = new UserNotification();
            when(notificationRepository.findByIdAndUserId(11L, USER_ID)).thenReturn(Optional.of(notification));

            service.markRead(11L, USER_ID);

            assertThat(notification.getReadAt()).isNotNull();
            verify(notificationRepository, times(1)).save(notification);
        }

        @Test
        @DisplayName("已读通知重复标记时不再保存")
        void doesNotSaveWhenAlreadyRead() {
            UserNotification notification = new UserNotification();
            notification.setReadAt(LocalDateTime.now());
            when(notificationRepository.findByIdAndUserId(11L, USER_ID)).thenReturn(Optional.of(notification));

            service.markRead(11L, USER_ID);

            verify(notificationRepository, never()).save(any());
        }

        @Test
        @DisplayName("只能标记本人的通知")
        void rejectsNotificationOfOtherUser() {
            when(notificationRepository.findByIdAndUserId(11L, USER_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.markRead(11L, USER_ID))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("消息不存在");
        }
    }

    /**
     * 模拟保存并回填自增主键，与数据库行为保持一致。
     */
    private void stubSaveAssigningId(long id) {
        when(notificationRepository.save(any(UserNotification.class)))
                .thenAnswer(invocation -> withId(invocation.getArgument(0), id));
    }

    /**
     * 模拟批量保存并从起始值依次回填主键。
     */
    private void stubSaveAllAssigningIds(long firstId) {
        when(notificationRepository.saveAll(anyList())).thenAnswer(invocation -> {
            List<UserNotification> batch = invocation.getArgument(0);
            for (int index = 0; index < batch.size(); index++) {
                withId(batch.get(index), firstId + index);
            }
            return batch;
        });
    }

    private static UserNotification withId(UserNotification notification, long id) {
        ReflectionTestUtils.setField(notification, "id", id);
        ReflectionTestUtils.setField(notification, "createdAt", LocalDateTime.of(2026, 12, 22, 10, 30));
        return notification;
    }

    private List<UserNotification> savedNotifications() {
        ArgumentCaptor<UserNotification> single = ArgumentCaptor.forClass(UserNotification.class);
        verify(notificationRepository, atLeast(0)).save(single.capture());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UserNotification>> batch = ArgumentCaptor.forClass(List.class);
        verify(notificationRepository, atLeast(0)).saveAll(batch.capture());
        List<UserNotification> all = new ArrayList<>(single.getAllValues());
        for (List<UserNotification> notifications : batch.getAllValues()) {
            all.addAll(notifications);
        }
        return all;
    }

    private List<CreatedNotification> publishedItems() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(captor.capture());
        return ((NotificationCreatedEvent) captor.getValue()).items();
    }

    private static FileAsset asset(long id, String originalName, long fileSize) {
        FileAsset asset = new FileAsset();
        ReflectionTestUtils.setField(asset, "id", id);
        asset.setOriginalName(originalName);
        asset.setFileSize(fileSize);
        return asset;
    }

    /**
     * 构造一张在固定时间到期的优惠券。
     */
    private static Coupon coupon(long id, CouponType type, String code) {
        Coupon coupon = new Coupon();
        ReflectionTestUtils.setField(coupon, "id", id);
        coupon.setCode(code);
        coupon.setCouponType(type);
        coupon.setValidTo(EXPIRES_AT);
        if (type == CouponType.CASH) {
            coupon.setAmount(new BigDecimal("50.00"));
        } else {
            coupon.setDiscount(new BigDecimal("8.50"));
        }
        return coupon;
    }
}
