package com.opeshealth.platform.application.access;

/** 403 (RFC 9457, title BREAK_GLASS_REQUIRED for an admin, FORBIDDEN otherwise): the caller may not read this clinical content now. */
public class ClinicalAccessDeniedException extends RuntimeException {
    public ClinicalAccessDeniedException(String message) { super(message); }
}
