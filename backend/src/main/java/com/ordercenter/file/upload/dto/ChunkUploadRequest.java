package com.ordercenter.file.upload.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ChunkUploadRequest(
        @NotBlank(message = "uploadId 不能为空")
        String uploadId,

        @Min(value = 0, message = "分片序号不能小于 0")
        int chunkIndex,

        @Pattern(regexp = "^[a-fA-F0-9]{64}$", message = "分片哈希格式不正确")
        String chunkHash
) {
}
