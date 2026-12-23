package com.ordercenter.notification;

import com.ordercenter.common.PageResult;
import com.ordercenter.coupon.Coupon;
import com.ordercenter.coupon.CouponRepository;
import com.ordercenter.coupon.CouponType;
import com.ordercenter.file.FileAsset;
import com.ordercenter.notification.dto.NotificationDetailResponse;
import com.ordercenter.notification.NotificationCreatedEvent.CreatedNotification;
import com.ordercenter.notification.dto.NotificationSummaryResponse;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
@Transactional(readOnly = true)
public class NotificationService {

    private static final int MAX_PAGE_SIZE = 50;
    public static final String TYPE_FILE_UPLOAD_COMPLETED = "FILE_UPLOAD_COMPLETED";
    public static final String TYPE_COUPON_EXPIRING_SOON = "COUPON_EXPIRING_SOON";

    private static final DateTimeFormatter EXPIRY_KEY_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final DateTimeFormatter EXPIRY_TEXT_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final UserNotificationRepository notificationRepository;
    private final CouponRepository couponRepository;
    private final ApplicationEventPublisher eventPublisher;

    public NotificationService(
            UserNotificationRepository notificationRepository,
            CouponRepository couponRepository,
            ApplicationEventPublisher eventPublisher
    ) {
        this.notificationRepository = notificationRepository;
        this.couponRepository = couponRepository;
        this.eventPublisher = eventPublisher;
    }

    public PageResult<NotificationSummaryResponse> page(
            Long userId,
            String tab,
            int page,
            int size
    ) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        PageRequest pageable = PageRequest.of(safePage - 1, safeSize);
        String safeTab = tab == null ? "all" : tab.toLowerCase(Locale.ROOT);

        Page<UserNotification> result = switch (safeTab) {
            case "unread" -> notificationRepository
                    .findByUserIdAndReadAtIsNullOrderByCreatedAtDesc(userId, pageable);
            case "read" -> notificationRepository
                    .findByUserIdAndReadAtIsNotNullOrderByCreatedAtDesc(userId, pageable);
            default -> notificationRepository
                    .findByUserIdOrderByCreatedAtDesc(userId, pageable);
        };

        List<NotificationSummaryResponse> records = result.getContent().stream()
                .map(NotificationSummaryResponse::from)
                .toList();
        return new PageResult<>(records, result.getTotalElements(), safePage, safeSize);
    }

    public long unreadCount(Long userId) {
        return notificationRepository.countByUserIdAndReadAtIsNull(userId);
    }

    public NotificationDetailResponse detail(Long id, Long userId) {
        return NotificationDetailResponse.from(requireOwned(id, userId));
    }

    @Transactional
    public NotificationDetailResponse markRead(Long id, Long userId) {
        UserNotification notification = requireOwned(id, userId);
        if (notification.getReadAt() == null) {
            notification.setReadAt(LocalDateTime.now());
            notificationRepository.save(notification);
        }
        return NotificationDetailResponse.from(notification);
    }

    /**
     * 文件上传完成后写站内信。dedupKey 防止 MQ 重复消费生成重复消息。
     */
    @Transactional
    public void createFileUploadCompleted(
            FileAsset asset,
            String uploadId,
            Long userId
    ) {
        String dedupKey = TYPE_FILE_UPLOAD_COMPLETED + ":" + asset.getId();
        if (notificationRepository.existsByDedupKey(dedupKey)) {
            return;
        }

        UserNotification notification = new UserNotification();
        notification.setUserId(userId);
        notification.setType(TYPE_FILE_UPLOAD_COMPLETED);
        notification.setTitle("大文件上传完成");
        notification.setContent(
                asset.getOriginalName()
                        + " 已上传完成，文件大小 "
                        + formatFileSize(asset.getFileSize())
        );
        notification.setBusinessType("FILE");
        notification.setBusinessId(asset.getId());
        notification.setDedupKey(dedupKey);
        UserNotification saved = notificationRepository.save(notification);
        // 事务提交后由监听器通过 WebSocket 推送
        publishCreated(List.of(saved));
    }

    /**
     * 为每张即将过期的优惠券分别生成站内信。
     * 去重键按用户 + 优惠券 + 到期时间，保证同一张券同一到期时间只提醒一次，
     * 不同优惠券互不影响。
     */
    @Transactional
    public int createCouponExpiringBatch(
            List<Long> couponIds,
            List<Long> userIds
    ) {
        if (couponIds == null || couponIds.isEmpty() || userIds == null || userIds.isEmpty()) {
            return 0;
        }

        List<Coupon> coupons = couponRepository.findAllById(couponIds);
        List<UserNotification> batch = new ArrayList<>();
        for (Coupon coupon : coupons) {
            String expiryKey = coupon.getValidTo().format(EXPIRY_KEY_FORMAT);
            for (Long userId : userIds) {
                String dedupKey = TYPE_COUPON_EXPIRING_SOON
                        + ":" + userId
                        + ":" + coupon.getId()
                        + ":" + expiryKey;
                if (notificationRepository.existsByDedupKey(dedupKey)) {
                    continue;
                }

                UserNotification notification = new UserNotification();
                notification.setUserId(userId);
                notification.setType(TYPE_COUPON_EXPIRING_SOON);
                notification.setTitle("优惠券 " + coupon.getCode() + " 即将过期");
                notification.setContent(
                        couponLabel(coupon)
                                + " 将于 "
                                + coupon.getValidTo().format(EXPIRY_TEXT_FORMAT)
                                + " 过期"
                );
                notification.setBusinessType("COUPON");
                notification.setBusinessId(coupon.getId());
                notification.setDedupKey(dedupKey);
                batch.add(notification);
            }
        }
        if (batch.isEmpty()) {
            return 0;
        }

        List<UserNotification> saved = notificationRepository.saveAll(batch);
        // 批量写入后统一发布事件，事务提交后逐条推送 WebSocket
        publishCreated(saved);
        return saved.size();
    }

    private static String couponLabel(Coupon coupon) {
        String typeLabel = coupon.getCouponType() == CouponType.CASH ? "现金券" : "折扣券";
        String value;
        if (coupon.getCouponType() == CouponType.CASH) {
            value = "¥" + coupon.getAmount().stripTrailingZeros().toPlainString();
        } else {
            value = coupon.getDiscount().stripTrailingZeros().toPlainString() + "折";
        }
        return typeLabel + " " + coupon.getCode() + "（" + value + "）";
    }

    private void publishCreated(List<UserNotification> notifications) {
        if (notifications == null || notifications.isEmpty()) {
            return;
        }
        eventPublisher.publishEvent(
                new NotificationCreatedEvent(
                        notifications.stream()
                                .map(NotificationService::toCreatedNotification)
                                .toList()
                )
        );
    }

    private static CreatedNotification toCreatedNotification(UserNotification notification) {
        return new CreatedNotification(
                notification.getUserId(),
                notification.getId(),
                notification.getType(),
                notification.getTitle(),
                notification.getContent(),
                notification.getCreatedAt()
        );
    }

    private UserNotification requireOwned(Long id, Long userId) {
        return notificationRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new IllegalArgumentException("消息不存在"));
    }

    private static String formatFileSize(long size) {
        if (size < 1024) return size + " B";
        if (size < 1024 * 1024) return String.format(Locale.ROOT, "%.1f KB", size / 1024.0);
        return String.format(Locale.ROOT, "%.1f MB", size / (1024.0 * 1024.0));
    }
}
