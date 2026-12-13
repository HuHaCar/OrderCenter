package com.ordercenter.file.upload;

import com.ordercenter.file.FileStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

/**
 * 单个过期上传会话的清理 worker。
 * 由 fileCleanupExecutor 调用，每个 worker 独立事务，失败只影响当前会话。
 */
@Service
public class UploadCleanupWorker {

    private static final Logger log = LoggerFactory.getLogger(UploadCleanupWorker.class);

    private final UploadSessionRepository uploadSessionRepository;
    private final UploadChunkRepository uploadChunkRepository;
    private final FileStorageService fileStorageService;

    public UploadCleanupWorker(
            UploadSessionRepository uploadSessionRepository,
            UploadChunkRepository uploadChunkRepository,
            FileStorageService fileStorageService
    ) {
        this.uploadSessionRepository = uploadSessionRepository;
        this.uploadChunkRepository = uploadChunkRepository;
        this.fileStorageService = fileStorageService;
    }

    @Transactional
    public void cleanupExpiredSession(String uploadId) {
        UploadSession session = uploadSessionRepository.findByUploadId(uploadId)
                .orElse(null);
        // 再次校验状态，避免并发任务重复清理同一个会话
        if (session == null
                || session.getStatus() != UploadSessionStatus.UPLOADING
                || !session.getExpiresAt().isBefore(LocalDateTime.now())) {
            return;
        }

        session.setStatus(UploadSessionStatus.EXPIRED);
        uploadSessionRepository.save(session);
        uploadChunkRepository.deleteByUploadId(uploadId);
        deleteDirectoryQuietly(chunkDirectory(uploadId));
    }

    private Path chunkDirectory(String uploadId) {
        Path directory = fileStorageService.rootPath()
                .resolve(".chunks")
                .resolve(uploadId)
                .normalize();
        if (!directory.startsWith(fileStorageService.rootPath())) {
            throw new IllegalArgumentException("非法上传路径");
        }
        return directory;
    }

    private static void deleteDirectoryQuietly(Path directory) {
        try {
            if (!Files.exists(directory)) {
                return;
            }
            try (var paths = Files.walk(directory)) {
                paths.sorted((left, right) -> right.compareTo(left))
                        .forEach(path -> {
                            try {
                                Files.deleteIfExists(path);
                            } catch (IOException exception) {
                                log.warn("删除上传临时文件失败：{}", path, exception);
                            }
                        });
            }
        } catch (IOException exception) {
            log.warn("删除上传临时目录失败：{}", directory, exception);
        }
    }
}
