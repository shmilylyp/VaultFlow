package com.vaultflow.imports;

import com.vaultflow.common.ApiResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** 多平台一键导入：Obsidian 仓库 / flomo 导出包 / 标准 Markdown 文件夹（ZIP）。 */
@RestController
@RequestMapping("/api/import")
public class ImportController {

    private final ImportService importService;

    public ImportController(ImportService importService) {
        this.importService = importService;
    }

    @PostMapping("/preview")
    public ApiResponse<ImportService.Preview> preview(@RequestPart("file") MultipartFile file,
                                                      @RequestParam(required = false) String source) throws Exception {
        return ApiResponse.ok(importService.preview(file, source));
    }

    @PostMapping("/commit")
    public ApiResponse<ImportService.CommitResult> commit(@AuthenticationPrincipal String userId,
                                                          @RequestPart("file") MultipartFile file,
                                                          @RequestParam(required = false) String source) throws Exception {
        return ApiResponse.ok(importService.commit(userId, file, source));
    }
}
