package com.vaultflow.sync;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.vaultflow.entity.Note;
import com.vaultflow.mapper.NoteMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** 同步冲突可视化：记录本地/远端快照，由用户选择保留本地、保留云端或另存冲突副本。 */
@Service
public class SyncConflictService {

    public static final String KEEP_LOCAL = "KEEP_LOCAL";
    public static final String KEEP_REMOTE = "KEEP_REMOTE";
    public static final String SAVE_COPY = "SAVE_COPY";

    private final SyncConflictMapper mapper;
    private final NoteMapper noteMapper;

    public SyncConflictService(SyncConflictMapper mapper, NoteMapper noteMapper) {
        this.mapper = mapper;
        this.noteMapper = noteMapper;
    }

    /** 记录冲突（同一笔记已有待处理冲突时保留最新远端快照，不重复堆积）。 */
    public void record(String userId, String noteId, String provider, Note local, SyncDto.Change remote) {
        SyncConflict existing = mapper.selectOne(new LambdaQueryWrapper<SyncConflict>()
                .eq(SyncConflict::getUserId, userId)
                .eq(SyncConflict::getNoteId, noteId)
                .eq(SyncConflict::getStatus, "PENDING"));
        SyncConflict entity = existing == null ? new SyncConflict() : existing;
        if (existing == null) {
            entity.setId(UUID.randomUUID().toString());
            entity.setUserId(userId);
            entity.setNoteId(noteId);
            entity.setStatus("PENDING");
            entity.setCreatedAt(LocalDateTime.now());
        }
        entity.setProvider(provider);
        entity.setLocalTitle(local == null ? null : local.getTitle());
        entity.setLocalContent(local == null ? null : local.getContentMd());
        entity.setLocalUpdatedAt(local == null ? null : String.valueOf(local.getUpdatedAt()));
        SyncDto.NotePayload payload = remote == null ? null : remote.getNote();
        entity.setRemoteTitle(payload == null ? null : payload.getTitle());
        entity.setRemoteContent(payload == null ? null : payload.getContentMd());
        entity.setRemoteUpdatedAt(remote == null ? null : remote.getUpdatedAt());
        if (existing == null) mapper.insert(entity);
        else mapper.updateById(entity);
    }

    public List<SyncDto.ConflictView> listPending(String userId) {
        return mapper.selectList(new LambdaQueryWrapper<SyncConflict>()
                        .eq(SyncConflict::getUserId, userId)
                        .eq(SyncConflict::getStatus, "PENDING")
                        .orderByDesc(SyncConflict::getCreatedAt))
                .stream().map(SyncDto.ConflictView::from).toList();
    }

    /** 三选一解决：KEEP_LOCAL / KEEP_REMOTE / SAVE_COPY。 */
    public SyncDto.ConflictView resolve(String userId, String conflictId, String resolution) {
        String r = resolution == null ? "" : resolution.trim().toUpperCase(java.util.Locale.ROOT);
        if (!List.of(KEEP_LOCAL, KEEP_REMOTE, SAVE_COPY).contains(r)) {
            throw new IllegalArgumentException("resolution 必须为 KEEP_LOCAL / KEEP_REMOTE / SAVE_COPY");
        }
        SyncConflict conflict = mapper.selectOne(new LambdaQueryWrapper<SyncConflict>()
                .eq(SyncConflict::getId, conflictId)
                .eq(SyncConflict::getUserId, userId)
                .eq(SyncConflict::getStatus, "PENDING"));
        if (conflict == null) throw new IllegalArgumentException("冲突不存在或已处理");

        Note local = noteMapper.selectById(conflict.getNoteId());
        if (KEEP_REMOTE.equals(r)) {
            Note replacement = new Note();
            replacement.setId(conflict.getNoteId());
            replacement.setUserId(userId);
            replacement.setTitle(conflict.getRemoteTitle() == null ? "未命名" : conflict.getRemoteTitle());
            replacement.setContentMd(conflict.getRemoteContent());
            replacement.setFolderId(local == null ? null : local.getFolderId());
            replacement.setTags(local == null ? null : local.getTags());
            replacement.setVersion(local == null ? 2 : (local.getVersion() == null ? 1 : local.getVersion()) + 1);
            replacement.setIsDeleted(false);
            replacement.setUpdatedAt(LocalDateTime.now());
            replacement.setCreatedAt(local == null ? LocalDateTime.now() : local.getCreatedAt());
            if (local == null) noteMapper.insert(replacement);
            else noteMapper.updateById(replacement);
        } else if (SAVE_COPY.equals(r)) {
            Note copy = new Note();
            copy.setId(UUID.randomUUID().toString());
            copy.setUserId(userId);
            String title = conflict.getRemoteTitle() == null ? "未命名" : conflict.getRemoteTitle();
            copy.setTitle(stripSuffix(title) + "（冲突副本）");
            copy.setContentMd(conflict.getRemoteContent());
            copy.setFolderId(local == null ? null : local.getFolderId());
            copy.setTags(local == null ? null : local.getTags());
            copy.setVersion(1);
            copy.setIsDeleted(false);
            copy.setCreatedAt(LocalDateTime.now());
            copy.setUpdatedAt(LocalDateTime.now());
            noteMapper.insert(copy);
        }
        conflict.setStatus("RESOLVED");
        conflict.setResolution(r);
        conflict.setResolvedAt(LocalDateTime.now());
        mapper.updateById(conflict);
        return SyncDto.ConflictView.from(conflict);
    }

    private static String stripSuffix(String title) {
        String suffix = "（冲突副本）";
        int index = title.lastIndexOf(suffix);
        return index > 0 ? title.substring(0, index) : title;
    }
}
