package com.vaultflow.agent;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.vaultflow.ai.AiProviderConfig;
import com.vaultflow.ai.AiProviderMapper;
import com.vaultflow.ai.metering.AiQuotaException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 双轨计费框架（第 12 周）。
 * - BYOK：用户自带 Key，调用不扣官方额度。
 * - HOSTED：官方托管模型，按估算 tokens 从额度扣减；额度由环境变量注入的套餐初始化。
 * 决策模式 AUTO：该用户配置了对应能力的 BYOK 提供者则用 BYOK，否则用 HOSTED。
 */
@Service
public class BillingService {

    public static final String MODE_BYOK = "BYOK";
    public static final String MODE_HOSTED = "HOSTED";
    public static final String MODE_AUTO = "AUTO";

    private final BillingAccountMapper accountMapper;
    private final AiProviderMapper providerMapper;

    @Value("${app.billing.hosted-enabled:false}")
    private boolean hostedEnabled;
    @Value("${app.billing.default-quota:1000000}")
    private long defaultQuota;

    public BillingService(BillingAccountMapper accountMapper, AiProviderMapper providerMapper) {
        this.accountMapper = accountMapper;
        this.providerMapper = providerMapper;
    }

    /** 获取或初始化账户。 */
    public BillingAccount account(String userId) {
        BillingAccount account = accountMapper.selectById(userId);
        if (account == null) {
            account = new BillingAccount();
            account.setUserId(userId);
            account.setMode(MODE_AUTO);
            account.setQuotaUsed(0L);
            account.setQuotaTotal(defaultQuota);
            accountMapper.insert(account);
        }
        return account;
    }

    /** 解析某能力的实际计费轨道。 */
    public String resolveMode(String userId, String capability) {
        BillingAccount account = account(userId);
        String mode = account.getMode() == null ? MODE_AUTO : account.getMode().toUpperCase(java.util.Locale.ROOT);
        if (MODE_AUTO.equals(mode)) {
            boolean hasByok = providerMapper.selectCount(new LambdaQueryWrapper<AiProviderConfig>()
                    .eq(AiProviderConfig::getUserId, userId)
                    .eq(AiProviderConfig::getCapability, capability)) > 0;
            return hasByok ? MODE_BYOK : MODE_HOSTED;
        }
        return mode;
    }

    /** 显式设置计费模式：AUTO / BYOK / HOSTED。 */
    public BillingAccount setMode(String userId, String mode) {
        String m = mode == null ? MODE_AUTO : mode.toUpperCase(java.util.Locale.ROOT);
        if (!(MODE_AUTO.equals(m) || MODE_BYOK.equals(m) || MODE_HOSTED.equals(m))) {
            throw new IllegalArgumentException("计费模式必须为 AUTO / BYOK / HOSTED");
        }
        BillingAccount account = account(userId);
        account.setMode(m);
        account.setUpdatedAt(LocalDateTime.now());
        accountMapper.updateById(account);
        return account;
    }

    /** 按量扣减额度（仅 HOSTED）。返回是否实际扣减。 */
    public boolean consume(String userId, String capability, long tokens) {
        if (!MODE_HOSTED.equals(resolveMode(userId, capability))) return false;
        BillingAccount account = account(userId);
        long used = account.getQuotaUsed() == null ? 0L : account.getQuotaUsed();
        long total = account.getQuotaTotal() == null ? 0L : account.getQuotaTotal();
        if (used + Math.max(0, tokens) > total) {
            throw new AiQuotaException("官方托管加油包额度已用尽（" + used + " / " + total + " tokens）。"
                    + "可购买 AI 加油包，或在「AI 模型配置」一键切换回自己的 BYOK Key 继续使用。");
        }
        account.setQuotaUsed(used + Math.max(0, tokens));
        account.setUpdatedAt(LocalDateTime.now());
        accountMapper.updateById(account);
        return true;
    }

    /** 充值/调整总额度（管理员或套餐开通时调用）。 */
    public BillingAccount setQuota(String userId, long total) {
        BillingAccount account = account(userId);
        account.setQuotaTotal(Math.max(0, total));
        account.setUpdatedAt(LocalDateTime.now());
        accountMapper.updateById(account);
        return account;
    }

    public boolean isHostedEnabled() {
        return hostedEnabled;
    }

    /** 粗略 token 估算：中文按 1 字≈1.5 token，英文按 4 字符≈1 token。 */
    public static long estimateTokens(String text) {
        if (text == null || text.isEmpty()) return 0;
        int cjk = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x4E00 && c <= 0x9FFF) cjk++;
        }
        return (long) Math.ceil(cjk * 1.5 + (text.length() - cjk) / 4.0);
    }
}
