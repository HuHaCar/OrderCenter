package com.ordercenter.file.upload.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record InitUploadRequest(
        @NotBlank(message = "文件名不能为空")
        @Size(max = 255, message = "文件名不能超过 255 个字符")
        String fileName,

        @NotNull(message = "文件大小不能为空")
        @Positive(message = "文件大小必须大于 0")
        Long fileSize,

        @Size(max = 100, message = "文件类型不能超过 100 个字符")
        String contentType,

        @Pattern(regexp = "^[a-fA-F0-9]{64}$", message = "文件哈希格式不正确")
        String fileHash
) {
}
