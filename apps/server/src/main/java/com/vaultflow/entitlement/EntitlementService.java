package com.vaultflow.entitlement;

import com.vaultflow.entity.User;
import com.vaultflow.mapper.UserMapper;
import org.springframework.stereotype.Service;

import java.util.Set;

/** 统一权益判定：关键能力只对 PRO / CLOUD 且未过期的用户开放。 */
@Service
public class EntitlementService {

    /** 高级 MCP 工具：知识库问答与写操作需 Pro；基础只读检索免费。 */
    public static final Set<String> ADVANCED_TOOLS = Set.of(
            "knowledge_ask", "create_note", "append_daily_note", "summarize_content");

    private final UserMapper userMapper;

    public EntitlementService(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    public Entitlement current(String userId) {
        if (userId == null || userId.isBlank()) return Entitlement.free();
        User user = userMapper.selectById(userId);
        if (user == null) return Entitlement.free();
        return Entitlement.of(user.getPlanType(), user.getExpireAt(), user.getQuota());
    }

    public void requirePaid(String userId, String capability) {
        Entitlement e = current(userId);
        if (!e.isPaid()) {
            throw new EntitlementException(capability + " 需要 Pro 权益。请在「权益与许可」输入 License Key 激活，或联系管理员获取兑换码。");
        }
    }

    public void requireAdvancedTool(String userId, String toolName) {
        if (!ADVANCED_TOOLS.contains(toolName)) return;
        requirePaid(userId, "高级 MCP 工具 " + toolName);
    }

    /** CLOUD 方案由官方云端统一开通，FREE 用户也可通过 License Key 升级 PRO。 */
    public boolean isCloud(String userId) {
        return Entitlement.CLOUD.equals(current(userId).getPlanType());
    }
}
