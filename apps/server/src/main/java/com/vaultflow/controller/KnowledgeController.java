package com.vaultflow.controller;

import com.vaultflow.common.ApiResponse;
import com.vaultflow.knowledge.KnowledgeDto;
import com.vaultflow.knowledge.KnowledgeService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 个人笔记知识库检索与问答（第 10 周）。 */
@RestController
@RequestMapping("/api/knowledge")
public class KnowledgeController {

    private final KnowledgeService knowledgeService;

    public KnowledgeController(KnowledgeService knowledgeService) {
        this.knowledgeService = knowledgeService;
    }

    @GetMapping("/search")
    public ApiResponse<List<KnowledgeDto.Hit>> search(@AuthenticationPrincipal String userId,
                                                      @RequestParam String q,
                                                      @RequestParam(required = false) Integer topK) {
        return ApiResponse.ok(knowledgeService.search(userId, q, topK));
    }

    @PostMapping("/ask")
    public ApiResponse<KnowledgeDto.AskResult> ask(@AuthenticationPrincipal String userId,
                                                   @Valid @RequestBody KnowledgeDto.AskReq req) {
        return ApiResponse.ok(knowledgeService.ask(userId, req.getQuestion(), req.getTopK()));
    }
}
