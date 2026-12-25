package com.vaultflow.moderation;

/** 内容安全审核未通过（HTTP 451 Unavailable For Legal Reasons）。 */
public class ContentModerationException extends RuntimeException {

    private final String provider;
    private final String label;

    public ContentModerationException(String message, String provider, String label) {
        super(message);
        this.provider = provider;
        this.label = label;
    }

    public String getProvider() {
        return provider;
    }

    public String getLabel() {
        return label;
    }
}
