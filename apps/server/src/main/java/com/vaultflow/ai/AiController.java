package com.vaultflow.ai;

import com.vaultflow.common.ApiResponse;
import com.vaultflow.upload.UploadService;
import jakarta.validation.Valid;
import lombok.Data;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/** BYOK AI 配置与能力接口（第 6 周）。 */
@RestController
@RequestMapping("/api/ai")
public class AiController {

    private final AiService aiService;
    private final UploadService uploadService;

    public AiController(AiService aiService, UploadService uploadService) {
        this.aiService = aiService;
        this.uploadService = uploadService;
    }

    @GetMapping("/providers")
    public ApiResponse<List<ProviderView>> providers(@AuthenticationPrincipal String userId) {
        List<ProviderView> views = aiService.list(userId).stream().map(ProviderView::from).toList();
        return ApiResponse.ok(views);
    }

    @PostMapping("/providers")
    public ApiResponse<ProviderView> save(@AuthenticationPrincipal String userId,
                                          @Valid @RequestBody SaveReq req) {
        return ApiResponse.ok(ProviderView.from(aiService.save(userId, req.getCapability(), req.getBaseUrl(),
                req.getApiKey(), req.getModelName(), Boolean.TRUE.equals(req.getIsDefault()))));
    }

    @DeleteMapping("/providers/{id}")
    public ApiResponse<Void> delete(@AuthenticationPrincipal String userId, @PathVariable String id) {
        aiService.delete(userId, id);
        return ApiResponse.ok(null);
    }

    @PostMapping("/ocr")
    public ApiResponse<Map<String, String>> ocr(@AuthenticationPrincipal String userId,
                                                @RequestPart("file") MultipartFile file) throws Exception {
        return ApiResponse.ok(Map.of("markdown", aiService.ocr(file.getBytes(), file.getContentType(), userId)));
    }

    @PostMapping("/asr")
    public ApiResponse<Map<String, String>> asr(@AuthenticationPrincipal String userId,
                                                @RequestPart("file") MultipartFile file) throws Exception {
        return ApiResponse.ok(Map.of("text", aiService.asr(file.getBytes(), file.getContentType(), userId)));
    }

    /** 第 15 周：大文件分片合并后直接走 OCR，避免一次性 multipart 体积限制。 */
    @PostMapping("/ocr/uploaded")
    public ApiResponse<Map<String, String>> ocrUploaded(@AuthenticationPrincipal String userId,
                                                        @Valid @RequestBody UploadedReq req) throws Exception {
        var session = uploadService.get(userId, req.getUploadId());
        return ApiResponse.ok(Map.of("markdown",
                aiService.ocr(uploadService.readMerged(userId, req.getUploadId()), session.getContentType(), userId)));
    }

    /** 第 15 周：大文件分片合并后直接走 ASR。 */
    @PostMapping("/asr/uploaded")
    public ApiResponse<Map<String, String>> asrUploaded(@AuthenticationPrincipal String userId,
                                                        @Valid @RequestBody UploadedReq req) throws Exception {
        var session = uploadService.get(userId, req.getUploadId());
        return ApiResponse.ok(Map.of("text",
                aiService.asr(uploadService.readMerged(userId, req.getUploadId()), session.getContentType(), userId)));
    }

    @Data
    public static class UploadedReq {
        private String uploadId;
    }

    @PostMapping("/chat")
    public ApiResponse<Map<String, String>> chat(@AuthenticationPrincipal String userId,
                                                 @Valid @RequestBody ChatReq req) {
        return ApiResponse.ok(Map.of("text", aiService.chat(req.getPrompt(), userId)));
    }

    /** 第 9 周：流式对话 SSE。事件：delta（文本增量）/ done / error。 */
    @PostMapping(value = "/chat/stream", produces = "text/event-stream")
    public org.springframework.web.servlet.mvc.method.annotation.SseEmitter chatStream(
            @AuthenticationPrincipal String userId, @Valid @RequestBody StreamReq req) {
        org.springframework.web.servlet.mvc.method.annotation.SseEmitter emitter =
                new org.springframework.web.servlet.mvc.method.annotation.SseEmitter(120_000L);
        new Thread(() -> {
            try {
                String full = aiService.chatStream(req.getPrompt(), req.getScene(), req.getProviderId(), userId,
                        delta -> {
                            try {
                                emitter.send(org.springframework.web.servlet.mvc.method.annotation.SseEmitter.event()
                                        .name("delta").data(delta));
                            } catch (Exception e) {
                                throw new IllegalStateException("SSE 发送失败", e);
                            }
                        });
                emitter.send(org.springframework.web.servlet.mvc.method.annotation.SseEmitter.event()
                        .name("done").data(full));
                emitter.complete();
            } catch (Exception e) {
                emitter.completeWithError(e);
            }
        }, "vaultflow-ai-stream").start();
        return emitter;
    }

    /** 对外视图：永不返回密文与明文 Key。 */
    @Data
    public static class ProviderView {
        private String id;
        private String capability;
        private String baseUrl;
        private String modelName;
        private boolean isDefault;
        private boolean configured;

        static ProviderView from(AiProviderConfig config) {
            ProviderView view = new ProviderView();
            view.setId(config.getId());
            view.setCapability(config.getCapability());
            view.setBaseUrl(config.getBaseUrl());
            view.setModelName(config.getModelName());
            view.setIsDefault(Boolean.TRUE.equals(config.getIsDefault()));
            view.setConfigured(config.getEncryptedApiKey() != null && !config.getEncryptedApiKey().isBlank());
            return view;
        }
    }

    @Data
    public static class SaveReq {
        private String capability;
        private String baseUrl;
        private String apiKey;
        private String modelName;
        private Boolean isDefault;
    }

    @Data
    public static class ChatReq {
        private String prompt;
    }

    @Data
    public static class StreamReq {
        private String prompt;
        /** SUMMARY / EXPAND / POLISH / TRANSLATE / 空（自由对话） */
        private String scene;
        /** 可选：指定某个 LLM 配置 id，未指定用默认模型 */
        private String providerId;
    }
}
