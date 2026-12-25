package com.vaultflow.publish;

import com.vaultflow.moderation.ModerationService;
import com.vaultflow.moderation.ModerationResult;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 多平台发布工作流：排版质量检查 + 各平台后台入口与操作指引 + 内容安全预检。 */
@Service
public class PublishWorkflowService {

    private static final Map<String, Guide> GUIDES = Map.of(
            "wechat", new Guide("微信公众号", "https://mp.weixin.qq.com/cgi-bin/appmsg?t=media/appmsg_edit",
                    "正文 → 粘贴排版 HTML → 设置封面/摘要 → 保存草稿或群发", "标题 ≤ 64 字；图片需上传至公众号素材库"),
            "zhihu", new Guide("知乎", "https://www.zhihu.com/creator/manage/creation/write",
                    "写文章 → 粘贴排版 HTML → 添加话题 → 发布或存草稿", "支持代码块与公式；外链可能被折叠"),
            "juejin", new Guide("掘金", "https://juejin.cn/editor/drafts/new",
                    "新建文章 → 粘贴排版 HTML → 分类/标签 → 发布草稿", "建议 ≥ 300 字；图片建议图床外链"),
            "csdn", new Guide("CSDN", "https://editor.csdn.net/md/",
                    "新建 Markdown/富文本 → 粘贴排版 HTML → 专栏与标签 → 发布", "标题 ≤ 100 字；注意原创声明"));

    private final ModerationService moderation;

    public PublishWorkflowService(ModerationService moderation) {
        this.moderation = moderation;
    }

    public Map<String, Object> workflow() {
        List<Map<String, Object>> guides = new ArrayList<>();
        GUIDES.forEach((key, g) -> guides.add(Map.of(
                "platform", key, "name", g.name, "draftUrl", g.draftUrl,
                "steps", List.of(g.steps.split(" → ")), "limits", g.limits)));
        return Map.of(
                "guides", guides,
                "moderation", Map.of("provider", moderation.provider(), "enabled", moderation.enabled(),
                        "scenes", List.of("AI_PROMPT", "AI_OUTPUT", "COMMENT", "SHARE", "PUBLISH")));
    }

    public List<Map<String, Object>> check(String title, String markdown, String platform) {
        String p = platform == null ? "wechat" : platform.toLowerCase(Locale.ROOT);
        Guide guide = GUIDES.getOrDefault(p, GUIDES.get("wechat"));
        String t = title == null ? "" : title.trim();
        String body = markdown == null ? "" : markdown;
        int chars = body.replaceAll("\\s+", "").length();
        int images = count(body, "![");
        int codeBlocks = count(body, "```") / 2;
        int links = count(body, "](");
        List<Map<String, Object>> checks = new ArrayList<>();

        checks.add(item("title", "标题长度", !t.isEmpty() && t.length() <= (p.equals("wechat") ? 64 : 100),
                t.isEmpty() ? "请填写标题" : t.length() > (p.equals("wechat") ? 64 : 100) ? guide.limits : t.length() + " 字"));
        checks.add(item("length", "正文长度", chars >= 100,
                chars < 100 ? "建议不少于 100 字，当前 " + chars + " 字" : chars + " 字"));
        checks.add(item("images", "图片适配", true,
                images == 0 ? "无图片" : "含 " + images + " 张图片；" + (p.equals("wechat") ? "公众号需重新上传图片素材" : "建议确认图床可访问")));
        checks.add(item("code", "代码块", codeBlocks == 0 || !p.equals("wechat"),
                codeBlocks == 0 ? "无代码块" : "含 " + codeBlocks + " 个代码块；公众号内联样式可能需微调"));
        checks.add(item("links", "外链检查", links == 0 || !p.equals("zhihu"),
                links == 0 ? "无外链" : "含 " + links + " 个外链；知乎可能折叠第三方链接"));
        ModerationResult mod = moderation.check(t + "\n" + body, "PUBLISH");
        checks.add(item("moderation", "内容安全", mod.isPassed(),
                mod.isPassed() ? "通过（" + mod.getProvider() + "）" : mod.getReason()));
        return checks;
    }

    private static Map<String, Object> item(String code, String label, boolean passed, String hint) {
        return Map.of("code", code, "label", label, "passed", passed, "hint", hint);
    }

    private static int count(String text, String token) {
        int n = 0, idx = 0;
        while ((idx = text.indexOf(token, idx)) >= 0) { n++; idx += token.length(); }
        return n;
    }

    private record Guide(String name, String draftUrl, String steps, String limits) {
    }
}
