package com.opeshealth.research_ctms.application;

/** Errors of the category export job engine, each with a stable machine code (RFC 9457 {@code code} property). Messages never carry patient data. */
public class ExportEngineException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, INVALID, CONFLICT, PRECONDITION_FAILED, GONE }

    private final Kind kind;
    private final String code;

    public ExportEngineException(Kind kind, String code, String message) {
        super(message);
        this.kind = kind;
        this.code = code;
    }

    public Kind kind() { return kind; }

    public String code() { return code; }
}
