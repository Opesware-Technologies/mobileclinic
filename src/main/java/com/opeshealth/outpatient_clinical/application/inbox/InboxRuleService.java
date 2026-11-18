package com.opeshealth.outpatient_clinical.application.inbox;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.PatientDirectory;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxRule;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxRule.AssigneeMode;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.*;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Module 6 automatic task creation. The clinic configures rules (event type to task type, priority, assignee, bilingual summary); the set is EMPTY by default. A trigger names an
 * event type and a source id; a task is created only when an ACTIVE rule exists, once per (event type, source id). Roles are placeholders (docs/CLINICAL_REVIEW_TODO.md): admin
 * configures, admin|clinician trigger. Role is checked before the body.
 */
public class InboxRuleService {
    public static final Set<String> CONFIGURE_ROLES = Set.of("admin");
    public static final Set<String> TRIGGER_ROLES = Set.of("admin", "clinician");

    public record RuleInput(TaskType taskType, Priority priority, AssigneeMode assigneeMode, String assignee, String summaryEn, String summaryFr, Boolean active) {}
    public record TriggerInput(String patientId, String sourceId, String assignedClinician) {}
    public record TriggerResult(InboxTask task, boolean created) {}

    private final TenantScopedTransactions tx;
    private final InboxRuleRepository rules;
    private final InboxRepository tasks;
    private final PatientDirectory patients;
    private final OutpatientEvents events;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public InboxRuleService(TenantScopedTransactions tx, InboxRuleRepository rules, InboxRepository tasks, PatientDirectory patients, OutpatientEvents events, Clock clock) {
        this.tx = tx; this.rules = rules; this.tasks = tasks; this.patients = patients; this.events = events; this.clock = clock;
    }

    public InboxRuleService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a, "audit"); return this; }

    public List<InboxRule> list(TenantContext ctx) {
        requireRole(ctx, CONFIGURE_ROLES);
        return tx.execute(ctx, () -> rules.rules(ctx.tenantId()));
    }

    /** Creates the rule (ifMatch null) or replaces it (ifMatch = current version). */
    public InboxRule put(TenantContext ctx, String eventType, Long ifMatch, RuleInput in) {
        requireRole(ctx, CONFIGURE_ROLES);
        if (eventType == null || !eventType.matches("^[a-z][a-z0-9_.]{0,79}$")) throw invalid("eventType must be lower-case letters, digits, underscore or dot (max 80)");
        if (in == null) throw invalid("body is required");
        if (in.taskType() == null || in.priority() == null || in.assigneeMode() == null) throw invalid("taskType, priority and assigneeMode are required");
        String en = required(in.summaryEn(), 1000, "summaryEn"), fr = required(in.summaryFr(), 1000, "summaryFr");
        String assignee = in.assigneeMode() == AssigneeMode.FIXED ? required(in.assignee(), 120, "assignee") : null;
        if (in.assigneeMode() == AssigneeMode.SUPPLIED && in.assignee() != null) throw invalid("assignee must be empty when assigneeMode is supplied");
        boolean active = in.active() == null || in.active();
        return tx.execute(ctx, () -> {
            Instant now = now();
            var cur = rules.find(ctx.tenantId(), eventType, true);
            InboxRule next;
            if (cur.isEmpty()) {
                if (ifMatch != null) throw new Failure(Kind.VERSION_CONFLICT, "rule does not exist; omit If-Match to create it");
                next = new InboxRule(eventType, in.taskType(), in.priority(), in.assigneeMode(), assignee, en, fr, active, ctx.actorId(), now, 1);
                rules.insert(ctx.tenantId(), next);
            } else {
                if (ifMatch == null) throw new Failure(Kind.VERSION_CONFLICT, "If-Match is required to change an existing rule");
                if (cur.get().version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.get().version());
                next = new InboxRule(eventType, in.taskType(), in.priority(), in.assigneeMode(), assignee, en, fr, active, ctx.actorId(), now, ifMatch + 1);
                if (!rules.update(ctx.tenantId(), next, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "rule changed concurrently");
            }
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "inbox-rule:" + eventType, "Inbox task rule " + eventType + " version " + next.version() + (active ? "" : " (inactive)"));
            return next;
        });
    }

    /** Creates the task for an event once; a repeat of the same (event type, source id) returns the existing task. 404 when no active rule exists for the event type. */
    public TriggerResult trigger(TenantContext ctx, String eventType, TriggerInput in) {
        requireRole(ctx, TRIGGER_ROLES);
        if (in == null) throw invalid("body is required");
        String patientId = required(in.patientId(), 120, "patientId"), sourceId = required(in.sourceId(), 120, "sourceId");
        return tx.execute(ctx, () -> {
            InboxRule rule = rules.find(ctx.tenantId(), eventType, false).filter(InboxRule::active).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "no active rule for this event type"));
            var prior = rules.taskFor(ctx.tenantId(), eventType, sourceId);
            if (prior.isPresent()) {
                InboxTask t = tasks.find(ctx.tenantId(), prior.get()).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "task not found"));
                if (!ctx.canAccessFacility(t.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");   // facility re-check on replay
                return new TriggerResult(t, false);
            }
            PatientSummary pt = patients.find(ctx, patientId).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
            if (!ctx.canAccessFacility(pt.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            String assignee = rule.assigneeMode() == AssigneeMode.FIXED ? rule.assignee() : required(in.assignedClinician(), 120, "assignedClinician");
            Instant now = now();
            InboxTask t = new InboxTask(UUID.randomUUID().toString(), pt.facilityId(), null, rule.taskType(), rule.priority(), pt.id(), assignee, rule.summaryEn(), rule.summaryFr(),
                    Status.PENDING, null, null, ctx.actorId(), now, now, 1);
            tasks.insert(ctx.tenantId(), t);
            rules.linkSource(ctx.tenantId(), eventType, sourceId, t.id());
            events.publish(ctx, t.facilityId(), t.id(), "clinician_inbox_task", "outpatient_clinical.clinician_inbox_task.created",
                    "{\"taskId\":\"" + t.id() + "\",\"patientId\":\"" + t.patientId() + "\",\"taskType\":\"" + t.taskType().db() + "\",\"priority\":\"" + t.priority().db()
                            + "\",\"status\":\"pending\",\"version\":1,\"ruleEventType\":\"" + eventType + "\"}");
            return new TriggerResult(t, true);
        });
    }

    private static String required(String v, int max, String what) {
        if (v == null || v.isBlank()) throw invalid(what + " is required");
        if (v.length() > max) throw invalid(what + " too long (max " + max + ")");
        return v;
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static Failure invalid(String m) { return new Failure(Kind.INVALID, m); }

    /** Public so the controller can refuse a role BEFORE any body binding (403 before 400). */
    public static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }
}
