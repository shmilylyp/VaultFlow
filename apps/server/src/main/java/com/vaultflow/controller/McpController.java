package com.vaultflow.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.vaultflow.mcp.McpDto;
import com.vaultflow.mcp.McpService;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** VaultFlow MCP Server（Streamable HTTP / JSON-RPC 2.0，第 11 周）。
 *  鉴权：Bearer JWT（由 JwtFilter 解析为 userId），与笔记 API 共用账号体系。
 */
@RestController
@RequestMapping("/mcp")
public class McpController {

    private static final String PROTOCOL_VERSION = "2024-11-05";

    private final ObjectMapper mapper;
    private final McpService mcpService;

    public McpController(ObjectMapper mapper, McpService mcpService) {
        this.mapper = mapper;
        this.mcpService = mcpService;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public McpDto.Response handle(@AuthenticationPrincipal String userId,
                                  @RequestBody JsonNode body) {
        McpDto.Request req;
        try {
            req = mapper.treeToValue(body, McpDto.Request.class);
        } catch (Exception e) {
            return McpDto.Response.fail(null, -32700, "JSON 解析失败");
        }
        if (!"2.0".equals(req.getJsonrpc())) {
            return McpDto.Response.fail(req.getId(), -32600, "仅支持 JSON-RPC 2.0");
        }
        try {
            return switch (req.getMethod() == null ? "" : req.getMethod()) {
                case "initialize" -> McpDto.Response.ok(req.getId(), initialize());
                case "notifications/initialized" -> McpDto.Response.ok(req.getId(), mapper.createObjectNode());
                case "ping" -> McpDto.Response.ok(req.getId(), mapper.createObjectNode());
                case "tools/list" -> McpDto.Response.ok(req.getId(), mcpService.toolsList());
                case "tools/call" -> McpDto.Response.ok(req.getId(), toolCall(userId, req.getParams()));
                default -> McpDto.Response.fail(req.getId(), -32601, "未知方法: " + req.getMethod());
            };
        } catch (IllegalArgumentException e) {
            return McpDto.Response.fail(req.getId(), -32602, e.getMessage());
        } catch (Exception e) {
            return McpDto.Response.fail(req.getId(), -32603, "内部错误: " + e.getMessage());
        }
    }

    private ObjectNode initialize() {
        ObjectNode result = mapper.createObjectNode();
        result.put("protocolVersion", PROTOCOL_VERSION);
        ObjectNode capabilities = result.putObject("capabilities");
        capabilities.putObject("tools");
        ObjectNode info = result.putObject("serverInfo");
        info.put("name", "vaultflow-mcp");
        info.put("version", "0.1.0");
        return result;
    }

    private ObjectNode toolCall(String userId, JsonNode params) {
        if (params == null || !params.has("name")) {
            throw new IllegalArgumentException("缺少工具名称");
        }
        String name = params.path("name").asText();
        JsonNode args = params.path("arguments");
        return mcpService.call(userId, name, args.isMissingNode() ? null : args);
    }
}
