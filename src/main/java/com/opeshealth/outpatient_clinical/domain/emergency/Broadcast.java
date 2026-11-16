package com.opeshealth.outpatient_clinical.domain.emergency;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Module 20 emergency broadcast, port of the TypeScript EmergencyBroadcast (src/types/index.ts) and emergencyBroadcastService.ts. The six code names are the TypeScript
 * EmergencyCode values; what each code MEANS and its response checklist is clinic configuration (hospital colour codes are not one universal standard: see
 * docs/CERTIFICATION_REGISTER.md, rule EMERG-CODES).
 */
public final class Broadcast {
    private Broadcast() {}

    public enum Code { CODE_BLUE, CODE_RED, CODE_YELLOW, CODE_BLACK, CODE_PINK, TRAUMA;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Code fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    public enum Status { ACTIVE, ACKNOWLEDGED, RESOLVED;
        public String db() { return name().toLowerCase(Locale.ROOT); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase(Locale.ROOT)); }
    }

    public record Ack(String actorId, String role, Instant acknowledgedAt) {}
    public record Item(String id, int position, String label, boolean checked, String checkedBy, Instant checkedAt) {}
    public record Template(Code code, List<String> items, String updatedBy, Instant updatedAt, long version) {}

    public record Header(String id, String facilityId, Code code, String title, String location, String wardId, String patientId, String notes, Status status, String initiatedBy,
                         String initiatedRole, Instant initiatedAt, String resolvedBy, Instant resolvedAt, Instant updatedAt, long version) {}

    public record Detail(Header header, List<Ack> acknowledgements, List<Item> checklist) {}
}
