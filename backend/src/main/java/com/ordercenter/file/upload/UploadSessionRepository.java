package com.ordercenter.file.upload;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface UploadSessionRepository extends JpaRepository<UploadSession, Long> {

    Optional<UploadSession> findByUploadId(String uploadId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from UploadSession s where s.uploadId = :uploadId")
    Optional<UploadSession> findByUploadIdForUpdate(@Param("uploadId") String uploadId);

    List<UploadSession> findByStatusAndExpiresAtBefore(
            UploadSessionStatus status,
            LocalDateTime expiresAt
    );
}
