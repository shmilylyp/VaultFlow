package com.vaultflow.telemetry;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vaultflow.license.LicenseException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 脱敏遥测：白名单事件放行，敏感字段、自由文本与非法枚举拒绝。 */
class TelemetryServiceTest {

    private final TelemetryEventMapper mapper = mock(TelemetryEventMapper.class);
    private final TelemetryService service = new TelemetryService(new ObjectMapper(), mapper);

    @Test
    void acceptsWhitelistedEvents() {
        String body = """
                {"anonymousId":"0123456789abcdef0123456789abcdef","events":[
                  {"event":"app_start","durationMs":120,"appVersion":"1.3.2","platform":"desktop","planCode":"FREE_BASE"},
                  {"event":"sync_result","durationMs":330,"errorCode":"SYNC_CONFLICT"}]}
                """;
        TelemetryDto.BatchResp resp = service.batch(null, body);
        assertEquals(2, resp.getAccepted());
        assertEquals(90, resp.getRetainedDays());
        verify(mapper, times(2)).insert(any(TelemetryEvent.class));
    }

    @Test
    void rejectsSensitiveAndUnknownFields() {
        LicenseException sensitive = assertThrows(LicenseException.class,
                () -> service.batch(null, "{\"events\":[{\"event\":\"app_start\",\"noteContent\":\"secret note\"}]}"));
        assertEquals("SENSITIVE_FIELD_REJECTED", sensitive.getErrorCode());
        assertEquals(400, sensitive.getStatus());

        LicenseException unknown = assertThrows(LicenseException.class,
                () -> service.batch(null, "{\"events\":[{\"event\":\"app_start\",\"foo\":\"bar\"}]}"));
        assertEquals("UNKNOWN_FIELD_REJECTED", unknown.getErrorCode());
    }

    @Test
    void rejectsInvalidEnumAndOversizedText() {
        LicenseException event = assertThrows(LicenseException.class,
                () -> service.batch(null, "{\"events\":[{\"event\":\"note_read\"}]}"));
        assertEquals("INVALID_TELEMETRY_EVENT", event.getErrorCode());

        LicenseException oversized = assertThrows(LicenseException.class,
                () -> service.batch(null, "{\"events\":[{\"event\":\"app_start\",\"errorCode\":\"" + "A".repeat(64) + "\"}]}"));
        assertEquals("INVALID_TELEMETRY_EVENT", oversized.getErrorCode());
    }
}
