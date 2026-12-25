package com.vaultflow.account;

import com.vaultflow.sync.SyncConfigService;
import com.vaultflow.upload.UploadService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 账号自助注销与彻底删除（v1.3.0，满足《个人信息保护法》与小程序隐私合规）：
 * 删除云端全部笔记、附件、同步源绑定与凭据、分享/评论、PAT/License 设备绑定、AI 用量与订单记录，
 * 最后删除用户账号本身。操作不可逆，前端须二次确认并校验密码。
 */
@Service
public class AccountDeletionService {

    private static final List<String> USER_TABLES = List.of(
            "t_note", "t_ai_provider_config", "t_share_page", "t_publish_draft",
            "t_notification", "t_agent_config", "t_api_call_log", "t_billing_account",
            "t_sync_config", "t_access_token", "t_license_device", "t_diagnostic_log",
            "t_ai_usage_daily", "t_ai_topup_order", "t_sync_conflict");

    private final JdbcTemplate jdbc;
    private final UploadService uploadService;
    private final SyncConfigService syncConfigService;

    public AccountDeletionService(JdbcTemplate jdbc, UploadService uploadService,
                                  SyncConfigService syncConfigService) {
        this.jdbc = jdbc;
        this.uploadService = uploadService;
        this.syncConfigService = syncConfigService;
    }

    @Transactional
    public Map<String, Object> deleteAccount(String userId) {
        Map<String, Object> deleted = new LinkedHashMap<>();
        // 先解绑全部同步源，注销后不再回写任何远端仓库
        syncConfigService.reset(userId);
        // 删除本人评论，以及本人分享页下的所有访客评论
        int ownComments = jdbc.update("DELETE FROM t_comment WHERE user_id = ?", userId);
        int sharedComments = jdbc.update("DELETE FROM t_comment WHERE share_id IN (SELECT share_id FROM t_share_page WHERE user_id = ?)", userId);
        deleted.put("comments", ownComments + sharedComments);
        // 释放已激活的兑换码绑定，避免个人标识残留
        jdbc.update("UPDATE t_license_key SET activated_by = NULL, status = 'UNUSED', activated_at = NULL, expires_at = NULL WHERE activated_by = ?", userId);
        for (String table : USER_TABLES) {
            deleted.put(table, jdbc.update("DELETE FROM " + table + " WHERE user_id = ?", userId));
        }
        deleted.put("t_user", jdbc.update("DELETE FROM t_user WHERE id = ?", userId));
        // 附件对象存储在事务外清理，失败不影响数据库注销结果
        try {
            uploadService.deleteAllForUser(userId);
            deleted.put("attachments", "cleared");
        } catch (Exception e) {
            deleted.put("attachments", "pending");
        }
        return deleted;
    }
}
