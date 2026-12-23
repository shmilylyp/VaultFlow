package com.vaultflow.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 邮箱验证码：内存态 6 位数字码 + TTL + 尝试次数限制 + 发送限流（借鉴 formbuilder server.js）。
 * 单机进程内保存，重启即失效；无需额外表或 Redis。
 */
@Service
public class EmailCodeService {

    private static final int MAX_TRIES = 5;
    private static final int COOLDOWN_SECONDS = 60;
    private static final int HOURLY_PER_EMAIL = 5;
    private static final int HOURLY_PER_IP = 10;

    private static final Logger log = LoggerFactory.getLogger(EmailCodeService.class);

    @Value("${app.mail.log-code:false}")
    private boolean logCode;

    private final MailService mailService;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, CodeRecord> codes = new ConcurrentHashMap<>();
    private final Map<String, Deque<Long>> sendHits = new ConcurrentHashMap<>();

    public EmailCodeService(MailService mailService) {
        this.mailService = mailService;
    }

    public boolean isMailEnabled() {
        return mailService.ready();
    }

    /** 发送验证码；未配置邮件渠道时抛出 MailUnavailableException。 */
    public void sendCode(String rawEmail, String clientIp) {
        String email = normalize(rawEmail);
        if (!email.matches("^[^\\s@]{1,64}@[^\\s@]{1,255}\\.[^\\s@]{2,}$")) {
            throw new IllegalArgumentException("邮箱格式不正确");
        }
        if (!mailService.ready()) {
            log.warn("[mail] 未配置 SMTP，调试验证码 {} -> {}", email,
                    String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000)));
            throw new MailUnavailableException("验证码邮件通道暂不可用，请在服务端配置 APP_MAIL_PASSWORD 后重试");
        }
        long now = System.currentTimeMillis();
        if (!allow("email:" + email, now, COOLDOWN_SECONDS * 1000L, 1)) {
            throw new IllegalArgumentException("验证码已发送，请 1 分钟后再试");
        }
        if (!allow("email-h:" + email, now, 3600_000L, HOURLY_PER_EMAIL)) {
            throw new IllegalArgumentException("该邮箱发送次数已达上限，请稍后再试");
        }
        if (clientIp != null && !clientIp.isBlank()
                && !allow("ip:" + clientIp, now, 3600_000L, HOURLY_PER_IP)) {
            throw new IllegalArgumentException("发送过于频繁，请稍后再试");
        }

        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        long exp = now + mailService.getCodeTtlMinutes() * 60_000L;
        codes.put(email, new CodeRecord(code, exp, 0));
        try {
            mailService.sendCode(email, code);
            if (logCode) log.info("[mail] 本地调试验证码 {} -> {}", email, code);
        } catch (RuntimeException e) {
            codes.remove(email);
            throw new IllegalArgumentException("验证码邮件发送失败：" + e.getMessage(), e);
        }
    }

    /** 校验并消费验证码。 */
    public void verify(String rawEmail, String code) {
        String email = normalize(rawEmail);
        CodeRecord rec = codes.get(email);
        if (rec == null || rec.exp() < System.currentTimeMillis()) {
            codes.remove(email);
            throw new IllegalArgumentException("验证码已过期，请重新获取");
        }
        if (rec.tries() >= MAX_TRIES) {
            codes.remove(email);
            throw new IllegalArgumentException("验证码错误次数过多，请重新获取");
        }
        if (code == null || !rec.code().equals(code.trim())) {
            codes.put(email, new CodeRecord(rec.code(), rec.exp(), rec.tries() + 1));
            throw new IllegalArgumentException("验证码不正确");
        }
        codes.remove(email);
    }

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private boolean allow(String key, long now, long windowMs, int limit) {
        synchronized (sendHits) {
            Deque<Long> hits = sendHits.computeIfAbsent(key, k -> new ArrayDeque<>());
            while (!hits.isEmpty() && now - hits.peekFirst() > windowMs) hits.pollFirst();
            if (hits.size() >= limit) return false;
            hits.addLast(now);
            return true;
        }
    }

    private record CodeRecord(String code, long exp, int tries) {}

    /** 邮件渠道未配置，供异常处理器返回明确提示。 */
    public static class MailUnavailableException extends RuntimeException {
        public MailUnavailableException(String message) { super(message); }
    }
}
