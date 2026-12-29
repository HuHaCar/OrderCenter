package com.ordercenter.messaging;

import java.time.LocalDateTime;

public record FileUploadEventMessage(
        String eventId,
        String eventType,
        Long fileId,
        String uploadId,
        String fileName,
        long fileSize,
        Long uploadedBy,
        LocalDateTime occurredAt,
        String traceId
) {
}
