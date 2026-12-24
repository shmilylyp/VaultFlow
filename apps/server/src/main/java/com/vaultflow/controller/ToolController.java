package com.vaultflow.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.vaultflow.common.ApiResponse;
import com.vaultflow.mcp.McpService;
import com.vaultflow.security.AuthScopes;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** 简化工具调用端点：供只支持 HTTP 插件 / Function Calling 的 AI 平台直接调用，免 MCP 握手。 */
@RestController
@RequestMapping("/api/tools")
public class ToolController {

    private final McpService mcpService;

    public ToolController(McpService mcpService) {
        this.mcpService = mcpService;
    }

    @PostMapping("/call")
    public ApiResponse<ObjectNode> call(@AuthenticationPrincipal String userId, @RequestBody JsonNode body) {
        String name = body == null ? null : body.path("name").asText(null);
        if (name == null || name.isBlank()) throw new IllegalArgumentException("缺少工具名称: name");
        if (!AuthScopes.canRead()) throw new IllegalArgumentException("令牌缺少 read 权限");
        if (McpService.isWriteTool(name) && !AuthScopes.canWrite()) {
            throw new IllegalArgumentException("只读令牌不能调用写工具: " + name);
        }
        JsonNode args = body.path("arguments");
        return ApiResponse.ok(mcpService.call(userId, name, args.isMissingNode() ? null : args));
    }
}
