package com.workbench.notes.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workbench.notes.dto.NoteDto;
import com.workbench.notes.entity.Note;
import com.workbench.notes.mapper.NoteMapper;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class NoteService {

    private final NoteMapper noteMapper;

    public NoteService(NoteMapper noteMapper) {
        this.noteMapper = noteMapper;
    }

    public Page<Note> list(String userId, int page, int size) {
        return noteMapper.selectPage(new Page<>(page, size),
                new LambdaQueryWrapper<Note>()
                        .eq(Note::getUserId, userId)
                        .eq(Note::getIsDeleted, false)
                        .orderByDesc(Note::getUpdatedAt));
    }

    public Note get(String userId, String id) {
        Note note = noteMapper.selectById(id);
        if (note == null || !note.getUserId().equals(userId) || Boolean.TRUE.equals(note.getIsDeleted())) {
            throw new IllegalArgumentException("笔记不存在");
        }
        return note;
    }

    public Note create(String userId, NoteDto.CreateReq req) {
        Note note = new Note();
        note.setId(UUID.randomUUID().toString());
        note.setUserId(userId);
        note.setTitle(req.getTitle() == null ? "未命名" : req.getTitle());
        note.setContentMd(req.getContentMd());
        note.setFolderId(req.getFolderId());
        note.setTags(req.getTags());
        note.setVersion(1);
        note.setContentHash(sha256(req.getContentMd() == null ? "" : req.getContentMd()));
        note.setIsDeleted(false);
        LocalDateTime now = LocalDateTime.now();
        note.setCreatedAt(now);
        note.setUpdatedAt(now);
        noteMapper.insert(note);
        return note;
    }

    public Note update(String userId, String id, NoteDto.UpdateReq req) {
        Note note = get(userId, id);
        note.setTitle(req.getTitle());
        note.setContentMd(req.getContentMd());
        note.setFolderId(req.getFolderId());
        note.setTags(req.getTags());
        note.setContentHash(sha256(req.getContentMd() == null ? "" : req.getContentMd()));
        note.setVersion((note.getVersion() == null ? 1 : note.getVersion()) + 1);
        note.setUpdatedAt(LocalDateTime.now());
        noteMapper.updateById(note);
        return note;
    }

    public void delete(String userId, String id) {
        Note note = get(userId, id);
        note.setIsDeleted(true);
        note.setUpdatedAt(LocalDateTime.now());
        noteMapper.updateById(note);
    }

    private static String sha256(String input) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
