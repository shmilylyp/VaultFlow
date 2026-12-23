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

    public SyncService(List<SyncStorageAdapter> adapters, SyncProperties properties,
                       SyncConfigService configService, NoteMapper noteMapper,
                       ConflictResolver conflictResolver) {
        this.adapters = adapters;
        this.properties = properties;
        this.configService = configService;
        this.noteMapper = noteMapper;
        this.conflictResolver = conflictResolver;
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
            result.setConflicts(merges.size());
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
                        connected = adapterFor(type).testConnection();
                        message = connected ? "连接正常" : "连接失败";
                    } catch (Exception e) {
                        message = "连接失败：" + e.getMessage();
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
