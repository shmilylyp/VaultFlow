package com.vaultflow.account;

import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** 隐私政策与用户协议公开页（小程序审核与官网必备入口）。 */
@RestController
public class LegalController {

    @GetMapping(value = {"/legal/privacy", "/legal/privacy.html"}, produces = MediaType.TEXT_HTML_VALUE + ";charset=UTF-8")
    public String privacy() throws Exception {
        return render("legal/privacy.md", "VaultFlow 隐私政策");
    }

    @GetMapping(value = {"/legal/terms", "/legal/terms.html"}, produces = MediaType.TEXT_HTML_VALUE + ";charset=UTF-8")
    public String terms() throws Exception {
        return render("legal/terms.md", "VaultFlow 用户服务协议");
    }

    private String render(String resource, String title) throws Exception {
        String markdown;
        try (InputStream in = new ClassPathResource(resource).getInputStream()) {
            markdown = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        StringBuilder body = new StringBuilder();
        for (String line : markdown.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            String escaped = escape(trimmed)
                    .replace("**", "§B§");
            escaped = escaped.replaceAll("§B§(.+?)§B§", "<strong>$1</strong>");
            if (trimmed.startsWith("# ")) body.append("<h1>").append(escaped.substring(2)).append("</h1>");
            else if (trimmed.startsWith("## ")) body.append("<h2>").append(escaped.substring(3)).append("</h2>");
            else if (trimmed.startsWith("- ")) body.append("<p class=\"li\">• ").append(escaped.substring(2)).append("</p>");
            else body.append("<p>").append(escaped).append("</p>");
        }
        return "<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<title>" + title + "</title>"
                + "<style>body{font-family:-apple-system,'PingFang SC','Microsoft YaHei',sans-serif;max-width:760px;"
                + "margin:0 auto;padding:32px 20px;color:#1e3a46;line-height:1.8;background:#f1f9fd}"
                + "h1{font-size:26px;color:#2b90a3}h2{font-size:18px;margin-top:28px;color:#2b90a3;"
                + "border-bottom:1px solid #d6ecf4;padding-bottom:6px}p{margin:10px 0}.li{padding-left:14px}"
                + "a{color:#2b90a3}</style></head><body>" + body + "</body></html>";
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
