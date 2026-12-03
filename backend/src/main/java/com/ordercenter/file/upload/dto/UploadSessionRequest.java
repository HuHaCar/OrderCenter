package com.ordercenter.file.upload.dto;

import jakarta.validation.constraints.NotBlank;

public record UploadSessionRequest(
        @NotBlank(message = "uploadId 不能为空")
        String uploadId
) {
}
