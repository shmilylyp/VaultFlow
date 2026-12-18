package com.vaultflow.knowledge;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 笔记知识库检索与问答 DTO（第 10 周）。 */
public class KnowledgeDto {

    @Data
    public static class Hit {
        private String noteId;
        private String title;
        /** 命中片段（含关键词上下文） */
        private String excerpt;
        private double score;

        static Hit of(String noteId, String title, String excerpt, double score) {
            Hit hit = new Hit();
            hit.setNoteId(noteId);
            hit.setTitle(title);
            hit.setExcerpt(excerpt);
            hit.setScore(score);
            return hit;
        }
    }

    @Data
    public static class AskReq {
        private String question;
        /** 召回笔记数，默认 5 */
        private Integer topK;
    }

    @Data
    public static class AskResult {
        private String answer;
        private List<Hit> sources = new ArrayList<>();
    }
}
