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
                           String requestedBy, String decisionReason, String decidedBy, Instant decidedAt, long version, Instant createdAt) {}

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
            rs.getString("decided_by"), rs.getTimestamp("decided_at") == null ? null : rs.getTimestamp("decided_at").toInstant(), rs.getLong("version"), rs.getTimestamp("created_at").toInstant());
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
        requireRole(ctx, ROLES);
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
                hash = IdempotencyKeys.sha256("referral|" + patientId + "|" + in + "|" + pr + "|" + reason + "|" + directoryId + "|" + recipientName);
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
            String id = UUID.randomUUID().toString();
            jdbc.update("insert into outpatient_clinical.referral (tenant_id, id, facility_id, patient_id, fhir_status, intent, priority, workflow_status, reason, directory_id, recipient_name, requested_by, version, created_at) values (?,?,?,?,'active',?,?,'requested',?,?,?,?,1,?)",
                    ctx.tenantId(), id, pt.facilityId(), patientId, in, pr, reason.trim(), blank(directoryId) ? null : directoryId, blank(recipientName) ? null : recipientName.trim(), ctx.actorId(), java.sql.Timestamp.from(now()));
            audit.record(ctx, pt.facilityId(), "UPDATE_PATIENT", patientId, "Referral " + id + " requested");
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, id);
            return find(ctx, id);
        });
    }

    private Referral find(TenantContext ctx, String id) {
        Referral r = jdbc.query("select * from outpatient_clinical.referral where tenant_id = ? and id = ?", RMAP, ctx.tenantId(), id).stream().findFirst().orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "referral not found"));
        if (!ctx.canAccessFacility(r.facilityId())) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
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
            audit.record(ctx, r.facilityId(), "UPDATE_PATIENT", r.patientId(), "Referral " + id + " " + target);
            return find(ctx, id);
        });
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static int bound(int l) { return Math.max(1, Math.min(l, 200)); }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static void requireRole(TenantContext ctx, Set<String> allowed) { if (ctx.roles().stream().noneMatch(allowed::contains)) throw new OutpatientException(Kind.FORBIDDEN, "role not permitted"); }
}
