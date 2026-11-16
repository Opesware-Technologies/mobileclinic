package com.opeshealth.analytics_ai.application;

/** No model (or no model adapter) is configured: no inference runs (maps to HTTP 503). */
public class AiNotConfiguredException extends RuntimeException {
    public AiNotConfiguredException(String m) { super(m); }
}
