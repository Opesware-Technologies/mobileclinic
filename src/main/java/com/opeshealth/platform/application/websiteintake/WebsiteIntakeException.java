package com.opeshealth.platform.application.websiteintake;

/** A refused website-intake request; mapped to RFC 9457 by WebsiteIntakeProblemAdvice. Messages name the field, never echo the submitted value. */
public class WebsiteIntakeException extends RuntimeException {
    public enum Kind { INVALID, FORBIDDEN, NOT_FOUND, CONFLICT }

    private final Kind kind;

    public WebsiteIntakeException(Kind kind, String message) { super(message); this.kind = kind; }

    public Kind kind() { return kind; }
}
