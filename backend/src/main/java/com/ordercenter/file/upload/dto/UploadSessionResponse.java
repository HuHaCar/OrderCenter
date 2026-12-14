package com.ordercenter.file.upload.dto;

import com.ordercenter.file.upload.UploadSession;

import java.time.LocalDateTime;
import java.util.List;

public record UploadSessionResponse(
        String uploadId,
        String fileName,
        long totalSize,
        int chunkSize,
        int totalChunks,
        int uploadedChunks,
        List<Integer> uploadedChunkIndexes,
        String status,
        LocalDateTime expiresAt
) {

    public static UploadSessionResponse from(
            UploadSession session,
            List<Integer> uploadedChunkIndexes
    ) {
        return new UploadSessionResponse(
                session.getUploadId(),
                session.getOriginalName(),
                session.getTotalSize(),
                session.getChunkSize(),
                session.getTotalChunks(),
                uploadedChunkIndexes.size(),
                uploadedChunkIndexes,
                session.getStatus().name(),
                session.getExpiresAt()
        );
    }
}
