package com.ordercenter.file;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;

import java.time.Duration;

@Component
@ConfigurationProperties(prefix = "app.file")
public class FileStorageProperties {

    /**
     * 相对于后端启动目录的 uploads 路径。
     * 默认 ../uploads，即项目根目录 uploads。
     */
    private String uploadDir = "../uploads";

    private DataSize maxFileSize = DataSize.ofMegabytes(200);

    private int maxAttachments = 3;

    /** 分片大小，默认 1MB。 */
    private DataSize chunkSize = DataSize.ofMegabytes(1);

    /** 超过该大小才走分片上传，默认 10MB。 */
    private DataSize chunkUploadThreshold = DataSize.ofMegabytes(10);

    /** 上传会话有效期，默认 48 小时。 */
    private Duration uploadSessionTtl = Duration.ofHours(48);

    public String getUploadDir() {
        return uploadDir;
    }

    public void setUploadDir(String uploadDir) {
        this.uploadDir = uploadDir;
    }

    public DataSize getMaxFileSize() {
        return maxFileSize;
    }

    public void setMaxFileSize(DataSize maxFileSize) {
        this.maxFileSize = maxFileSize;
    }

    public int getMaxAttachments() {
        return maxAttachments;
    }

    public void setMaxAttachments(int maxAttachments) {
        this.maxAttachments = maxAttachments;
    }

    public DataSize getChunkSize() {
        return chunkSize;
    }

    public void setChunkSize(DataSize chunkSize) {
        this.chunkSize = chunkSize;
    }

    public DataSize getChunkUploadThreshold() {
        return chunkUploadThreshold;
    }

    public void setChunkUploadThreshold(DataSize chunkUploadThreshold) {
        this.chunkUploadThreshold = chunkUploadThreshold;
    }

    public Duration getUploadSessionTtl() {
        return uploadSessionTtl;
    }

    public void setUploadSessionTtl(Duration uploadSessionTtl) {
        this.uploadSessionTtl = uploadSessionTtl;
    }
}
