package com.ordercenter.file.upload;

/**
 * 分片上传会话状态。
 */
public enum UploadSessionStatus {

    UPLOADING,
    COMPLETING,
    COMPLETED,
    ABORTED,
    EXPIRED
}
