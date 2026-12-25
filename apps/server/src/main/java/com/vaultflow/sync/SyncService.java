package com.vaultflow.sync;

import com.vaultflow.entity.Note;
import com.vaultflow.mapper.NoteMapper;
import com.vaultflow.sync.adapter.SyncStorageAdapter;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 同步编排：远端变更经冲突检测落到本地库，本地变更推送到远端。 */
@Service
public class SyncService {

    private final List<SyncStorageAdapter> adapters;
    private final SyncProperties properties;
    private final SyncConfigService configService;
    private final NoteMapper noteMapper;
    private final ConflictResolver conflictResolver;
    private final SyncConflictService conflictService;

    public SyncService(List<SyncStorageAdapter> adapters, SyncProperties properties,
                       SyncConfigService configService, NoteMapper noteMapper,
                       ConflictResolver conflictResolver, SyncConflictService conflictService) {
        this.adapters = adapters;
        this.properties = properties;
        this.configService = configService;
        this.noteMapper = noteMapper;
        this.conflictResolver = conflictResolver;
        this.conflictService = conflictService;
    }

    /** 在请求线程内装载用户级同步配置，使适配器读取当前生效凭据。 */
    private <T> T withConfig(String userId, Supplier<T> action) {
        SyncProperties.setOverride(configService.resolve(userId));
        try {
            return action.get();
        } finally {
            SyncProperties.clearOverride();
        }
    }

    public SyncDto.Status status(String userId) {
        return withConfig(userId, () -> {
            SyncDto.Status status = new SyncDto.Status();
            status.setProviderType(properties.getProvider());
            status.setEnabled(properties.isConfigured());
            if (!properties.isConfigured()) {
                status.setMessage("同步未配置：请在同步设置中填写 Gitee / GitHub / GitLab 凭据，或设置服务端环境变量");
                return status;
            }
            try {
                status.setConnected(adapter().testConnection());
                status.setMessage(status.isConnected() ? "已连接" : "远端连接失败");
            } catch (Exception e) {
                status.setMessage("远端连接失败：" + e.getMessage());
            }
            return status;
        });
    }

    public boolean testConnection(String userId) {
        return withConfig(userId, () -> adapter().testConnection());
    }

    /** 拉取远端变更：逐条做冲突检测，冲突时生成冲突副本并回流到客户端。 */
    public SyncDto.PullResult pull(String userId, String cursor) {
        return withConfig(userId, () -> {
            SyncDto.PullResult result = adapter().pullChanges(userId, cursor);
            List<SyncDto.Change> merges = new ArrayList<>();
            for (SyncDto.Change change : result.getChanges()) {
                Note conflictCopy = conflictResolver.applyToDatabase(userId, change, noteMapper);
                if (conflictCopy != null) {
                    merges.add(SyncDto.Change.from(conflictCopy, false));
                }
            }
            result.getChanges().addAll(merges);
            var pending = conflictService.listPending(userId);
            result.setConflictItems(pending);
            result.setConflicts(pending.size());
            return result;
        });
    }

    /** 推送本地变更：version 落后于服务端的变更被拒绝，客户端需重新拉取。 */
    public SyncDto.PushResult push(String userId, List<SyncDto.Change> changes) {
        return withConfig(userId, () -> {
            List<SyncDto.Change> accepted = new ArrayList<>();
            int rejected = 0;
            for (SyncDto.Change change : changes) {
                if (change == null || change.getNoteId() == null) continue;
                Note current = noteMapper.selectById(change.getNoteId());
                int currentVersion = current == null ? 0 : (current.getVersion() == null ? 1 : current.getVersion());
                int incomingVersion = change.getVersion() == null ? 0 : change.getVersion();
                if (current != null && userId.equals(current.getUserId()) && incomingVersion < currentVersion) {
                    rejected += 1;
                    continue;
                }
                accepted.add(change);
            }

            // 先把接受的变更落到服务端本地库（含冲突副本生成）
            for (SyncDto.Change change : accepted) {
                conflictResolver.applyToDatabase(userId, change, noteMapper);
            }

            SyncDto.PushResult result = adapter().pushChanges(userId, accepted);
            result.setRejected(rejected);
            return result;
        });
    }

    private static final List<String> PROVIDER_TYPES = List.of("GITHUB", "GITEE", "GITLAB", "S3", "WEBDAV");

    /** 列出全部同步提供者及当前配置/连通状态，供设置页展示。 */
    public List<SyncDto.ProviderInfo> listProviders(String userId) {
        return withConfig(userId, () -> {
            List<SyncDto.ProviderInfo> infos = new java.util.ArrayList<>();
            for (String type : PROVIDER_TYPES) {
                boolean configured = properties.isConfigured(type);
                boolean connected = false;
                String message = configured ? "已配置" : "未配置凭据";
                if (configured) {
                    try {
                        SyncStorageAdapter adapter = adapterFor(type);
                        connected = adapter.testConnection();
                        String detail = redact(adapter.diagnostic(), secretFor(type));
                        message = connected
                                ? (detail.isBlank() ? "连接正常" : detail)
                                : (detail.isBlank() ? "连接失败" : detail);
                    } catch (Exception e) {
                        message = "连接失败：" + redact(e.getMessage(), secretFor(type));
                    }
                }
                infos.add(SyncDto.ProviderInfo.of(type, configured, connected,
                        type.equalsIgnoreCase(properties.getProvider()), message));
            }
            return infos;
        });
    }

    /** 切换当前 provider 并持久化到用户配置。 */
    public SyncDto.Status switchProvider(String userId, String type) {
        withConfig(userId, () -> configService.switchProvider(userId, type));
        return status(userId);
    }

    /** 对指定 provider 做连通性测试，不改变当前生效配置。 */
    public boolean testProvider(String userId, String type) {
        return withConfig(userId, () -> {
            if (!properties.isConfigured(type)) {
                throw new IllegalArgumentException("该提供者未配置凭据");
            }
            return adapterFor(type).testConnection();
        });
    }

    /** 对指定 provider 做带原因与修复建议的诊断，不改变当前生效配置。 */
    public SyncDto.TestResult testProviderDetail(String userId, String type) {
        return withConfig(userId, () -> {
            SyncDto.TestResult result = new SyncDto.TestResult();
            String normalized = type == null || type.isBlank() ? properties.getProvider() : type.trim().toUpperCase(java.util.Locale.ROOT);
            result.setProvider(normalized);
            result.setEndpoint(endpointFor(normalized));
            if (!PROVIDER_TYPES.contains(normalized)) {
                result.setOk(false);
                result.setMessage("未提供有效的同步源类型");
                result.setDetail("支持 GITEE / GITHUB / GITLAB / S3 / WEBDAV");
                result.setHint("选择同步源页签并保存配置后再测试");
                return result;
            }
            if (!properties.isConfigured(normalized)) {
                result.setOk(false);
                result.setMessage("尚未配置完整凭据");
                result.setDetail("缺少必填字段或访问令牌");
                result.setHint(hintFor(normalized));
                return result;
            }
            try {
                SyncStorageAdapter adapter = adapterFor(normalized);
                boolean ok = adapter.testConnection();
                String detail = redact(adapter.diagnostic(), secretFor(normalized));
                result.setOk(ok);
                result.setMessage(ok ? "连接成功" : "连接失败");
                result.setDetail(detail.isBlank()
                        ? (ok ? "凭据与远端存储校验通过" : "远端返回失败，请检查配置")
                        : detail);
                result.setHint(ok ? hintOnSuccess(detail) : hintFor(normalized));
            } catch (Exception e) {
                result.setOk(false);
                result.setMessage("连接失败");
                result.setDetail(redact(e.getMessage(), secretFor(normalized)));
                result.setHint(hintFor(normalized));
            }
            return result;
        });
    }

    private String endpointFor(String type) {
        if ("GITEE".equals(type)) {
            return properties.getGitee().getApiRoot() + " · " + properties.getGitee().getRepo()
                    + " @" + properties.getGitee().getBranch();
        }
        if ("GITHUB".equals(type)) {
            return "https://api.github.com · " + properties.getGithub().getRepo()
                    + " @" + properties.getGithub().getBranch();
        }
        if ("GITLAB".equals(type)) {
            return properties.getGitlab().getApiRoot() + " · " + properties.getGitlab().getProject()
                    + " @" + properties.getGitlab().getBranch();
        }
        if ("S3".equals(type)) {
            return properties.getS3().getEndpoint() + " · " + properties.getS3().getBucket();
        }
        if ("WEBDAV".equals(type)) {
            return properties.getWebdav().getUrl();
        }
        return "";
    }

    private String secretFor(String type) {
        if ("GITEE".equals(type)) return properties.getGitee().getToken();
        if ("GITHUB".equals(type)) return properties.getGithub().getToken();
        if ("GITLAB".equals(type)) return properties.getGitlab().getToken();
        if ("S3".equals(type)) return properties.getS3().getSecretKey();
        if ("WEBDAV".equals(type)) return properties.getWebdav().getPassword();
        return "";
    }

    private static String redact(String text, String secret) {
        if (text == null || text.isBlank()) return "";
        String safe = text.length() > 360 ? text.substring(0, 360) + "…" : text;
        if (secret != null && !secret.isBlank()) {
            safe = safe.replace(secret, "***");
            String encoded = java.net.URLEncoder.encode(secret, java.nio.charset.StandardCharsets.UTF_8);
            if (!encoded.equals(secret)) safe = safe.replace(encoded, "***");
        }
        return safe;
    }

    private static String hintOnSuccess(String detail) {
        if (detail != null && detail.contains("默认分支")) return "建议把「分支」改为仓库默认分支，避免推送时找不到分支";
        return "配置可用；点击「保存配置并启用」即可生效，随后可点「立即同步」";
    }

    private static String hintFor(String type) {
        if ("GITEE".equals(type)) {
            return "Gitee 检查清单：① API 地址填 https://gitee.com/api/v5（不是 .git 克隆地址）"
                    + " ② 仓库填地址栏中的「空间地址/仓库名」，不是页面左上角显示的昵称 ③ 分支与仓库实际分支一致（master/main）"
                    + " ④ 令牌须由仓库所属账号在 gitee.com/profile/personal_access_tokens 创建并勾选 repo 权限"
                    + "（私有仓库路径或权限不对时 Gitee 均返回 404，请核对结果卡中的令牌所属账号与建议路径）";
        }
        if ("GITHUB".equals(type)) {
            return "GitHub 检查清单：① 仓库填 owner/repo ② 分支已存在"
                    + " ③ Token 需 Contents 读写权限 ④ 若是私有仓库请确认账号有访问权限";
        }
        if ("GITLAB".equals(type)) {
            return "GitLab 检查清单：① 项目填 group/project 或数字 ID ② API 地址填 https://gitlab.com/api/v4（自建实例改域名）"
                    + " ③ 分支已存在 ④ Token 需 api 权限";
        }
        if ("S3".equals(type)) {
            return "S3 检查清单：① Endpoint 与 Region 正确 ② Bucket 已创建 ③ Access Key / Secret Key 具备对象读写权限";
        }
        if ("WEBDAV".equals(type)) {
            return "WebDAV 检查清单：① URL 指向可读写目录 ② 用户名、密码正确 ③ 服务允许来自本机的连接";
        }
        return "请先在设置中填写完整的远程同步凭据";
    }

    private SyncStorageAdapter adapter() {
        if (!properties.isConfigured()) {
            throw new IllegalArgumentException("同步未配置：请在同步设置中填写凭据，或设置服务端环境变量");
        }
        return adapterFor(properties.getProvider());
    }

    private SyncStorageAdapter adapterFor(String type) {
        return adapters.stream()
                .filter(adapter -> adapter.providerType().equalsIgnoreCase(type))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未找到同步适配器: " + type));
    }
}
