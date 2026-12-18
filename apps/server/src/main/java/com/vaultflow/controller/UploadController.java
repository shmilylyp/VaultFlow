package com.vaultflow.controller;

import com.vaultflow.common.ApiResponse;
import com.vaultflow.upload.UploadService;
import com.vaultflow.upload.UploadSession;
import jakarta.validation.Valid;
import lombok.Data;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** 大文件分片上传（第 15 周）。 */
@RestController
@RequestMapping("/api/upload")
public class UploadController {

    private final UploadService uploadService;

    public UploadController(UploadService uploadService) {
        this.uploadService = uploadService;
    }

    @PostMapping("/init")
    public ApiResponse<UploadSession> init(@AuthenticationPrincipal String userId,
                                           @Valid @RequestBody InitReq req) {
        return ApiResponse.ok(uploadService.init(userId, req.getFilename(), req.getContentType(),
                req.getSize(), req.getTotalChunks()));
    }

    @PostMapping("/{uploadId}/chunk/{index}")
    public ApiResponse<Void> chunk(@AuthenticationPrincipal String userId, @PathVariable String uploadId,
                                   @PathVariable int index, @RequestPart("file") MultipartFile file) throws Exception {
        uploadService.uploadChunk(userId, uploadId, index, file);
        return ApiResponse.ok(null);
    }

    @PostMapping("/{uploadId}/complete")
    public ApiResponse<UploadSession> complete(@AuthenticationPrincipal String userId, @PathVariable String uploadId) throws Exception {
        uploadService.complete(userId, uploadId);
        return ApiResponse.ok(uploadService.get(userId, uploadId));
    }

    @GetMapping("/{uploadId}")
    public ApiResponse<UploadSession> status(@AuthenticationPrincipal String userId, @PathVariable String uploadId) {
        return ApiResponse.ok(uploadService.get(userId, uploadId));
    }

    @Data
    public static class InitReq {
        private String filename;
        private String contentType;
        private long size;
        private int totalChunks;
    }
}
