package com.ordercenter.file.upload;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ordercenter.auth.AuthPrincipal;
import com.ordercenter.common.ApiResponse;
import com.ordercenter.file.dto.FileAssetResponse;
import com.ordercenter.file.upload.dto.ChunkUploadRequest;
import com.ordercenter.file.upload.dto.InitUploadRequest;
import com.ordercenter.file.upload.dto.UploadSessionRequest;
import com.ordercenter.file.upload.dto.UploadSessionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@Tag(name = "大文件分片上传")
@RestController
@RequestMapping("/api/files")
public class UploadController {

    private final UploadService uploadService;
    private final ObjectMapper objectMapper;

    public UploadController(UploadService uploadService, ObjectMapper objectMapper) {
        this.uploadService = uploadService;
        this.objectMapper = objectMapper;
    }

    @Operation(summary = "初始化分片上传")
    @PostMapping("/uploads")
    public ApiResponse<UploadSessionResponse> init(
            @Valid @RequestBody InitUploadRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return ApiResponse.ok(uploadService.init(request, principal.userId()));
    }

    @Operation(summary = "查询分片上传状态")
    @PostMapping("/queryUpload")
    public ApiResponse<UploadSessionResponse> status(
            @Valid @RequestBody UploadSessionRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return ApiResponse.ok(
                uploadService.status(request.uploadId(), principal.userId())
        );
    }

    @Operation(summary = "上传单个分片")
    @PostMapping(
            value = "/uploadChunk",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ApiResponse<UploadSessionResponse> uploadChunk(
            @RequestParam("metadata") String metadataJson,
            @RequestParam("chunk") MultipartFile chunk,
            @AuthenticationPrincipal AuthPrincipal principal
    ) throws IOException {
        // multipart 的 metadata 部分保持 JSON 字符串，避免参数拼接到 URL
        ChunkUploadRequest metadata = parseChunkMetadata(metadataJson);
        return ApiResponse.ok(
                uploadService.uploadChunk(
                        metadata.uploadId(),
                        metadata.chunkIndex(),
                        chunk.getInputStream(),
                        chunk.getSize(),
                        metadata.chunkHash(),
                        principal.userId()
                )
        );
    }

    private ChunkUploadRequest parseChunkMetadata(String metadataJson) {
        try {
            ChunkUploadRequest metadata = objectMapper.readValue(
                    metadataJson,
                    ChunkUploadRequest.class
            );
            if (metadata.uploadId() == null || metadata.uploadId().isBlank()) {
                throw new IllegalArgumentException("uploadId 不能为空");
            }
            if (metadata.chunkIndex() < 0) {
                throw new IllegalArgumentException("分片序号不能小于 0");
            }
            return metadata;
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("分片元数据格式不正确", exception);
        }
    }

    @Operation(summary = "完成分片上传并合并文件")
    @PostMapping("/completeUpload")
    public ApiResponse<FileAssetResponse> complete(
            @Valid @RequestBody UploadSessionRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        return ApiResponse.ok(
                FileAssetResponse.from(
                        uploadService.complete(request.uploadId(), principal.userId())
                )
        );
    }

    @Operation(summary = "取消分片上传")
    @PostMapping("/abortUpload")
    public ApiResponse<Void> abort(
            @Valid @RequestBody UploadSessionRequest request,
            @AuthenticationPrincipal AuthPrincipal principal
    ) {
        uploadService.abort(request.uploadId(), principal.userId());
        return ApiResponse.ok(null);
    }
}
