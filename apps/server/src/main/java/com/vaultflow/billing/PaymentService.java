package com.vaultflow.billing;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.vaultflow.agent.BillingService;
import com.vaultflow.entity.User;
import com.vaultflow.license.LicenseKey;
import com.vaultflow.license.LicenseKeyMapper;
import com.vaultflow.mapper.UserMapper;
import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 支付闭环：下单 → 第三方支付/聚合支付 → 回调验签 → 幂等发货（自动补额度 / 升级权益 / 生成兑换码）。
 * 真实商户需配置 APP_PAYMENT_WEBHOOK_SECRET 与 APP_PAYMENT_CHECKOUT_URL；MOCK 用于本地端到端演示。
 */
@Service
public class PaymentService {

    private static final Set<String> PROVIDERS = Set.of("MOCK", "WECHAT", "ALIPAY", "LEMON_SQUEEZY", "STRIPE");
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final TopupOrderMapper orderMapper;
    private final BillingService billing;
    private final UserMapper userMapper;
    private final LicenseKeyMapper keyMapper;

    @Value("${app.payment.webhook-secret:}")
    private String webhookSecret;
    @Value("${app.payment.checkout-url:}")
    private String checkoutUrl;

    public PaymentService(TopupOrderMapper orderMapper, BillingService billing,
                          UserMapper userMapper, LicenseKeyMapper keyMapper) {
        this.orderMapper = orderMapper;
        this.billing = billing;
        this.userMapper = userMapper;
        this.keyMapper = keyMapper;
    }

    @Data
    public static class OrderView {
        private String id;
        private String userId;
        private String provider;
        private String packCode;
        private String packName;
        private long amountCents;
        private long quotaTokens;
        private String status;
        private String payUrl;
        private String externalId;
        private LocalDateTime paidAt;
        private LocalDateTime createdAt;

        static OrderView of(TopupOrder o, String payUrl) {
            OrderView v = new OrderView();
            v.setId(o.getId());
            v.setUserId(o.getUserId());
            v.setProvider(o.getProvider());
            v.setPackCode(o.getPackCode());
            TopupPack.Pack pack = TopupPack.get(o.getPackCode());
            v.setPackName(pack == null ? o.getPackCode() : pack.name());
            v.setAmountCents(o.getAmountCents() == null ? 0L : o.getAmountCents());
            v.setQuotaTokens(o.getQuotaTokens() == null ? 0L : o.getQuotaTokens());
            v.setStatus(o.getStatus());
            v.setPayUrl(payUrl);
            v.setExternalId(o.getExternalId());
            v.setPaidAt(o.getPaidAt());
            v.setCreatedAt(o.getCreatedAt());
            return v;
        }
    }

    @Data
    public static class CreateReq {
        private String provider;
        private String packCode;
    }

    @Data
    public static class WebhookReq {
        private String orderId;
        private String externalId;
        private String status;
        private long amountCents;
    }

    public List<OrderView> list(String userId) {
        return orderMapper.selectList(new LambdaQueryWrapper<TopupOrder>()
                        .eq(TopupOrder::getUserId, userId)
                        .orderByDesc(TopupOrder::getCreatedAt)
                        .last("LIMIT 50"))
                .stream().map(o -> OrderView.of(o, payUrl(o))).toList();
    }

    @Transactional
    public OrderView create(String userId, CreateReq req) {
        String provider = req == null || req.getProvider() == null || req.getProvider().isBlank()
                ? "MOCK" : req.getProvider().trim().toUpperCase(Locale.ROOT);
        if (!PROVIDERS.contains(provider)) throw new IllegalArgumentException("不支持的支付渠道: " + provider);
        TopupPack.Pack pack = TopupPack.get(req == null ? null : req.getPackCode());
        if (pack == null) throw new IllegalArgumentException("加油包不存在");

        TopupOrder order = new TopupOrder();
        order.setId(UUID.randomUUID().toString());
        order.setUserId(userId);
        order.setProvider(provider);
        order.setPackCode(pack.code());
        order.setAmountCents(pack.amountCents());
        order.setQuotaTokens(pack.quotaTokens());
        order.setStatus("PENDING");
        order.setCreatedAt(LocalDateTime.now());
        orderMapper.insert(order);
        return OrderView.of(order, payUrl(order));
    }

    /** 支付回调统一入口：验签 → 状态幂等 → 自动发货。 */
    @Transactional
    public OrderView webhook(String provider, String rawBody, String signature, WebhookReq req) {
        String normalized = provider == null ? "MOCK" : provider.trim().toUpperCase(Locale.ROOT);
        if (!PROVIDERS.contains(normalized)) throw new IllegalArgumentException("不支持的支付渠道: " + normalized);
        verifySignature(rawBody, signature, normalized);
        if (req == null || req.getOrderId() == null || req.getOrderId().isBlank()) {
            throw new IllegalArgumentException("缺少 orderId");
        }
        TopupOrder order = orderMapper.selectById(req.getOrderId());
        if (order == null) throw new IllegalArgumentException("订单不存在");
        if (!normalized.equals(order.getProvider())) throw new IllegalArgumentException("支付渠道与订单不一致");
        if (req.getAmountCents() > 0 && req.getAmountCents() != order.getAmountCents()) {
            throw new IllegalArgumentException("支付金额与订单不一致");
        }
        if ("PAID".equals(order.getStatus())) return OrderView.of(order, payUrl(order));
        if (req.getStatus() != null && !"PAID".equalsIgnoreCase(req.getStatus())
                && !"SUCCESS".equalsIgnoreCase(req.getStatus()) && !"COMPLETED".equalsIgnoreCase(req.getStatus())) {
            return OrderView.of(order, payUrl(order));
        }

        TopupPack.Pack pack = TopupPack.get(order.getPackCode());
        if (pack == null) throw new IllegalArgumentException("订单加油包已失效");
        var account = billing.account(order.getUserId());
        billing.setQuota(order.getUserId(), (account.getQuotaTotal() == null ? 0L : account.getQuotaTotal())
                + Math.max(0, pack.quotaTokens()));
        if (pack.plan() != null && !pack.plan().isBlank()) {
            upgradePlan(order.getUserId(), pack.plan(), pack.durationDays());
            issueRedeemCode(order.getUserId(), order.getId(), pack.plan(), pack.durationDays());
        }
        order.setStatus("PAID");
        order.setPaidAt(LocalDateTime.now());
        if (req.getExternalId() != null && !req.getExternalId().isBlank()) order.setExternalId(req.getExternalId());
        orderMapper.updateById(order);
        return OrderView.of(order, payUrl(order));
    }

    private void upgradePlan(String userId, String plan, int days) {
        User user = userMapper.selectById(userId);
        if (user == null) throw new IllegalArgumentException("用户不存在");
        LocalDateTime base = user.getExpireAt() != null && user.getExpireAt().isAfter(LocalDateTime.now())
                ? user.getExpireAt() : LocalDateTime.now();
        user.setPlanType(plan);
        user.setPlan(plan);
        user.setExpireAt(base.plusDays(days));
        userMapper.updateById(user);
    }

    /** 订阅支付成功后生成一张可转赠的兑换码，完成「支付 → 发码」闭环。 */
    private void issueRedeemCode(String userId, String batch, String plan, int days) {
        String code;
        LicenseKey entity;
        do {
            code = "VF-" + plan + "-" + segment() + "-" + segment() + "-" + segment();
            entity = new LicenseKey();
            entity.setId(UUID.randomUUID().toString());
            entity.setCodeHash(sha256(code));
            entity.setCodeHint(code.substring(0, 8) + "****");
            entity.setPlanType(plan);
            entity.setDurationDays(days);
            entity.setQuota(3);
            entity.setBatch(batch.length() > 64 ? batch.substring(0, 64) : batch);
            entity.setStatus("UNUSED");
            entity.setCreatedAt(LocalDateTime.now());
        } while (keyMapper.selectCount(new LambdaQueryWrapper<LicenseKey>()
                .eq(LicenseKey::getCodeHash, entity.getCodeHash())) > 0);
        keyMapper.insert(entity);
    }

    private void verifySignature(String rawBody, String signature, String provider) {
        if (webhookSecret == null || webhookSecret.isBlank()) {
            if ("MOCK".equals(provider)) return;
            throw new IllegalStateException("未配置 APP_PAYMENT_WEBHOOK_SECRET，无法校验真实支付回调");
        }
        if (signature == null || signature.isBlank()) throw new IllegalArgumentException("支付回调缺少签名");
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String expected = HexFormat.of().formatHex(mac.doFinal(rawBody == null ? new byte[0] : rawBody.getBytes(StandardCharsets.UTF_8)));
            if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                    signature.trim().getBytes(StandardCharsets.UTF_8))) {
                throw new IllegalArgumentException("支付回调签名校验失败");
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("支付回调验签异常", e);
        }
    }

    private String payUrl(TopupOrder order) {
        if ("MOCK".equals(order.getProvider())) {
            return "/api/billing/webhook/MOCK?orderId=" + order.getId() + "&simulate=1";
        }
        if (checkoutUrl == null || checkoutUrl.isBlank()) return "";
        return checkoutUrl.replace("{orderId}", order.getId())
                .replace("{provider}", order.getProvider().toLowerCase(Locale.ROOT))
                .replace("{amountCents}", String.valueOf(order.getAmountCents()));
    }

    private static String segment() {
        StringBuilder sb = new StringBuilder(4);
        for (int i = 0; i < 4; i++) sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
