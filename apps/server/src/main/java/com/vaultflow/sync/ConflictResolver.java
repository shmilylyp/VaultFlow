package com.vaultflow.sync;

import com.vaultflow.entity.Note;
import com.vaultflow.mapper.NoteMapper;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.UUID;

/**
 * 同步冲突处理（第 4 周）：基于 version + updated_at 时间戳判断。
 *
 * <p>策略：
 * <ul>
 *   <li>本地不存在 → 直接落地远端记录；</li>
 *   <li>远端 version/时间 更新 → 接受远端，覆盖本地；</li>
 *   <li>本地 version/时间 更新 → 保留本地，不丢数据；</li>
 *   <li>version 相同但时间戳或内容分叉 → 保留本地不动，记录冲突快照，交给用户三选一（不静默覆盖）。</li>
 * </ul>
 */
@Component
public class ConflictResolver {

    private static final String CONFLICT_SUFFIX = "（冲突副本）";
    private final SyncConflictService conflictService;

    public ConflictResolver(SyncConflictService conflictService) {
        this.conflictService = conflictService;
    }

    /** 将一条变更应用到本地库；检测到冲突时记录待处理快照并返回 null。 */
    public Note applyToDatabase(String userId, SyncDto.Change change, NoteMapper noteMapper) {
        if (change == null || change.getNoteId() == null) return null;
        Note existing = noteMapper.selectById(change.getNoteId());
        boolean deleted = "DELETE".equalsIgnoreCase(change.getOp());

        if (existing == null || !userId.equals(existing.getUserId())) {
            if (!deleted && change.getNote() != null) {
                noteMapper.insert(toEntity(change.getNote(), change.getNoteId(), userId));
            }
            return null;
        }

        if (deleted) {
            // 远端版本落后于本地：忽略过期删除，避免误删本地较新内容
            if (remoteIsOlder(existing, change)) return null;
            existing.setIsDeleted(true);
            existing.setUpdatedAt(LocalDateTime.now());
            noteMapper.updateById(existing);
            return null;
        }

        SyncDto.NotePayload payload = change.getNote();
        if (payload == null) return null;

        if (remoteIsOlder(existing, change)) {
            // 本地较新，保留本地；不生成副本（本地已是用户可见的最新版本）
            return null;
        }
        if (conflict(existing, change, payload)) {
            conflictService.record(userId, change.getNoteId(), null, existing, change);
            return null;
        }

        noteMapper.updateById(toEntity(payload, change.getNoteId(), userId));
        return null;
    }

    /** 远端 version 或 updated_at 是否落后于本地。 */
    private boolean remoteIsOlder(Note local, SyncDto.Change remote) {
        int localVersion = local.getVersion() == null ? 1 : local.getVersion();
        int remoteVersion = remote.getVersion() == null ? 0 : remote.getVersion();
        if (remoteVersion < localVersion) return true;
        if (remoteVersion > localVersion) return false;
        LocalDateTime localTime = local.getUpdatedAt();
        LocalDateTime remoteTime = parseTime(remote.getUpdatedAt());
        return localTime != null && remoteTime != null && localTime.isAfter(remoteTime);
    }

    /** version 相同但时间戳或内容分叉 → 判定为冲突。 */
    private boolean conflict(Note local, SyncDto.Change remote, SyncDto.NotePayload payload) {
        int localVersion = local.getVersion() == null ? 1 : local.getVersion();
        int remoteVersion = remote.getVersion() == null ? 0 : remote.getVersion();
        if (localVersion != remoteVersion) return false;
        LocalDateTime remoteTime = parseTime(remote.getUpdatedAt());
        boolean timeDiffers = remoteTime != null && local.getUpdatedAt() != null
                && !remoteTime.equals(local.getUpdatedAt());
        boolean contentDiffers = !same(local.getContentMd(), payload.getContentMd())
                || !same(local.getTitle(), payload.getTitle());
        return timeDiffers || contentDiffers;
    }

    private Note createConflictCopy(Note local, SyncDto.NotePayload remote, String userId, NoteMapper noteMapper) {
        Note copy = toEntity(remote, UUID.randomUUID().toString(), userId);
        String base = remote.getTitle() == null || remote.getTitle().isBlank()
                ? (local.getTitle() == null ? "未命名笔记" : local.getTitle())
                : remote.getTitle();
        copy.setTitle(stripSuffix(base) + CONFLICT_SUFFIX);
        copy.setVersion(1);
        LocalDateTime now = LocalDateTime.now();
        copy.setCreatedAt(now);
        copy.setUpdatedAt(now);
        copy.setIsDeleted(false);
        noteMapper.insert(copy);
        return copy;
    }

    private static String stripSuffix(String title) {
        int index = title.lastIndexOf(CONFLICT_SUFFIX);
        return index > 0 ? title.substring(0, index) : title;
    }

    private static Note toEntity(SyncDto.NotePayload payload, String id, String userId) {
        Note note = payload.toEntity();
        note.setId(id);
        note.setUserId(userId);
        return note;
    }

    private static boolean same(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    private static LocalDateTime parseTime(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return Instant.parse(value).atZone(ZoneOffset.UTC).toLocalDateTime();
        } catch (DateTimeParseException e) {
            try {
                return LocalDateTime.parse(value);
            } catch (DateTimeParseException ignored) {
                return null;
            }
        }
    }
}
