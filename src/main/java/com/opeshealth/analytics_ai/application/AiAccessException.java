package com.opeshealth.analytics_ai.application;

/** The actor's role may not use this AI capability (maps to HTTP 403). */
public class AiAccessException extends RuntimeException {
    public AiAccessException(String m) { super(m); }
}
