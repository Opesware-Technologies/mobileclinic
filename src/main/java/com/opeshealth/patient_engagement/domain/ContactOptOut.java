package com.opeshealth.patient_engagement.domain;

import com.opeshealth.patient_engagement.domain.Engagement.Channel;
import java.time.Instant;

/** A patient's opt-out of one contact channel (module 48, BUILDING). Active while {@code revokedAt} is null. */
public record ContactOptOut(String id, String facilityId, String patientId, Channel channel, String reason, String recordedBy, Instant optedOutAt, String revokedBy, Instant revokedAt) {
    public boolean active() { return revokedAt == null; }
}
