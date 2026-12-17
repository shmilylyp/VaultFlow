package com.vaultflow.sync;

import com.vaultflow.entity.Note;
import com.vaultflow.mapper.NoteMapper;
import com.vaultflow.sync.adapter.SyncStorageAdapter;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/** 同步编排：远端变更经冲突检测落到本地库，本地变更推送到远端。 */
@Service
public class SyncService {

    private final List<SyncStorageAdapter> adapters;
    private final SyncProperties properties;
    private final NoteMapper noteMapper;
    private final ConflictResolver conflictResolver;

    public SyncService(List<SyncStorageAdapter> adapters, SyncProperties properties,
                       NoteMapper noteMapper, ConflictResolver conflictResolver) {
        this.adapters = adapters;
        this.properties = properties;
        this.noteMapper = noteMapper;
        this.conflictResolver = conflictResolver;
    }

    public SyncDto.Status status() {
        SyncDto.Status status = new SyncDto.Status();
        status.setProviderType(properties.getProvider());
        status.setEnabled(properties.isConfigured());
        if (!properties.isConfigured()) {
            status.setMessage("同步未配置：请设置 SYNC_PROVIDER 及对应凭据");
            return status;
        }
        try {
            status.setConnected(adapter().testConnection());
            status.setMessage(status.isConnected() ? "已连接" : "远端连接失败");
        } catch (Exception e) {
            status.setMessage("远端连接失败：" + e.getMessage());
        }
        return status;
    }

    public boolean testConnection() {
        return adapter().testConnection();
    }

    /** 拉取远端变更：逐条做冲突检测，冲突时生成冲突副本并回流到客户端。 */
    public SyncDto.PullResult pull(String userId, String cursor) {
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
    }

    /** 推送本地变更：version 落后于服务端的变更被拒绝，客户端需重新拉取。 */
    public SyncDto.PushResult push(String userId, List<SyncDto.Change> changes) {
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
    }

    private SyncStorageAdapter adapter() {
        if (!properties.isConfigured()) {
            throw new IllegalArgumentException("同步未配置：请设置 SYNC_PROVIDER 及对应凭据");
        }
        return adapters.stream()
                .filter(adapter -> adapter.providerType().equalsIgnoreCase(properties.getProvider()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未找到同步适配器: " + properties.getProvider()));
    }
}
