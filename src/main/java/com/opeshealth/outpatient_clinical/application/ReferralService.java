package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Referral / service-request lifecycle (module 7), modelled on HL7 FHIR R4 (4.0.1) ServiceRequest status, intent and priority value sets. Workflow: requested -> accepted | declined | cancelled;
 * accepted -> completed | cancelled. Mapping to FHIR status: requested/accepted = active, declined/cancelled = revoked, completed = completed. Decline and cancel need a reason; every transition
 * checks If-Match (version). The referral directory is clinic-entered data. Roles: clinician|admin for referrals and reading; directory writes admin.
 */
public class ReferralService {
    public static final Set<String> ROLES = Set.of("admin", "clinician");
    public static final Set<String> ADMIN = Set.of("admin");
    public static final Set<String> INTENTS = Set.of("proposal", "plan", "directive", "order", "original-order", "reflex-order", "filler-order", "instance-order", "option");
    public static final Set<String> PRIORITIES = Set.of("routine", "urgent", "asap", "stat");

    public record DirectoryEntry(String id, String name, String specialty, String phone, String email, String address, boolean active, String createdBy, Instant createdAt) {}
    public record Referral(String id, String facilityId, String patientId, String fhirStatus, String intent, String priority, String workflowStatus, String reason, String directoryId, String recipientName,
                           String requestedBy, String decisionReason, String decidedBy, Instant decidedAt, long version, Instant createdAt, String targetFacilityId, String targetService, String externalPhysicianId) {}
    public record ReferralEvent(String id, String referralId, int seq, String eventType, String fromStatus, String toStatus, String reason, String actorId, String source, Instant occurredAt) {}
    public record CounterNote(String id, String referralId, String noteType, String body, String authorId, String facilityId, Instant createdAt) {}
    public record WorklistPage(List<Referral> items, String nextCursor) {}
    public record ExternalPhysician(String id, String displayName, String specialty, String organization, String licenseNumber, String phone, String email, boolean active, long version, Instant createdAt) {}
    public record Settings(Integer acceptanceTargetHours, Boolean counterReferralRequired, Boolean requireDirectoryEntry, String defaultPriority, long version, String updatedBy, Instant updatedAt) {}
    public static final Set<String> NOTE_TYPES = Set.of("consultation_findings", "treatment_plan", "follow_up_instructions", "discharge_summary");

    private AuditRecorder audit = AuditRecorder.NONE;
    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;
    private final PatientDirectory patients;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public ReferralService(TenantScopedTransactions tx, JdbcTemplate jdbc, PatientDirectory patients, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.jdbc = jdbc; this.patients = patients; this.idempotency = idempotency; this.clock = clock;
    }

    public ReferralService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a); return this; }

    private static final org.springframework.jdbc.core.RowMapper<Referral> RMAP = (rs, i) -> new Referral(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("fhir_status"), rs.getString("intent"),
            rs.getString("priority"), rs.getString("workflow_status"), rs.getString("reason"), rs.getString("directory_id"), rs.getString("recipient_name"), rs.getString("requested_by"), rs.getString("decision_reason"),
            rs.getString("decided_by"), rs.getTimestamp("decided_at") == null ? null : rs.getTimestamp("decided_at").toInstant(), rs.getLong("version"), rs.getTimestamp("created_at").toInstant(),
            rs.getString("target_facility_id"), rs.getString("target_service"), rs.getString("external_physician_id"));
    private static final org.springframework.jdbc.core.RowMapper<DirectoryEntry> DMAP = (rs, i) -> new DirectoryEntry(rs.getString("id"), rs.getString("name"), rs.getString("specialty"), rs.getString("phone"), rs.getString("email"),
            rs.getString("address"), rs.getBoolean("active"), rs.getString("created_by"), rs.getTimestamp("created_at").toInstant());

    // ---- directory ----
    public DirectoryEntry addDirectoryEntry(TenantContext ctx, String name, String specialty, String phone, String email, String address) {
        requireRole(ctx, ADMIN);
        if (name == null || name.isBlank() || name.length() > 200) throw new OutpatientException(Kind.INVALID, "name is required (max 200)");
        DirectoryEntry d = new DirectoryEntry(UUID.randomUUID().toString(), name.trim(), specialty, phone, email, address, true, ctx.actorId(), now());
        return tx.execute(ctx, () -> {
            jdbc.update("insert into outpatient_clinical.referral_directory (tenant_id, id, name, specialty, phone, email, address, active, created_by, created_at) values (?,?,?,?,?,?,?,true,?,?)",
                    ctx.tenantId(), d.id(), d.name(), d.specialty(), d.phone(), d.email(), d.address(), d.createdBy(), java.sql.Timestamp.from(d.createdAt()));
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", d.id(), "Referral directory entry added");
            return d;
        });
    }

    public DirectoryEntry setDirectoryActive(TenantContext ctx, String id, boolean active) {
        requireRole(ctx, ADMIN);
        return tx.execute(ctx, () -> {
            if (jdbc.update("update outpatient_clinical.referral_directory set active = ? where tenant_id = ? and id = ?", active, ctx.tenantId(), id) != 1) throw new OutpatientException(Kind.NOT_FOUND, "directory entry not found");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", id, "Referral directory entry " + (active ? "activated" : "deactivated"));
            return jdbc.query("select * from outpatient_clinical.referral_directory where tenant_id = ? and id = ?", DMAP, ctx.tenantId(), id).get(0);
        });
    }

    public List<DirectoryEntry> directory(TenantContext ctx, Boolean active, int limit) {
        requireRole(ctx, ROLES);
        return tx.execute(ctx, () -> jdbc.query("select * from outpatient_clinical.referral_directory where tenant_id = ? and (?::boolean is null or active = ?) order by name, id limit ?", DMAP, ctx.tenantId(), active, active, bound(limit)));
    }

    // ---- referrals ----
    public Referral create(TenantContext ctx, String patientId, String intent, String priority, String reason, String directoryId, String recipientName, String key) {
        return create(ctx, patientId, intent, priority, reason, directoryId, recipientName, null, null, null, key);
    }

    /** Creates a referral; targetFacilityId/targetService name the receiving side (worklist), externalPhysicianId links a tenant directory physician. */
    public Referral create(TenantContext ctx, String patientId, String intent, String priority, String reason, String directoryId, String recipientName,
                           String targetFacilityId, String targetService, String externalPhysicianId, String key) {
        requireRole(ctx, ROLES);
        if (targetService != null && targetService.length() > 120) throw new OutpatientException(Kind.INVALID, "targetService is too long (max 120)");
        if (targetFacilityId != null && targetFacilityId.length() > 64) throw new OutpatientException(Kind.INVALID, "targetFacilityId is too long (max 64)");
        if (patientId == null || patientId.isBlank()) throw new OutpatientException(Kind.INVALID, "patientId is required");
        String in = intent == null ? "order" : intent;
        String pr = priority == null ? "routine" : priority;
        if (!INTENTS.contains(in)) throw new OutpatientException(Kind.INVALID, "intent must be a FHIR R4 request-intent value");
        if (!PRIORITIES.contains(pr)) throw new OutpatientException(Kind.INVALID, "priority must be routine, urgent, asap or stat");
        if (reason == null || reason.isBlank() || reason.length() > 500) throw new OutpatientException(Kind.INVALID, "reason is required (max 500)");
        if ((directoryId == null || directoryId.isBlank()) && (recipientName == null || recipientName.isBlank())) throw new OutpatientException(Kind.INVALID, "a directoryId or a recipientName is required");
        return tx.execute(ctx, () -> {
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("referral|" + patientId + "|" + in + "|" + pr + "|" + reason + "|" + directoryId + "|" + recipientName
                        + (targetFacilityId == null && targetService == null && externalPhysicianId == null ? "" : "|" + targetFacilityId + "|" + targetService + "|" + externalPhysicianId));
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new OutpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    return find(ctx, prior.get().resultId());
                }
            }
            var pt = patients.find(ctx, patientId).orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "patient not found"));
            if (!ctx.canAccessFacility(pt.facilityId())) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (directoryId != null && !directoryId.isBlank() && jdbc.queryForObject("select count(*) from outpatient_clinical.referral_directory where tenant_id = ? and id = ? and active", Integer.class, ctx.tenantId(), directoryId) == 0)
                throw new OutpatientException(Kind.INVALID, "directory entry not found or inactive");
            if (!blank(externalPhysicianId) && jdbc.queryForObject("select count(*) from outpatient_clinical.external_physician where tenant_id = ? and id = ? and active", Integer.class, ctx.tenantId(), externalPhysicianId) == 0)
                throw new OutpatientException(Kind.INVALID, "external physician not found or inactive");
            String id = UUID.randomUUID().toString();
            Instant at = now();
            jdbc.update("insert into outpatient_clinical.referral (tenant_id, id, facility_id, patient_id, fhir_status, intent, priority, workflow_status, reason, directory_id, recipient_name, requested_by, version, created_at, target_facility_id, target_service, external_physician_id) values (?,?,?,?,'active',?,?,'requested',?,?,?,?,1,?,?,?,?)",
                    ctx.tenantId(), id, pt.facilityId(), patientId, in, pr, reason.trim(), blank(directoryId) ? null : directoryId, blank(recipientName) ? null : recipientName.trim(), ctx.actorId(), java.sql.Timestamp.from(at),
                    blank(targetFacilityId) ? null : targetFacilityId.trim(), blank(targetService) ? null : targetService.trim(), blank(externalPhysicianId) ? null : externalPhysicianId);
            appendEvent(ctx, id, "requested", null, "requested", null, at);
            audit.record(ctx, pt.facilityId(), "UPDATE_PATIENT", patientId, "Referral " + id + " requested");
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, id);
            return find(ctx, id);
        });
    }

    private Referral find(TenantContext ctx, String id) {
        Referral r = jdbc.query("select * from outpatient_clinical.referral where tenant_id = ? and id = ?", RMAP, ctx.tenantId(), id).stream().findFirst().orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "referral not found"));
        // Either side of the referral may see it: the referring facility (the patient's) or the receiving (target) facility.
        if (!ctx.canAccessFacility(r.facilityId()) && (r.targetFacilityId() == null || !ctx.canAccessFacility(r.targetFacilityId()))) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return r;
    }

    public Referral get(TenantContext ctx, String id) { requireRole(ctx, ROLES); return tx.execute(ctx, () -> find(ctx, id)); }

    public List<Referral> list(TenantContext ctx, String patientId, String workflowStatus, int limit) {
        requireRole(ctx, ROLES);
        boolean all = ctx.allowedFacilityIds().contains("*");
        return tx.execute(ctx, () -> jdbc.query("select * from outpatient_clinical.referral where tenant_id = ? and (?::text is null or patient_id = ?) and (?::text is null or workflow_status = ?) and (? or facility_id is null or facility_id = any (?)) order by created_at desc, id desc limit ?",
                RMAP, ctx.tenantId(), patientId, patientId, workflowStatus, workflowStatus, all, ctx.allowedFacilityIds().toArray(new String[0]), bound(limit)));
    }

    public Referral transition(TenantContext ctx, String id, long ifMatch, String action, String reason) {
        requireRole(ctx, ROLES);
        final String target = switch (action) { case "accept" -> "accepted"; case "decline" -> "declined"; case "cancel" -> "cancelled"; case "complete" -> "completed"; default -> throw new OutpatientException(Kind.INVALID, "unknown action"); };
        if (("declined".equals(target) || "cancelled".equals(target)) && (reason == null || reason.isBlank())) throw new OutpatientException(Kind.INVALID, "a reason is required to " + action);
        if (reason != null && reason.length() > 500) throw new OutpatientException(Kind.INVALID, "reason is too long");
        return tx.execute(ctx, () -> {
            Referral r = find(ctx, id);
            if (r.version() != ifMatch) throw new OutpatientException(Kind.PRECONDITION_FAILED, "If-Match does not match the current version");
            boolean ok = switch (target) { case "accepted", "declined" -> r.workflowStatus().equals("requested"); case "completed" -> r.workflowStatus().equals("accepted"); default -> r.workflowStatus().equals("requested") || r.workflowStatus().equals("accepted"); };
            if (!ok) throw new OutpatientException(Kind.CONFLICT, "cannot " + action + " a referral that is " + r.workflowStatus());
            String fhir = switch (target) { case "accepted" -> "active"; case "completed" -> "completed"; default -> "revoked"; };
            jdbc.update("update outpatient_clinical.referral set workflow_status = ?, fhir_status = ?, decision_reason = ?, decided_by = ?, decided_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                    target, fhir, blank(reason) ? null : reason.trim(), ctx.actorId(), java.sql.Timestamp.from(now()), ctx.tenantId(), id, ifMatch);
            appendEvent(ctx, id, target, r.workflowStatus(), target, reason, now());
            audit.record(ctx, r.facilityId(), "UPDATE_PATIENT", r.patientId(), "Referral " + id + " " + target);
            return find(ctx, id);
        });
    }

    // ---- event history (append-only; written in the same transaction as the state change) ----
    private void appendEvent(TenantContext ctx, String referralId, String type, String from, String to, String reason, Instant at) {
        Integer next = jdbc.queryForObject("select coalesce(max(seq), 0) + 1 from outpatient_clinical.referral_event where tenant_id = ? and referral_id = ?", Integer.class, ctx.tenantId(), referralId);
        jdbc.update("insert into outpatient_clinical.referral_event (tenant_id, id, referral_id, seq, event_type, from_status, to_status, reason, actor_id, source, occurred_at) values (?,?,?,?,?,?,?,?,?,'api',?)",
                ctx.tenantId(), UUID.randomUUID().toString(), referralId, next, type, from, to, blank(reason) ? null : reason.trim(), ctx.actorId(), java.sql.Timestamp.from(at));
    }

    private static final org.springframework.jdbc.core.RowMapper<ReferralEvent> EMAP = (rs, i) -> new ReferralEvent(rs.getString("id"), rs.getString("referral_id"), rs.getInt("seq"), rs.getString("event_type"), rs.getString("from_status"),
            rs.getString("to_status"), rs.getString("reason"), rs.getString("actor_id"), rs.getString("source"), rs.getTimestamp("occurred_at").toInstant());

    public List<ReferralEvent> events(TenantContext ctx, String referralId) {
        requireRole(ctx, ROLES);
        return tx.execute(ctx, () -> {
            find(ctx, referralId);
            return jdbc.query("select * from outpatient_clinical.referral_event where tenant_id = ? and referral_id = ? order by seq", EMAP, ctx.tenantId(), referralId);
        });
    }

    // ---- counter-referral (receiving side only, after accept) ----
    private static final org.springframework.jdbc.core.RowMapper<CounterNote> NMAP = (rs, i) -> new CounterNote(rs.getString("id"), rs.getString("referral_id"), rs.getString("note_type"), rs.getString("body"), rs.getString("author_id"),
            rs.getString("facility_id"), rs.getTimestamp("created_at").toInstant());

    /** The receiving side: not the requesting clinician, and (when the referral names a target facility) someone allowed at that facility. */
    static boolean isReceivingSide(TenantContext ctx, Referral r) {
        if (ctx.actorId() != null && ctx.actorId().equals(r.requestedBy())) return false;
        return r.targetFacilityId() == null || ctx.canAccessFacility(r.targetFacilityId());
    }

    public CounterNote addCounterReferral(TenantContext ctx, String referralId, String noteType, String body, String key) {
        requireRole(ctx, ROLES);
        if (noteType == null || !NOTE_TYPES.contains(noteType)) throw new OutpatientException(Kind.INVALID, "noteType must be one of " + new java.util.TreeSet<>(NOTE_TYPES));
        if (body == null || body.isBlank() || body.length() > 4000) throw new OutpatientException(Kind.INVALID, "body is required (max 4000)");
        return tx.execute(ctx, () -> {
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("referral-counter|" + referralId + "|" + noteType + "|" + body);
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new OutpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    return counterNote(ctx, referralId, prior.get().resultId());
                }
            }
            Referral r = find(ctx, referralId);
            if (!isReceivingSide(ctx, r)) throw new OutpatientException(Kind.CONFLICT, "only the receiving side (not the requester; allowed at the target facility) may write a counter-referral");
            if (!r.workflowStatus().equals("accepted") && !r.workflowStatus().equals("completed")) throw new OutpatientException(Kind.CONFLICT, "a counter-referral needs an accepted referral (is " + r.workflowStatus() + ")");
            Instant at = now();
            String id = UUID.randomUUID().toString();
            String fac = r.targetFacilityId() != null ? r.targetFacilityId() : r.facilityId();
            jdbc.update("insert into outpatient_clinical.referral_counter_note (tenant_id, id, referral_id, note_type, body, author_id, facility_id, created_at) values (?,?,?,?,?,?,?,?)",
                    ctx.tenantId(), id, referralId, noteType, body.trim(), ctx.actorId(), fac, java.sql.Timestamp.from(at));
            appendEvent(ctx, referralId, "counter_referral", r.workflowStatus(), r.workflowStatus(), null, at);
            audit.record(ctx, r.facilityId(), "UPDATE_PATIENT", r.patientId(), "Counter-referral " + id + " (" + noteType + ") on referral " + referralId);
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, id);
            return new CounterNote(id, referralId, noteType, body.trim(), ctx.actorId(), fac, at);
        });
    }

    /** Facility-checked loader for a replayed counter-referral: re-checks the referral (both sides' facility access) before returning the note. */
    private CounterNote counterNote(TenantContext ctx, String referralId, String id) {
        find(ctx, referralId);
        return jdbc.query("select * from outpatient_clinical.referral_counter_note where tenant_id = ? and referral_id = ? and id = ?", NMAP, ctx.tenantId(), referralId, id).stream().findFirst()
                .orElseThrow(() -> new OutpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request"));
    }

    public List<CounterNote> counterReferrals(TenantContext ctx, String referralId) {
        requireRole(ctx, ROLES);
        return tx.execute(ctx, () -> {
            find(ctx, referralId);
            return jdbc.query("select * from outpatient_clinical.referral_counter_note where tenant_id = ? and referral_id = ? order by created_at, id", NMAP, ctx.tenantId(), referralId);
        });
    }

    // ---- worklist: incoming referrals for my facility (and optionally service), newest first, cursor-paginated ----
    public WorklistPage worklist(TenantContext ctx, String facilityId, String service, String workflowStatus, String priority, String cursor, int limit) {
        requireRole(ctx, ROLES);
        if (facilityId != null && !facilityId.isBlank() && !ctx.canAccessFacility(facilityId)) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        if (priority != null && !PRIORITIES.contains(priority)) throw new OutpatientException(Kind.INVALID, "priority must be routine, urgent, asap or stat");
        if (workflowStatus != null && !Set.of("requested", "accepted", "declined", "cancelled", "completed").contains(workflowStatus)) throw new OutpatientException(Kind.INVALID, "unknown workflowStatus");
        java.sql.Timestamp cAt = null;
        String cId = null;
        if (cursor != null && !cursor.isBlank()) {
            try {
                String[] p = new String(java.util.Base64.getUrlDecoder().decode(cursor), java.nio.charset.StandardCharsets.UTF_8).split("\\|", 2);
                cAt = java.sql.Timestamp.from(Instant.EPOCH.plus(Long.parseLong(p[0]), ChronoUnit.MICROS));
                cId = p[1];
            } catch (RuntimeException e) { throw new OutpatientException(Kind.INVALID, "invalid cursor"); }
        }
        int n = bound(limit);
        boolean all = ctx.allowedFacilityIds().contains("*");
        String fac = blank(facilityId) ? null : facilityId;
        final java.sql.Timestamp at = cAt;
        final String aid = cId;
        List<Referral> items = tx.execute(ctx, () -> jdbc.query("select * from outpatient_clinical.referral where tenant_id = ? and target_facility_id is not null"
                        + " and (?::text is null or target_facility_id = ?) and (? or target_facility_id = any (?)) and (?::text is null or target_service = ?) and (?::text is null or workflow_status = ?) and (?::text is null or priority = ?)"
                        + " and (?::timestamptz is null or (created_at, id) < (?::timestamptz, ?::text)) order by created_at desc, id desc limit ?",
                RMAP, ctx.tenantId(), fac, fac, all, ctx.allowedFacilityIds().toArray(new String[0]), blank(service) ? null : service, blank(service) ? null : service, workflowStatus, workflowStatus, priority, priority, at, at, aid, n));
        String next = null;
        if (items.size() == n) {
            Referral last = items.get(n - 1);
            long micros = ChronoUnit.MICROS.between(Instant.EPOCH, last.createdAt());
            next = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString((micros + "|" + last.id()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        return new WorklistPage(items, next);
    }

    // ---- external physicians (tenant directory data; admin writes) ----
    private static final org.springframework.jdbc.core.RowMapper<ExternalPhysician> PMAP = (rs, i) -> new ExternalPhysician(rs.getString("id"), rs.getString("display_name"), rs.getString("specialty"), rs.getString("organization"),
            rs.getString("license_number"), rs.getString("phone"), rs.getString("email"), rs.getBoolean("active"), rs.getLong("version"), rs.getTimestamp("created_at").toInstant());

    private static void validatePhysician(String displayName, String specialty, String organization, String licenseNumber, String phone, String email) {
        if (displayName == null || displayName.isBlank() || displayName.length() > 200) throw new OutpatientException(Kind.INVALID, "displayName is required (max 200)");
        if ((specialty != null && specialty.length() > 120) || (organization != null && organization.length() > 200) || (licenseNumber != null && licenseNumber.length() > 80)
                || (phone != null && phone.length() > 60) || (email != null && email.length() > 200)) throw new OutpatientException(Kind.INVALID, "a field is too long");
    }

    public List<ExternalPhysician> externalPhysicians(TenantContext ctx, Boolean active, int limit) {
        requireRole(ctx, ROLES);
        return tx.execute(ctx, () -> jdbc.query("select * from outpatient_clinical.external_physician where tenant_id = ? and (?::boolean is null or active = ?) order by display_name, id limit ?", PMAP, ctx.tenantId(), active, active, bound(limit)));
    }

    public ExternalPhysician addExternalPhysician(TenantContext ctx, String displayName, String specialty, String organization, String licenseNumber, String phone, String email, String key) {
        requireRole(ctx, ADMIN);
        validatePhysician(displayName, specialty, organization, licenseNumber, phone, email);
        return tx.execute(ctx, () -> {
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("external-physician|" + displayName + "|" + specialty + "|" + organization + "|" + licenseNumber + "|" + phone + "|" + email);
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new OutpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    return physician(ctx, prior.get().resultId());
                }
            }
            String id = UUID.randomUUID().toString();
            jdbc.update("insert into outpatient_clinical.external_physician (tenant_id, id, display_name, specialty, organization, license_number, phone, email, active, version, created_by, created_at) values (?,?,?,?,?,?,?,?,true,1,?,?)",
                    ctx.tenantId(), id, displayName.trim(), specialty, organization, licenseNumber, phone, email, ctx.actorId(), java.sql.Timestamp.from(now()));
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", id, "External physician added");
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, id);
            return physician(ctx, id);
        });
    }

    public ExternalPhysician updateExternalPhysician(TenantContext ctx, String id, String ifMatch, String displayName, String specialty, String organization, String licenseNumber, String phone, String email, Boolean active) {
        requireRole(ctx, ADMIN);
        long v = version(ifMatch);
        validatePhysician(displayName, specialty, organization, licenseNumber, phone, email);
        if (active == null) throw new OutpatientException(Kind.INVALID, "active is required");
        return tx.execute(ctx, () -> {
            ExternalPhysician cur = physician(ctx, id);
            if (cur.version() != v) throw new OutpatientException(Kind.PRECONDITION_FAILED, "If-Match does not match the current version");
            jdbc.update("update outpatient_clinical.external_physician set display_name = ?, specialty = ?, organization = ?, license_number = ?, phone = ?, email = ?, active = ?, version = version + 1, updated_by = ?, updated_at = ? where tenant_id = ? and id = ? and version = ?",
                    displayName.trim(), specialty, organization, licenseNumber, phone, email, active, ctx.actorId(), java.sql.Timestamp.from(now()), ctx.tenantId(), id, v);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", id, "External physician updated");
            return physician(ctx, id);
        });
    }

    private ExternalPhysician physician(TenantContext ctx, String id) {
        return jdbc.query("select * from outpatient_clinical.external_physician where tenant_id = ? and id = ?", PMAP, ctx.tenantId(), id).stream().findFirst().orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "external physician not found"));
    }

    // ---- clinic referral settings (versioned; null = unset; nothing is defaulted) ----
    public Settings settings(TenantContext ctx) {
        requireRole(ctx, ROLES);
        return tx.execute(ctx, () -> readSettings(ctx));
    }

    private Settings readSettings(TenantContext ctx) {
        return jdbc.query("select * from outpatient_clinical.referral_settings where tenant_id = ?", (rs, i) -> new Settings((Integer) rs.getObject("acceptance_target_hours"), (Boolean) rs.getObject("counter_referral_required"),
                (Boolean) rs.getObject("require_directory_entry"), rs.getString("default_priority"), rs.getLong("version"), rs.getString("updated_by"), rs.getTimestamp("updated_at").toInstant()), ctx.tenantId())
                .stream().findFirst().orElse(new Settings(null, null, null, null, 0, null, null));
    }

    public Settings putSettings(TenantContext ctx, String ifMatch, Integer acceptanceTargetHours, Boolean counterReferralRequired, Boolean requireDirectoryEntry, String defaultPriority) {
        requireRole(ctx, ADMIN);
        long v = version(ifMatch);
        if (acceptanceTargetHours != null && (acceptanceTargetHours < 1 || acceptanceTargetHours > 8760)) throw new OutpatientException(Kind.INVALID, "acceptanceTargetHours must be 1..8760 or null (unset)");
        if (defaultPriority != null && !PRIORITIES.contains(defaultPriority)) throw new OutpatientException(Kind.INVALID, "defaultPriority must be routine, urgent, asap, stat or null (unset)");
        return tx.execute(ctx, () -> {
            Settings cur = readSettings(ctx);
            if (cur.version() != v) throw new OutpatientException(Kind.PRECONDITION_FAILED, "If-Match does not match the current version");
            java.sql.Timestamp at = java.sql.Timestamp.from(now());
            if (v == 0) jdbc.update("insert into outpatient_clinical.referral_settings (tenant_id, acceptance_target_hours, counter_referral_required, require_directory_entry, default_priority, version, updated_by, updated_at) values (?,?,?,?,?,1,?,?)",
                    ctx.tenantId(), acceptanceTargetHours, counterReferralRequired, requireDirectoryEntry, defaultPriority, ctx.actorId(), at);
            else if (jdbc.update("update outpatient_clinical.referral_settings set acceptance_target_hours = ?, counter_referral_required = ?, require_directory_entry = ?, default_priority = ?, version = version + 1, updated_by = ?, updated_at = ? where tenant_id = ? and version = ?",
                    acceptanceTargetHours, counterReferralRequired, requireDirectoryEntry, defaultPriority, ctx.actorId(), at, ctx.tenantId(), v) != 1) throw new OutpatientException(Kind.PRECONDITION_FAILED, "If-Match does not match the current version");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "referral-settings", "Referral settings saved (version " + (v + 1) + ")");
            return readSettings(ctx);
        });
    }

    private static long version(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) throw new OutpatientException(Kind.INVALID, "If-Match header is required");
        try { return Long.parseLong(ifMatch.trim().replace("\"", "").replace("W/", "")); } catch (NumberFormatException e) { throw new OutpatientException(Kind.INVALID, "If-Match must be a version number"); }
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static int bound(int l) { return Math.max(1, Math.min(l, 200)); }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static void requireRole(TenantContext ctx, Set<String> allowed) { if (ctx.roles().stream().noneMatch(allowed::contains)) throw new OutpatientException(Kind.FORBIDDEN, "role not permitted"); }
}
