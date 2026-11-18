package com.opeshealth.device_interop.domain;

import java.math.BigDecimal;
import java.time.Instant;

/** A validated FHIR vital-signs Observation reduced to what is stored. For the blood-pressure panel {@code value} is systolic and {@code value2} diastolic. */
public record VitalObservation(String sourceSystem, String sourceValue, String status, String loinc, BigDecimal value, BigDecimal value2, String unit, Instant effectiveAt, String patientId, String deviceId) {}
