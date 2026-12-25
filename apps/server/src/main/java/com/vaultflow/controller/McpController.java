package com.vaultflow.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.vaultflow.entitlement.EntitlementService;
import com.vaultflow.mcp.McpDto;
import com.vaultflow.mcp.McpService;
import com.vaultflow.security.AuthScopes;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Set;
import java.util.UUID;

/**
 * VaultFlow MCP Server（Streamable HTTP / JSON-RPC 2.0）。
 * 兼容 WorkBuddy / 豆包 / 千问 / Cursor / Claude Desktop 等 MCP 客户端。
 * 鉴权：Bearer JWT（全权限）或 vf_pat_ 个人访问令牌（仅本端点与 /api/tools/*，按 scopes 限制）。
 */
@RestController
@RequestMapping("/mcp")
public class McpController {

    private static final String DEFAULT_PROTOCOL = "2024-11-05";
    private static final Set<String> SUPPORTED_PROTOCOLS = Set.of(
            "2024-11-05", "2025-03-26", "2025-06-18");

    private final ObjectMapper mapper;
    private final McpService mcpService;
    private final EntitlementService entitlementService;

    public McpController(ObjectMapper mapper, McpService mcpService, EntitlementService entitlementService) {
        this.mapper = mapper;
        this.mcpService = mcpService;
        this.entitlementService = entitlementService;
    }

    /** 免穿透云端 MCP 代理（SSE 传输）：PRO / CLOUD 可用，手机端或云端 AI 直连官方端点。 */
    @GetMapping(value = "/sse", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public org.springframework.web.servlet.mvc.method.annotation.SseEmitter sse(@AuthenticationPrincipal String userId) {
        entitlementService.requirePaid(userId, "云端 MCP 代理");
        org.springframework.web.servlet.mvc.method.annotation.SseEmitter emitter =
                new org.springframework.web.servlet.mvc.method.annotation.SseEmitter(300_000L);
        String session = UUID.randomUUID().toString();
        try {
            emitter.send(org.springframework.web.servlet.mvc.method.annotation.SseEmitter.event()
                    .name("endpoint").data("/mcp?sessionId=" + session));
        } catch (Exception e) {
            emitter.completeWithError(e);
            return emitter;
        }
        Thread heartbeat = new Thread(() -> {
            try {
                for (int i = 0; i < 12; i++) {
                    Thread.sleep(25_000L);
                    emitter.send(": ping\n\n");
                }
                emitter.complete();
            } catch (Exception ignored) {
                emitter.complete();
            }
        }, "vaultflow-mcp-sse");
        heartbeat.setDaemon(true);
        heartbeat.start();
        emitter.onCompletion(heartbeat::interrupt);
        emitter.onTimeout(heartbeat::interrupt);
        return emitter;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> handle(@AuthenticationPrincipal String userId,
                                    @RequestBody JsonNode body,
                                    @RequestHeader(value = "Mcp-Session-Id", required = false) String sessionId) {
        McpDto.Request req;
        try {
            req = mapper.treeToValue(body, McpDto.Request.class);
        } catch (Exception e) {
            return json(sessionId, McpDto.Response.fail(null, -32700, "JSON 解析失败"), sessionId);
        }
        String method = req.getMethod() == null ? "" : req.getMethod();
        // JSON-RPC 通知（无 id）不返回响应体，严格 MCP 客户端要求 202 Accepted
        if (req.getId() == null && method.startsWith("notifications/")) {
            return ResponseEntity.accepted().build();
        }
        if (!"2.0".equals(req.getJsonrpc())) {
            return json(sessionId, McpDto.Response.fail(req.getId(), -32600, "仅支持 JSON-RPC 2.0"), sessionId);
        }

        String effectiveSession = sessionId != null && !sessionId.isBlank() ? sessionId : UUID.randomUUID().toString();
        McpDto.Response response;
        try {
            response = switch (method) {
                case "initialize" -> McpDto.Response.ok(req.getId(), initialize(req.getParams()));
                case "ping" -> McpDto.Response.ok(req.getId(), mapper.createObjectNode());
                case "resources/list" -> {
                    ObjectNode result = mapper.createObjectNode();
                    result.putArray("resources");
                    yield McpDto.Response.ok(req.getId(), result);
                }
                case "prompts/list" -> {
                    ObjectNode result = mapper.createObjectNode();
                    result.putArray("prompts");
                    yield McpDto.Response.ok(req.getId(), result);
                }
                case "tools/list" -> McpDto.Response.ok(req.getId(),
                        mcpService.toolsList(AuthScopes.canWrite()));
                case "tools/call" -> McpDto.Response.ok(req.getId(), toolCall(userId, req.getParams()));
                default -> McpDto.Response.fail(req.getId(), -32601, "未知方法: " + method);
            };
        } catch (IllegalArgumentException e) {
            response = McpDto.Response.fail(req.getId(), -32602, e.getMessage());
        } catch (Exception e) {
            response = McpDto.Response.fail(req.getId(), -32603, "内部错误: " + e.getMessage());
        }
        return json(effectiveSession, response, sessionId);
    }

    private ResponseEntity<McpDto.Response> json(String headerSession, McpDto.Response body, String requestSession) {
        var builder = ResponseEntity.ok();
        if (headerSession != null && (requestSession == null || requestSession.isBlank())) {
            builder.header("Mcp-Session-Id", headerSession);
        }
        return builder.body(body);
    }

    private ObjectNode initialize(JsonNode params) {
        String requested = params == null ? null : params.path("protocolVersion").asText(null);
        String version = requested != null && SUPPORTED_PROTOCOLS.contains(requested) ? requested : DEFAULT_PROTOCOL;
        ObjectNode result = mapper.createObjectNode();
        result.put("protocolVersion", version);
        ObjectNode capabilities = result.putObject("capabilities");
        capabilities.putObject("tools").put("listChanged", false);
        ObjectNode info = result.putObject("serverInfo");
        info.put("name", "vaultflow-mcp");
        info.put("version", "1.2.0");
        return result;
    }

    private ObjectNode toolCall(String userId, JsonNode params) {
        if (params == null || !params.has("name")) {
            throw new IllegalArgumentException("缺少工具名称");
        }
        String name = params.path("name").asText();
        if (!AuthScopes.canRead()) {
            throw new IllegalArgumentException("令牌缺少 read 权限");
        }
        if (McpService.isWriteTool(name) && !AuthScopes.canWrite()) {
            throw new IllegalArgumentException("只读令牌不能调用写工具: " + name);
        }
        JsonNode args = params.path("arguments");
        return mcpService.call(userId, name, args.isMissingNode() ? null : args);
    }
}
