package com.vaultflow.publish;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.vaultflow.entity.Note;
import com.vaultflow.mapper.NoteMapper;
import com.vaultflow.moderation.ModerationService;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** 草稿推送与存储（第 14 周）。排版 HTML 由客户端 markdown-core 生成，服务端只做校验与落库。 */
@Service
public class PublishService {

    private static final Set<String> PLATFORMS = Set.of("wechat", "zhihu", "juejin", "csdn");

    private final PublishDraftMapper draftMapper;
    private final NoteMapper noteMapper;
    private final ModerationService moderation;

    public PublishService(PublishDraftMapper draftMapper, NoteMapper noteMapper, ModerationService moderation) {
        this.draftMapper = draftMapper;
        this.noteMapper = noteMapper;
        this.moderation = moderation;
    }

    public PublishDraft save(String userId, String noteId, String platform, String title,
                             String markdown, String html) {
        String p = platform == null ? "" : platform.toLowerCase(Locale.ROOT);
        if (!PLATFORMS.contains(p)) throw new IllegalArgumentException("平台必须为 wechat/zhihu/juejin/csdn");
        if (html == null || html.isBlank()) throw new IllegalArgumentException("排版 HTML 不能为空");
        moderation.require((title == null ? "" : title) + "\n" + (markdown == null ? "" : markdown)
                + "\n" + html.replaceAll("<[^>]+>", " "), "PUBLISH");
        if (noteId != null && !noteId.isBlank()) {
            Note note = noteMapper.selectById(noteId);
            if (note == null || !userId.equals(note.getUserId())) throw new IllegalArgumentException("笔记不存在");
        }
        PublishDraft draft = new PublishDraft();
        draft.setId(UUID.randomUUID().toString());
        draft.setUserId(userId);
        draft.setNoteId(noteId == null || noteId.isBlank() ? null : noteId);
        draft.setPlatform(p);
        draft.setTitle(title == null || title.isBlank() ? "未命名草稿" : title);
        draft.setMarkdown(markdown);
        draft.setHtml(html);
        draft.setStatus("DRAFT");
        draft.setCreatedAt(LocalDateTime.now());
        draftMapper.insert(draft);
        return draft;
    }

    public List<PublishDraft> list(String userId, String platform) {
        LambdaQueryWrapper<PublishDraft> q = new LambdaQueryWrapper<PublishDraft>()
                .eq(PublishDraft::getUserId, userId)
                .orderByDesc(PublishDraft::getCreatedAt);
        if (platform != null && !platform.isBlank()) q.eq(PublishDraft::getPlatform, platform.toLowerCase(Locale.ROOT));
        return draftMapper.selectList(q);
    }

    public void delete(String userId, String id) {
        PublishDraft draft = draftMapper.selectById(id);
        if (draft == null || !userId.equals(draft.getUserId())) throw new IllegalArgumentException("草稿不存在");
        draftMapper.deleteById(id);
    }

    /** 标记已发布（对接第三方插件时由回调调用）。 */
    public PublishDraft markPublished(String userId, String id) {
        PublishDraft draft = draftMapper.selectById(id);
        if (draft == null || !userId.equals(draft.getUserId())) throw new IllegalArgumentException("草稿不存在");
        draft.setStatus("PUBLISHED");
        draftMapper.updateById(draft);
        return draft;
    }
}
