package com.vaultflow.controller;

import com.vaultflow.common.ApiResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 第 16 周：公开版本信息，供桌面端启动时检查更新。 */
@RestController
public class VersionController {

    private final String version;
    private final String releaseUrl;
    private final String notes;

    public VersionController(@Value("${app.version:1.0.0}") String version,
                             @Value("${app.release-url:https://github.com/shmilylyp/VaultFlow/releases}") String releaseUrl,
                             @Value("${app.release-notes:}") String notes) {
        this.version = version;
        this.releaseUrl = releaseUrl;
        this.notes = notes;
    }

    @GetMapping("/api/version")
    public ApiResponse<View> version() {
        return ApiResponse.ok(new View(version, releaseUrl, notes));
    }

    public record View(String version, String releaseUrl, String notes) {
    }
}
