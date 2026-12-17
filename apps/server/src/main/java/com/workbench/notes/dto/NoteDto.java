package com.workbench.notes.dto;

import lombok.Data;

public class NoteDto {
    @Data
    public static class CreateReq {
        private String title;
        private String contentMd;
        private String folderId;
        private String tags;
    }

    @Data
    public static class UpdateReq {
        private String title;
        private String contentMd;
        private String folderId;
        private String tags;
        private Integer version;
    }
}
