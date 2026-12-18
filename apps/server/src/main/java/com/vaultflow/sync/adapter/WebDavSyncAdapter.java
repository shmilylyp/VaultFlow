package com.vaultflow.sync.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaultflow.sync.SyncProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

/** WebDAV 适配器：笔记与 manifest 以 JSON 文件存放于 WebDAV 目录，Basic 鉴权。 */
@Component
public class WebDavSyncAdapter extends AbstractManifestSyncAdapter {

    private final SyncProperties properties;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public WebDavSyncAdapter(ObjectMapper objectMapper, SyncProperties properties) {
        super(objectMapper, properties);
        this.properties = properties;
    }

    @Override
    public String providerType() {
        return "WEBDAV";
    }

    @Override
    public boolean testConnection() {
        if (!properties.isConfigured("WEBDAV")) return false;
        try {
            HttpRequest request = baseRequest("PROPFIND", URI.create(root()))
                    .header("Depth", "0")
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return response.statusCode() >= 200 && response.statusCode() < 400;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    @Override
    protected String readText(String key) {
        try {
            HttpResponse<String> response = http.send(
                    baseRequest("GET", fileUri(key)).build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() == 404) return null;
            if (response.statusCode() >= 400) throw new IllegalStateException("WebDAV 读取 HTTP " + response.statusCode());
            return response.body();
        } catch (IOException e) {
            throw new IllegalStateException("WebDAV 读取失败", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("WebDAV 读取被中断", e);
        }
    }

    @Override
    protected void writeText(String key, String text) {
        // WebDAV 目录可能不存在：先尝试 MKCOL（已存在返回 405 属正常）
        ensureDirectory(key);
        try {
            HttpRequest request = baseRequest("PUT", fileUri(key))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(text, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<Void> response = http.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() >= 400) throw new IllegalStateException("WebDAV 写入 HTTP " + response.statusCode());
        } catch (IOException e) {
            throw new IllegalStateException("WebDAV 写入失败", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("WebDAV 写入被中断", e);
        }
    }

    @Override
    protected void deleteText(String key) {
        try {
            HttpRequest request = baseRequest("DELETE", fileUri(key)).build();
            HttpResponse<Void> response = http.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() >= 400 && response.statusCode() != 404) {
                throw new IllegalStateException("WebDAV 删除 HTTP " + response.statusCode());
            }
        } catch (IOException e) {
            throw new IllegalStateException("WebDAV 删除失败", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("WebDAV 删除被中断", e);
        }
    }

    private void ensureDirectory(String key) {
        int slash = key.lastIndexOf('/');
        if (slash <= 0) return;
        String dir = key.substring(0, slash);
        String[] segments = dir.split("/");
        StringBuilder current = new StringBuilder(root());
        try {
            for (String segment : segments) {
                if (segment.isBlank()) continue;
                current.append('/').append(segment);
                HttpRequest request = baseRequest("MKCOL", URI.create(current.toString())).build();
                HttpResponse<Void> response = http.send(request, HttpResponse.BodyHandlers.discarding());
                // 405 已存在 / 409 父级缺失由下一层继续，均不视为失败
            }
        } catch (IOException e) {
            throw new IllegalStateException("WebDAV 建目录失败", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("WebDAV 建目录被中断", e);
        }
    }

    private HttpRequest.Builder baseRequest(String method, URI uri) {
        String auth = properties.getWebdav().getUsername() + ":" + properties.getWebdav().getPassword();
        return HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Basic " + Base64.getEncoder().encodeToString(auth.getBytes(StandardCharsets.UTF_8)))
                .method(method, HttpRequest.BodyPublishers.noBody());
    }

    private URI fileUri(String key) {
        return URI.create(trimSlash(root()) + "/" + key);
    }

    private String root() {
        String url = properties.getWebdav().getUrl();
        return url == null || url.isBlank() ? "" : trimSlash(url);
    }

    private static String trimSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
