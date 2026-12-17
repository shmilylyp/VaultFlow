package com.vaultflow.sync;

import com.vaultflow.entity.Note;
import com.vaultflow.mapper.NoteMapper;
import com.vaultflow.sync.adapter.SyncStorageAdapter;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/** 同步编排：将远端变更落到本地库，并将本地推送的变更写入远端。 */
@Service
public class SyncService {

    private final List<SyncStorageAdapter> adapters;
    private final SyncProperties properties;
    private final NoteMapper noteMapper;

    public SyncService(List<SyncStorageAdapter> adapters, SyncProperties properties, NoteMapper noteMapper) {
        this.adapters = adapters;
        this.properties = properties;
        this.noteMapper = noteMapper;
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

    public SyncDto.PullResult pull(String userId, String cursor) {
        SyncDto.PullResult result = adapter().pullChanges(userId, cursor);
        for (SyncDto.Change change : result.getChanges()) {
            applyToDatabase(userId, change);
        }
        return result;
    }

    public SyncDto.PushResult push(String userId, List<SyncDto.Change> changes) {
        for (SyncDto.Change change : changes) {
            applyToDatabase(userId, change);
        }
        return adapter().pushChanges(userId, changes);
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

    private void applyToDatabase(String userId, SyncDto.Change change) {
        if (change == null || change.getNoteId() == null) return;
        Note existing = noteMapper.selectById(change.getNoteId());
        if ("DELETE".equalsIgnoreCase(change.getOp())) {
            if (existing != null && userId.equals(existing.getUserId())) {
                existing.setIsDeleted(true);
                existing.setUpdatedAt(LocalDateTime.now());
                noteMapper.updateById(existing);
            }
            return;
        }
        SyncDto.NotePayload payload = change.getNote();
        if (payload == null) return;
        Note incoming = payload.toEntity();
        incoming.setId(change.getNoteId());
        incoming.setUserId(userId);
        if (existing == null) {
            noteMapper.insert(incoming);
        } else if (userId.equals(existing.getUserId())) {
            noteMapper.updateById(incoming);
        }
    }
}
