package com.vaultflow.export;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 一键服务端全量导出（笔记 + 附件，标准 Markdown 文件夹 ZIP）。 */
@RestController
@RequestMapping("/api/export")
public class FullExportController {

    private final FullExportService service;

    public FullExportController(FullExportService service) {
        this.service = service;
    }

    @GetMapping("/full")
    public ResponseEntity<byte[]> full(@AuthenticationPrincipal String userId) throws Exception {
        byte[] zip = service.buildZip(userId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"VaultFlow-full-backup.zip\"")
                .contentType(MediaType.parseMediaType("application/zip"))
                .contentLength(zip.length)
                .body(zip);
    }
}
