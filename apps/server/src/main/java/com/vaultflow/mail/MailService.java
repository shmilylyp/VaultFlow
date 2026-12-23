package com.vaultflow.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;

/**
 * 邮箱验证码发信服务（借鉴 FormLite formbuilder/mail.js 的精简 SMTP 实现）。
 * 纯 JDK SSL Socket 实现 465 隐式 TLS + AUTH LOGIN，无第三方依赖；
 * 中文主题与正文按 RFC 5322 用 Base64 编码传输。
 */
@Service
public class MailService {

    private static final Logger log = LoggerFactory.getLogger(MailService.class);

    @Value("${app.mail.host:}")
    private String host;
    @Value("${app.mail.port:465}")
    private int port;
    @Value("${app.mail.username:}")
    private String username;
    @Value("${app.mail.password:}")
    private String password;
    @Value("${app.mail.from:}")
    private String from;
    @Value("${app.mail.from-name:VaultFlow}")
    private String fromName;
    @Value("${app.mail.code-ttl-minutes:10}")
    private int codeTtlMinutes;

    /** 是否具备可用的发信渠道。 */
    public boolean ready() {
        return host != null && !host.isBlank() && username != null && !username.isBlank()
                && password != null && !password.isBlank();
    }

    public int getCodeTtlMinutes() {
        return codeTtlMinutes;
    }

    /** 发送登录/注册验证码。 */
    public void sendCode(String to, String code) {
        String subject = "【VaultFlow】邮箱验证码";
        String text = "您的验证码是：" + code + "\n\n"
                + codeTtlMinutes + " 分钟内有效。如非本人操作，请忽略本邮件。\n\n（VaultFlow 墨流）";
        if (!ready()) {
            // 未配置发信渠道时仅在日志输出验证码，方便本地联调；接口层会返回 mail_unavailable
            log.warn("[mail] 未配置 SMTP，调试验证码 {} -> {}", to, code);
            throw new IllegalStateException("邮件渠道未配置");
        }
        String sender = (from == null || from.isBlank()) ? username : from;
        String raw = buildMessage(sender, fromName, to, subject, text);
        try (SSLSocket socket = connect()) {
            socket.setSoTimeout(20000);
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            OutputStream out = socket.getOutputStream();

            require(readReply(reader), 220);
            cmd(out, reader, "EHLO " + localHostName(), 250);
            cmd(out, reader, "AUTH LOGIN", 334);
            cmd(out, reader, base64(username), 334);
            cmd(out, reader, base64(password), 235);
            cmd(out, reader, "MAIL FROM:<" + sender + ">", 250);
            cmd(out, reader, "RCPT TO:<" + to + ">", 250, 251);
            cmd(out, reader, "DATA", 354);
            out.write((raw + (raw.endsWith("\r\n") ? "" : "\r\n") + ".\r\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
            require(readReply(reader), 250);
            cmd(out, reader, "QUIT", 221, 250);
        } catch (Exception e) {
            log.error("[mail] 发送验证码失败 to={}: {}", to, e.getMessage());
            throw new IllegalStateException("验证码邮件发送失败：" + e.getMessage(), e);
        }
    }

    private SSLSocket connect() throws Exception {
        SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
        SSLSocket socket = (SSLSocket) factory.createSocket();
        socket.connect(new InetSocketAddress(host, port), 15000);
        socket.startHandshake();
        return socket;
    }

    private static String localHostName() {
        String name = "";
        try { name = java.net.InetAddress.getLocalHost().getHostName(); } catch (Exception ignored) { /* fallback */ }
        String clean = name.replaceAll("[^a-zA-Z0-9.-]", "");
        return clean.isEmpty() ? "localhost" : clean;
    }

    private static Reply readReply(BufferedReader reader) throws Exception {
        StringBuilder buf = new StringBuilder();
        String line;
        int lastCode = 0;
        while ((line = reader.readLine()) != null) {
            buf.append(line).append('\n');
            if (line.length() > 3 && line.charAt(3) == ' ') {
                lastCode = Integer.parseInt(line.substring(0, 3));
                break;
            }
            if (line.length() >= 3 && Character.isDigit(line.charAt(0))) {
                lastCode = Integer.parseInt(line.substring(0, 3));
            }
        }
        return new Reply(lastCode, buf.toString().trim());
    }

    private static void cmd(OutputStream out, BufferedReader reader, String line, int... expected) throws Exception {
        out.write((line + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
        require(readReply(reader), expected);
    }

    private static void require(Reply reply, int... expected) {
        for (int code : expected) {
            if (reply.code == code) return;
        }
        throw new IllegalStateException("SMTP " + reply.code + ": " + reply.text);
    }

    private static String base64(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    /** RFC 5322 纯文本邮件，UTF-8 Base64 编码，规避中文与点号截断问题。 */
    public static String buildMessage(String from, String fromName, String to, String subject, String text) {
        java.util.function.Function<String, String> enc = s -> "=?UTF-8?B?" + base64(s) + "?=";
        String domain = from.contains("@") ? from.substring(from.indexOf('@') + 1) : "localhost";
        String id = System.currentTimeMillis() + "@" + domain;
        String body = Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8))
                .replaceAll("(.{1,76})", "$1\r\n");
        return String.join("\r\n",
                "From: " + enc.apply(fromName) + " <" + from.trim() + ">",
                "To: <" + to.trim() + ">",
                "Subject: " + enc.apply(subject),
                "Date: " + java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC)
                        .format(java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).replace("GMT", "+0000"),
                "Message-ID: <" + id + ">",
                "MIME-Version: 1.0",
                "Content-Type: text/plain; charset=UTF-8",
                "Content-Transfer-Encoding: base64",
                "X-Mailer: VaultFlow",
                "",
                body);
    }

    private record Reply(int code, String text) {}
}
