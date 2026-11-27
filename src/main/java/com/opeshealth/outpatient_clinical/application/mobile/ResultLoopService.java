package com.opeshealth.outpatient_clinical.application.mobile;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerReadModel.Acknowledgement;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerReadModel.Communication;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerReadModel.Cover;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerReadModel.Due;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerReadModel.EscalationSetting;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerReadModel.Routing;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Closed-loop results (audit C-12), flag api.mobile_practitioner.
 * <ul>
 * <li>Result loop view: ordering clinician, active covers, acknowledgements, whether the caller may acknowledge, the lab's critical-call log (who called whom,
 * role, time, read-back) and the routing/escalation trail. A critical result counts as COMMUNICATED only when a call with confirmed read-back is logged.</li>
 * <li>Covers: a clinician names a covering clinician or delegate for their results (an admin may do it for anyone). Ended, never deleted.</li>
 * <li>Escalation setting: the clinic's interval and next-level recipient (named actor, or the on-call holders of a role), optional delay before the next level and
 * optional charge person. No interval is shipped (clinical policy, verification required); a missing next-level delay means 0 (verification required).</li>
 * <li>Job ({@link #route}): released results are routed to the ordering clinician's active covers (level 0). Unacknowledged CRITICAL results then climb the ladder:
 * owner re-alert at the interval (level 3), next level plus covers at interval + delay (level 1), charge person at interval + charge delay (level 2). One routing
 * row per (order version, level, recipient) and a per-tenant FOR UPDATE SKIP LOCKED run lock: replay-safe and multi-instance safe; each step is audited.</li>
 * </ul>
 * The ordering clinician is notified at release by the platform staff-notification producer (lab_result source); this class only adds covers and escalation.
 */
public class ResultLoopService {
    public static final Set<String> READ_ROLES = PractitionerService.ACK_READ_ROLES;
    public static final Set<String> COVER_ROLES = Set.of("admin", "clinician");
    public static final Set<String> SETTING_WRITE_ROLES = Set.of("admin");
    public static final String SYSTEM_ROLE = "system";

    /** Port: one staff notification (generic message key, record ids only). */
    public interface StaffAlerts { void alert(TenantContext ctx, String recipient, String facilityId, String messageKey, String labOrderId); }

    public record CoverInput(String principal, String coverActor, String kind, Instant validFrom, Instant validTo) {}
    public record SettingInput(Integer criticalAckMinutes, String escalateToActor, Boolean active, String escalateToRole, Integer nextLevelDelayMinutes, String chargeActor,
                               Integer chargeDelayMinutes) {
        public SettingInput(Integer criticalAckMinutes, String escalateToActor, Boolean active) { this(criticalAckMinutes, escalateToActor, active, null, null, null, null); }
    }
    /** Roles whose on-call holders can be the next level when no named actor is set (placeholders, D37). */
    public static final Set<String> ESCALATION_ROLES = Set.of("clinician", "triage_nurse", "admin");
    public record SettingView(String status, EscalationSetting setting) {}
    public record Escalation(String status, Instant dueAt) {}
    public record Loop(String labOrderId, long orderVersion, String status, boolean critical, String testName, String accessionNumber, String patientId, String facilityId,
                       String orderingClinician, Instant releasedAt, List<Cover> activeCovers, List<Acknowledgement> acknowledgements, boolean acknowledgedAtCurrentVersion,
                       boolean canAcknowledge, String actingAs, List<Communication> communications, boolean communicated, Escalation escalation, List<Routing> routings) {}

    private final TenantScopedTransactions tx;
    private final PractitionerReadModel read;
    private final PractitionerService practitioner;
    private final OutpatientEvents events;
    private final IdempotencyKeys idempotency;
    private final AuditRecorder audit;
    private final StaffAlerts alerts;
    private final Clock clock;

    public ResultLoopService(TenantScopedTransactions tx, PractitionerReadModel read, PractitionerService practitioner, OutpatientEvents events, IdempotencyKeys idempotency,
                             AuditRecorder audit, StaffAlerts alerts, Clock clock) {
        this.tx = tx; this.read = read; this.practitioner = practitioner; this.events = events; this.idempotency = idempotency;
        this.audit = audit == null ? AuditRecorder.NONE : audit; this.alerts = alerts; this.clock = clock;
    }

    public void authorizeRead(TenantContext ctx) { requireRole(ctx, READ_ROLES); }
    public void authorizeCovers(TenantContext ctx) { requireRole(ctx, COVER_ROLES); }
    public void authorizeSettingWrite(TenantContext ctx) { requireRole(ctx, SETTING_WRITE_ROLES); }

    // ---- loop view ----------------------------------------------------------------------------------------------------------------
    public Loop loop(TenantContext ctx, String labOrderId) {
        var acc = practitioner.clinicalAccess().gate(ctx, PractitionerService.RESULT_READ_ROLES, () -> new Failure(Kind.FORBIDDEN, "role not permitted"));   // feat/rbac-tightening: an admin only via break-glass
        Instant now = now();
        return tx.execute(ctx, () -> {
            var lo = practitioner.loadOrder(ctx, labOrderId);
            practitioner.clinicalAccess().check(ctx, acc, lo.patientId(), lo.facilityId(), "lab_result_loop", lo.id());
            String t = ctx.tenantId();
            var acks = read.acknowledgements(t, lo.id());
            boolean ackedNow = acks.stream().anyMatch(a -> a.orderVersion() == lo.version());
            boolean completed = "completed".equals(lo.status());
            String actingAs = completed ? practitioner.actingAs(t, lo, ctx.actorId(), now) : null;
            boolean mine = acks.stream().anyMatch(a -> a.orderVersion() == lo.version() && a.acknowledgedBy().equals(ctx.actorId()));
            boolean can = completed && ctx.hasRole("clinician") && actingAs != null && !mine;
            var comms = read.communications(t, lo.id());
            boolean communicated = comms.stream().anyMatch(Communication::readBackConfirmed);
            var routes = read.routings(t, lo.id());
            Escalation esc;
            if (!lo.hasCritical() || !completed) esc = new Escalation("not_applicable", null);
            else if (ackedNow) esc = new Escalation("acknowledged", null);
            else if (routes.stream().anyMatch(r -> (r.level() == 1 || r.level() == 2) && r.orderVersion() == lo.version())) esc = new Escalation("escalated", null);
            else if (routes.stream().anyMatch(r -> r.level() == 3 && r.orderVersion() == lo.version())) esc = new Escalation("owner_realerted", null);
            else {
                var s = read.escalationSetting(t).filter(EscalationSetting::active);
                esc = s.isEmpty() || lo.releasedAt() == null ? new Escalation("not_configured", null)
                        : new Escalation("pending", lo.releasedAt().plus(s.get().criticalAckMinutes(), ChronoUnit.MINUTES));
            }
            return new Loop(lo.id(), lo.version(), lo.status(), lo.hasCritical(), lo.testName(), lo.accessionNumber(), lo.patientId(), lo.facilityId(), lo.orderingActor(),
                    lo.releasedAt(), read.activeCovers(t, lo.orderingActor(), now), acks, ackedNow, can, actingAs, comms, communicated, esc, routes);
        });
    }

    // ---- covers -------------------------------------------------------------------------------------------------------------------
    public List<Cover> covers(TenantContext ctx) {
        requireRole(ctx, COVER_ROLES);
        return tx.execute(ctx, () -> read.covers(ctx.tenantId(), ctx.hasRole("admin") ? null : ctx.actorId(), 200));
    }

    public Cover createCover(TenantContext ctx, CoverInput in, String idempotencyKey) {
        requireRole(ctx, COVER_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        if (in == null) throw new Failure(Kind.INVALID, "request body is required");
        boolean admin = ctx.hasRole("admin");
        String principal = in.principal() == null || in.principal().isBlank() ? ctx.actorId() : in.principal().trim();
        if (!admin && !principal.equals(ctx.actorId())) throw new Failure(Kind.UNPROCESSABLE, "a clinician can name covers only for their own results");
        if (principal.length() > 120) throw new Failure(Kind.INVALID, "principal too long");
        if (in.coverActor() == null || in.coverActor().isBlank() || in.coverActor().length() > 120) throw new Failure(Kind.INVALID, "coverActor is required");
        String cover = in.coverActor().trim();
        if (cover.equals(principal)) throw new Failure(Kind.INVALID, "a clinician cannot cover themselves");
        if (!Set.of("covering", "delegate").contains(in.kind())) throw new Failure(Kind.INVALID, "kind must be covering or delegate");
        Instant now = now();
        Instant from = in.validFrom() == null ? now : in.validFrom().truncatedTo(ChronoUnit.MICROS);
        Instant to = in.validTo() == null ? null : in.validTo().truncatedTo(ChronoUnit.MICROS);
        if (to != null && !to.isAfter(from)) throw new Failure(Kind.INVALID, "validTo must be after validFrom");
        String hash = IdempotencyKeys.sha256("result-cover|" + principal + "|" + cover + "|" + in.kind() + "|" + in.validFrom() + "|" + in.validTo());
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return read.cover(ctx.tenantId(), prior.get().resultId()).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
            }
            Cover c = new Cover(UUID.randomUUID().toString(), principal, cover, in.kind(), from, to, ctx.actorId(), now, null, null, 1);
            read.insertCover(ctx.tenantId(), c);
            events.publish(ctx, null, c.id(), "result_cover", "outpatient_clinical.result_cover.created", "{\"coverId\":\"" + c.id() + "\",\"kind\":\"" + c.kind() + "\"}");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", c.id(), "Result cover (" + c.kind() + ") recorded");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, c.id());
            return c;
        });
    }

    public Cover endCover(TenantContext ctx, String id, String ifMatch) {
        requireRole(ctx, COVER_ROLES);
        long version = version(ifMatch);
        return tx.execute(ctx, () -> {
            Cover c = (id == null || id.length() > 120 ? java.util.Optional.<Cover>empty() : read.cover(ctx.tenantId(), id)).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "cover not found"));
            if (!ctx.hasRole("admin") && !c.principal().equals(ctx.actorId())) throw new Failure(Kind.NOT_FOUND, "cover not found");
            if (c.version() != version) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + c.version());
            if (c.endedAt() != null) throw new Failure(Kind.STATE_CONFLICT, "cover already ended");
            Instant now = now();
            if (!read.endCover(ctx.tenantId(), c.id(), ctx.actorId(), now, version)) throw new Failure(Kind.VERSION_CONFLICT, "cover changed concurrently");
            events.publish(ctx, null, c.id(), "result_cover", "outpatient_clinical.result_cover.ended", "{\"coverId\":\"" + c.id() + "\"}");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", c.id(), "Result cover ended");
            return read.cover(ctx.tenantId(), c.id()).orElseThrow();
        });
    }

    // ---- escalation setting ---------------------------------------------------------------------------------------------------------
    public SettingView setting(TenantContext ctx) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> read.escalationSetting(ctx.tenantId()).map(s -> new SettingView(s.active() ? "active" : "inactive", s)).orElse(new SettingView("not_configured", null)));
    }

    /** Create (no If-Match, or If-Match 0) or replace (If-Match = current version). */
    public SettingView putSetting(TenantContext ctx, SettingInput in, String ifMatch) {
        requireRole(ctx, SETTING_WRITE_ROLES);
        if (in == null || in.criticalAckMinutes() == null || in.criticalAckMinutes() < 1 || in.criticalAckMinutes() > 10080)
            throw new Failure(Kind.INVALID, "criticalAckMinutes is required (1..10080); the clinic chooses it, no default is shipped");
        String toActor = in.escalateToActor() == null || in.escalateToActor().isBlank() ? null : in.escalateToActor().trim();
        String toRole = in.escalateToRole() == null || in.escalateToRole().isBlank() ? null : in.escalateToRole().trim();
        if (toActor == null && toRole == null) throw new Failure(Kind.INVALID, "escalateToActor is required (or escalateToRole: the on-call holders of that role at the result's facility)");
        if (toActor != null && toActor.length() > 120) throw new Failure(Kind.INVALID, "escalateToActor too long");
        if (toRole != null && !ESCALATION_ROLES.contains(toRole)) throw new Failure(Kind.INVALID, "escalateToRole must be one of " + new java.util.TreeSet<>(ESCALATION_ROLES));
        if (in.active() == null) throw new Failure(Kind.INVALID, "active is required");
        if (in.nextLevelDelayMinutes() != null && (in.nextLevelDelayMinutes() < 0 || in.nextLevelDelayMinutes() > 10080)) throw new Failure(Kind.INVALID, "nextLevelDelayMinutes must be 0..10080");
        String charge = in.chargeActor() == null || in.chargeActor().isBlank() ? null : in.chargeActor().trim();
        if (charge != null && charge.length() > 120) throw new Failure(Kind.INVALID, "chargeActor too long");
        if ((charge == null) != (in.chargeDelayMinutes() == null)) throw new Failure(Kind.INVALID, "chargeActor and chargeDelayMinutes go together");
        if (in.chargeDelayMinutes() != null && (in.chargeDelayMinutes() < 1 || in.chargeDelayMinutes() > 10080)) throw new Failure(Kind.INVALID, "chargeDelayMinutes must be 1..10080");
        if (in.chargeDelayMinutes() != null && in.chargeDelayMinutes() <= (in.nextLevelDelayMinutes() == null ? 0 : in.nextLevelDelayMinutes()))
            throw new Failure(Kind.INVALID, "chargeDelayMinutes must be greater than nextLevelDelayMinutes (the charge person is the last level)");
        Long expected = ifMatch == null || ifMatch.isBlank() ? null : version(ifMatch);
        return tx.execute(ctx, () -> {
            var cur = read.escalationSetting(ctx.tenantId());
            var s = new EscalationSetting(in.criticalAckMinutes(), toActor, in.active(), ctx.actorId(), now(), 1, toRole, in.nextLevelDelayMinutes(), charge, in.chargeDelayMinutes());
            if (cur.isEmpty()) {
                if (expected != null && expected != 0) throw new Failure(Kind.VERSION_CONFLICT, "no setting exists yet (If-Match 0 or none to create)");
                read.insertEscalationSetting(ctx.tenantId(), s);
            } else {
                if (expected == null) throw new Failure(Kind.INVALID, "If-Match header (current version) is required to change the setting");
                if (expected != cur.get().version() || !read.updateEscalationSetting(ctx.tenantId(), s, expected))
                    throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.get().version());
            }
            events.publish(ctx, null, ctx.tenantId(), "result_escalation_setting", "outpatient_clinical.result_escalation_setting.changed", "{\"active\":" + in.active() + "}");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", ctx.tenantId(), "Result escalation setting changed");
            var saved = read.escalationSetting(ctx.tenantId()).orElseThrow();
            return new SettingView(saved.active() ? "active" : "inactive", saved);
        });
    }

    // ---- job ------------------------------------------------------------------------------------------------------------------------
    /** Runs as the system identity. @return number of notifications produced. */
    public int route(TenantContext ctx, int limit) {
        if (!ctx.hasRole(SYSTEM_ROLE)) throw new Failure(Kind.FORBIDDEN, "result routing runs as the system identity");
        int lim = Math.max(1, Math.min(limit, 500));
        Instant now = now();
        record Send(String recipient, String facilityId, String key, String labOrderId) {}
        List<Send> sends = tx.execute(ctx, () -> {
            String t = ctx.tenantId();
            List<Send> out = new ArrayList<>();
            for (Map.Entry<Due, String> e : read.dueCoverRouting(t, now, lim))
                if (read.insertRouting(t, e.getKey(), 0, e.getValue(), now)) out.add(new Send(e.getValue(), e.getKey().facilityId(), "result.routed_to_cover", e.getKey().labOrderId()));
            var setting = read.escalationSetting(t).filter(EscalationSetting::active);
            // multi-instance safe: one instance per tenant runs the ladder (FOR UPDATE SKIP LOCKED on the setting row); the others skip this run.
            // Routing rows are unique per (order version, level, recipient), so even a replay inserts, notifies, publishes and audits nothing twice.
            if (setting.isPresent() && read.lockEscalationRun(t)) {
                EscalationSetting st = setting.get();
                // level 3: re-alert the ordering clinician once the clinic's acknowledgement interval has passed
                for (Due d : read.dueCriticalEscalation(t, now.minus(st.criticalAckMinutes(), ChronoUnit.MINUTES), PractitionerReadModel.LEVEL_OWNER_REALERT, lim)) {
                    if (d.orderingActor() == null || !read.insertRouting(t, d, PractitionerReadModel.LEVEL_OWNER_REALERT, d.orderingActor(), now)) continue;
                    out.add(new Send(d.orderingActor(), d.facilityId(), "result.critical_realert", d.labOrderId()));
                    escalated(ctx, d, "owner_realert", 1, "Unacknowledged critical result: ordering clinician re-alerted");
                }
                // level 1: the next level (named actor, or the on-call holders of the role at the facility) plus the orderer's active covers
                for (Due d : read.dueCriticalEscalation(t, now.minus(st.nextLevelMinutes(), ChronoUnit.MINUTES), PractitionerReadModel.LEVEL_NEXT, lim)) {
                    Set<String> to = new LinkedHashSet<>();
                    if (st.escalateToActor() != null) to.add(st.escalateToActor());
                    else if (st.escalateToRole() != null) to.addAll(read.onCall(t, st.escalateToRole(), d.facilityId(), now));
                    read.activeCovers(t, d.orderingActor(), now).forEach(c -> to.add(c.coverActor()));
                    to.remove(d.orderingActor());
                    int n = 0;
                    for (String r : to)
                        if (read.insertRouting(t, d, PractitionerReadModel.LEVEL_NEXT, r, now)) { out.add(new Send(r, d.facilityId(), "result.critical_unacknowledged", d.labOrderId())); n++; }
                    if (n > 0) escalated(ctx, d, "next_level", n, "Unacknowledged critical result escalated to the next level");
                }
                // level 2: the charge person, only when the clinic configured one
                if (st.chargeActor() != null && st.chargeDelayMinutes() != null) {
                    for (Due d : read.dueCriticalEscalation(t, now.minus(st.criticalAckMinutes() + st.chargeDelayMinutes(), ChronoUnit.MINUTES), PractitionerReadModel.LEVEL_CHARGE, lim)) {
                        if (st.chargeActor().equals(d.orderingActor()) || !read.insertRouting(t, d, PractitionerReadModel.LEVEL_CHARGE, st.chargeActor(), now)) continue;
                        out.add(new Send(st.chargeActor(), d.facilityId(), "result.critical_unacknowledged", d.labOrderId()));
                        escalated(ctx, d, "charge", 1, "Unacknowledged critical result escalated to the charge person");
                    }
                }
            }
            return out;
        });
        for (Send s : sends) {
            try { alerts.alert(ctx, s.recipient(), s.facilityId(), s.key(), s.labOrderId()); } catch (RuntimeException ignored) { /* the routing row is stored; delivery is best effort */ }
        }
        return sends.size();
    }

    private void escalated(TenantContext ctx, Due d, String step, int recipients, String detail) {
        events.publish(ctx, d.facilityId(), d.labOrderId(), "lab_order", "owner_realert".equals(step) ? "outpatient_clinical.result.critical_realerted" : "outpatient_clinical.result.critical_escalated",
                "{\"labOrderId\":\"" + d.labOrderId() + "\",\"orderVersion\":" + d.orderVersion() + ",\"step\":\"" + step + "\",\"recipients\":" + recipients + "}");
        audit.record(ctx, d.facilityId(), "UPDATE_LAB_ORDER", d.labOrderId(), detail + " (order version " + d.orderVersion() + ")");
    }

    private static long version(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) throw new Failure(Kind.INVALID, "If-Match header is required");
        try { return Long.parseLong(ifMatch.trim().replace("\"", "")); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "If-Match must be an integer version"); }
    }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }
}
