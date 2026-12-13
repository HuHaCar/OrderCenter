package com.ordercenter.notification;

import com.ordercenter.common.PageResult;
import com.ordercenter.file.FileAsset;
import com.ordercenter.notification.dto.NotificationDetailResponse;
import com.ordercenter.notification.dto.NotificationSummaryResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
@Transactional(readOnly = true)
public class NotificationService {

    private static final int MAX_PAGE_SIZE = 50;
    public static final String TYPE_FILE_UPLOAD_COMPLETED = "FILE_UPLOAD_COMPLETED";
    public static final String TYPE_COUPON_EXPIRING_SOON = "COUPON_EXPIRING_SOON";

    private final UserNotificationRepository notificationRepository;

    public NotificationService(UserNotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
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
        notificationRepository.save(notification);
    }

    /**
     * 优惠券即将过期提醒：每个用户每天最多一条。
     */
    @Transactional
    public void createCouponExpiringSoon(
            Long userId,
            int cashCount,
            int discountCount,
            LocalDate reminderDate
    ) {
        int total = cashCount + discountCount;
        if (total <= 0) {
            return;
        }
        String dedupKey = TYPE_COUPON_EXPIRING_SOON
                + ":" + userId
                + ":" + reminderDate;
        if (notificationRepository.existsByDedupKey(dedupKey)) {
            return;
        }

        UserNotification notification = new UserNotification();
        notification.setUserId(userId);
        notification.setType(TYPE_COUPON_EXPIRING_SOON);
        notification.setTitle("优惠券即将过期提醒");
        notification.setContent(
                "有" + total + "张优惠券即将过期，包含"
                        + cashCount + "张现金券，"
                        + discountCount + "张折扣券"
        );
        notification.setBusinessType("COUPON");
        notification.setDedupKey(dedupKey);
        notificationRepository.save(notification);
    }

    /**
     * 批量生成优惠券过期提醒，一个事务内批量写入一批用户通知。
     */
    @Transactional
    public void createCouponExpiringBatch(
            List<Long> userIds,
            int cashCount,
            int discountCount,
            LocalDate reminderDate
    ) {
        int total = cashCount + discountCount;
        if (total <= 0 || userIds.isEmpty()) {
            return;
        }

        List<UserNotification> batch = new ArrayList<>();
        for (Long userId : userIds) {
            String dedupKey = TYPE_COUPON_EXPIRING_SOON
                    + ":" + userId
                    + ":" + reminderDate;
            if (notificationRepository.existsByDedupKey(dedupKey)) {
                continue;
            }
            UserNotification notification = new UserNotification();
            notification.setUserId(userId);
            notification.setType(TYPE_COUPON_EXPIRING_SOON);
            notification.setTitle("优惠券即将过期提醒");
            notification.setContent(
                    "有" + total + "张优惠券即将过期，包含"
                            + cashCount + "张现金券，"
                            + discountCount + "张折扣券"
            );
            notification.setBusinessType("COUPON");
            notification.setDedupKey(dedupKey);
            batch.add(notification);
        }
        if (!batch.isEmpty()) {
            notificationRepository.saveAll(batch);
        }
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
