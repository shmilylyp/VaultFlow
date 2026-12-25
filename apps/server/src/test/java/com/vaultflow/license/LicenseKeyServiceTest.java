package com.vaultflow.license;

import com.vaultflow.entitlement.EntitlementService;
import com.vaultflow.entity.User;
import com.vaultflow.mapper.UserMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 激活：无效 Key 与设备上限返回明确错误码。 */
class LicenseKeyServiceTest {

    private final LicenseKeyMapper keyMapper = mock(LicenseKeyMapper.class);
    private final LicenseDeviceMapper deviceMapper = mock(LicenseDeviceMapper.class);
    private final UserMapper userMapper = mock(UserMapper.class);
    private final LicenseSigningService signing = mock(LicenseSigningService.class);
    private final EntitlementService entitlementService = mock(EntitlementService.class);
    private final LicenseKeyService service = new LicenseKeyService(
            keyMapper, deviceMapper, userMapper, signing, entitlementService, "");

    private static LicenseDto.ActivateReq req(String key, String fingerprint) {
        LicenseDto.ActivateReq r = new LicenseDto.ActivateReq();
        r.setKey(key);
        r.setDeviceFingerprint(fingerprint);
        return r;
    }

    @Test
    void invalidKeyReturnsErrorCode() {
        when(keyMapper.selectOne(any())).thenReturn(null);
        LicenseException ex = assertThrows(LicenseException.class,
                () -> service.activate("u1", req("VF-PRO-AAAA-BBBB-CCCC", "A".repeat(32))));
        assertEquals(400, ex.getStatus());
        assertEquals("INVALID_LICENSE_KEY", ex.getErrorCode());
    }

    @Test
    void deviceLimitReturns403ErrorCode() {
        LicenseKey key = new LicenseKey();
        key.setId("k1");
        key.setPlanType("PRO");
        key.setDurationDays(30);
        key.setQuota(3);
        key.setStatus("UNUSED");
        key.setExpiresAt(LocalDateTime.now().plusDays(30));
        when(keyMapper.selectOne(any())).thenReturn(key);
        when(userMapper.selectById("u1")).thenReturn(new User());
        when(deviceMapper.selectList(any())).thenReturn(List.of(
                device("d1", "1".repeat(32)), device("d2", "2".repeat(32)), device("d3", "3".repeat(32))));

        LicenseException ex = assertThrows(LicenseException.class,
                () -> service.activate("u1", req("VF-PRO-AAAA-BBBB-CCCC", "A".repeat(32))));
        assertEquals(403, ex.getStatus());
        assertEquals("DEVICE_LIMIT_EXCEEDED", ex.getErrorCode());
    }

    private static LicenseDevice device(String id, String fingerprint) {
        LicenseDevice d = new LicenseDevice();
        d.setId(id);
        d.setUserId("u1");
        d.setDeviceFingerprint(fingerprint);
        return d;
    }
}
