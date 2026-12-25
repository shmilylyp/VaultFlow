package com.vaultflow.sync;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.vaultflow.ai.CryptoService;
import lombok.Data;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.function.Consumer;

/**
 * 用户级远程同步配置（Gitee / GitHub / GitLab / S3 / WebDAV）。
 * 优先级：当前用户持久化配置 > 服务端环境变量默认值；凭据复用 CryptoService AES-GCM 加密落库。
 */
@Service
public class SyncConfigService {

    private static final List<String> TYPES = List.of("NONE", "GITHUB", "GITEE", "GITLAB", "S3", "WEBDAV");

    private final SyncProperties baseProperties;
    private final SyncConfigMapper mapper;
    private final CryptoService crypto;
    private final ObjectMapper objectMapper;

    public SyncConfigService(SyncProperties baseProperties, SyncConfigMapper mapper,
                             CryptoService crypto, ObjectMapper objectMapper) {
        this.baseProperties = baseProperties;
        this.mapper = mapper;
        this.crypto = crypto;
        this.objectMapper = objectMapper;
    }

    /** 解析指定用户当前生效的同步配置；未登录或用户未保存时返回环境变量副本。 */
    public SyncProperties resolve(String userId) {
        SyncProperties effective = baseProperties.freshCopy(objectMapper);
        if (userId == null || userId.isBlank()) return effective;
        SyncConfigEntity row = mapper.selectById(userId);
        if (row == null) return effective;
        if (row.getSettingsJson() != null && !row.getSettingsJson().isBlank()) {
            try {
                objectMapper.readerForUpdating(effective).readValue(row.getSettingsJson());
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("同步配置解析失败", e);
            }
        }
        Secrets secrets = decryptSecrets(row.getEncryptedSecrets());
        if (secrets != null) {
            effective.getGithub().setToken(secrets.getGithubToken());
            effective.getGitee().setToken(secrets.getGiteeToken());
            effective.getGitlab().setToken(secrets.getGitlabToken());
            effective.getS3().setSecretKey(secrets.getS3SecretKey());
            effective.getWebdav().setPassword(secrets.getWebdavPassword());
        }
        return effective;
    }

    /** 保存或更新用户的同步配置；token 留空表示保留原令牌。 */
    public SyncConfigDto.ConfigView save(String userId, SyncConfigDto.SaveReq req) {
        if (userId == null || userId.isBlank()) throw new IllegalArgumentException("请先登录后再配置同步源");
        if (req == null) throw new IllegalArgumentException("请求体不能为空");
        SyncProperties current = resolve(userId);
        String provider = req.getProvider() == null || req.getProvider().isBlank()
                ? current.getProvider()
                : req.getProvider().trim().toUpperCase(java.util.Locale.ROOT);
        requireType(provider);
        current.setProvider(provider);

        applyInput(current.getGithub(), req.getGithub());
        applyInput(current.getGitee(), req.getGitee());
        applyInput(current.getGitlab(), req.getGitlab());
        applyInput(current.getS3(), req.getS3());
        applyInput(current.getWebdav(), req.getWebdav());

        validateInput(provider, current, req);
        if (!"NONE".equals(provider) && !current.isConfigured(provider)) {
            throw new IllegalArgumentException("请填写 " + provider + " 的仓库/项目与访问令牌；令牌留空表示沿用已保存令牌");
        }
        persist(userId, current);
        return view(userId);
    }

    /** 保存前校验字段语义，避免把仓库克隆地址误填到 API 地址等常见错误。 */
    private static void validateInput(String provider, SyncProperties current, SyncConfigDto.SaveReq req) {
        if ("GITEE".equals(provider) || req.getGitee() != null) {
            validateApiRoot(current.getGitee().getApiRoot(), "https://gitee.com/api/v5");
            validateRepo(current.getGitee().getRepo(), "Gitee「仓库」");
        }
        if ("GITHUB".equals(provider) || req.getGithub() != null) {
            validateRepo(current.getGithub().getRepo(), "GitHub「仓库」");
        }
        if ("GITLAB".equals(provider) || req.getGitlab() != null) {
            validateApiRoot(current.getGitlab().getApiRoot(), "https://gitlab.com/api/v4");
            validateRepo(current.getGitlab().getProject(), "GitLab「项目」");
        }
        if ("S3".equals(provider) || req.getS3() != null) {
            validateHttpUrl(current.getS3().getEndpoint(), "S3「Endpoint」");
        }
        if ("WEBDAV".equals(provider) || req.getWebdav() != null) {
            validateHttpUrl(current.getWebdav().getUrl(), "WebDAV「URL」");
        }
    }

    private static void validateApiRoot(String value, String example) {
        if (value == null || value.isBlank()) return;
        String lower = value.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains(".git")) {
            throw new IllegalArgumentException("「API 地址」不能填写仓库克隆地址（.git），应填 REST API 根地址，例如 " + example);
        }
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            throw new IllegalArgumentException("「API 地址」需以 http:// 或 https:// 开头，例如 " + example);
        }
        String path;
        try {
            path = java.net.URI.create(value).getPath();
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("「API 地址」格式不正确，例如 " + example);
        }
        int segments = path == null ? 0 : (int) java.util.Arrays.stream(path.split("/")).filter(s -> !s.isEmpty()).count();
        if (segments > 2) {
            throw new IllegalArgumentException("「API 地址」应为 REST API 根地址，例如 " + example + "，不要填仓库页面或克隆地址");
        }
    }

    private static void validateRepo(String value, String label) {
        if (value == null || value.isBlank()) return;
        if (value.contains("://") || value.endsWith(".git") || !value.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) {
            throw new IllegalArgumentException(label + "需填 owner/repo（不含 https:// 与 .git），例如 gaoshuai0419/vault-flow");
        }
    }

    private static void validateHttpUrl(String value, String label) {
        if (value == null || value.isBlank()) return;
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            throw new IllegalArgumentException(label + "需以 http:// 或 https:// 开头");
        }
    }

    /** 切换当前生效的同步源并持久化；要求目标凭据已齐备。 */
    public SyncProperties switchProvider(String userId, String type) {
        String normalized = normalizeType(type);
        SyncProperties current = resolve(userId);
        if (!"NONE".equals(normalized) && !current.isConfigured(normalized)) {
            throw new IllegalArgumentException("该提供者未配置凭据，请先在同步设置中填写");
        }
        current.setProvider(normalized);
        if (userId != null && !userId.isBlank()) persist(userId, current);
        return current;
    }

    /** 删除用户配置，回退到服务端环境变量默认值。 */
    public void reset(String userId) {
        if (userId == null || userId.isBlank()) throw new IllegalArgumentException("请先登录");
        mapper.delete(new LambdaQueryWrapper<SyncConfigEntity>().eq(SyncConfigEntity::getUserId, userId));
    }

    /** 返回脱敏配置视图，仅供界面展示，不包含任何明文凭据。 */
    public SyncConfigDto.ConfigView view(String userId) {
        SyncProperties p = resolve(userId);
        SyncConfigDto.ConfigView view = new SyncConfigDto.ConfigView();
        view.setProvider(p.getProvider());
        view.setSource(userId != null && mapper.selectById(userId) != null ? "DB" : "ENV");

        view.setGithub(buildView(p.getGithub().getToken(), v -> {
            v.setRepo(p.getGithub().getRepo());
            v.setBranch(p.getGithub().getBranch());
        }));
        view.setGitee(buildView(p.getGitee().getToken(), v -> {
            v.setRepo(p.getGitee().getRepo());
            v.setBranch(p.getGitee().getBranch());
            v.setApiRoot(p.getGitee().getApiRoot());
        }));
        view.setGitlab(buildView(p.getGitlab().getToken(), v -> {
            v.setProject(p.getGitlab().getProject());
            v.setBranch(p.getGitlab().getBranch());
            v.setApiRoot(p.getGitlab().getApiRoot());
        }));
        view.setS3(buildView(p.getS3().getSecretKey(), v -> {
            v.setEndpoint(p.getS3().getEndpoint());
            v.setRegion(p.getS3().getRegion());
            v.setBucket(p.getS3().getBucket());
            v.setAccessKey(p.getS3().getAccessKey());
        }));
        view.setWebdav(buildView(p.getWebdav().getPassword(), v -> {
            v.setUrl(p.getWebdav().getUrl());
            v.setUsername(p.getWebdav().getUsername());
        }));
        return view;
    }

    private void persist(String userId, SyncProperties current) {
        Secrets secrets = new Secrets();
        secrets.setGithubToken(current.getGithub().getToken());
        secrets.setGiteeToken(current.getGitee().getToken());
        secrets.setGitlabToken(current.getGitlab().getToken());
        secrets.setS3SecretKey(current.getS3().getSecretKey());
        secrets.setWebdavPassword(current.getWebdav().getPassword());

        JsonNode tree = objectMapper.valueToTree(current);
        blankSecret(((ObjectNode) tree).with("github"), "token");
        blankSecret(((ObjectNode) tree).with("gitee"), "token");
        blankSecret(((ObjectNode) tree).with("gitlab"), "token");
        blankSecret(((ObjectNode) tree).with("s3"), "secretKey");
        blankSecret(((ObjectNode) tree).with("webdav"), "password");

        SyncConfigEntity row = mapper.selectById(userId);
        boolean exists = row != null;
        if (!exists) row = new SyncConfigEntity();
        row.setUserId(userId);
        row.setProvider(current.getProvider());
        try {
            row.setSettingsJson(objectMapper.writeValueAsString(tree));
            row.setEncryptedSecrets(crypto.encrypt(objectMapper.writeValueAsString(secrets)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("同步配置序列化失败", e);
        }
        row.setUpdatedAt(java.time.LocalDateTime.now());
        if (exists) mapper.updateById(row);
        else mapper.insert(row);
    }

    private static void blankSecret(ObjectNode node, String field) {
        if (node.has(field)) node.put(field, "");
    }

    private Secrets decryptSecrets(String stored) {
        if (stored == null || stored.isBlank()) return null;
        String plain = crypto.decrypt(stored);
        if (plain == null) return null;
        try {
            return objectMapper.readValue(plain, Secrets.class);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private static SyncConfigDto.ProviderView buildView(String secret, Consumer<SyncConfigDto.ProviderView> fill) {
        SyncConfigDto.ProviderView view = new SyncConfigDto.ProviderView();
        fill.accept(view);
        view.setHasToken(secret != null && !secret.isBlank());
        view.setTokenHint(mask(secret));
        return view;
    }

    private static String mask(String secret) {
        if (secret == null || secret.isBlank()) return "";
        if (secret.length() <= 4) return "****";
        return "****" + secret.substring(secret.length() - 4);
    }

    private static void applyInput(SyncProperties.Github p, SyncConfigDto.ProviderInput in) {
        if (in == null) return;
        setIfPresent(in.getRepo(), p::setRepo);
        setIfPresent(in.getBranch(), p::setBranch);
        setIfPresent(in.getToken(), p::setToken);
    }

    private static void applyInput(SyncProperties.Gitee p, SyncConfigDto.ProviderInput in) {
        if (in == null) return;
        setIfPresent(in.getRepo(), p::setRepo);
        setIfPresent(in.getBranch(), p::setBranch);
        setIfPresent(in.getApiRoot(), p::setApiRoot);
        setIfPresent(in.getToken(), p::setToken);
    }

    private static void applyInput(SyncProperties.Gitlab p, SyncConfigDto.ProviderInput in) {
        if (in == null) return;
        setIfPresent(in.getProject(), p::setProject);
        setIfPresent(in.getBranch(), p::setBranch);
        setIfPresent(in.getApiRoot(), p::setApiRoot);
        setIfPresent(in.getToken(), p::setToken);
    }

    private static void applyInput(SyncProperties.S3 p, SyncConfigDto.ProviderInput in) {
        if (in == null) return;
        setIfPresent(in.getEndpoint(), p::setEndpoint);
        setIfPresent(in.getRegion(), p::setRegion);
        setIfPresent(in.getBucket(), p::setBucket);
        setIfPresent(in.getAccessKey(), p::setAccessKey);
        setIfPresent(in.getSecretKey(), p::setSecretKey);
    }

    private static void applyInput(SyncProperties.Webdav p, SyncConfigDto.ProviderInput in) {
        if (in == null) return;
        setIfPresent(in.getUrl(), p::setUrl);
        setIfPresent(in.getUsername(), p::setUsername);
        setIfPresent(in.getPassword(), p::setPassword);
    }

    private static void setIfPresent(String value, Consumer<String> setter) {
        if (value != null && !value.isBlank()) setter.accept(value.trim());
    }

    private static String normalizeType(String type) {
        if (type == null || type.isBlank()) throw new IllegalArgumentException("未知同步提供者");
        String normalized = type.trim().toUpperCase(java.util.Locale.ROOT);
        requireType(normalized);
        return normalized;
    }

    private static void requireType(String type) {
        if (!TYPES.contains(type)) throw new IllegalArgumentException("未知同步提供者: " + type);
    }

    @Data
    private static class Secrets {
        private String githubToken;
        private String giteeToken;
        private String gitlabToken;
        private String s3SecretKey;
        private String webdavPassword;
    }
}
