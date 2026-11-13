package com.opeshealth.outpatient_clinical.domain;

public class ClinicalValidationException extends RuntimeException {
    public ClinicalValidationException(String message) { super(message); }
}
