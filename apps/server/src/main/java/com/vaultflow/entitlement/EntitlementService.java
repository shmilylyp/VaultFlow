package com.vaultflow.entitlement;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.vaultflow.entity.User;
import com.vaultflow.license.LicenseKey;
import com.vaultflow.license.LicenseKeyMapper;
import com.vaultflow.mapper.UserMapper;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Set;

/** 统一权益判定：按 planCode（批次）与 expireAt 区分三档免费体验，过期自动降级为 FREE_BASE。 */
@Service
public class EntitlementService {

    public static final String FREE_BASE = "FREE_BASE";
    public static final String CLAUDE_TRIAL = "CLAUDE_TRIAL";
    public static final String FREE_PRO = "FREE_PRO";

    /** 高级 MCP 工具：知识库问答与写操作需 CLAUDE_TRIAL / FREE_PRO / 旧 PRO；基础只读检索免费。 */
    public static final Set<String> ADVANCED_TOOLS = Set.of(
            "knowledge_ask", "create_note", "append_daily_note", "summarize_content");

    private final UserMapper userMapper;
    private final LicenseKeyMapper keyMapper;

    public EntitlementService(UserMapper userMapper, LicenseKeyMapper keyMapper) {
        this.userMapper = userMapper;
        this.keyMapper = keyMapper;
    }

    public Entitlement current(String userId) {
        if (userId == null || userId.isBlank()) return Entitlement.free();
        User user = userMapper.selectById(userId);
        if (user == null) return Entitlement.free();
        return Entitlement.of(user.getPlanType(), user.getExpireAt(), user.getQuota());
    }

    /** 从当前生效兑换码的 batch 推导权益档位；无有效激活时返回 FREE_BASE。 */
    public String planCode(String userId) {
        Entitlement e = current(userId);
        if (!e.isPaid()) return FREE_BASE;
        LicenseKey key = keyMapper.selectOne(new LambdaQueryWrapper<LicenseKey>()
                .eq(LicenseKey::getActivatedBy, userId)
                .eq(LicenseKey::getStatus, "USED")
                .orderByDesc(LicenseKey::getActivatedAt)
                .last("LIMIT 1"));
        if (key == null || key.getBatch() == null) {
            return Entitlement.CLOUD.equals(e.getPlanType()) ? Entitlement.CLOUD : Entitlement.PRO;
        }
        String batch = key.getBatch().trim().toUpperCase(Locale.ROOT);
        if (batch.startsWith("FREE-BASE")) return FREE_BASE;
        if (batch.startsWith("CLAUDE-TRIAL")) return CLAUDE_TRIAL;
        if (batch.startsWith("FREE-PRO")) return FREE_PRO;
        return Entitlement.PRO; // 兼容既有管理员发放的 PRO / CLOUD 兑换码
    }

    public void requirePaid(String userId, String capability) {
        if (!current(userId).isPaid()) {
            throw new EntitlementException("ENTITLEMENT_REQUIRED",
                    capability + " 需要领取免费体验码。请在「权益与许可」输入 License Key 激活，或联系管理员获取兑换码。");
        }
    }

    /** 多源同步适配器切换/配置/诊断按 planCode + expireAt 拦截，仅 FREE_PRO / CLOUD 开放。 */
    public void requireSyncAdapter(String userId, String capability) {
        requirePaid(userId, capability);
        String plan = planCode(userId);
        if (!FREE_PRO.equals(plan) && !Entitlement.CLOUD.equals(plan)) {
            throw new EntitlementException("PLAN_SYNC_REQUIRED",
                    capability + " 需要 FREE_PRO 限时试用或 CLOUD 权益（当前 " + plan + "）。可免费领取体验码，过期自动降级。");
        }
    }

    public void requireAdvancedTool(String userId, String toolName) {
        if (!ADVANCED_TOOLS.contains(toolName)) return;
        requirePaid(userId, "高级 MCP 工具 " + toolName);
        if (FREE_BASE.equals(planCode(userId))) {
            throw new EntitlementException("PLAN_MCP_REQUIRED",
                    "高级 MCP 工具 " + toolName + " 需要 CLAUDE_TRIAL 或 FREE_PRO 免费体验码（当前 FREE_BASE）。");
        }
    }

    /** CLOUD 方案由官方云端统一开通，FREE 用户也可通过 License Key 升级权益。 */
    public boolean isCloud(String userId) {
        return Entitlement.CLOUD.equals(current(userId).getPlanType());
    }
}
