-- 大文件分片上传会话
CREATE TABLE upload_sessions (
    id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    upload_id       VARCHAR(36)  NOT NULL COMMENT '上传会话ID',
    user_id         BIGINT       NOT NULL COMMENT '上传用户ID',
    original_name   VARCHAR(255) NOT NULL COMMENT '原始文件名',
    content_type    VARCHAR(100) NOT NULL COMMENT '文件类型',
    total_size      BIGINT       NOT NULL COMMENT '文件总大小',
    chunk_size      INT          NOT NULL COMMENT '分片大小',
    total_chunks    INT          NOT NULL COMMENT '分片总数',
    file_hash       VARCHAR(64)  NULL COMMENT '整文件SHA-256',
    status          VARCHAR(20)  NOT NULL COMMENT 'UPLOADING/COMPLETING/COMPLETED/ABORTED/EXPIRED',
    uploaded_chunks INT          NOT NULL DEFAULT 0 COMMENT '已上传分片数',
    file_id         BIGINT       NULL COMMENT '合并后的文件ID',
    expires_at      DATETIME(6)  NOT NULL COMMENT '会话过期时间',
    created_at      DATETIME(6)  NOT NULL COMMENT '创建时间',
    updated_at      DATETIME(6)  NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_upload_sessions_upload_id (upload_id),
    KEY idx_upload_sessions_user_status (user_id, status),
    KEY idx_upload_sessions_expires (status, expires_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci
  COMMENT = '大文件上传会话';

-- 已上传分片记录
CREATE TABLE upload_chunks (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    upload_id   VARCHAR(36)  NOT NULL COMMENT '上传会话ID',
    chunk_index INT          NOT NULL COMMENT '分片序号，从0开始',
    chunk_size  BIGINT       NOT NULL COMMENT '分片实际大小',
    chunk_hash  VARCHAR(64)  NULL COMMENT '分片SHA-256',
    created_at  DATETIME(6)  NOT NULL COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_upload_chunks_index (upload_id, chunk_index),
    KEY idx_upload_chunks_upload (upload_id),
    CONSTRAINT fk_upload_chunks_session
        FOREIGN KEY (upload_id) REFERENCES upload_sessions (upload_id)
        ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci
  COMMENT = '大文件上传分片';
