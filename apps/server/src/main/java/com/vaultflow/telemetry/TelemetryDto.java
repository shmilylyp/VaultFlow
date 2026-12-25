package com.vaultflow.telemetry;

import lombok.Data;

import java.util.List;

public class TelemetryDto {

    @Data
    public static class BatchReq {
        private String anonymousId;
        private List<Event> events;
    }

    @Data
    public static class Event {
        private String event;
        private Integer durationMs;
        private String errorCode;
        private String appVersion;
        private String platform;
        private String planCode;
    }

    @Data
    public static class BatchResp {
        private int accepted;
        private int retainedDays = 90;
    }
}
