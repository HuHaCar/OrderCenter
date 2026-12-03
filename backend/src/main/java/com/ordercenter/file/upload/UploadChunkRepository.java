package com.ordercenter.file.upload;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UploadChunkRepository extends JpaRepository<UploadChunk, Long> {

    Optional<UploadChunk> findByUploadIdAndChunkIndex(String uploadId, Integer chunkIndex);

    List<UploadChunk> findByUploadIdOrderByChunkIndexAsc(String uploadId);

    long countByUploadId(String uploadId);

    void deleteByUploadId(String uploadId);
}
