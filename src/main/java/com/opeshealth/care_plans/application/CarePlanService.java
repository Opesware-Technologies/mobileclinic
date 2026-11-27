package com.opeshealth.care_plans.application;

import static com.opeshealth.care_plans.application.CarePlanSupport.*;

import com.opeshealth.care_plans.application.CarePlanException.Kind;
import com.opeshealth.care_plans.application.CarePlanModels.*;
import com.opeshealth.care_plans.application.CarePlanPorts.*;
import com.opeshealth.care_plans.domain.CarePlans;
import com.opeshealth.care_plans.domain.CarePlans.Check;
import com.opeshealth.care_plans.domain.CarePlans.DayRule;
import com.opeshealth.care_plans.domain.CarePlans.Definition;
import com.opeshealth.care_plans.domain.CarePlans.EscalationStep;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Care plans, staff side (flag api.care_plans, default OFF => 404). Templates are a tenant library, versioned and immutable once created; publishing needs the
 * current version verified by a clinician who also holds admin rights (D3). Facility offerings carry an optional price (NULL = no charge) and the missed-visit
 * grace and escalation steps, which are UNSET until the facility sets them (D8/D14): an offering cannot be activated before. Enrolment by a clinician, or patient
 * self-subscription accepted by a clinician (D5). "Their day" is booked through outpatient_clinical scheduling (its rules apply) by a rolling generator.
 * Every action is audited and published to the outbox. Roles are checked before any header or body is read (controllers call {@link #authorize} first).
 */
public class CarePlanService {
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "triage_nurse");
    public static final Set<String> TEMPLATE_WRITE_ROLES = Set.of("admin");
    public static final Set<String> VERIFY_ROLES = Set.of("clinician");
    public static final Set<String> ENROL_ROLES = Set.of("admin", "clinician");
    public static final Set<String> DAY_ROLES = Set.of("admin", "clinician", "triage_nurse");
    public static final Set<String> VISIT_ROLES = Set.of("clinician", "triage_nurse");
    public static final Set<String> REVIEW_SIGN_ROLES = Set.of("clinician");
    public static final Set<String> REFILL_READ_ROLES = Set.of("admin", "clinician", "triage_nurse", "pharmacist");
    public static final Set<String> REFILL_WRITE_ROLES = Set.of("clinician", "triage_nurse", "pharmacist");
    public static final Set<String> BILLING_ROLES = Set.of("admin", "cashier");
    public static final Set<String> SETTINGS_ROLES = Set.of("admin");
    public static final Set<String> CHAT_ROLES = Set.of("clinician", "triage_nurse");
    public static final Set<String> SETTING_KEYS = Set.of("generation_horizon_weeks", "chat_banner_en", "chat_banner_fr", "emergency_number", "reply_time_en", "reply_time_fr", "renewal_reminder_days");
    public static final String VERIFY_REFUSED = "verification needs a clinician who also holds admin rights at this facility (D3)";
    static final int MAX_HORIZON_WEEKS = 26;

    private final TenantFeatureFlags flags;
    private final TenantScopedTransactions tx;
    private final Store store;
    private final Scheduling scheduling;
    private final FollowUps followUps;
    private final Billing billing;
    private final Chat chat;
    private final Events events;
    private final IdempotencyKeys idempotency;
    private final AuditRecorder audit;

    public CarePlanService(TenantFeatureFlags flags, TenantScopedTransactions tx, Store store, Scheduling scheduling, FollowUps followUps, Billing billing, Chat chat, Events events,
                           IdempotencyKeys idempotency, AuditRecorder audit) {
        this.flags = flags; this.tx = tx; this.store = store; this.scheduling = scheduling; this.followUps = followUps; this.billing = billing; this.chat = chat; this.events = events;
        this.idempotency = idempotency; this.audit = audit == null ? AuditRecorder.NONE : audit;
    }

    /** Flag (404 when OFF) then role (403), before any header, path or body is read. */
    public void authorize(TenantContext ctx, Set<String> roles) {
        if (!flags.isEnabled(ctx, FLAG)) throw new CarePlanException(Kind.NOT_FOUND, "care plans API not enabled for this tenant");
        role(ctx, roles);
    }

    // =================================================================================================== templates
    public record TemplateInput(String code, String nameEn, String nameFr, String conditionTag, String visibility, Definition definition, List<Check> checks) {}
    public record TemplateDetail(Template template, List<TemplateVersion> versions) {}

    public Page<Template> templates(TenantContext ctx, String status, String cursor, int limit) {
        authorize(ctx, READ_ROLES);
        if (status != null && !Set.of("draft", "published", "retired").contains(status)) throw new CarePlanException(Kind.INVALID, "invalid status");
        return tx.execute(ctx, () -> store.templates(ctx.tenantId(), status, cursor, bound(limit)));
    }

    public TemplateDetail template(TenantContext ctx, String id) {
        authorize(ctx, READ_ROLES);
        return tx.execute(ctx, () -> new TemplateDetail(loadTemplate(ctx, id, false), store.versions(ctx.tenantId(), id)));
    }

    public TemplateDetail createTemplate(TenantContext ctx, TemplateInput in, String idemKey) {
        authorize(ctx, TEMPLATE_WRITE_ROLES);
        String k = key(idemKey);
        if (in == null) throw new CarePlanException(Kind.INVALID, "body is required");
        String code = need(in.code(), "code", 60), en = need(in.nameEn(), "nameEn", 200), fr = need(in.nameFr(), "nameFr", 200);
        if (!code.matches("[A-Za-z0-9_.-]{1,60}")) throw new CarePlanException(Kind.INVALID, "code must be letters, digits, _ . -");
        if (in.conditionTag() == null || !CarePlans.CONDITIONS.contains(in.conditionTag())) throw new CarePlanException(Kind.INVALID, "conditionTag is not one of " + CarePlans.CONDITIONS);
        if (in.visibility() == null || !CarePlans.VISIBILITY.contains(in.visibility())) throw new CarePlanException(Kind.INVALID, "visibility must be staff_only or patient_subscribable");
        if (in.definition() == null) throw new CarePlanException(Kind.INVALID, "definition is required");
        List<Check> checks = valid(() -> CarePlans.validChecks(in.checks()));
        String hash = IdempotencyKeys.sha256("cp-template|" + in);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), k);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new CarePlanException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return new TemplateDetail(loadTemplate(ctx, prior.get().resultId(), false), store.versions(ctx.tenantId(), prior.get().resultId()));   // templates are tenant-wide (no facility)
            }
            if (store.templateCodeExists(ctx.tenantId(), code)) throw new CarePlanException(Kind.STATE_CONFLICT, "template code already exists");
            Instant now = now();
            Template t = new Template(UUID.randomUUID().toString(), code, en, fr, in.conditionTag(), in.visibility(), "draft", 1, null, null, null, ctx.actorId(), now, 1);
            store.insertTemplate(ctx.tenantId(), t);
            store.insertVersion(ctx.tenantId(), new TemplateVersion(t.id(), 1, in.definition(), checks, "unverified", null, null, null, ctx.actorId(), now));
            idempotency.remember(ctx.tenantId(), k, hash, t.id());
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", t.id(), "Care plan template " + code + " created (version 1, unverified)");
            events.publish(ctx, null, "care_plan_template", t.id(), "care_plans.template.created", json("templateId", t.id(), "versionNo", 1));
            return new TemplateDetail(t, store.versions(ctx.tenantId(), t.id()));
        });
    }

    /** A new immutable version (edits never change a verified or published version). If-Match = template version. */
    public TemplateDetail addVersion(TenantContext ctx, String templateId, Long ifMatch, Definition def, List<Check> checksIn) {
        authorize(ctx, TEMPLATE_WRITE_ROLES);
        long v = version(ifMatch);
        if (def == null) throw new CarePlanException(Kind.INVALID, "definition is required");
        List<Check> checks = valid(() -> CarePlans.validChecks(checksIn));
        return tx.execute(ctx, () -> {
            Template t = loadTemplate(ctx, templateId, true);
            sameVersion(t.version(), v);
            if (t.status().equals("retired")) throw new CarePlanException(Kind.STATE_CONFLICT, "template is retired");
            int no = t.currentVersionNo() + 1;
            Instant now = now();
            store.insertVersion(ctx.tenantId(), new TemplateVersion(t.id(), no, def, checks, "unverified", null, null, null, ctx.actorId(), now));
            Template n = new Template(t.id(), t.code(), t.nameEn(), t.nameFr(), t.conditionTag(), t.visibility(), t.status(), no, t.publishedVersionNo(), t.publishedBy(), t.publishedAt(), t.createdBy(), t.createdAt(), t.version() + 1);
            if (!store.updateTemplate(ctx.tenantId(), n, v)) throw new CarePlanException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", t.id(), "Care plan template " + t.code() + " version " + no + " added (unverified)");
            events.publish(ctx, null, "care_plan_template", t.id(), "care_plans.template.version_added", json("templateId", t.id(), "versionNo", no));
            return new TemplateDetail(n, store.versions(ctx.tenantId(), t.id()));
        });
    }

    /** D3: a clinician who also holds admin rights verifies the checks and targets of one version. Idempotent once verified. */
    public TemplateVersion verify(TenantContext ctx, String templateId, int versionNo, String note) {
        authorize(ctx, VERIFY_ROLES);
        if (!ctx.roles().contains("admin")) throw new CarePlanException(Kind.FORBIDDEN, VERIFY_REFUSED);
        String why = opt(note, "note", 1000);
        return tx.execute(ctx, () -> {
            loadTemplate(ctx, templateId, true);
            TemplateVersion tv = store.version(ctx.tenantId(), templateId, versionNo).orElseThrow(() -> new CarePlanException(Kind.NOT_FOUND, "template version not found"));
            if (tv.verified()) return tv;
            store.verifyVersion(ctx.tenantId(), templateId, versionNo, ctx.actorId(), now(), why);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", templateId, "Care plan template version " + versionNo + " clinically verified");
            events.publish(ctx, null, "care_plan_template", templateId, "care_plans.template.verified", json("templateId", templateId, "versionNo", versionNo));
            return store.version(ctx.tenantId(), templateId, versionNo).orElseThrow();
        });
    }

    /** publish: the CURRENT version must be verified (D3); retire: no new enrolments (existing ones continue). */
    public TemplateDetail templateTransition(TenantContext ctx, String templateId, Long ifMatch, String action) {
        authorize(ctx, TEMPLATE_WRITE_ROLES);
        long v = version(ifMatch);
        if (!"publish".equals(action) && !"retire".equals(action)) throw new CarePlanException(Kind.INVALID, "action must be publish or retire");
        return tx.execute(ctx, () -> {
            Template t = loadTemplate(ctx, templateId, true);
            sameVersion(t.version(), v);
            Template n;
            if (action.equals("publish")) {
                if (t.status().equals("retired")) throw new CarePlanException(Kind.STATE_CONFLICT, "template is retired");
                TemplateVersion cur = store.version(ctx.tenantId(), t.id(), t.currentVersionNo()).orElseThrow();
                if (!cur.verified()) throw new CarePlanException(Kind.STATE_CONFLICT, "VERIFICATION_REQUIRED: version " + cur.versionNo() + " has not been verified by a clinician (D3)");
                n = new Template(t.id(), t.code(), t.nameEn(), t.nameFr(), t.conditionTag(), t.visibility(), "published", t.currentVersionNo(), t.currentVersionNo(), ctx.actorId(), now(), t.createdBy(), t.createdAt(), t.version() + 1);
            } else {
                if (t.status().equals("retired")) throw new CarePlanException(Kind.STATE_CONFLICT, "template is already retired");
                n = new Template(t.id(), t.code(), t.nameEn(), t.nameFr(), t.conditionTag(), t.visibility(), "retired", t.currentVersionNo(), t.publishedVersionNo(), t.publishedBy(), t.publishedAt(), t.createdBy(), t.createdAt(), t.version() + 1);
            }
            if (!store.updateTemplate(ctx.tenantId(), n, v)) throw new CarePlanException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", t.id(), "Care plan template " + t.code() + " " + action + (action.equals("publish") ? " (version " + n.publishedVersionNo() + ")" : ""));
            events.publish(ctx, null, "care_plan_template", t.id(), "care_plans.template." + (action.equals("publish") ? "published" : "retired"), json("templateId", t.id(), "versionNo", n.publishedVersionNo()));
            return new TemplateDetail(n, store.versions(ctx.tenantId(), t.id()));
        });
    }

    // =================================================================================================== offerings
    public record OfferingInput(String facilityId, Long priceXaf, String billingPeriod, String visitTypeCode, Integer slotMinutes, Integer missedGraceDays, List<EscalationStep> escalationSteps, Integer capacity) {}

    public List<Offering> offerings(TenantContext ctx, String templateId) {
        authorize(ctx, READ_ROLES);
        return tx.execute(ctx, () -> store.offerings(ctx.tenantId(), ctx.allowedFacilityIds(), loadTemplate(ctx, templateId, false).id()));
    }

    /** Upsert of the facility's offering of a template. If-Match: 0 to create, else the offering version. Price NULL = no charge (blank until the facility sets it). */
    public Offering putOffering(TenantContext ctx, String templateId, Long ifMatch, OfferingInput in) {
        authorize(ctx, TEMPLATE_WRITE_ROLES);
        long v = version(ifMatch);
        if (in == null) throw new CarePlanException(Kind.INVALID, "body is required");
        String fac = need(in.facilityId(), "facilityId", 64);
        facility(ctx, fac);
        if (in.priceXaf() != null && in.priceXaf() < 0) throw new CarePlanException(Kind.INVALID, "priceXaf must be >= 0");
        if (in.billingPeriod() != null && !CarePlans.BILLING_PERIODS.contains(in.billingPeriod())) throw new CarePlanException(Kind.INVALID, "billingPeriod must be monthly, quarterly or programme");
        if (in.priceXaf() != null && in.priceXaf() > 0 && in.billingPeriod() == null) throw new CarePlanException(Kind.INVALID, "billingPeriod is required with a price");
        if (in.slotMinutes() != null && (in.slotMinutes() < 5 || in.slotMinutes() > 480)) throw new CarePlanException(Kind.INVALID, "slotMinutes must be between 5 and 480");
        if (in.missedGraceDays() != null && (in.missedGraceDays() < 0 || in.missedGraceDays() > 60)) throw new CarePlanException(Kind.INVALID, "missedGraceDays must be between 0 and 60");
        if (in.capacity() != null && in.capacity() < 1) throw new CarePlanException(Kind.INVALID, "capacity must be >= 1");
        String vt = opt(in.visitTypeCode(), "visitTypeCode", 40);
        List<EscalationStep> steps = valid(() -> CarePlans.validSteps(in.escalationSteps()));
        return tx.execute(ctx, () -> {
            loadTemplate(ctx, templateId, false);
            Optional<Offering> cur = store.offeringFor(ctx.tenantId(), templateId, fac);
            Offering o;
            if (cur.isEmpty()) {
                if (v != 0) throw new CarePlanException(Kind.VERSION_CONFLICT, "offering does not exist yet (If-Match 0 creates it)");
                o = new Offering(UUID.randomUUID().toString(), templateId, fac, in.priceXaf(), in.billingPeriod(), vt, in.slotMinutes(), in.missedGraceDays(), steps, in.capacity(), "draft", now(), 1);
                store.insertOffering(ctx.tenantId(), o, ctx.actorId());
            } else {
                Offering c = cur.get();
                sameVersion(c.version(), v);
                o = new Offering(c.id(), templateId, fac, in.priceXaf(), in.billingPeriod(), vt, in.slotMinutes(), in.missedGraceDays(), steps, in.capacity(), c.status(), c.createdAt(), c.version() + 1);
                if (c.status().equals("active") && !configured(o)) throw new CarePlanException(Kind.STATE_CONFLICT, "an active offering must keep visit type, grace days and escalation steps");
                if (!store.updateOffering(ctx.tenantId(), o, v)) throw new CarePlanException(Kind.VERSION_CONFLICT, "version mismatch");
            }
            audit.record(ctx, fac, "UPDATE_TARIFF", o.id(), "Care plan offering of template " + templateId + " saved (price " + (o.priceXaf() == null ? "not charged" : o.priceXaf() + " XAF") + ")");
            events.publish(ctx, fac, "care_plan_offering", o.id(), "care_plans.offering.saved", json("offeringId", o.id(), "templateId", templateId));
            return o;
        });
    }

    private static boolean configured(Offering o) { return o.missedGraceDays() != null && o.escalationSteps() != null && o.visitTypeCode() != null; }

    /** activate needs: published template, visit type, grace days and escalation steps (D8/D14), and the facility's generation horizon. */
    public Offering offeringTransition(TenantContext ctx, String offeringId, Long ifMatch, String action) {
        authorize(ctx, TEMPLATE_WRITE_ROLES);
        long v = version(ifMatch);
        if (!"activate".equals(action) && !"deactivate".equals(action)) throw new CarePlanException(Kind.INVALID, "action must be activate or deactivate");
        return tx.execute(ctx, () -> {
            Offering o = loadOffering(ctx, offeringId);
            sameVersion(o.version(), v);
            String to = action.equals("activate") ? "active" : "inactive";
            if (to.equals("active")) {
                Template t = loadTemplate(ctx, o.templateId(), false);
                if (!t.status().equals("published")) throw new CarePlanException(Kind.STATE_CONFLICT, "the template must be published first");
                if (!configured(o)) throw new CarePlanException(Kind.NOT_CONFIGURED, "NOT_CONFIGURED: set the visit type, missed-visit grace days and escalation steps before activating (no defaults, D14)");
                if (store.setting(ctx.tenantId(), o.facilityId(), "generation_horizon_weeks").isEmpty())
                    throw new CarePlanException(Kind.NOT_CONFIGURED, "NOT_CONFIGURED: set the facility setting generation_horizon_weeks before activating");
            }
            Offering n = new Offering(o.id(), o.templateId(), o.facilityId(), o.priceXaf(), o.billingPeriod(), o.visitTypeCode(), o.slotMinutes(), o.missedGraceDays(), o.escalationSteps(), o.capacity(), to, o.createdAt(), o.version() + 1);
            if (!store.updateOffering(ctx.tenantId(), n, v)) throw new CarePlanException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, o.facilityId(), "UPDATE_SYSTEM_CONFIG", o.id(), "Care plan offering " + action);
            events.publish(ctx, o.facilityId(), "care_plan_offering", o.id(), "care_plans.offering." + to, json("offeringId", o.id()));
            return n;
        });
    }

    // =================================================================================================== settings
    public record Setting(String key, String value, boolean set) {}

    public List<Setting> settings(TenantContext ctx, String facilityId) {
        authorize(ctx, SETTINGS_ROLES);
        String fac = need(facilityId, "facilityId", 64);
        facility(ctx, fac);
        return tx.execute(ctx, () -> {
            Map<String, String> m = store.settings(ctx.tenantId(), fac);
            return SETTING_KEYS.stream().sorted().map(k -> new Setting(k, m.get(k), m.containsKey(k) && m.get(k) != null)).toList();
        });
    }

    /** Set (or clear with null) one facility setting. If-Match: the setting version, 0 when it was never set. */
    public Setting putSetting(TenantContext ctx, String facilityId, String key, Long ifMatch, String value) {
        authorize(ctx, SETTINGS_ROLES);
        long v = version(ifMatch);
        String fac = need(facilityId, "facilityId", 64);
        facility(ctx, fac);
        if (key == null || !SETTING_KEYS.contains(key)) throw new CarePlanException(Kind.INVALID, "unknown setting key");
        String val = opt(value, "value", 1000);
        if (val != null && (key.equals("generation_horizon_weeks") || key.equals("renewal_reminder_days"))) {
            int n;
            try { n = Integer.parseInt(val); } catch (NumberFormatException e) { throw new CarePlanException(Kind.INVALID, key + " must be an integer"); }
            if (key.equals("generation_horizon_weeks") && (n < 1 || n > MAX_HORIZON_WEEKS)) throw new CarePlanException(Kind.INVALID, "generation_horizon_weeks must be between 1 and " + MAX_HORIZON_WEEKS);
            if (key.equals("renewal_reminder_days") && (n < 0 || n > 60)) throw new CarePlanException(Kind.INVALID, "renewal_reminder_days must be between 0 and 60");
        }
        if (val != null && key.equals("emergency_number") && !val.matches("[0-9+ ()-]{2,30}")) throw new CarePlanException(Kind.INVALID, "emergency_number must be a phone number");
        return tx.execute(ctx, () -> {
            long nv = store.putSetting(ctx.tenantId(), fac, key, val, ctx.actorId(), v);
            if (nv < 0) throw new CarePlanException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, fac, "UPDATE_SYSTEM_CONFIG", key, "Care plan setting " + key + (val == null ? " cleared" : " set"));
            return new Setting(key, val, val != null);
        });
    }

    // =================================================================================================== enrolments
    public record EnrolInput(String patientId, String templateId, String facilityId, String primaryClinicianId, List<String> careTeam, DayRule dayRule, LocalDate startDate,
                             String registryKind, String registryRef) {}
    public record EnrolmentDetail(Enrolment enrolment, List<Visit> visits, Optional<Subscription> subscription, boolean chatOpen) {}

    public Page<Enrolment> enrolments(TenantContext ctx, String status, boolean mine, String patientId, String cursor, int limit) {
        authorize(ctx, READ_ROLES);
        // care-team members see their caseload; only an admin may list the whole facility
        String member = mine || !ctx.roles().contains("admin") ? ctx.actorId() : null;
        return tx.execute(ctx, () -> store.enrolments(ctx.tenantId(), ctx.allowedFacilityIds(), opt(status, "status", 20), member, opt(patientId, "patientId", 120), cursor, bound(limit)));
    }

    public EnrolmentDetail enrolment(TenantContext ctx, String id) {
        authorize(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            Enrolment e = loadEnrolment(ctx, id, false);
            teamAccess(ctx, e);
            return detail(ctx, e);
        });
    }

    private EnrolmentDetail detail(TenantContext ctx, Enrolment e) {
        return new EnrolmentDetail(e, store.visits(ctx.tenantId(), e.id()), store.openSubscriptionOf(ctx.tenantId(), e.id()),
                store.chatLink(ctx.tenantId(), e.id()).map(c -> c.closedAt() == null).orElse(false));
    }

    /** A clinician (or admin) enrols a patient: active at once, visits generated and booked through scheduling. */
    public EnrolmentDetail enrol(TenantContext ctx, EnrolInput in, String idemKey) {
        authorize(ctx, ENROL_ROLES);
        String k = key(idemKey);
        if (in == null) throw new CarePlanException(Kind.INVALID, "body is required");
        String pid = need(in.patientId(), "patientId", 120), tid = need(in.templateId(), "templateId", 120), fac = need(in.facilityId(), "facilityId", 64);
        String primary = opt(in.primaryClinicianId(), "primaryClinicianId", 120);
        if (primary == null) primary = ctx.actorId();
        List<String> team = team(in.careTeam());
        if (in.dayRule() == null) throw new CarePlanException(Kind.INVALID, "dayRule is required");
        registry(in.registryKind(), in.registryRef());
        facility(ctx, fac);
        String hash = IdempotencyKeys.sha256("cp-enrol|" + in + "|" + ctx.actorId());
        String primaryFinal = primary;
        Enrolment created = tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), k);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new CarePlanException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return loadEnrolment(ctx, prior.get().resultId(), false);   // facility-checked loader
            }
            Template t = loadTemplate(ctx, tid, false);
            if (!t.status().equals("published")) throw new CarePlanException(Kind.STATE_CONFLICT, "the template is not published");
            Offering o = store.offeringFor(ctx.tenantId(), tid, fac).filter(x -> x.status().equals("active"))
                    .orElseThrow(() -> new CarePlanException(Kind.NOT_CONFIGURED, "NOT_CONFIGURED: this facility has no active offering of the template"));
            capacity(ctx, o);
            TemplateVersion tv = store.version(ctx.tenantId(), tid, t.publishedVersionNo()).orElseThrow();
            valid(() -> { in.dayRule().requireFor(tv.definition().cadenceKind()); return null; });
            LocalDate start = in.startDate() == null ? LocalDate.now(ZoneOffset.UTC) : in.startDate();
            LocalDate end = tv.definition().durationMonths() == null ? null : start.plusMonths(tv.definition().durationMonths()).minusDays(1);
            Instant now = now();
            Enrolment e = new Enrolment(UUID.randomUUID().toString(), fac, pid, tid, tv.versionNo(), o.id(), "clinician", "active", primaryFinal, team, in.dayRule(), start, end,
                    opt(in.registryKind(), "registryKind", 20), opt(in.registryRef(), "registryRef", 120), null, null, 0, 0, ctx.actorId(), now, null, ctx.actorId(), now, 1);
            insertEnrolment(ctx, e);
            idempotency.remember(ctx.tenantId(), k, hash, e.id());
            audit.record(ctx, fac, "UPDATE_PATIENT", pid, "Care plan enrolment " + e.id() + " (template " + t.code() + " v" + tv.versionNo() + ") by clinician");
            events.publish(ctx, fac, "care_plan_enrolment", e.id(), "care_plans.enrolment.enrolled", json("enrolmentId", e.id(), "patientId", pid, "origin", "clinician"));
            return e;
        });
        generate(ctx, created.id());
        return tx.execute(ctx, () -> detail(ctx, loadEnrolment(ctx, created.id(), false)));
    }

    private void insertEnrolment(TenantContext ctx, Enrolment e) {
        try {
            store.insertEnrolment(ctx.tenantId(), e);
        } catch (org.springframework.dao.DuplicateKeyException d) {
            throw new CarePlanException(Kind.STATE_CONFLICT, "the patient already has an open enrolment in this plan at this facility");
        }
    }

    private void capacity(TenantContext ctx, Offering o) {
        if (o.capacity() != null && store.openEnrolmentCount(ctx.tenantId(), o.id()) >= o.capacity()) throw new CarePlanException(Kind.STATE_CONFLICT, "the offering is full (capacity " + o.capacity() + ")");
    }

    /** D5: a self-subscription waits (pending_acceptance) until a clinician accepts it and sets the day rule. Active only once paid (or not charged). */
    public EnrolmentDetail accept(TenantContext ctx, String id, Long ifMatch, String primaryClinicianId, List<String> careTeam, DayRule dayRule, LocalDate startDate) {
        authorize(ctx, Set.of("clinician"));
        long v = version(ifMatch);
        if (dayRule == null) throw new CarePlanException(Kind.INVALID, "dayRule is required");
        List<String> team = team(careTeam);
        String primary = opt(primaryClinicianId, "primaryClinicianId", 120);
        Enrolment done = tx.execute(ctx, () -> {
            Enrolment e = loadEnrolment(ctx, id, true);
            sameVersion(e.version(), v);
            if (!e.status().equals("pending_acceptance")) throw new CarePlanException(Kind.STATE_CONFLICT, "only a pending self-subscription can be accepted");
            TemplateVersion tv = store.version(ctx.tenantId(), e.templateId(), e.templateVersionNo()).orElseThrow();
            valid(() -> { dayRule.requireFor(tv.definition().cadenceKind()); return null; });
            Optional<Subscription> sub = store.openSubscriptionOf(ctx.tenantId(), e.id());
            boolean paid = sub.isEmpty() || sub.get().status().equals("active");
            if (!paid && sub.get().invoiceId() != null && billing.invoiceStatus(ctx, sub.get().invoiceId()).map("paid"::equals).orElse(false)) {
                activateSubscription(ctx, sub.get());
                paid = true;
            }
            LocalDate start = startDate == null ? LocalDate.now(ZoneOffset.UTC) : startDate;
            LocalDate end = tv.definition().durationMonths() == null ? null : start.plusMonths(tv.definition().durationMonths()).minusDays(1);
            Instant now = now();
            Enrolment n = new Enrolment(e.id(), e.facilityId(), e.patientId(), e.templateId(), e.templateVersionNo(), e.offeringId(), e.origin(), paid ? "active" : "pending_payment",
                    primary == null ? ctx.actorId() : primary, team, dayRule, start, end, e.registryKind(), e.registryRef(), null, null, 0, 0, ctx.actorId(), now, null, e.createdBy(), e.createdAt(), e.version() + 1);
            if (!store.updateEnrolment(ctx.tenantId(), n, v)) throw new CarePlanException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, e.facilityId(), "UPDATE_PATIENT", e.patientId(), "Care plan self-subscription " + e.id() + " accepted (" + n.status() + ")");
            events.publish(ctx, e.facilityId(), "care_plan_enrolment", e.id(), "care_plans.enrolment.accepted", json("enrolmentId", e.id(), "patientId", e.patientId(), "status", n.status()));
            return n;
        });
        if (done.status().equals("active")) generate(ctx, done.id());
        return tx.execute(ctx, () -> detail(ctx, loadEnrolment(ctx, id, false)));
    }

    /** pause, resume, withdraw, discharge, complete, decline. Closing cancels the future appointments, the subscription and the Health Chat (history kept). */
    public EnrolmentDetail transition(TenantContext ctx, String id, Long ifMatch, String action, String reason) {
        authorize(ctx, ENROL_ROLES);
        long v = version(ifMatch);
        String why = opt(reason, "reason", 500);
        Enrolment done = tx.execute(ctx, () -> {
            Enrolment e = loadEnrolment(ctx, id, true);
            teamAccess(ctx, e);
            sameVersion(e.version(), v);
            String to = valid(() -> CarePlans.transition(e.status(), action));
            Enrolment n = withStatus(e, to, why);
            if (!store.updateEnrolment(ctx.tenantId(), n, v)) throw new CarePlanException(Kind.VERSION_CONFLICT, "version mismatch");
            if (!CarePlans.OPEN.contains(to)) {
                store.openSubscriptionOf(ctx.tenantId(), e.id()).ifPresent(s -> cancelSubscription(ctx, s));
                store.chatLink(ctx.tenantId(), e.id()).filter(c -> c.closedAt() == null).ifPresent(c -> store.closeChat(ctx.tenantId(), e.id(), now()));
            }
            audit.record(ctx, e.facilityId(), "UPDATE_PATIENT", e.patientId(), "Care plan enrolment " + e.id() + " " + e.status() + " -> " + to);
            events.publish(ctx, e.facilityId(), "care_plan_enrolment", e.id(), "care_plans.enrolment." + to, json("enrolmentId", e.id(), "patientId", e.patientId(), "status", to));
            return n;
        });
        if (!done.status().equals("active")) cancelFutureVisits(ctx, done.id());
        else generate(ctx, done.id());
        return tx.execute(ctx, () -> detail(ctx, loadEnrolment(ctx, id, false)));
    }

    static Enrolment withStatus(Enrolment e, String to, String why) {
        return new Enrolment(e.id(), e.facilityId(), e.patientId(), e.templateId(), e.templateVersionNo(), e.offeringId(), e.origin(), to, e.primaryClinicianId(), e.careTeam(), e.dayRule(),
                e.startDate(), e.endDate(), e.registryKind(), e.registryRef(), e.nextVisitAt(), e.lastVisitAt(), e.missedCount(), e.seqBase(), e.acceptedBy(), e.acceptedAt(), why, e.createdBy(), e.createdAt(), e.version() + 1);
    }

    void cancelSubscription(TenantContext ctx, Subscription s) {
        store.updateSubscription(ctx.tenantId(), new Subscription(s.id(), s.enrolmentId(), s.offeringId(), s.facilityId(), s.patientId(), "cancelled", s.amountXaf(), s.billingPeriod(), s.periodStart(),
                s.periodEnd(), s.invoiceId(), s.paidInvoiceId(), s.collectionId(), s.remindedAt(), s.createdAt(), s.version() + 1), s.version());
        events.publish(ctx, s.facilityId(), "care_plan_subscription", s.id(), "care_plans.subscription.cancelled", json("subscriptionId", s.id(), "enrolmentId", s.enrolmentId()));
    }

    /** Change "their day": future open visits are cancelled and the plan is regenerated from the new rule (numbering continues after the last visit). */
    public EnrolmentDetail changeDay(TenantContext ctx, String id, Long ifMatch, DayRule rule, LocalDate from) {
        authorize(ctx, DAY_ROLES);
        long v = version(ifMatch);
        if (rule == null) throw new CarePlanException(Kind.INVALID, "dayRule is required");
        tx.execute(ctx, () -> {
            Enrolment e = loadEnrolment(ctx, id, true);
            teamAccess(ctx, e);
            sameVersion(e.version(), v);
            if (!Set.of("active", "paused", "pending_payment").contains(e.status())) throw new CarePlanException(Kind.STATE_CONFLICT, "enrolment is " + e.status());
            TemplateVersion tv = store.version(ctx.tenantId(), e.templateId(), e.templateVersionNo()).orElseThrow();
            valid(() -> { rule.requireFor(tv.definition().cadenceKind()); return null; });
            int maxSeq = store.visits(ctx.tenantId(), e.id()).stream().mapToInt(Visit::seq).max().orElse(0);
            LocalDate start = from == null ? LocalDate.now(ZoneOffset.UTC) : from;
            Enrolment n = new Enrolment(e.id(), e.facilityId(), e.patientId(), e.templateId(), e.templateVersionNo(), e.offeringId(), e.origin(), e.status(), e.primaryClinicianId(), e.careTeam(), rule,
                    start, e.endDate(), e.registryKind(), e.registryRef(), null, e.lastVisitAt(), e.missedCount(), maxSeq, e.acceptedBy(), e.acceptedAt(), e.statusReason(), e.createdBy(), e.createdAt(), e.version() + 1);
            if (!store.updateEnrolment(ctx.tenantId(), n, v)) throw new CarePlanException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, e.facilityId(), "BOOK_RESOURCE", e.id(), "Care plan day rule changed for enrolment " + e.id());
            events.publish(ctx, e.facilityId(), "care_plan_enrolment", e.id(), "care_plans.enrolment.day_changed", json("enrolmentId", e.id()));
            return null;
        });
        cancelFutureVisits(ctx, id);
        generate(ctx, id);
        return tx.execute(ctx, () -> detail(ctx, loadEnrolment(ctx, id, false)));
    }

    // ------------------------------------------------------------------------------------------------ generator ("their day")
    /**
     * Inserts the planned visits up to the facility horizon (idempotent by seq) and books each open future one through scheduling, one appointment per call in its
     * own transaction (a full slot leaves that visit planned with the reason; the others still book). Runs with the caller's context (clinician) or the job's (system).
     */
    public int generate(TenantContext ctx, String enrolmentId) {
        List<Visit> toBook = tx.execute(ctx, () -> {
            Enrolment e = store.enrolment(ctx.tenantId(), enrolmentId, false).orElse(null);
            if (e == null || !e.status().equals("active") || e.dayRule() == null || !ctx.canAccessFacility(e.facilityId())) return List.<Visit>of();
            Optional<String> h = store.setting(ctx.tenantId(), e.facilityId(), "generation_horizon_weeks");
            if (h.isEmpty()) return List.<Visit>of();   // UNSET: nothing generated (activation of the offering requires it)
            int weeks = Math.min(MAX_HORIZON_WEEKS, Integer.parseInt(h.get()));
            TemplateVersion tv = store.version(ctx.tenantId(), e.templateId(), e.templateVersionNo()).orElseThrow();
            LocalDate today = LocalDate.now(ZoneOffset.UTC);
            for (var pd : CarePlans.plannedDates(tv.definition(), e.dayRule(), e.startDate(), today.plusWeeks(weeks), e.endDate())) {
                int seq = e.seqBase() + pd.seq();
                String vid = UUID.nameUUIDFromBytes((ctx.tenantId() + "|" + e.id() + "|" + seq).getBytes(StandardCharsets.UTF_8)).toString();
                store.insertVisitIfAbsent(ctx.tenantId(), new Visit(vid, e.id(), e.facilityId(), seq, e.dayRule().at(pd.date()), null, "planned", null, false, null, 0, null, 1));
            }
            Instant now = now();
            List<Visit> open = store.visits(ctx.tenantId(), e.id()).stream().filter(x -> x.status().equals("planned") && x.appointmentId() == null && x.plannedAt().isAfter(now)).toList();
            refreshNext(ctx, e);
            return open;
        });
        int booked = 0;
        for (Visit x : toBook) if (book(ctx, x)) booked++;
        if (booked > 0) tx.execute(ctx, () -> { store.enrolment(ctx.tenantId(), enrolmentId, false).ifPresent(e -> refreshNext(ctx, e)); return null; });
        return booked;
    }

    private boolean book(TenantContext ctx, Visit x) {
        Enrolment e = tx.execute(ctx, () -> store.enrolment(ctx.tenantId(), x.enrolmentId(), false).orElseThrow());
        Offering o = tx.execute(ctx, () -> store.offering(ctx.tenantId(), e.offeringId()).orElseThrow());
        int minutes = o.slotMinutes() == null ? 30 : o.slotMinutes();
        String apptId = null, error = null;
        try {
            if (o.visitTypeCode() == null) throw new IllegalStateException("offering has no visit type");
            apptId = scheduling.book(ctx, e.facilityId(), e.patientId(), o.visitTypeCode(), e.primaryClinicianId(), x.plannedAt(), x.plannedAt().plus(minutes, ChronoUnit.MINUTES), "cp-visit-" + x.id()).appointmentId();
        } catch (RuntimeException ex) {
            error = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            if (error.length() > 300) error = error.substring(0, 300);
        }
        String appt = apptId, err = error;
        return tx.execute(ctx, () -> {
            Visit cur = store.visit(ctx.tenantId(), x.id()).orElseThrow();
            if (!cur.status().equals("planned")) return false;
            Visit n = new Visit(cur.id(), cur.enrolmentId(), cur.facilityId(), cur.seq(), cur.plannedAt(), appt, appt == null ? "planned" : "booked", err, false, null, 0, null, cur.version() + 1);
            store.updateVisit(ctx.tenantId(), n, cur.version());
            if (appt != null) events.publish(ctx, cur.facilityId(), "care_plan_visit", cur.id(), "care_plans.visit.booked", json("enrolmentId", cur.enrolmentId(), "visitId", cur.id(), "appointmentId", appt));
            return appt != null;
        });
    }

    void refreshNext(TenantContext ctx, Enrolment e) {
        Instant now = now();
        var vs = store.visits(ctx.tenantId(), e.id());
        Instant next = vs.stream().filter(x -> Set.of("planned", "booked").contains(x.status()) && x.plannedAt().isAfter(now)).map(Visit::plannedAt).min(Instant::compareTo).orElse(null);
        Instant last = vs.stream().filter(x -> x.status().equals("attended")).map(Visit::plannedAt).max(Instant::compareTo).orElse(null);
        if (java.util.Objects.equals(next, e.nextVisitAt()) && java.util.Objects.equals(last, e.lastVisitAt())) return;
        Enrolment n = new Enrolment(e.id(), e.facilityId(), e.patientId(), e.templateId(), e.templateVersionNo(), e.offeringId(), e.origin(), e.status(), e.primaryClinicianId(), e.careTeam(), e.dayRule(),
                e.startDate(), e.endDate(), e.registryKind(), e.registryRef(), next, last, e.missedCount(), e.seqBase(), e.acceptedBy(), e.acceptedAt(), e.statusReason(), e.createdBy(), e.createdAt(), e.version() + 1);
        store.updateEnrolment(ctx.tenantId(), n, e.version());
    }

    /** Future planned/booked visits become cancelled; their appointments are cancelled through scheduling (outside this module's transaction). */
    void cancelFutureVisits(TenantContext ctx, String enrolmentId) {
        Instant now = now();
        List<Visit> future = tx.execute(ctx, () -> {
            List<Visit> out = new ArrayList<>();
            for (Visit x : store.visits(ctx.tenantId(), enrolmentId)) {
                if (!Set.of("planned", "booked").contains(x.status()) || !x.plannedAt().isAfter(now)) continue;
                Visit n = new Visit(x.id(), x.enrolmentId(), x.facilityId(), x.seq(), x.plannedAt(), x.appointmentId(), "cancelled", x.bookingError(), x.appointmentId() != null, x.missedAt(), x.escalationStep(), x.followUpId(), x.version() + 1);
                if (store.updateVisit(ctx.tenantId(), n, x.version())) out.add(n);
            }
            store.enrolment(ctx.tenantId(), enrolmentId, false).ifPresent(e -> refreshNext(ctx, e));
            return out;
        });
        for (Visit x : future) cancelAppointment(ctx, x);
    }

    void cancelAppointment(TenantContext ctx, Visit x) {
        if (x.appointmentId() == null) return;
        try {
            scheduling.cancel(ctx, x.appointmentId(), "care plan ended or day changed");
            tx.execute(ctx, () -> {
                store.visit(ctx.tenantId(), x.id()).ifPresent(c -> store.updateVisit(ctx.tenantId(), new Visit(c.id(), c.enrolmentId(), c.facilityId(), c.seq(), c.plannedAt(), c.appointmentId(), c.status(),
                        c.bookingError(), false, c.missedAt(), c.escalationStep(), c.followUpId(), c.version() + 1), c.version()));
                return null;
            });
        } catch (RuntimeException ignored) {
            // stays cancel_pending; the job retries
        }
    }

    // =================================================================================================== visits, checks
    public List<Visit> visits(TenantContext ctx, String enrolmentId) {
        authorize(ctx, READ_ROLES);
        return tx.execute(ctx, () -> { teamAccess(ctx, loadEnrolment(ctx, enrolmentId, false)); return store.visits(ctx.tenantId(), enrolmentId); });
    }

    /** attended / missed / excused, recorded by the care team (If-Match = visit version). */
    public Visit visitTransition(TenantContext ctx, String enrolmentId, String visitId, Long ifMatch, String action) {
        authorize(ctx, VISIT_ROLES);
        long v = version(ifMatch);
        return tx.execute(ctx, () -> {
            Enrolment e = loadEnrolment(ctx, enrolmentId, true);
            teamAccess(ctx, e);
            Visit x = store.visit(ctx.tenantId(), visitId).filter(y -> y.enrolmentId().equals(enrolmentId)).orElseThrow(() -> new CarePlanException(Kind.NOT_FOUND, "visit not found"));
            sameVersion(x.version(), v);
            String to = valid(() -> CarePlans.visitTransition(x.status(), action));
            Visit n = new Visit(x.id(), x.enrolmentId(), x.facilityId(), x.seq(), x.plannedAt(), x.appointmentId(), to, x.bookingError(), x.cancelPending(), to.equals("missed") ? now() : x.missedAt(),
                    x.escalationStep(), x.followUpId(), x.version() + 1);
            if (!store.updateVisit(ctx.tenantId(), n, v)) throw new CarePlanException(Kind.VERSION_CONFLICT, "version mismatch");
            if (to.equals("missed")) bumpMissed(ctx, e);
            else refreshNext(ctx, store.enrolment(ctx.tenantId(), enrolmentId, false).orElseThrow());
            audit.record(ctx, e.facilityId(), "CREATE_ENCOUNTER", x.id(), "Care plan visit " + x.seq() + " of enrolment " + e.id() + " " + x.status() + " -> " + to);
            events.publish(ctx, e.facilityId(), "care_plan_visit", x.id(), "care_plans.visit." + to, json("enrolmentId", e.id(), "visitId", x.id(), "patientId", e.patientId()));
            return n;
        });
    }

    void bumpMissed(TenantContext ctx, Enrolment e) {
        Enrolment cur = store.enrolment(ctx.tenantId(), e.id(), true).orElseThrow();
        Enrolment n = new Enrolment(cur.id(), cur.facilityId(), cur.patientId(), cur.templateId(), cur.templateVersionNo(), cur.offeringId(), cur.origin(), cur.status(), cur.primaryClinicianId(), cur.careTeam(),
                cur.dayRule(), cur.startDate(), cur.endDate(), cur.registryKind(), cur.registryRef(), cur.nextVisitAt(), cur.lastVisitAt(), cur.missedCount() + 1, cur.seqBase(), cur.acceptedBy(), cur.acceptedAt(),
                cur.statusReason(), cur.createdBy(), cur.createdAt(), cur.version() + 1);
        store.updateEnrolment(ctx.tenantId(), n, cur.version());
    }

    public record CheckValue(String code, BigDecimal valueNum, String valueText, String source, String sourceRef) {}

    /** Values of the template's configured checks for one visit (or between visits when visitId is null). Unknown codes are refused. Idempotent on the key. */
    public List<CheckResult> recordChecks(TenantContext ctx, String enrolmentId, String visitId, List<CheckValue> values, String idemKey) {
        authorize(ctx, VISIT_ROLES);
        String k = key(idemKey);
        if (values == null || values.isEmpty() || values.size() > 40) throw new CarePlanException(Kind.INVALID, "values: 1 to 40 entries");
        String hash = IdempotencyKeys.sha256("cp-checks|" + enrolmentId + "|" + visitId + "|" + values);
        return tx.execute(ctx, () -> {
            Enrolment e = loadEnrolment(ctx, enrolmentId, false);
            teamAccess(ctx, e);
            var prior = idempotency.find(ctx.tenantId(), k);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new CarePlanException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return store.checks(ctx.tenantId(), loadEnrolment(ctx, enrolmentId, false).id()).stream().filter(c -> c.id().startsWith(prior.get().resultId())).toList();
            }
            if (!Set.of("active", "paused").contains(e.status())) throw new CarePlanException(Kind.STATE_CONFLICT, "enrolment is " + e.status());
            if (visitId != null && store.visit(ctx.tenantId(), visitId).filter(x -> x.enrolmentId().equals(enrolmentId)).isEmpty()) throw new CarePlanException(Kind.NOT_FOUND, "visit not found");
            Map<String, Check> defs = new LinkedHashMap<>();
            store.version(ctx.tenantId(), e.templateId(), e.templateVersionNo()).orElseThrow().checks().forEach(c -> defs.put(c.code(), c));
            String batch = UUID.randomUUID().toString();
            Instant now = now();
            List<CheckResult> out = new ArrayList<>();
            int i = 0;
            for (CheckValue cv : values) {
                Check def = defs.get(cv.code());
                if (def == null) throw new CarePlanException(Kind.INVALID, "check " + cv.code() + " is not configured in this plan");
                if (def.kind().equals("numeric") && cv.valueNum() == null) throw new CarePlanException(Kind.INVALID, "check " + cv.code() + " needs valueNum");
                if (!def.kind().equals("numeric") && opt(cv.valueText(), "valueText", 500) == null) throw new CarePlanException(Kind.INVALID, "check " + cv.code() + " needs valueText");
                String src = cv.source() == null ? "manual" : cv.source();
                if (!Set.of("manual", "vitals", "lab").contains(src)) throw new CarePlanException(Kind.INVALID, "source must be manual, vitals or lab");
                CheckResult r = new CheckResult(batch + "-" + (i++), enrolmentId, visitId, cv.code(), cv.valueNum(), opt(cv.valueText(), "valueText", 500), src, opt(cv.sourceRef(), "sourceRef", 200), ctx.actorId(), now);
                store.insertCheck(ctx.tenantId(), r);
                out.add(r);
            }
            idempotency.remember(ctx.tenantId(), k, hash, batch);
            audit.record(ctx, e.facilityId(), "CREATE_ENCOUNTER", e.id(), "Care plan checks recorded (" + out.size() + ") for enrolment " + e.id());
            events.publish(ctx, e.facilityId(), "care_plan_enrolment", e.id(), "care_plans.checks.recorded", json("enrolmentId", e.id(), "count", out.size()));
            return out;
        });
    }

    // =================================================================================================== progress
    public record Point(Instant at, BigDecimal valueNum, String valueText, String source) {}
    public record Trend(String code, String labelEn, String labelFr, String kind, String unit, BigDecimal targetLow, BigDecimal targetHigh, String targetNote, boolean verificationRequired, List<Point> points) {}
    public record Progress(String enrolmentId, String registryKind, String registryRef, int visitsDue, int visitsAttended, int visitsMissed, Integer attendancePercent,
                           int refillsDue, int refillsCollected, int refillsMissed, Integer refillAdherencePercent, boolean targetsVerified, List<Trend> trends) {}

    public Progress progress(TenantContext ctx, String enrolmentId) {
        authorize(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            Enrolment e = loadEnrolment(ctx, enrolmentId, false);
            teamAccess(ctx, e);
            audit.record(ctx, e.facilityId(), "UPDATE_PATIENT", e.patientId(), "Care plan progress read for enrolment " + e.id());
            return progressOf(ctx, e);
        });
    }

    /** Trends of the configured checks; targets only when the version is verified, otherwise "verification required" and no band. */
    Progress progressOf(TenantContext ctx, Enrolment e) {
        TemplateVersion tv = store.version(ctx.tenantId(), e.templateId(), e.templateVersionNo()).orElseThrow();
        var results = store.checks(ctx.tenantId(), e.id());
        List<Trend> trends = new ArrayList<>();
        for (Check c : tv.checks()) {
            List<Point> pts = results.stream().filter(r -> r.checkCode().equals(c.code())).map(r -> new Point(r.recordedAt(), r.valueNum(), r.valueText(), r.source())).toList();
            boolean v = tv.verified();
            trends.add(new Trend(c.code(), c.labelEn(), c.labelFr(), c.kind(), c.unit(), v ? c.targetLow() : null, v ? c.targetHigh() : null, c.targetNote(), !v, pts));
        }
        Instant now = now();
        var visits = store.visits(ctx.tenantId(), e.id());
        int attended = (int) visits.stream().filter(x -> x.status().equals("attended")).count(), missed = (int) visits.stream().filter(x -> x.status().equals("missed")).count();
        int due = (int) visits.stream().filter(x -> !x.status().equals("cancelled") && !x.status().equals("excused") && !x.plannedAt().isAfter(now)).count();
        var refills = store.refills(ctx.tenantId(), e.id());
        int rc = (int) refills.stream().filter(r -> r.status().equals("collected")).count(), rm = (int) refills.stream().filter(r -> r.status().equals("missed")).count();
        return new Progress(e.id(), e.registryKind(), e.registryRef(), due, attended, missed, attended + missed == 0 ? null : Math.round(100f * attended / (attended + missed)),
                refills.size(), rc, rm, rc + rm == 0 ? null : Math.round(100f * rc / (rc + rm)), tv.verified(), trends);
    }

    // =================================================================================================== caseload, reviews, refills
    public record CaseloadItem(Visit visit, String patientId, String templateId, String primaryClinicianId, String enrolmentStatus) {}
    public record CaseloadSummary(int dueToday, int overdue, int reviewsDue, int pendingAcceptance) {}

    public List<CaseloadItem> due(TenantContext ctx, Instant from, Instant to, boolean all) {
        authorize(ctx, READ_ROLES);
        Instant f = from == null ? LocalDate.now(ZoneOffset.UTC).atStartOfDay().toInstant(ZoneOffset.UTC) : from, t = to == null ? f.plus(1, ChronoUnit.DAYS) : to;
        if (!t.isAfter(f) || f.plus(32, ChronoUnit.DAYS).isBefore(t)) throw new CarePlanException(Kind.INVALID, "to must be after from and at most 31 days later");
        return tx.execute(ctx, () -> items(ctx, store.dueVisits(ctx.tenantId(), ctx.allowedFacilityIds(), member(ctx, all), f, t, Set.of("planned", "booked", "attended"), 200)));
    }

    public List<CaseloadItem> overdue(TenantContext ctx, boolean all) {
        authorize(ctx, READ_ROLES);
        return tx.execute(ctx, () -> items(ctx, store.dueVisits(ctx.tenantId(), ctx.allowedFacilityIds(), member(ctx, all), Instant.EPOCH, now(), Set.of("missed"), 200)));
    }

    public CaseloadSummary summary(TenantContext ctx) {
        authorize(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            String m = member(ctx, false);
            Instant f = LocalDate.now(ZoneOffset.UTC).atStartOfDay().toInstant(ZoneOffset.UTC);
            int dueToday = store.dueVisits(ctx.tenantId(), ctx.allowedFacilityIds(), m, f, f.plus(1, ChronoUnit.DAYS), Set.of("planned", "booked"), 500).size();
            int overdue = store.dueVisits(ctx.tenantId(), ctx.allowedFacilityIds(), m, Instant.EPOCH, now(), Set.of("missed"), 500).size();
            int reviews = store.dueReviews(ctx.tenantId(), ctx.allowedFacilityIds(), m, 500).size();
            int pending = store.enrolments(ctx.tenantId(), ctx.allowedFacilityIds(), "pending_acceptance", null, null, null, 200).items().size();
            return new CaseloadSummary(dueToday, overdue, reviews, pending);
        });
    }

    private static String member(TenantContext ctx, boolean all) { return all && ctx.roles().contains("admin") ? null : ctx.actorId(); }

    private List<CaseloadItem> items(TenantContext ctx, List<Visit> vs) {
        Map<String, Enrolment> cache = new LinkedHashMap<>();
        List<CaseloadItem> out = new ArrayList<>();
        for (Visit x : vs) {
            Enrolment e = cache.computeIfAbsent(x.enrolmentId(), id -> store.enrolment(ctx.tenantId(), id, false).orElse(null));
            if (e != null && ctx.canAccessFacility(e.facilityId())) out.add(new CaseloadItem(x, e.patientId(), e.templateId(), e.primaryClinicianId(), e.status()));
        }
        return out;
    }

    public List<Review> dueReviews(TenantContext ctx, boolean all) {
        authorize(ctx, READ_ROLES);
        return tx.execute(ctx, () -> store.dueReviews(ctx.tenantId(), ctx.allowedFacilityIds(), member(ctx, all), 200));
    }

    public List<Review> reviewsOf(TenantContext ctx, String enrolmentId) {
        authorize(ctx, READ_ROLES);
        return tx.execute(ctx, () -> { teamAccess(ctx, loadEnrolment(ctx, enrolmentId, false)); return store.reviewsOf(ctx.tenantId(), enrolmentId); });
    }

    /** Opens (or returns) this month's review of the enrolment (the job also creates them monthly). */
    public Review openReview(TenantContext ctx, String enrolmentId, String period) {
        authorize(ctx, REVIEW_SIGN_ROLES);
        String p = period == null ? java.time.YearMonth.now(ZoneOffset.UTC).toString() : period;
        if (!p.matches("[0-9]{4}-[0-9]{2}")) throw new CarePlanException(Kind.INVALID, "period must be yyyy-mm");
        return tx.execute(ctx, () -> {
            Enrolment e = loadEnrolment(ctx, enrolmentId, false);
            teamAccess(ctx, e);
            if (createReview(ctx, e, p)) audit.record(ctx, e.facilityId(), "CREATE_ENCOUNTER", e.id(), "Care plan review " + p + " opened");
            return store.reviewsOf(ctx.tenantId(), enrolmentId).stream().filter(r -> r.period().equals(p)).findFirst().orElseThrow();
        });
    }

    boolean createReview(TenantContext ctx, Enrolment e, String period) {
        String id = UUID.nameUUIDFromBytes((ctx.tenantId() + "|review|" + e.id() + "|" + period).getBytes(StandardCharsets.UTF_8)).toString();
        boolean created = store.insertReviewIfAbsent(ctx.tenantId(), new Review(id, e.id(), e.facilityId(), period, "due", null, null, null, null, null, now(), 1));
        if (created) events.publish(ctx, e.facilityId(), "care_plan_review", id, "care_plans.review.due", json("enrolmentId", e.id(), "reviewId", id, "period", period));
        return created;
    }

    /** Signs a review; an optional follow-up (outpatient follow_up, origin care_plan) is raised once. */
    public Review signReview(TenantContext ctx, String reviewId, Long ifMatch, String summary, String decisions, LocalDate followUpDue, String followUpReason) {
        authorize(ctx, REVIEW_SIGN_ROLES);
        long v = version(ifMatch);
        String sum = need(summary, "summary", 4000), dec = opt(decisions, "decisions", 4000), fr = opt(followUpReason, "followUpReason", 600);
        if ((followUpDue == null) != (fr == null)) throw new CarePlanException(Kind.INVALID, "followUpDue and followUpReason go together");
        return tx.execute(ctx, () -> {
            Review r = store.review(ctx.tenantId(), reviewId).orElseThrow(() -> new CarePlanException(Kind.NOT_FOUND, "review not found"));
            Enrolment e = loadEnrolment(ctx, r.enrolmentId(), false);
            teamAccess(ctx, e);
            sameVersion(r.version(), v);
            if (!r.status().equals("due")) throw new CarePlanException(Kind.STATE_CONFLICT, "review is already signed");
            String fu = fr == null ? null : followUps.create(ctx, e.id(), e.patientId(), followUpDue, fr, e.primaryClinicianId());
            Review n = new Review(r.id(), r.enrolmentId(), r.facilityId(), r.period(), "signed", sum, dec, fu, ctx.actorId(), now(), r.createdAt(), r.version() + 1);
            if (!store.updateReview(ctx.tenantId(), n, v)) throw new CarePlanException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, e.facilityId(), "CREATE_ENCOUNTER", r.id(), "Care plan review " + r.period() + " signed for enrolment " + e.id());
            events.publish(ctx, e.facilityId(), "care_plan_review", r.id(), "care_plans.review.signed", json("enrolmentId", e.id(), "reviewId", r.id(), "followUpId", fu));
            return n;
        });
    }

    public List<Refill> refills(TenantContext ctx, String enrolmentId) {
        authorize(ctx, REFILL_READ_ROLES);
        return tx.execute(ctx, () -> {
            Enrolment e = loadEnrolment(ctx, enrolmentId, false);
            if (!ctx.roles().contains("pharmacist")) teamAccess(ctx, e);   // D9: pharmacist read-only refill view at the same tenant (facility-scoped)
            return store.refills(ctx.tenantId(), enrolmentId);
        });
    }

    public Refill collectRefill(TenantContext ctx, String enrolmentId, String refillId, Long ifMatch, String dispenseRef) {
        authorize(ctx, REFILL_WRITE_ROLES);
        long v = version(ifMatch);
        String ref = opt(dispenseRef, "dispenseRef", 200);
        return tx.execute(ctx, () -> {
            Enrolment e = loadEnrolment(ctx, enrolmentId, false);
            if (!ctx.roles().contains("pharmacist")) teamAccess(ctx, e);
            Refill r = store.refill(ctx.tenantId(), refillId).filter(x -> x.enrolmentId().equals(enrolmentId)).orElseThrow(() -> new CarePlanException(Kind.NOT_FOUND, "refill not found"));
            sameVersion(r.version(), v);
            if (r.status().equals("collected")) throw new CarePlanException(Kind.STATE_CONFLICT, "refill already collected");
            Refill n = new Refill(r.id(), r.enrolmentId(), r.dueDate(), "collected", now(), ref, ctx.actorId(), r.version() + 1);
            if (!store.updateRefill(ctx.tenantId(), n, v)) throw new CarePlanException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, e.facilityId(), "DISPENSE_INVENTORY", r.id(), "Care plan refill collected (enrolment " + e.id() + ")");
            events.publish(ctx, e.facilityId(), "care_plan_refill", r.id(), "care_plans.refill.collected", json("enrolmentId", e.id(), "refillId", r.id()));
            return n;
        });
    }

    /** Cashier / admin billing view: subscriptions only (no clinical content). */
    public Page<Subscription> subscriptions(TenantContext ctx, String status, String cursor, int limit) {
        authorize(ctx, BILLING_ROLES);
        return tx.execute(ctx, () -> store.subscriptions(ctx.tenantId(), ctx.allowedFacilityIds(), opt(status, "status", 20), cursor, bound(limit)));
    }

    void activateSubscription(TenantContext ctx, Subscription s) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Enrolment e = store.enrolment(ctx.tenantId(), s.enrolmentId(), false).orElseThrow();
        Integer months = store.version(ctx.tenantId(), e.templateId(), e.templateVersionNo()).orElseThrow().definition().durationMonths();
        LocalDate start = s.periodEnd() != null && s.paidInvoiceId() != null && !s.periodEnd().isBefore(today) ? s.periodEnd().plusDays(1) : today;
        Subscription n = new Subscription(s.id(), s.enrolmentId(), s.offeringId(), s.facilityId(), s.patientId(), "active", s.amountXaf(), s.billingPeriod(), start, CarePlans.periodEnd(s.billingPeriod(), start, months),
                s.invoiceId(), s.invoiceId(), s.collectionId(), null, s.createdAt(), s.version() + 1);
        if (!store.updateSubscription(ctx.tenantId(), n, s.version())) throw new CarePlanException(Kind.VERSION_CONFLICT, "subscription changed concurrently");
        events.publish(ctx, s.facilityId(), "care_plan_subscription", s.id(), "care_plans.subscription.active", json("subscriptionId", s.id(), "enrolmentId", s.enrolmentId(), "periodEnd", String.valueOf(n.periodEnd())));
    }

    // =================================================================================================== Health Chat (staff)
    public record ChatView(String enrolmentId, boolean open, String bannerEn, String bannerFr, String emergencyNumber, String replyTimeEn, String replyTimeFr, Page<Chat.Message> messages,
                           List<Disclosure> shares) {}

    /** A care-team clinician opens the enrolment's Health Chat (D7). */
    public ChatView openChat(TenantContext ctx, String enrolmentId) {
        authorize(ctx, Set.of("clinician"));
        return tx.execute(ctx, () -> {
            Enrolment e = loadEnrolment(ctx, enrolmentId, true);
            teamAccess(ctx, e);
            if (!e.status().equals("active")) throw new CarePlanException(Kind.STATE_CONFLICT, "a Health Chat needs an active enrolment");
            var link = store.chatLink(ctx.tenantId(), e.id());
            if (link.isEmpty() || link.get().closedAt() != null) {
                store.openChat(ctx.tenantId(), e.id(), ctx.actorId(), now());
                audit.record(ctx, e.facilityId(), "UPDATE_PATIENT", e.patientId(), "Health Chat opened for care plan " + e.id());
                events.publish(ctx, e.facilityId(), "care_plan_enrolment", e.id(), "care_plans.chat.opened", json("enrolmentId", e.id()));
            }
            return chatView(ctx, e, null, 50, true);
        });
    }

    public ChatView chatThread(TenantContext ctx, String enrolmentId, String cursor, int limit) {
        authorize(ctx, CHAT_ROLES);
        return tx.execute(ctx, () -> {
            Enrolment e = loadEnrolment(ctx, enrolmentId, false);
            if (!e.onTeam(ctx.actorId())) throw new CarePlanException(Kind.FORBIDDEN, "not on this patient's care team");
            facility(ctx, e.facilityId());
            chat.markRead(ctx, e.id(), false);
            store.markDisclosuresViewed(ctx.tenantId(), e.id(), ctx.actorId(), now());
            audit.record(ctx, e.facilityId(), "UPDATE_PATIENT", e.patientId(), "Health Chat read by care team (care plan " + e.id() + ")");
            return chatView(ctx, e, cursor, limit, true);
        });
    }

    public Chat.Message chatPost(TenantContext ctx, String enrolmentId, String body, String idemKey) {
        authorize(ctx, CHAT_ROLES);
        String k = key(idemKey);
        String b = need(body, "body", 4000);
        String hash = IdempotencyKeys.sha256("cp-chat-staff|" + enrolmentId + "|" + b);
        return tx.execute(ctx, () -> {
            Enrolment e = loadEnrolment(ctx, enrolmentId, false);
            if (!e.onTeam(ctx.actorId())) throw new CarePlanException(Kind.FORBIDDEN, "not on this patient's care team");
            var prior = idempotency.find(ctx.tenantId(), k);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new CarePlanException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return findMessage(ctx, loadEnrolment(ctx, enrolmentId, false).id(), prior.get().resultId());
            }
            requireOpenChat(ctx, e);
            Chat.Message m = chat.post(ctx, e.facilityId(), e.patientId(), e.id(), false, b, null, null);
            idempotency.remember(ctx.tenantId(), k, hash, m.id());
            return m;
        });
    }

    Chat.Message findMessage(TenantContext ctx, String enrolmentId, String id) {
        return chat.thread(ctx, enrolmentId, null, 200).items().stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow(() -> new CarePlanException(Kind.NOT_FOUND, "message not found"));
    }

    void requireOpenChat(TenantContext ctx, Enrolment e) {
        if (!e.status().equals("active")) throw new CarePlanException(Kind.STATE_CONFLICT, "the Health Chat is closed (enrolment " + e.status() + ")");
        if (store.chatLink(ctx.tenantId(), e.id()).filter(c -> c.closedAt() == null).isEmpty()) throw new CarePlanException(Kind.STATE_CONFLICT, "the Health Chat has not been opened");
    }

    ChatView chatView(TenantContext ctx, Enrolment e, String cursor, int limit, boolean staff) {
        Map<String, String> s = store.settings(ctx.tenantId(), e.facilityId());
        boolean open = e.status().equals("active") && store.chatLink(ctx.tenantId(), e.id()).filter(c -> c.closedAt() == null).isPresent();
        return new ChatView(e.id(), open, s.get("chat_banner_en"), s.get("chat_banner_fr"), s.get("emergency_number"), s.get("reply_time_en"), s.get("reply_time_fr"),
                chat.thread(ctx, e.id(), cursor, bound(limit)), store.disclosures(ctx.tenantId(), e.id()));
    }

    // =================================================================================================== internals
    Template loadTemplate(TenantContext ctx, String id, boolean forUpdate) {
        return store.template(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new CarePlanException(Kind.NOT_FOUND, "template not found"));
    }

    Offering loadOffering(TenantContext ctx, String id) {
        Offering o = store.offering(ctx.tenantId(), id).orElseThrow(() -> new CarePlanException(Kind.NOT_FOUND, "offering not found"));
        facility(ctx, o.facilityId());
        return o;
    }

    Enrolment loadEnrolment(TenantContext ctx, String id, boolean forUpdate) {
        Enrolment e = store.enrolment(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new CarePlanException(Kind.NOT_FOUND, "enrolment not found"));
        facility(ctx, e.facilityId());
        return e;
    }

    private static List<String> team(List<String> in) {
        if (in == null) return List.of();
        if (in.size() > 20) throw new CarePlanException(Kind.INVALID, "at most 20 care team members");
        List<String> out = new ArrayList<>();
        for (String s : in) { String v = opt(s, "careTeam", 120); if (v != null && !out.contains(v)) out.add(v); }
        return List.copyOf(out);
    }

    private static void registry(String kind, String ref) {
        if ((kind == null) != (ref == null)) throw new CarePlanException(Kind.INVALID, "registryKind and registryRef go together");
        if (kind != null && !CarePlans.REGISTRY_KINDS.contains(kind)) throw new CarePlanException(Kind.INVALID, "registryKind must be ncd, hiv, pregnancy or tb");
    }

    Store store() { return store; }
    Scheduling scheduling() { return scheduling; }
    Events events() { return events; }
    Billing billing() { return billing; }
    Chat chat() { return chat; }
    FollowUps followUps() { return followUps; }
    TenantScopedTransactions tx() { return tx; }
    AuditRecorder audit() { return audit; }
    IdempotencyKeys idempotency() { return idempotency; }
    TenantFeatureFlags flags() { return flags; }
}
