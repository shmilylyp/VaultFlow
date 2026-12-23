package com.vaultflow.localfile;

import com.vaultflow.common.ApiResponse;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/local-files")
public class LocalFileController {

    private final LocalFileService service;

    public LocalFileController(LocalFileService service) {
        this.service = service;
    }

    @GetMapping("/config")
    public ApiResponse<LocalFileService.ConfigResp> config(Authentication auth) {
        return ApiResponse.ok(service.config(userId(auth)));
    }

    @PostMapping("/save")
    public ApiResponse<LocalFileService.SaveResp> save(Authentication auth,
                                                      @RequestBody LocalFileService.SaveReq req) {
        return ApiResponse.ok(service.save(userId(auth), req));
    }

    @PostMapping("/export")
    public ApiResponse<LocalFileService.ExportResp> exportNotes(Authentication auth,
                                                               @RequestBody LocalFileService.ExportReq req) {
        return ApiResponse.ok(service.exportNotes(userId(auth), req));
    }

    @PostMapping("/reveal")
    public ApiResponse<LocalFileService.RevealResp> reveal(Authentication auth,
                                                          @RequestBody LocalFileService.RevealReq req) {
        return ApiResponse.ok(service.reveal(userId(auth), req));
    }

    private String userId(Authentication auth) {
        return auth == null ? "anonymous" : auth.getName();
    }
}
