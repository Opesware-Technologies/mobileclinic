package com.opeshealth.patient_access.domain;

import java.time.Instant;

/** Insert-only record of a test run; the outcome is supplied by the operator, the server dispatches nothing. */
public record InteropTestRun(String id, String nodeId, String outcome, String note, String recordedBy, Instant recordedAt) {}
