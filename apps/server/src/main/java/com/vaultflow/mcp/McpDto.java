package com.vaultflow.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** MCP JSON-RPC 2.0 消息结构（第 11 周）。 */
public class McpDto {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Request {
        private String jsonrpc;
        private Object id;
        private String method;
        private JsonNode params;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Response {
        private String jsonrpc = "2.0";
        private Object id;
        private ObjectNode result;
        private Error error;

        public static Response ok(Object id, ObjectNode result) {
            return new Response("2.0", id, result, null);
        }

        public static Response fail(Object id, int code, String message) {
            Error err = new Error();
            err.setCode(code);
            err.setMessage(message);
            return new Response("2.0", id, null, err);
        }
    }

    @Data
    public static class Error {
        private int code;
        private String message;
    }
}
