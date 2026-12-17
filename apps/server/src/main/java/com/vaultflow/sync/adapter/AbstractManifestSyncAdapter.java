package com.vaultflow.sync.adapter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaultflow.sync.SyncDto;
import com.vaultflow.sync.SyncProperties;
import lombok.Data;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * 基于远端 manifest.json 的增量同步通用实现。
 * manifest 记录全局递增 revision，客户端只需保存游标即可做到增量拉取。
 */
public abstract class AbstractManifestSyncAdapter implements SyncStorageAdapter {

    protected final ObjectMapper objectMapper;
    protected final SyncProperties properties;

    protected AbstractManifestSyncAdapter(ObjectMapper objectMapper, SyncProperties properties) {
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    protected abstract String readText(String key);

    protected abstract void writeText(String key, String text);

    protected abstract void deleteText(String key);

    protected String manifestKey(String userId) {
        return properties.getPathPrefix() + "/" + userId + "/manifest.json";
    }

    protected String noteKey(String userId, String noteId) {
        return properties.getPathPrefix() + "/" + userId + "/notes/" + noteId + ".json";
    }

    @Override
    public SyncDto.PullResult pullChanges(String userId, String cursor) {
        Manifest manifest = loadManifest(userId);
        long since = parseCursor(cursor);
        SyncDto.PullResult result = new SyncDto.PullResult();
        result.setCursor(String.valueOf(manifest.getRevision()));

        for (Entry entry : manifest.getEntries()) {
            if (entry.getRevision() <= since) continue;
            SyncDto.Change change = new SyncDto.Change();
            change.setNoteId(entry.getNoteId());
            change.setVersion(entry.getVersion());
            change.setUpdatedAt(entry.getUpdatedAt());
            if (entry.isDeleted()) {
                change.setOp("DELETE");
            } else {
                String raw = readText(noteKey(userId, entry.getNoteId()));
                if (raw == null) continue;
                change.setOp("UPSERT");
                change.setNote(parse(raw, SyncDto.NotePayload.class));
            }
            result.getChanges().add(change);
        }
        return result;
    }

    @Override
    public SyncDto.PushResult pushChanges(String userId, List<SyncDto.Change> changes) {
        Manifest manifest = loadManifest(userId);
        int applied = 0;
        for (SyncDto.Change change : changes) {
            if (change == null || change.getNoteId() == null || change.getNoteId().isBlank()) continue;
            String noteId = change.getNoteId();
            boolean deleted = "DELETE".equalsIgnoreCase(change.getOp());
            if (deleted) {
                deleteText(noteKey(userId, noteId));
            } else if (change.getNote() != null) {
                SyncDto.NotePayload note = change.getNote();
                note.setId(noteId);
                note.setUserId(userId);
                writeText(noteKey(userId, noteId), json(note));
            } else {
                continue;
            }

            manifest.setRevision(manifest.getRevision() + 1);
            Entry entry = new Entry();
            entry.setNoteId(noteId);
            entry.setRevision(manifest.getRevision());
            entry.setVersion(change.getVersion() == null ? 1 : change.getVersion());
            entry.setUpdatedAt(change.getUpdatedAt() == null ? Instant.now().toString() : change.getUpdatedAt());
            entry.setDeleted(deleted);
            manifest.getEntries().removeIf(item -> item.getNoteId().equals(noteId));
            manifest.getEntries().add(entry);
            applied += 1;
        }
        if (applied > 0) writeText(manifestKey(userId), json(manifest));

        SyncDto.PushResult result = new SyncDto.PushResult();
        result.setCursor(String.valueOf(manifest.getRevision()));
        result.setApplied(applied);
        return result;
    }

    private Manifest loadManifest(String userId) {
        String raw = readText(manifestKey(userId));
        if (raw == null || raw.isBlank()) return new Manifest();
        return parse(raw, Manifest.class);
    }

    protected String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("同步数据序列化失败", e);
        }
    }

    protected <T> T parse(String raw, Class<T> type) {
        try {
            return objectMapper.readValue(raw, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("同步数据解析失败", e);
        }
    }

    private static long parseCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) return 0L;
        try {
            return Long.parseLong(cursor.trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    @Data
    public static class Manifest {
        private long revision = 0;
        private List<Entry> entries = new ArrayList<>();
    }

    @Data
    public static class Entry {
        private String noteId;
        private long revision;
        private Integer version;
        private String updatedAt;
        private boolean deleted;
    }
}
