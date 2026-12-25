package com.vaultflow.license;

import com.vaultflow.ai.CryptoService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 免费领码：幂等、批次校验与错误码。 */
class FreeLicenseClaimServiceTest {

    private final LicenseClaimMapper claimMapper = mock(LicenseClaimMapper.class);
    private final LicenseKeyMapper keyMapper = mock(LicenseKeyMapper.class);
    private final CryptoService crypto = new CryptoService("test-only-crypto-key-not-a-secret");
    private final FreeLicenseClaimService service =
            new FreeLicenseClaimService(claimMapper, keyMapper, crypto);

    private static LicenseDto.ClaimReq req(String batch, String email) {
        LicenseDto.ClaimReq r = new LicenseDto.ClaimReq();
        r.setBatchCode(batch);
        r.setEmail(email);
        r.setScene("writing");
        r.setPrimaryClient("desktop");
        return r;
    }

    @Test
    void claimIssuesKeyOnceAndIsIdempotent() {
        when(keyMapper.selectCount(any())).thenReturn(0L);
        when(claimMapper.selectOne(any())).thenReturn(null).thenAnswer(inv -> {
            LicenseClaim saved = (LicenseClaim) mockingDetails(claimMapper).getInvocations().stream()
                    .filter(i -> i.getMethod().getName().equals("insert"))
                    .findFirst().orElseThrow().getArgument(0);
            return saved;
        });

        LicenseDto.ClaimResp first = service.claim(req("CLAUDE-TRIAL", "user@example.test"));
        assertFalse(first.isIdempotent());
        assertTrue(first.getKey().startsWith("VF-PRO-"));
        assertEquals("CLAUDE_TRIAL", first.getPlanCode());
        assertEquals(90, first.getDurationDays());
        verify(keyMapper, times(1)).insert(any(LicenseKey.class));
        verify(claimMapper, times(1)).insert(any(LicenseClaim.class));

        LicenseDto.ClaimResp second = service.claim(req("CLAUDE-TRIAL", "user@example.test"));
        assertTrue(second.isIdempotent());
        assertEquals(first.getKey(), second.getKey());
        verify(keyMapper, times(1)).insert(any(LicenseKey.class));
    }

    @Test
    void rejectsInvalidBatchAndEmailWithExplicitCodes() {
        LicenseException batch = assertThrows(LicenseException.class,
                () -> service.claim(req("PAID-PRO", "user@example.test")));
        assertEquals(400, batch.getStatus());
        assertEquals("INVALID_BATCH_CODE", batch.getErrorCode());

        LicenseException email = assertThrows(LicenseException.class,
                () -> service.claim(req("FREE-BASE", "not-an-email")));
        assertEquals("INVALID_EMAIL", email.getErrorCode());

        LicenseDto.ClaimReq longLabel = req("FREE-BASE", "user@example.test");
        longLabel.setScene("x".repeat(64));
        LicenseException label = assertThrows(LicenseException.class, () -> service.claim(longLabel));
        assertEquals("INVALID_SURVEY_FIELD", label.getErrorCode());
    }
}
