package com.opeshealth.governance.application;

import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.application.GovernanceRepository.Page;
import com.opeshealth.governance.domain.Forms;
import com.opeshealth.governance.domain.Forms.*;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Versioned forms: define/revise = admin; submit = clinician|admin; read = admin|clinician|saas_admin (placeholders, D42). Every revision is a new immutable version and a submission is
 * locked to the version it was filled against.
 */
public class FormService {
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> DEFINE_ROLES = Set.of("admin");
    public static final Set<String> SUBMIT_ROLES = Set.of("clinician", "admin");

    public record FormInput(String formCode, String blueprintSection, int moduleNumber, String titleEn, String titleFr, List<Field> fields, String changelogNote) {}
    public record Detail(Template template, Version current) {}

    private final TenantScopedTransactions tx;
    private final GovernanceRepository repo;
    private final PatientDirectory patients;
    private final GovernanceEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public FormService(TenantScopedTransactions tx, GovernanceRepository repo, PatientDirectory patients, GovernanceEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public Detail create(TenantContext ctx, FormInput in, String key) {
        requireRole(ctx, DEFINE_ROLES);
        return tx.execute(ctx, () -> {
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("form|" + in);
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new GovernanceException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    return detail(ctx, prior.get().resultId());
                }
            }
            if (in.formCode() == null || in.formCode().isBlank()) throw new GovernanceException(Kind.INVALID, "formCode is required");
            if (repo.formCodeExists(ctx.tenantId(), in.formCode())) throw new GovernanceException(Kind.INVALID, "a form with this code already exists");
            Instant now = now();
            Version v = valid(() -> new Version(1, Version.label(1), in.blueprintSection(), in.moduleNumber(), in.titleEn(), in.titleFr(), in.fields(), blank(in.changelogNote()) == null ? "Initial v1.0 schema publication." : in.changelogNote(), ctx.actorId(), now));
            Template t = new Template(UUID.randomUUID().toString(), in.formCode().trim(), 1, Status.PUBLISHED, ctx.actorId(), now, 1);
            repo.insertForm(ctx.tenantId(), t);
            repo.insertFormVersion(ctx.tenantId(), t.id(), v);
            events.publish(ctx, null, t.id(), "form", "governance.form.published", "{\"formId\":\"" + t.id() + "\",\"code\":\"" + t.formCode() + "\",\"version\":1}");
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, t.id());
            return new Detail(t, v);
        });
    }

    /** Releases the next version; earlier versions stay readable and their submissions stay locked to them. */
    public Detail revise(TenantContext ctx, String id, FormInput in) {
        requireRole(ctx, DEFINE_ROLES);
        return tx.execute(ctx, () -> {
            Template before = repo.findForm(ctx.tenantId(), id, true).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "form not found"));
            if (before.status() == Status.ARCHIVED) throw new GovernanceException(Kind.INVALID, "an archived form cannot be revised");
            int next = before.currentVersion() + 1;
            Version v = valid(() -> new Version(next, Version.label(next), in.blueprintSection(), in.moduleNumber(), in.titleEn(), in.titleFr(), in.fields(), in.changelogNote() == null ? "" : in.changelogNote(), ctx.actorId(), now()));
            if (!repo.saveFormHead(ctx.tenantId(), before, next, Status.PUBLISHED)) throw new GovernanceException(Kind.VERSION_CONFLICT, "form changed concurrently");
            repo.insertFormVersion(ctx.tenantId(), id, v);
            events.publish(ctx, null, id, "form", "governance.form.published", "{\"formId\":\"" + id + "\",\"code\":\"" + before.formCode() + "\",\"version\":" + next + "}");
            return detail(ctx, id);
        });
    }

    public Detail get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> detail(ctx, id));
    }

    public List<Version> versions(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            detail(ctx, id);
            return repo.formVersions(ctx.tenantId(), id);
        });
    }

    public Page<Template> list(TenantContext ctx, Status status, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.forms(ctx.tenantId(), status, cursor, bounded(limit)));
    }

    public Submission submit(TenantContext ctx, String formId, String patientId, Map<String, Object> values, String key) {
        requireRole(ctx, SUBMIT_ROLES);
        return tx.execute(ctx, () -> {
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("submission|" + formId + "|" + patientId + "|" + values);
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new GovernanceException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = repo.findSubmission(ctx.tenantId(), prior.get().resultId()).orElseThrow(); if (!ctx.canAccessFacility(replayed.facilityId())) throw new GovernanceException(Kind.FACILITY_FORBIDDEN, "facility not allowed"); return replayed; }   // D521: replay re-checks facility access
                }
            }
            Detail d = detail(ctx, formId);
            if (d.template().status() != Status.PUBLISHED) throw new GovernanceException(Kind.INVALID, "the form is not published");
            PatientSummary pt = patients.find(ctx, patientId).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "patient not found"));
            Map<String, Object> vals = values == null ? Map.of() : values;
            valid(() -> { Forms.validate(d.current(), vals); return null; });
            Instant now = now();
            String seal = Forms.seal(d.template().formCode(), d.template().currentVersion(), pt.id(), ctx.actorId(), now, vals);
            Submission s = new Submission(UUID.randomUUID().toString(), pt.facilityId(), formId, d.template().formCode(), d.current().titleEn(), d.template().currentVersion(), d.current().versionLabel(), pt.id(), pt.fullName(), ctx.actorId(), now, vals, seal);
            repo.insertSubmission(ctx.tenantId(), s);
            events.publish(ctx, s.facilityId(), s.id(), "form_submission", "governance.form.submitted", "{\"submissionId\":\"" + s.id() + "\",\"formCode\":\"" + s.formCode() + "\",\"version\":" + s.lockedVersion() + "}");
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, s.id());
            return s;
        });
    }

    public Submission getSubmission(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            Submission s = repo.findSubmission(ctx.tenantId(), id).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "submission not found"));
            if (!ctx.canAccessFacility(s.facilityId())) throw new GovernanceException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return s;
        });
    }

    public Page<Submission> submissions(TenantContext ctx, String formId, String patientId, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.submissions(ctx.tenantId(), formId, patientId, ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    private Detail detail(TenantContext ctx, String id) {
        Template t = repo.findForm(ctx.tenantId(), id, false).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "form not found"));
        return new Detail(t, repo.findFormVersion(ctx.tenantId(), id, t.currentVersion()).orElseThrow());
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (FormValidationException e) {
            throw new GovernanceException(Kind.INVALID, e.getMessage());
        }
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s; }
    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new GovernanceException(Kind.FORBIDDEN, "role not permitted");
    }
}
