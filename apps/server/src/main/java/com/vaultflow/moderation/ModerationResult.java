package com.vaultflow.moderation;

import lombok.Data;

@Data
public class ModerationResult {
    private boolean passed;
    private String provider;
    private String label;
    private String reason;

    public static ModerationResult pass(String provider) {
        ModerationResult r = new ModerationResult();
        r.setPassed(true);
        r.setProvider(provider);
        return r;
    }

    public static ModerationResult block(String provider, String label, String reason) {
        ModerationResult r = new ModerationResult();
        r.setPassed(false);
        r.setProvider(provider);
        r.setLabel(label);
        r.setReason(reason);
        return r;
    }
}
