package com.opeshealth.control_plane.application;

public class ControlPlaneException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, INVALID, CONFLICT, PRICE_BAND, SEPARATION_OF_DUTIES, NOT_CONFIGURED }

    private final Kind kind;

    public ControlPlaneException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
