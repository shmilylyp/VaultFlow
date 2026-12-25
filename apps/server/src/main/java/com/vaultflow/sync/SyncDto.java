package com.vaultflow.sync;

import com.vaultflow.entity.Note;
import lombok.Data;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 同步协议 DTO：与 packages/shared-types 中的 SyncChange 对应。 */
public class SyncDto {

    /** 远端笔记载荷：时间统一为 ISO-8601 字符串，tags 统一为数组，便于多端消费。 */
    @Data
    public static class NotePayload {
        private String id;
        private String userId;
        private String title;
        private String contentMd;
        private String folderId;
        private List<String> tags = new ArrayList<>();
        private Integer version;
        private String contentHash;
        private Boolean isDeleted;
        private String createdAt;
        private String updatedAt;

        public static NotePayload from(Note note) {
            NotePayload payload = new NotePayload();
            payload.setId(note.getId());
            payload.setUserId(note.getUserId());
            payload.setTitle(note.getTitle());
            payload.setContentMd(note.getContentMd());
            payload.setFolderId(note.getFolderId());
            payload.setTags(splitTags(note.getTags()));
            payload.setVersion(note.getVersion());
            payload.setContentHash(note.getContentHash());
            payload.setIsDeleted(note.getIsDeleted());
            payload.setCreatedAt(iso(note.getCreatedAt()));
            payload.setUpdatedAt(iso(note.getUpdatedAt()));
            return payload;
        }

        public Note toEntity() {
            Note note = new Note();
            note.setId(id);
            note.setUserId(userId);
            note.setTitle(title);
            note.setContentMd(contentMd);
            note.setFolderId(folderId);
            note.setTags(String.join(",", tags == null ? List.of() : tags));
            note.setVersion(version == null ? 1 : version);
            note.setContentHash(contentHash);
            note.setIsDeleted(isDeleted != null && isDeleted);
            note.setCreatedAt(local(createdAt));
            note.setUpdatedAt(local(updatedAt) == null ? LocalDateTime.now() : local(updatedAt));
            return note;
        }

        private static List<String> splitTags(String raw) {
            if (raw == null || raw.isBlank()) return List.of();
            return Arrays.stream(raw.split(","))
                    .map(String::trim)
                    .filter(tag -> !tag.isEmpty())
                    .toList();
        }

        private static String iso(LocalDateTime time) {
            return time == null ? null : time.atOffset(ZoneOffset.UTC).toInstant().toString();
        }

        private static LocalDateTime local(String value) {
            if (value == null || value.isBlank()) return null;
            try {
                return Instant.parse(value).atZone(ZoneOffset.UTC).toLocalDateTime();
            } catch (DateTimeParseException e) {
                return LocalDateTime.parse(value);
            }
        }
    }

    /** 单条增量变更。 */
    @Data
    public static class Change {
        private String noteId;
        /** UPSERT 或 DELETE */
        private String op;
        private NotePayload note;
        private Integer version;
        private String updatedAt;

        public static Change from(Note note, boolean deleted) {
            Change change = new Change();
            change.setNoteId(note.getId());
            change.setOp(deleted ? "DELETE" : "UPSERT");
            change.setNote(NotePayload.from(note));
            change.setVersion(note.getVersion());
            change.setUpdatedAt(NotePayload.from(note).getUpdatedAt());
            return change;
        }
    }

    @Data
    public static class PushReq {
        private List<Change> changes = new ArrayList<>();
    }

    @Data
    public static class PullResult {
        private String cursor = "0";
        private List<Change> changes = new ArrayList<>();
        /** 本次拉取检测到的待处理冲突数量（不再静默覆盖）。 */
        private int conflicts;
        /** 待用户三选一的冲突明细。 */
        private List<ConflictView> conflictItems = new ArrayList<>();
    }

    /** 冲突可视化视图：同时展示本地与远端快照。 */
    @Data
    public static class ConflictView {
        private String id;
        private String noteId;
        private String provider;
        private String localTitle;
        private String localContentMd;
        private String localUpdatedAt;
        private String remoteTitle;
        private String remoteContentMd;
        private String remoteUpdatedAt;
        private String status;
        private String resolution;
        private LocalDateTime createdAt;

        public static ConflictView from(SyncConflict c) {
            ConflictView v = new ConflictView();
            v.setId(c.getId());
            v.setNoteId(c.getNoteId());
            v.setProvider(c.getProvider());
            v.setLocalTitle(c.getLocalTitle());
            v.setLocalContentMd(c.getLocalContent());
            v.setLocalUpdatedAt(c.getLocalUpdatedAt());
            v.setRemoteTitle(c.getRemoteTitle());
            v.setRemoteContentMd(c.getRemoteContent());
            v.setRemoteUpdatedAt(c.getRemoteUpdatedAt());
            v.setStatus(c.getStatus());
            v.setResolution(c.getResolution());
            v.setCreatedAt(c.getCreatedAt());
            return v;
        }
    }

    @Data
    public static class PushResult {
        private String cursor = "0";
        private int applied;
        /** 因远端更新而被拒绝的变更数量（客户端应重新拉取）。 */
        private int rejected;
    }

    @Data
    public static class Status {
        private String providerType;
        private boolean enabled;
        private boolean connected;
        private String message;
    }

    /** 远程连接诊断结果：给出成功/失败原因与可执行的修复提示，不含任何密钥。 */
    @Data
    public static class TestResult {
        private String provider;
        private boolean ok;
        /** 短标题：连接成功 / 连接失败 / 尚未配置 */
        private String message;
        /** 具体原因（已脱敏） */
        private String detail;
        /** 下一步操作建议 */
        private String hint;
        /** 被检测的目标（不带凭据） */
        private String endpoint;
    }

    /** 同步提供者视图（第 8 周）：只暴露是否配置/连通，不含任何密钥。 */
    @Data
    public static class ProviderInfo {
        private String type;
        private boolean configured;
        private boolean connected;
        private boolean active;
        private String message;

        static ProviderInfo of(String type, boolean configured, boolean connected, boolean active, String message) {
            ProviderInfo info = new ProviderInfo();
            info.setType(type);
            info.setConfigured(configured);
            info.setConnected(connected);
            info.setActive(active);
            info.setMessage(message);
            return info;
        }
    }
}
