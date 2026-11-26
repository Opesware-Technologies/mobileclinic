package com.opeshealth.platform.application.articlefeedback;

/** A refused article-feedback request; mapped to RFC 9457 by ArticleFeedbackProblemAdvice. Messages name the field, never echo the submitted value. */
public class ArticleFeedbackException extends RuntimeException {
    public enum Kind { INVALID, FORBIDDEN, NOT_FOUND, CONFLICT }

    private final Kind kind;

    public ArticleFeedbackException(Kind kind, String message) { super(message); this.kind = kind; }

    public Kind kind() { return kind; }
}
