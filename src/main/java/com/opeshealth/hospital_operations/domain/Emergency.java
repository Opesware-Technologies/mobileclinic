package com.opeshealth.hospital_operations.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Emergency broadcast (TypeScript EmergencyBroadcast + EmergencyBroadcastService, D483). The code vocabulary, status vocabulary, default checklists and the
 * transitions (trigger -> acknowledge -> stand down; toggle checklist) are ported exactly. {@link Delivery} is the server's own honest delivery state: it can only
 * be QUEUED (no push channel exists, so nothing is ever reported as delivered).
 */
public final class Emergency {
    private Emergency() {}

    public static class EmergencyValidationException extends RuntimeException {
        public EmergencyValidationException(String m) { super(m); }
    }

    public enum Code { CODE_BLUE, CODE_RED, CODE_YELLOW, CODE_BLACK, CODE_PINK, TRAUMA;
        public String db() { return name().toLowerCase(); }
        public static Code fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Status { ACTIVE, ACKNOWLEDGED, RESOLVED;
        public String db() { return name().toLowerCase(); }
        public static Status fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Delivery { QUEUED;
        public String db() { return name().toLowerCase(); }
    }

    /** Verbatim from emergencyBroadcastService.ts triggerBroadcast (defaultChecklists). CLINICAL-REVIEW: protocol wording is the TypeScript's, unreviewed. */
    public static final Map<Code, List<String>> DEFAULT_CHECKLISTS = Map.of(
            Code.CODE_BLUE, List.of("Crash Cart & Defibrillator En Route", "Airway & Intubation Team Dispatched", "IV Access & Epinephrine Prepared", "Attending Anesthesiologist Notified", "CPR Timer Started & Compressions Active"),
            Code.CODE_RED, List.of("Fire Alarm Pull-Station Triggered", "Fire Department Dispatched (118)", "Isolation Ward Fire Doors Closed", "Patient Evacuation Staging Initiated", "Oxygen Manifold Shut-off Confirmed"),
            Code.CODE_YELLOW, List.of("Missing / Disoriented Patient Alert", "Facility Exits Monitored", "Security Team Sweeping Perimeter", "CCTV Review In Progress"),
            Code.CODE_BLACK, List.of("Armed / Severe Security Hazard", "Lockdown of Clinical Wings", "Gendarmerie / Police Dispatched", "Staff and Patients Barricaded in Secure Bays"),
            Code.CODE_PINK, List.of("Infant / Pediatric Resuscitation / Abduction Alert", "Pediatric Emergency Kit Deployed", "Neonatal Resuscitation Lead Arrived", "All Exit Corridors Checked"),
            Code.TRAUMA, List.of("Major Trauma Team Mobilized", "Blood Bank O-Negative Units Thawed", "Operating Room 1 On Standby", "Portable Ultrasound (FAST) Bay Ready"));

    public record Ack(String name, String role, Instant at) {}
    public record ChecklistItem(String id, String label, boolean checked, String checkedBy, Instant checkedAt) {}

    public record Broadcast(String id, String facilityId, Code codeType, String title, String location, String wardId, String patientId, String patientName, String initiatorName, String initiatorRole,
                            String initiatedByActor, Instant initiatedAt, String notes, Status status, List<Ack> acknowledgedBy, List<ChecklistItem> checklist, Instant resolvedAt, String resolvedBy,
                            Delivery delivery, long version) {
        public Broadcast {
            if (codeType == null) throw new EmergencyValidationException("codeType is required");
            if (blank(title)) throw new EmergencyValidationException("title is required");
            if (blank(location)) throw new EmergencyValidationException("location is required");
            if (blank(initiatorName)) throw new EmergencyValidationException("initiatorName is required");
            if (blank(initiatorRole)) throw new EmergencyValidationException("initiatorRole is required");
            if (status == null) throw new EmergencyValidationException("status is required");
            if ((status == Status.RESOLVED) != (resolvedAt != null)) throw new EmergencyValidationException("resolvedAt must be set exactly when the status is resolved");
            if (status == Status.RESOLVED && blank(resolvedBy)) throw new EmergencyValidationException("resolvedBy is required when resolved");
            if (delivery == null) delivery = Delivery.QUEUED;
            acknowledgedBy = acknowledgedBy == null ? List.of() : List.copyOf(acknowledgedBy);
            checklist = checklist == null ? List.of() : List.copyOf(checklist);
            for (Ack a : acknowledgedBy) if (blank(a.name())) throw new EmergencyValidationException("acknowledgedBy.name is required");
            if (acknowledgedBy.stream().map(Ack::name).distinct().count() != acknowledgedBy.size()) throw new EmergencyValidationException("acknowledgedBy names must be unique");
            for (ChecklistItem c : checklist) if (blank(c.id()) || blank(c.label())) throw new EmergencyValidationException("checklist id and label are required");
            if (checklist.stream().map(ChecklistItem::id).distinct().count() != checklist.size()) throw new EmergencyValidationException("checklist ids must be unique");
        }

        /** triggerBroadcast: status active, the initiator is the first acknowledger, checklist = the code's default (ids chk-0, chk-1 ...), all unchecked. */
        public static Broadcast trigger(String id, String facilityId, Code code, String title, String location, String wardId, String patientId, String patientName, String initiatorName,
                                        String initiatorRole, String actor, String notes, Instant now) {
            List<ChecklistItem> items = new ArrayList<>();
            List<String> labels = DEFAULT_CHECKLISTS.get(code == null ? Code.CODE_BLUE : code);
            for (int i = 0; i < labels.size(); i++) items.add(new ChecklistItem("chk-" + i, labels.get(i), false, null, null));
            return new Broadcast(id, facilityId, code, trim(title), trim(location), wardId, patientId, patientName, trim(initiatorName), trim(initiatorRole), actor, now, notes, Status.ACTIVE,
                    List.of(new Ack(trim(initiatorName), trim(initiatorRole), now)), items, null, null, Delivery.QUEUED, 1);
        }

        public boolean isResolved() { return status == Status.RESOLVED; }

        /** acknowledgeBroadcast: a responder already listed (same name) changes nothing; a new one is appended and the status becomes acknowledged. Returns this when unchanged. */
        public Broadcast acknowledged(String name, String role, Instant at) {
            if (blank(name)) throw new EmergencyValidationException("responderName is required");
            if (blank(role)) throw new EmergencyValidationException("role is required");
            if (acknowledgedBy.stream().anyMatch(a -> a.name().equals(name))) return this;
            List<Ack> next = new ArrayList<>(acknowledgedBy);
            next.add(new Ack(name, role, at));
            return new Broadcast(id, facilityId, codeType, title, location, wardId, patientId, patientName, initiatorName, initiatorRole, initiatedByActor, initiatedAt, notes, Status.ACKNOWLEDGED, next, checklist,
                    resolvedAt, resolvedBy, delivery, version);
        }

        /** toggleChecklistItem: flips the item; checking records who and when, unchecking clears both. The TypeScript silently ignored an unknown id; this throws. */
        public Broadcast toggled(String itemId, String by, Instant at) {
            if (blank(by)) throw new EmergencyValidationException("responderName is required");
            boolean found = false;
            List<ChecklistItem> next = new ArrayList<>();
            for (ChecklistItem c : checklist) {
                if (c.id().equals(itemId)) {
                    found = true;
                    boolean on = !c.checked();
                    next.add(new ChecklistItem(c.id(), c.label(), on, on ? by : null, on ? at : null));
                } else next.add(c);
            }
            if (!found) throw new EmergencyValidationException("unknown checklist item");
            return new Broadcast(id, facilityId, codeType, title, location, wardId, patientId, patientName, initiatorName, initiatorRole, initiatedByActor, initiatedAt, notes, status, acknowledgedBy, next,
                    resolvedAt, resolvedBy, delivery, version);
        }

        /** standDownBroadcast: status resolved with who and when. */
        public Broadcast resolved(String by, Instant at) {
            if (blank(by)) throw new EmergencyValidationException("resolverName is required");
            return new Broadcast(id, facilityId, codeType, title, location, wardId, patientId, patientName, initiatorName, initiatorRole, initiatedByActor, initiatedAt, notes, Status.RESOLVED, acknowledgedBy, checklist,
                    at, by, delivery, version);
        }
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static String trim(String s) { return s == null ? null : s.trim(); }
}
