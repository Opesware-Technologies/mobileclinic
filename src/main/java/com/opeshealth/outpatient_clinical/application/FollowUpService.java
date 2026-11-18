package com.opeshealth.outpatient_clinical.application;

import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.outpatient_clinical.application.OutpatientRepository.Page;
import com.opeshealth.outpatient_clinical.domain.ClinicalValidationException;
import com.opeshealth.outpatient_clinical.domain.FollowUp;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Follow-up tracking (TypeScript updateFollowUpStatus E:2338, bulkAssignFollowUp E:1454). Status may move between any two values and every update stamps
 * last_contacted_at, exactly as in TypeScript; notes are structured (text, actor, time) instead of locale-formatted strings.
 */
public class FollowUpService {
    public static final Set<String> WRITE_ROLES = Set.of("clinician", "admin");
    public static final int MAX_BULK = 500;

    public record BulkRequest(List<String> patientIds, LocalDate dueDate, String reason, String assignedStaff, String groupName, String note) {}

    private final TenantScopedTransactions tx;
    private final OutpatientRepository repo;
    private final PatientDirectory patients;
    private final OutpatientEvents events;
    private final Clock clock;

    public FollowUpService(TenantScopedTransactions tx, OutpatientRepository repo, PatientDirectory patients, OutpatientEvents events, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.clock = clock;
    }

    /** W3 (D1072): with the gate ON an administrator cannot change a follow-up (clinical content); null = gate not wired. */
    private com.opeshealth.platform.application.W3Gates gates;

    public FollowUpService withGates(com.opeshealth.platform.application.W3Gates gates) { this.gates = gates; return this; }

    private Set<String> writeRoles(TenantContext ctx) { return gates != null && gates.isOn(ctx, com.opeshealth.platform.domain.W3Gate.CONSULTATION_RECORD_CONTROLS) ? Set.of("clinician") : WRITE_ROLES; }

    public Page<FollowUp> list(TenantContext ctx, FollowUp.Status status, String cursor, int limit) {
        requireRole(ctx, TriageService.READ_ROLES);
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> repo.followUps(ctx.tenantId(), status, ctx.allowedFacilityIds(), cursor, l));
    }

    public FollowUp get(TenantContext ctx, String id) {
        requireRole(ctx, TriageService.READ_ROLES);
        return tx.execute(ctx, () -> load(ctx, id));
    }

    public FollowUp updateStatus(TenantContext ctx, String id, FollowUp.Status status, String note) { return updateStatus(ctx, id, status, note, writeRoles(ctx)); }

    /** Same for an explicit role set: the nursing follow-up route (D1072). */
    public FollowUp updateStatus(TenantContext ctx, String id, FollowUp.Status status, String note, Set<String> roles) {
        requireRole(ctx, roles);
        if (status == null) throw new OutpatientException(Kind.INVALID, "status is required");
        return tx.execute(ctx, () -> {
            FollowUp cur = load(ctx, id);
            repo.updateFollowUpStatus(ctx.tenantId(), id, status, Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS), note, ctx.actorId());
            events.publish(ctx, cur.facilityId(), id, "follow_up", "outpatient_clinical.follow_up.status_changed", "{\"followUpId\":\"" + id + "\",\"status\":\"" + status.db() + "\"}");
            return load(ctx, id);
        });
    }

    /** Creates one pending follow-up per known, accessible patient; unknown or inaccessible patient ids are skipped (as in TypeScript, where unknown ids matched nothing). */
    public List<FollowUp> bulkAssign(TenantContext ctx, BulkRequest in) {
        requireRole(ctx, writeRoles(ctx));
        if (in.patientIds() == null || in.patientIds().isEmpty()) return List.of();
        if (in.patientIds().size() > MAX_BULK) throw new OutpatientException(Kind.INVALID, "at most " + MAX_BULK + " patients per bulk assignment");
        if (in.dueDate() == null) throw new OutpatientException(Kind.INVALID, "dueDate is required");
        if (in.reason() == null || in.reason().isBlank()) throw new OutpatientException(Kind.INVALID, "reason is required");
        if (in.assignedStaff() == null || in.assignedStaff().isBlank()) throw new OutpatientException(Kind.INVALID, "assignedStaff is required");
        String group = in.groupName() == null || in.groupName().isBlank() ? null : in.groupName().trim();
        String fullReason = group == null ? in.reason() : "[Group: " + group + "] " + in.reason();
        return tx.execute(ctx, () -> {
            List<FollowUp> created = new ArrayList<>();
            Instant now = Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            for (String patientId : new LinkedHashSet<>(in.patientIds())) {
                var pt = patients.find(ctx, patientId);
                if (pt.isEmpty()) continue;
                List<FollowUp.Note> notes = new ArrayList<>();
                notes.add(new FollowUp.Note("Assigned via Bulk Action" + (group == null ? "" : " (Campaign: " + group + ")"), ctx.actorId(), now));
                if (in.note() != null && !in.note().isBlank()) notes.add(new FollowUp.Note("Initial Note: " + in.note().trim(), ctx.actorId(), now));
                FollowUp fu;
                try {
                    fu = new FollowUp(UUID.randomUUID().toString(), pt.get().facilityId(), pt.get().id(), pt.get().fullName(), pt.get().phone(), null, FollowUp.Origin.BULK, in.dueDate(),
                            fullReason, in.assignedStaff(), FollowUp.Status.PENDING, null, notes, 1);
                } catch (ClinicalValidationException e) {
                    throw new OutpatientException(Kind.INVALID, e.getMessage());
                }
                repo.insertFollowUp(ctx.tenantId(), fu, ctx.actorId());
                events.publish(ctx, fu.facilityId(), fu.id(), "follow_up", "outpatient_clinical.follow_up.created", "{\"followUpId\":\"" + fu.id() + "\",\"origin\":\"bulk\"}");
                created.add(fu);
            }
            return created;
        });
    }

    private FollowUp load(TenantContext ctx, String id) {
        FollowUp f = repo.findFollowUp(ctx.tenantId(), id).orElseThrow(() -> new OutpatientException(Kind.NOT_FOUND, "follow-up not found"));
        if (!ctx.canAccessFacility(f.facilityId())) throw new OutpatientException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return f;
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new OutpatientException(Kind.FORBIDDEN, "role not permitted");
    }
}
