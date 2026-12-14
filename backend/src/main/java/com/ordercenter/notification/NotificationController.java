package com.ordercenter.notification;

import com.ordercenter.auth.AuthPrincipal;
import com.ordercenter.common.ApiResponse;
import com.ordercenter.common.PageResult;
import com.ordercenter.notification.dto.NotificationDetailResponse;
import com.ordercenter.notification.dto.NotificationSummaryResponse;
import com.ordercenter.notification.dto.UnreadCountResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "站内信")
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @Operation(summary = "分页查询消息")
    @GetMapping
    public ApiResponse<PageResult<NotificationSummaryResponse>> page(
            @RequestParam(defaultValue = "all") String tab,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return ApiResponse.ok(
                notificationService.page(principal.userId(), tab, page, size)
        );
    }

    @Operation(summary = "未读消息数")
    @GetMapping("/unread-count")
    public ApiResponse<UnreadCountResponse> unreadCount(
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return ApiResponse.ok(
                new UnreadCountResponse(
                        notificationService.unreadCount(principal.userId())
                )
        );
    }

    @Operation(summary = "消息详情")
    @GetMapping("/{id}")
    public ApiResponse<NotificationDetailResponse> detail(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return ApiResponse.ok(
                notificationService.detail(id, principal.userId())
        );
    }

    @Operation(summary = "标记消息已读")
    @PostMapping("/{id}/read")
    public ApiResponse<NotificationDetailResponse> markRead(
            @PathVariable Long id,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return ApiResponse.ok(
                notificationService.markRead(id, principal.userId())
        );
    }
}
