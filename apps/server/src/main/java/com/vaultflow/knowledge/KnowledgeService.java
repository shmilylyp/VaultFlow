package com.vaultflow.knowledge;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.vaultflow.ai.AiService;
import com.vaultflow.entity.Note;
import com.vaultflow.mapper.NoteMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 个人笔记库检索与 Q&A（第 10 周）。
 * 检索：DB 关键词粗筛 + 词频/标题加权的轻量向量式重排，不引入外部向量库依赖。
 * 问答：把 top-k 片段编号注入 prompt，要求 AI 在答案末尾以 [编号] 标注来源，并结构化为 sources 返回。
 */
@Service
public class KnowledgeService {

    private static final int DEFAULT_TOP_K = 5;
    private static final int MAX_CANDIDATES = 100;

    private final NoteMapper noteMapper;
    private final AiService aiService;

    public KnowledgeService(NoteMapper noteMapper, AiService aiService) {
        this.noteMapper = noteMapper;
        this.aiService = aiService;
    }

    /** 全文检索：按空格分词，DB 粗筛后打分排序，返回带上下文片段的命中项。 */
    public List<KnowledgeDto.Hit> search(String userId, String query, Integer topK) {
        List<String> terms = tokenize(query);
        if (terms.isEmpty()) return List.of();
        int limit = topK == null || topK <= 0 ? DEFAULT_TOP_K : Math.min(topK, 20);

        LambdaQueryWrapper<Note> wrapper = new LambdaQueryWrapper<Note>()
                .eq(Note::getUserId, userId)
                .eq(Note::getIsDeleted, false);
        // 用第一个关键词做 LIKE 粗筛，避免全表载入；其余词在内存打分
        wrapper.and(w -> {
            boolean first = true;
            for (String term : terms) {
                if (!first) w.or();
                w.like(Note::getTitle, term).or().like(Note::getContentMd, term);
                first = false;
            }
        });
        wrapper.last("LIMIT " + MAX_CANDIDATES);

        List<KnowledgeDto.Hit> hits = new ArrayList<>();
        for (Note note : noteMapper.selectList(wrapper)) {
            String title = nullToEmpty(note.getTitle());
            String content = nullToEmpty(note.getContentMd());
            String tags = nullToEmpty(note.getTags());
            double score = score(title, content, tags, terms);
            if (score <= 0) continue;
            hits.add(KnowledgeDto.Hit.of(note.getId(), title, excerpt(content, terms), score));
        }
        hits.sort(Comparator.comparingDouble(KnowledgeDto.Hit::getScore).reversed());
        return hits.size() > limit ? new ArrayList<>(hits.subList(0, limit)) : hits;
    }

    /** 基于个人笔记库问答，返回答案与来源引用。 */
    public KnowledgeDto.AskResult ask(String userId, String question, Integer topK) {
        if (question == null || question.isBlank()) throw new IllegalArgumentException("问题不能为空");
        KnowledgeDto.AskResult result = new KnowledgeDto.AskResult();
        List<KnowledgeDto.Hit> hits = search(userId, question, topK);
        result.setSources(hits);
        if (hits.isEmpty()) {
            result.setAnswer("未在笔记库中找到相关内容，请先记录相关笔记或换个问法。");
            return result;
        }

        StringBuilder context = new StringBuilder();
        for (int i = 0; i < hits.size(); i++) {
            KnowledgeDto.Hit hit = hits.get(i);
            context.append('[').append(i + 1).append("] ").append(hit.getTitle()).append('\n')
                    .append(hit.getExcerpt()).append("\n\n");
        }
        String prompt = "以下是从我的笔记库中检索到的片段：\n\n" + context
                + "请只依据这些片段回答问题。若引用了某条片段，在对应句子末尾标注 [编号]。"
                + "若片段不足以回答，明确说明。\n\n问题：" + question;
        result.setAnswer(aiService.chat(prompt, userId));
        return result;
    }

    /** 词频 + 标题/标签加权打分（轻量向量相似度的近似）。 */
    private static double score(String title, String content, String tags, List<String> terms) {
        String titleLower = title.toLowerCase(Locale.ROOT);
        String contentLower = content.toLowerCase(Locale.ROOT);
        String tagsLower = tags.toLowerCase(Locale.ROOT);
        double score = 0;
        for (String term : terms) {
            int titleHits = countOccurrences(titleLower, term);
            int contentHits = countOccurrences(contentLower, term);
            int tagHits = countOccurrences(tagsLower, term);
            if (titleHits + contentHits + tagHits == 0) return 0;
            score += titleHits * 3.0 + tagHits * 2.0 + Math.min(contentHits, 10) * 1.0;
        }
        return score;
    }

    /** 抽取包含关键词的上下文片段（约 200 字）。 */
    private static String excerpt(String content, List<String> terms) {
        String lower = content.toLowerCase(Locale.ROOT);
        int pos = -1;
        for (String term : terms) {
            int found = lower.indexOf(term);
            if (found >= 0 && (pos < 0 || found < pos)) pos = found;
        }
        if (pos < 0) return content.length() > 200 ? content.substring(0, 200) + "…" : content;
        int start = Math.max(0, pos - 60);
        int end = Math.min(content.length(), pos + 140);
        return (start > 0 ? "…" : "") + content.substring(start, end) + (end < content.length() ? "…" : "");
    }

    private static List<String> tokenize(String query) {
        if (query == null || query.isBlank()) return List.of();
        List<String> terms = new ArrayList<>();
        for (String part : query.trim().split("\\s+")) {
            String term = part.replaceAll("[^\\p{L}\\p{N}]", "").toLowerCase(Locale.ROOT);
            if (!term.isBlank()) terms.add(term);
        }
        return terms;
    }

    private static int countOccurrences(String haystack, String needle) {
        int count = 0;
        int from = 0;
        while ((from = haystack.indexOf(needle, from)) >= 0) {
            count++;
            from += needle.length();
        }
        return count;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
