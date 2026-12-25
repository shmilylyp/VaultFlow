package com.vaultflow.ai.metering;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.vaultflow.agent.BillingService;
import com.vaultflow.entitlement.EntitlementService;
import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;

/**
 * AI 资源计量与限额：按用户按日统计 LLM Token、OCR 页数、ASR 语音时长。
 * 免费/Pro/Cloud 按套餐限额；BYOK 轨道不占官方额度，仅做用量统计。
 */
@Service
public class UsageMeterService {

    private final DailyUsageMapper mapper;
    private final BillingService billing;
    private final EntitlementService entitlement;

    @Value("${app.ai.quota.free-daily-tokens:200000}")
    private long freeDailyTokens;
    @Value("${app.ai.quota.pro-daily-tokens:2000000}")
    private long proDailyTokens;
    @Value("${app.ai.quota.free-daily-ocr-pages:20}")
    private int freeDailyOcrPages;
    @Value("${app.ai.quota.pro-daily-ocr-pages:200}")
    private int proDailyOcrPages;
    @Value("${app.ai.quota.free-daily-asr-seconds:300}")
    private int freeDailyAsrSeconds;
    @Value("${app.ai.quota.pro-daily-asr-seconds:3600}")
    private int proDailyAsrSeconds;

    public UsageMeterService(DailyUsageMapper mapper, BillingService billing, EntitlementService entitlement) {
        this.mapper = mapper;
        this.billing = billing;
        this.entitlement = entitlement;
    }

    @Data
    public static class QuotaView {
        private String planType;
        private String billingMode;
        private long dailyTokens;
        private long dailyTokenLimit;
        private long monthlyTokens;
        private long monthlyTokenLimit;
        private int ocrPages;
        private int ocrPageLimit;
        private int asrSeconds;
        private int asrSecondLimit;
        private long packQuotaTotal;
        private long packQuotaUsed;
        private long packQuotaRemaining;
        private boolean exceeded;
    }

    /** 适配器调用前校验：仅 HOSTED 轨道受官方限额约束，超额抛 AiQuotaException。 */
    public void check(String userId, String capability, long estimateTokens, int ocrPages, int asrSeconds) {
        String mode = billing.resolveMode(userId, capability);
        if (!BillingService.MODE_HOSTED.equals(mode)) return;
        QuotaView view = view(userId);
        long tokens = Math.max(0, estimateTokens);
        if (view.getDailyTokens() + tokens > view.getDailyTokenLimit()) {
            throw quota("今日 AI Token 额度已用尽", view);
        }
        if (view.getMonthlyTokens() + tokens > view.getMonthlyTokenLimit()) {
            throw quota("本月 AI Token 额度已用尽", view);
        }
        if (view.getOcrPages() + Math.max(0, ocrPages) > view.getOcrPageLimit()) {
            throw quota("今日 OCR 页数额度已用尽", view);
        }
        if (view.getAsrSeconds() + Math.max(0, asrSeconds) > view.getAsrSecondLimit()) {
            throw quota("今日 ASR 语音时长额度已用尽", view);
        }
        if (view.getPackQuotaRemaining() < tokens) {
            throw quota("官方托管加油包额度已用尽", view);
        }
    }

    private static AiQuotaException quota(String reason, QuotaView view) {
        return new AiQuotaException(reason + "（" + view.getPlanType() + " 套餐）。"
                + "可购买 AI 加油包，或在「AI 模型配置」一键切换回自己的 BYOK Key 继续使用。");
    }

    public void record(String userId, long tokensIn, long tokensOut, int ocrPages, int asrSeconds) {
        if (userId == null || userId.isBlank()) return;
        String date = LocalDate.now().toString();
        String id = userId + ":" + date;
        DailyUsage usage = mapper.selectById(id);
        if (usage == null) {
            usage = new DailyUsage();
            usage.setId(id);
            usage.setUserId(userId);
            usage.setStatDate(date);
            usage.setTokensIn(0L);
            usage.setTokensOut(0L);
            usage.setOcrPages(0);
            usage.setAsrSeconds(0);
            usage.setCallCount(0);
            usage.setUpdatedAt(LocalDateTime.now());
            mapper.insert(usage);
        }
        usage.setTokensIn((usage.getTokensIn() == null ? 0L : usage.getTokensIn()) + Math.max(0, tokensIn));
        usage.setTokensOut((usage.getTokensOut() == null ? 0L : usage.getTokensOut()) + Math.max(0, tokensOut));
        usage.setOcrPages((usage.getOcrPages() == null ? 0 : usage.getOcrPages()) + Math.max(0, ocrPages));
        usage.setAsrSeconds((usage.getAsrSeconds() == null ? 0 : usage.getAsrSeconds()) + Math.max(0, asrSeconds));
        usage.setCallCount((usage.getCallCount() == null ? 0 : usage.getCallCount()) + 1);
        usage.setUpdatedAt(LocalDateTime.now());
        mapper.updateById(usage);
    }

    public QuotaView view(String userId) {
        QuotaView view = new QuotaView();
        boolean paid = entitlement.current(userId).isPaid();
        view.setPlanType(paid ? entitlement.current(userId).getPlanType() : "FREE");
        view.setBillingMode(billing.resolveMode(userId, "LLM"));
        view.setDailyTokenLimit(paid ? proDailyTokens : freeDailyTokens);
        view.setMonthlyTokenLimit(view.getDailyTokenLimit() * 5);
        view.setOcrPageLimit(paid ? proDailyOcrPages : freeDailyOcrPages);
        view.setAsrSecondLimit(paid ? proDailyAsrSeconds : freeDailyAsrSeconds);

        String today = LocalDate.now().toString();
        String month = YearMonth.now().toString();
        DailyUsage todayUsage = mapper.selectById(userId + ":" + today);
        if (todayUsage != null) {
            view.setDailyTokens(nvl(todayUsage.getTokensIn()) + nvl(todayUsage.getTokensOut()));
            view.setOcrPages(nvlInt(todayUsage.getOcrPages()));
            view.setAsrSeconds(nvlInt(todayUsage.getAsrSeconds()));
        } else {
            view.setDailyTokens(0L);
            view.setOcrPages(0);
            view.setAsrSeconds(0);
        }
        List<DailyUsage> monthRows = mapper.selectList(new LambdaQueryWrapper<DailyUsage>()
                .eq(DailyUsage::getUserId, userId)
                .likeRight(DailyUsage::getStatDate, month));
        long monthly = 0L;
        for (DailyUsage row : monthRows) {
            monthly += nvl(row.getTokensIn()) + nvl(row.getTokensOut());
        }
        view.setMonthlyTokens(monthly);

        var account = billing.account(userId);
        long total = account.getQuotaTotal() == null ? 0L : account.getQuotaTotal();
        long used = account.getQuotaUsed() == null ? 0L : account.getQuotaUsed();
        view.setPackQuotaTotal(total);
        view.setPackQuotaUsed(used);
        view.setPackQuotaRemaining(Math.max(0L, total - used));
        view.setExceeded(view.getDailyTokens() >= view.getDailyTokenLimit()
                || view.getMonthlyTokens() >= view.getMonthlyTokenLimit()
                || view.getPackQuotaRemaining() <= 0);
        return view;
    }

    private static long nvl(Long value) { return value == null ? 0L : value; }
    private static int nvlInt(Integer value) { return value == null ? 0 : value; }
}
