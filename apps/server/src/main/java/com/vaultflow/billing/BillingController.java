package com.vaultflow.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaultflow.ai.metering.UsageMeterService;
import com.vaultflow.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** AI 额度计量、加油包下单与支付回调入口。 */
@RestController
@RequestMapping("/api/billing")
public class BillingController {

    private final UsageMeterService meter;
    private final PaymentService payment;
    private final ObjectMapper mapper;

    public BillingController(UsageMeterService meter, PaymentService payment, ObjectMapper mapper) {
        this.meter = meter;
        this.payment = payment;
        this.mapper = mapper;
    }

    @GetMapping("/quota")
    public ApiResponse<UsageMeterService.QuotaView> quota(@AuthenticationPrincipal String userId) {
        return ApiResponse.ok(meter.view(userId));
    }

    @GetMapping("/packs")
    public ApiResponse<List<TopupPack.Pack>> packs() {
        return ApiResponse.ok(TopupPack.all());
    }

    @GetMapping("/orders")
    public ApiResponse<List<PaymentService.OrderView>> orders(@AuthenticationPrincipal String userId) {
        return ApiResponse.ok(payment.list(userId));
    }

    @PostMapping("/orders")
    public ApiResponse<PaymentService.OrderView> create(@AuthenticationPrincipal String userId,
                                                       @Valid @RequestBody PaymentService.CreateReq req) {
        return ApiResponse.ok(payment.create(userId, req));
    }

    /** 第三方支付 / 聚合支付统一回调：HMAC-SHA256 验签（X-VaultFlow-Signature），幂等发货。 */
    @PostMapping("/webhook/{provider}")
    public ApiResponse<PaymentService.OrderView> webhook(@PathVariable String provider,
                                                         @RequestBody(required = false) String rawBody,
                                                         @RequestHeader(value = "X-VaultFlow-Signature", required = false) String signature) {
        PaymentService.WebhookReq req;
        try {
            req = rawBody == null || rawBody.isBlank()
                    ? new PaymentService.WebhookReq() : mapper.readValue(rawBody, PaymentService.WebhookReq.class);
        } catch (Exception e) {
            throw new IllegalArgumentException("支付回调 JSON 解析失败");
        }
        return ApiResponse.ok(payment.webhook(provider, rawBody, signature, req));
    }

    /** 本地 MOCK 渠道一键模拟支付成功，便于端到端验证发货闭环。 */
    @GetMapping("/webhook/MOCK")
    public ApiResponse<PaymentService.OrderView> mockPaid(@RequestParam String orderId) {
        PaymentService.WebhookReq req = new PaymentService.WebhookReq();
        req.setOrderId(orderId);
        req.setStatus("PAID");
        req.setExternalId("mock-" + orderId);
        return ApiResponse.ok(payment.webhook("MOCK", "", null, req));
    }
}
