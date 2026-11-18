package com.opeshealth.governance.domain.quality;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Module 76 Incident, Risk and Quality (G3, D1421). Lifecycle from the blueprint: reported (anonymous allowed) -> triaged (severity) -> investigating (RCA) -> actions (CAPA) -> closed -> lessons shared.
 * No clinical rule lives here: the severity scale is clinic configuration ({@link SeverityLevel}), the RCA method is free text, CAPA deadlines are typed by the quality lead.
 */
public final class Quality {
    private Quality() {}

    public enum Type { ADVERSE_EVENT, NEAR_MISS, MEDICATION_ERROR, OTHER;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Type fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    public enum Status { REPORTED, TRIAGED, INVESTIGATING, ACTIONS, CLOSED;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    public enum CapaKind { CORRECTIVE, PREVENTIVE;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static CapaKind fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    public enum CapaStatus { OPEN, IN_PROGRESS, DONE, CANCELLED;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static CapaStatus fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
        public boolean finished() { return this == DONE || this == CANCELLED; }
        /** open -> in_progress -> done; open or in_progress -> cancelled; done and cancelled are final. */
        public boolean canMoveTo(CapaStatus next) {
            return switch (this) {
                case OPEN -> next == IN_PROGRESS || next == DONE || next == CANCELLED;
                case IN_PROGRESS -> next == DONE || next == CANCELLED;
                default -> false;
            };
        }
    }

    public record SeverityLevel(String code, String labelEn, String labelFr, int rank, boolean requiresRca, boolean active, String updatedBy, Instant updatedAt, long version) {}

    public record Incident(String id, String facilityId, Type type, boolean anonymous, String reportedBy, String patientId, Instant occurredAt, String location, String description, Status status,
                           String severityCode, Long severityVersion, String triagedBy, Instant triagedAt, String closedBy, Instant closedAt, String closureSummary, String lessons,
                           String lessonsSharedBy, Instant lessonsSharedAt, Instant createdAt, Instant updatedAt, long version) {
        public Incident with(Status s, String sev, Long sevVersion, String tBy, Instant tAt, String cBy, Instant cAt, String summary, Instant now) {
            return new Incident(id, facilityId, type, anonymous, reportedBy, patientId, occurredAt, location, description, s, sev, sevVersion, tBy, tAt, cBy, cAt, summary, lessons, lessonsSharedBy,
                    lessonsSharedAt, createdAt, now, version);
        }
        public Incident withLessons(String text, String by, Instant at) {
            return new Incident(id, facilityId, type, anonymous, reportedBy, patientId, occurredAt, location, description, status, severityCode, severityVersion, triagedBy, triagedAt, closedBy, closedAt,
                    closureSummary, text, by, at, createdAt, at, version);
        }
    }

    public record Rca(String incidentId, String method, String findings, String rootCauses, String completedBy, Instant completedAt, Instant updatedAt) {}

    public record Capa(String id, String incidentId, CapaKind kind, String description, String ownerId, LocalDate dueDate, CapaStatus status, String completionNote, Instant completedAt, String createdBy,
                       Instant createdAt, Instant updatedAt, long version) {}
}
