package com.vaultflow.share;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.vaultflow.entity.Note;
import com.vaultflow.mapper.NoteMapper;
import com.vaultflow.moderation.ModerationService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** 公开分享（第 13 周）：只读/密码保护链接、过期校验。 */
@Service
public class ShareService {

    public static final String TYPE_PUBLIC = "PUBLIC";
    public static final String TYPE_PASSWORD = "PASSWORD";

    private final SharePageMapper shareMapper;
    private final NoteMapper noteMapper;
    private final PasswordEncoder passwordEncoder;
    private final ModerationService moderation;

    public ShareService(SharePageMapper shareMapper, NoteMapper noteMapper, PasswordEncoder passwordEncoder,
                        ModerationService moderation) {
        this.shareMapper = shareMapper;
        this.noteMapper = noteMapper;
        this.passwordEncoder = passwordEncoder;
        this.moderation = moderation;
    }

    public SharePage create(String userId, String noteId, String accessType, String password, Integer expireDays) {
        Note note = noteMapper.selectById(noteId);
        if (note == null || !userId.equals(note.getUserId()) || Boolean.TRUE.equals(note.getIsDeleted())) {
            throw new IllegalArgumentException("笔记不存在或无权分享");
        }
        moderation.require((note.getTitle() == null ? "" : note.getTitle()) + "\n" + (note.getContentMd() == null ? "" : note.getContentMd()), "SHARE");
        String type = accessType == null || accessType.isBlank() ? TYPE_PUBLIC : accessType.toUpperCase(java.util.Locale.ROOT);
        if (!TYPE_PUBLIC.equals(type) && !TYPE_PASSWORD.equals(type)) {
            throw new IllegalArgumentException("访问类型必须为 PUBLIC / PASSWORD");
        }
        if (TYPE_PASSWORD.equals(type) && (password == null || password.isBlank())) {
            throw new IllegalArgumentException("密码保护分享必须提供密码");
        }
        SharePage page = new SharePage();
        page.setShareId(UUID.randomUUID().toString().replace("-", ""));
        page.setUserId(userId);
        page.setNoteId(noteId);
        page.setAccessType(type);
        page.setPasswordHash(TYPE_PASSWORD.equals(type) ? passwordEncoder.encode(password) : null);
        if (expireDays != null && expireDays > 0) {
            page.setExpireAt(LocalDateTime.now().plusDays(expireDays));
        }
        page.setCreatedAt(LocalDateTime.now());
        shareMapper.insert(page);
        return page;
    }

    public List<SharePage> list(String userId) {
        return shareMapper.selectList(new LambdaQueryWrapper<SharePage>()
                .eq(SharePage::getUserId, userId)
                .orderByDesc(SharePage::getCreatedAt));
    }

    public void revoke(String userId, String shareId) {
        SharePage page = shareMapper.selectById(shareId);
        if (page == null || !userId.equals(page.getUserId())) {
            throw new IllegalArgumentException("分享不存在");
        }
        shareMapper.deleteById(shareId);
    }

    /** 校验分享并拿到只读笔记；密码错误抛异常。 */
    public Note view(String shareId, String password) {
        SharePage page = shareMapper.selectById(shareId);
        if (page == null) throw new IllegalArgumentException("分享链接不存在或已撤销");
        if (page.getExpireAt() != null && page.getExpireAt().isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException("分享链接已过期");
        }
        if (TYPE_PASSWORD.equals(page.getAccessType())) {
            if (password == null || !passwordEncoder.matches(password, page.getPasswordHash())) {
                throw new IllegalArgumentException("访问密码错误");
            }
        }
        Note note = noteMapper.selectById(page.getNoteId());
        if (note == null || Boolean.TRUE.equals(note.getIsDeleted())) {
            throw new IllegalArgumentException("分享的笔记已不存在");
        }
        return note;
    }

    public SharePage get(String shareId) {
        SharePage page = shareMapper.selectById(shareId);
        if (page == null) throw new IllegalArgumentException("分享不存在");
        return page;
    }
}
