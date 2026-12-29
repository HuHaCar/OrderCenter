package com.ordercenter.file.upload;

import com.ordercenter.file.FileAsset;
import com.ordercenter.file.FileStorageProperties;
import com.ordercenter.file.FileStorageService;
import com.ordercenter.file.upload.dto.InitUploadRequest;
import com.ordercenter.file.upload.dto.UploadSessionResponse;
import com.ordercenter.messaging.OutboxService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service
public class UploadService {

    private static final Logger log = LoggerFactory.getLogger(UploadService.class);
    private static final int BUFFER_SIZE = 64 * 1024;

    private final UploadSessionRepository uploadSessionRepository;
    private final UploadChunkRepository uploadChunkRepository;
    private final FileStorageService fileStorageService;
    private final FileStorageProperties fileProperties;
    private final OutboxService outboxService;
    private final UploadCleanupWorker uploadCleanupWorker;
    private final ThreadPoolTaskExecutor fileCleanupExecutor;

    public UploadService(
            UploadSessionRepository uploadSessionRepository,
            UploadChunkRepository uploadChunkRepository,
            FileStorageService fileStorageService,
            FileStorageProperties fileProperties,
            OutboxService outboxService,
            UploadCleanupWorker uploadCleanupWorker,
            @Qualifier("fileCleanupExecutor") ThreadPoolTaskExecutor fileCleanupExecutor
    ) {
        this.uploadSessionRepository = uploadSessionRepository;
        this.uploadChunkRepository = uploadChunkRepository;
        this.fileStorageService = fileStorageService;
        this.fileProperties = fileProperties;
        this.outboxService = outboxService;
        this.uploadCleanupWorker = uploadCleanupWorker;
        this.fileCleanupExecutor = fileCleanupExecutor;
    }

    @Transactional
    public UploadSessionResponse init(InitUploadRequest request, Long userId) {
        long maxSize = fileProperties.getMaxFileSize().toBytes();
        if (request.fileSize() > maxSize) {
            throw new IllegalArgumentException(
                    "文件大小不能超过 " + fileProperties.getMaxFileSize().toMegabytes() + "MB"
            );
        }

        String fileName = fileStorageService.validateAndSanitizeName(request.fileName());
        int chunkSize = Math.toIntExact(fileProperties.getChunkSize().toBytes());
        int totalChunks = Math.toIntExact(
                (request.fileSize() + chunkSize - 1) / chunkSize
        );
        if (totalChunks <= 0 || totalChunks > 10000) {
            throw new IllegalArgumentException("分片数量超出限制");
        }

        UploadSession session = new UploadSession();
        session.setUploadId(UUID.randomUUID().toString());
        session.setUserId(userId);
        session.setOriginalName(fileName);
        session.setContentType(
                fileStorageService.normalizeContentType(request.contentType(), fileName)
        );
        session.setTotalSize(request.fileSize());
        session.setChunkSize(chunkSize);
        session.setTotalChunks(totalChunks);
        session.setFileHash(request.fileHash() == null
                ? null
                : request.fileHash().toLowerCase());
        session.setStatus(UploadSessionStatus.UPLOADING);
        session.setExpiresAt(
                LocalDateTime.now().plus(fileProperties.getUploadSessionTtl())
        );

        UploadSession saved = uploadSessionRepository.save(session);
        return toResponse(saved, List.of());
    }

    public UploadSessionResponse status(String uploadId, Long userId) {
        UploadSession session = requireOwnedSession(uploadId, userId);
        if (session.getStatus() == UploadSessionStatus.UPLOADING
                && session.getExpiresAt().isBefore(LocalDateTime.now())) {
            session.setStatus(UploadSessionStatus.EXPIRED);
            uploadSessionRepository.save(session);
        }
        return toResponse(session, uploadedIndexes(uploadId));
    }

    @Transactional
    public UploadSessionResponse uploadChunk(
            String uploadId,
            int chunkIndex,
            InputStream input,
            long contentLength,
            String chunkHash,
            Long userId
    ) {
        UploadSession session = requireOwnedSession(uploadId, userId);
        requireUploading(session);

        if (chunkIndex < 0 || chunkIndex >= session.getTotalChunks()) {
            throw new IllegalArgumentException("分片序号超出范围");
        }

        long expectedSize = expectedChunkSize(session, chunkIndex);
        if (contentLength >= 0 && contentLength != expectedSize) {
            throw new IllegalArgumentException("分片大小不正确");
        }

        Path chunkDir = chunkDirectory(uploadId);
        Path tempFile = chunkDir.resolve(chunkIndex + ".part.tmp");
        Path targetFile = chunkDir.resolve(chunkIndex + ".part");

        try {
            Files.createDirectories(chunkDir);
            String actualHash = writeChunk(input, tempFile, expectedSize);
            if (chunkHash != null
                    && !chunkHash.equalsIgnoreCase(actualHash)) {
                throw new IllegalArgumentException("分片哈希校验失败");
            }
            try {
                Files.move(tempFile, targetFile, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException exception) {
                throw new IllegalStateException("分片保存失败", exception);
            }

            UploadChunk chunk = uploadChunkRepository
                    .findByUploadIdAndChunkIndex(uploadId, chunkIndex)
                    .orElseGet(UploadChunk::new);
            chunk.setUploadId(uploadId);
            chunk.setChunkIndex(chunkIndex);
            chunk.setChunkSize(expectedSize);
            chunk.setChunkHash(actualHash);
            uploadChunkRepository.save(chunk);

            session.setUploadedChunks(
                    Math.toIntExact(uploadChunkRepository.countByUploadId(uploadId))
            );
            uploadSessionRepository.save(session);
            return toResponse(session, uploadedIndexes(uploadId));
        } catch (IOException exception) {
            deleteQuietly(tempFile);
            throw new IllegalStateException("分片保存失败", exception);
        } catch (RuntimeException exception) {
            deleteQuietly(tempFile);
            throw exception;
        }
    }

    @Transactional
    public FileAsset complete(String uploadId, Long userId) {
        UploadSession session = uploadSessionRepository
                .findByUploadIdForUpdate(uploadId)
                .orElseThrow(() -> new IllegalArgumentException("上传会话不存在"));
        requireOwner(session, userId);
        requireUploading(session);

        List<UploadChunk> chunks =
                uploadChunkRepository.findByUploadIdOrderByChunkIndexAsc(uploadId);
        if (chunks.size() != session.getTotalChunks()) {
            throw new IllegalArgumentException("分片尚未上传完整");
        }
        for (int index = 0; index < session.getTotalChunks(); index++) {
            UploadChunk chunk = chunks.get(index);
            if (chunk.getChunkIndex() != index
                    || !Files.exists(chunkDirectory(uploadId).resolve(index + ".part"))) {
                throw new IllegalArgumentException("分片数据不完整，请重新上传");
            }
        }

        Path assembled = chunkDirectory(uploadId).resolve("assembled.tmp");
        String hash;
        try {
            hash = assembleChunks(session, assembled);
        } catch (IOException exception) {
            deleteQuietly(assembled);
            throw new IllegalStateException("文件合并失败", exception);
        }

        if (session.getFileHash() != null
                && !session.getFileHash().equalsIgnoreCase(hash)) {
            deleteQuietly(assembled);
            throw new IllegalArgumentException("整文件哈希校验失败");
        }
        FileAsset asset = fileStorageService.storeAssembled(
                assembled,
                session.getOriginalName(),
                session.getContentType(),
                session.getTotalSize(),
                hash,
                session.getUserId()
        );

        session.setFileId(asset.getId());
        session.setStatus(UploadSessionStatus.COMPLETED);
        session.setUploadedChunks(session.getTotalChunks());
        uploadSessionRepository.save(session);
        log.info("文件上传完成：fileId={}, originalName={}, size={}",
                asset.getId(), asset.getOriginalName(), asset.getFileSize());
        // 文件与本地上传会话都已成功，写 Outbox 供通知消费者生成站内信
        outboxService.recordFileUploadCompleted(asset, uploadId, session.getUserId());
        uploadChunkRepository.deleteByUploadId(uploadId);
        deleteDirectoryQuietly(chunkDirectory(uploadId));
        return asset;
    }

    @Transactional
    public void abort(String uploadId, Long userId) {
        UploadSession session = requireOwnedSession(uploadId, userId);
        if (session.getStatus() == UploadSessionStatus.COMPLETED) {
            throw new IllegalArgumentException("已完成的上传不能取消");
        }
        uploadChunkRepository.deleteByUploadId(uploadId);
        uploadSessionRepository.delete(session);
        deleteDirectoryQuietly(chunkDirectory(uploadId));
    }

    @Scheduled(fixedDelayString = "${app.file.upload-cleanup-interval-ms:3600000}")
    @Transactional
    public void cleanupExpiredSessions() {
        String traceId = "job-upload-cleanup-" + LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                + "-" + UUID.randomUUID().toString().substring(0, 8);
        MDC.put("traceId", traceId);
        try {
            List<UploadSession> expired = uploadSessionRepository
                    .findByStatusAndExpiresAtBefore(
                            UploadSessionStatus.UPLOADING,
                            LocalDateTime.now()
                    );
            // 每个过期会话独立清理，交给文件清理线程池并行处理
            for (UploadSession session : expired) {
                fileCleanupExecutor.execute(
                        () -> uploadCleanupWorker.cleanupExpiredSession(session.getUploadId())
                );
            }
        } finally {
            MDC.remove("traceId");
        }
    }

    private UploadSession requireOwnedSession(String uploadId, Long userId) {
        UploadSession session = uploadSessionRepository.findByUploadId(uploadId)
                .orElseThrow(() -> new IllegalArgumentException("上传会话不存在"));
        requireOwner(session, userId);
        return session;
    }

    private static void requireOwner(UploadSession session, Long userId) {
        if (userId == null || !userId.equals(session.getUserId())) {
            throw new IllegalArgumentException("无权访问该上传会话");
        }
    }

    private static void requireUploading(UploadSession session) {
        if (session.getStatus() != UploadSessionStatus.UPLOADING) {
            throw new IllegalArgumentException("上传会话当前不可用");
        }
        if (session.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException("上传会话已过期");
        }
    }

    private static long expectedChunkSize(UploadSession session, int chunkIndex) {
        long offset = (long) chunkIndex * session.getChunkSize();
        return Math.min(session.getChunkSize(), session.getTotalSize() - offset);
    }

    private String writeChunk(InputStream input, Path tempFile, long expectedSize)
            throws IOException {
        MessageDigest digest = sha256();
        try (OutputStream output = Files.newOutputStream(tempFile)) {
            byte[] buffer = new byte[BUFFER_SIZE];
            long written = 0;
            int read;
            while ((read = input.read(buffer)) != -1) {
                written += read;
                if (written > expectedSize) {
                    throw new IllegalArgumentException("分片大小超出限制");
                }
                digest.update(buffer, 0, read);
                output.write(buffer, 0, read);
            }
            if (written != expectedSize) {
                throw new IllegalArgumentException("分片大小不正确");
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private String assembleChunks(UploadSession session, Path assembled) throws IOException {
        MessageDigest digest = sha256();
        long total = 0;
        Path chunkDir = chunkDirectory(session.getUploadId());
        try (OutputStream output = Files.newOutputStream(assembled)) {
            DigestOutputStream digestOutput = new DigestOutputStream(output, digest);
            for (int index = 0; index < session.getTotalChunks(); index++) {
                Path chunkFile = chunkDir.resolve(index + ".part");
                try (InputStream input = Files.newInputStream(chunkFile)) {
                    long copied = input.transferTo(digestOutput);
                    total += copied;
                }
            }
        }
        if (total != session.getTotalSize()) {
            throw new IllegalArgumentException("合并文件大小不正确");
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private List<Integer> uploadedIndexes(String uploadId) {
        return uploadChunkRepository.findByUploadIdOrderByChunkIndexAsc(uploadId)
                .stream()
                .map(UploadChunk::getChunkIndex)
                .toList();
    }

    private UploadSessionResponse toResponse(
            UploadSession session,
            List<Integer> uploadedIndexes
    ) {
        return UploadSessionResponse.from(session, uploadedIndexes);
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

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 初始化失败", exception);
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException exception) {
            log.warn("删除临时文件失败：{}", path, exception);
        }
    }

    private static void deleteDirectoryQuietly(Path directory) {
        try {
            if (!Files.exists(directory)) {
                return;
            }
            try (var paths = Files.walk(directory)) {
                paths.sorted((left, right) -> right.compareTo(left))
                        .forEach(UploadService::deleteQuietly);
            }
        } catch (IOException exception) {
            log.warn("删除上传临时目录失败：{}", directory, exception);
        }
    }
}
