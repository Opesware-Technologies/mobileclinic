package com.opeshealth.care_plans.application;

import static com.opeshealth.care_plans.application.CarePlanSupport.*;

import com.opeshealth.care_plans.application.CarePlanModels.*;
import com.opeshealth.care_plans.domain.CarePlans.EscalationStep;
import com.opeshealth.platform.application.TenantJob;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

/**
 * Background work per tenant, only when api.care_plans is ON (default OFF => nothing): subscription payment sync and renewal reminders (no auto-debit, D6),
 * rolling visit generation over scheduling, missed-visit detection after the offering's grace days and the configured escalation steps (each step runs once:
 * the visit's escalation_step counter and the stored follow-up id make it idempotent), monthly reviews, refill due / missed, and appointment cancellation of
 * withdrawn plans. Each item runs in its own transaction so one failure never blocks the rest.
 */
public class CarePlanJob implements TenantJob {
    private final CarePlanService core;
    private final int batch;

    public CarePlanJob(CarePlanService core, int batch) { this.core = core; this.batch = Math.max(1, batch); }

    @Override public String name() { return "care_plans.daily"; }

    @Override
    public int run(TenantContext ctx) {
        if (!core.flags().isEnabled(ctx, FLAG)) return 0;
        int n = 0;
        n += safe(() -> payments(ctx));
        n += safe(() -> generation(ctx));
        n += safe(() -> missed(ctx, now()));
        n += safe(() -> escalations(ctx, now()));
        n += safe(() -> reviews(ctx));
        n += safe(() -> refills(ctx));
        n += safe(() -> cancellations(ctx));
        return n;
    }

    private static int safe(java.util.function.IntSupplier s) {
        try { return s.getAsInt(); } catch (RuntimeException e) { return 0; }
    }

    int payments(TenantContext ctx) {
        int n = 0;
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        for (Subscription s : core.tx().execute(ctx, () -> core.store().subscriptionsInStatus(ctx.tenantId(), Set.of("pending_payment", "active", "past_due"), batch))) {
            try {
                n += core.tx().execute(ctx, () -> {
                    Subscription cur = core.store().subscription(ctx.tenantId(), s.id()).orElseThrow();
                    int done = 0;
                    if (cur.invoiceId() != null && !cur.invoiceId().equals(cur.paidInvoiceId()) && core.billing().invoiceStatus(ctx, cur.invoiceId()).map("paid"::equals).orElse(false)) {
                        core.activateSubscription(ctx, cur);
                        Enrolment e = core.store().enrolment(ctx.tenantId(), cur.enrolmentId(), true).orElseThrow();
                        if (e.status().equals("pending_payment")) core.store().updateEnrolment(ctx.tenantId(), CarePlanService.withStatus(e, "active", null), e.version());
                        return 1;
                    }
                    if (cur.status().equals("active") && cur.periodEnd() != null) {
                        if (today.isAfter(cur.periodEnd()) && cur.invoiceId() != null && cur.invoiceId().equals(cur.paidInvoiceId()) || today.isAfter(cur.periodEnd()) && cur.invoiceId() == null) {
                            core.store().updateSubscription(ctx.tenantId(), status(cur, "past_due", cur.remindedAt()), cur.version());
                            core.events().publish(ctx, cur.facilityId(), "care_plan_subscription", cur.id(), "care_plans.subscription.past_due", json("subscriptionId", cur.id(), "enrolmentId", cur.enrolmentId()));
                            done = 1;
                        } else if (cur.remindedAt() == null) {
                            var days = core.store().setting(ctx.tenantId(), cur.facilityId(), "renewal_reminder_days");
                            if (days.isPresent() && !today.isBefore(cur.periodEnd().minusDays(Integer.parseInt(days.get())))) {
                                core.store().updateSubscription(ctx.tenantId(), status(cur, cur.status(), now()), cur.version());
                                core.events().publish(ctx, cur.facilityId(), "care_plan_subscription", cur.id(), "care_plans.subscription.renewal_due",
                                        json("subscriptionId", cur.id(), "patientId", cur.patientId(), "periodEnd", String.valueOf(cur.periodEnd())));
                                done = 1;
                            }
                        }
                    }
                    return done;
                });
            } catch (RuntimeException ignored) { }
        }
        // a newly paid, already-accepted plan gets its visits
        for (Enrolment e : core.tx().execute(ctx, () -> core.store().enrolmentsByStatus(ctx.tenantId(), Set.of("active"), batch))) {
            if (e.nextVisitAt() == null) try { core.generate(ctx, e.id()); } catch (RuntimeException ignored) { }
        }
        return n;
    }

    private static Subscription status(Subscription s, String status, Instant reminded) {
        return new Subscription(s.id(), s.enrolmentId(), s.offeringId(), s.facilityId(), s.patientId(), status, s.amountXaf(), s.billingPeriod(), s.periodStart(), s.periodEnd(), s.invoiceId(),
                s.paidInvoiceId(), s.collectionId(), reminded, s.createdAt(), s.version() + 1);
    }

    int generation(TenantContext ctx) {
        int n = 0;
        for (Enrolment e : core.tx().execute(ctx, () -> core.store().enrolmentsByStatus(ctx.tenantId(), Set.of("active"), batch))) {
            try { n += core.generate(ctx, e.id()); } catch (RuntimeException ignored) { }
        }
        return n;
    }

    /** planned/booked visits past their grace: checked in => attended, cancelled => cancelled, otherwise missed (count + event). */
    int missed(TenantContext ctx, Instant now) {
        int n = 0;
        for (Visit v : core.tx().execute(ctx, () -> core.store().visitsInStatus(ctx.tenantId(), Set.of("planned", "booked"), now, batch))) {
            try {
                Enrolment e = core.tx().execute(ctx, () -> core.store().enrolment(ctx.tenantId(), v.enrolmentId(), false).orElseThrow());
                Offering o = core.tx().execute(ctx, () -> core.store().offering(ctx.tenantId(), e.offeringId()).orElseThrow());
                if (o.missedGraceDays() == null) continue;   // UNSET: never assumed
                if (v.plannedAt().plus(o.missedGraceDays(), ChronoUnit.DAYS).isAfter(now)) continue;
                String appt = v.appointmentId() == null ? null : core.scheduling().status(ctx, v.appointmentId()).orElse("cancelled");
                String to = "checked_in".equals(appt) ? "attended" : "cancelled".equals(appt) ? "cancelled" : "missed";
                n += core.tx().execute(ctx, () -> {
                    Visit cur = core.store().visit(ctx.tenantId(), v.id()).orElseThrow();
                    if (!Set.of("planned", "booked").contains(cur.status())) return 0;
                    Visit nx = new Visit(cur.id(), cur.enrolmentId(), cur.facilityId(), cur.seq(), cur.plannedAt(), cur.appointmentId(), to, cur.bookingError(), cur.cancelPending(),
                            to.equals("missed") ? now() : null, cur.escalationStep(), cur.followUpId(), cur.version() + 1);
                    if (!core.store().updateVisit(ctx.tenantId(), nx, cur.version())) return 0;
                    if (to.equals("missed")) core.bumpMissed(ctx, e);
                    core.refreshNext(ctx, core.store().enrolment(ctx.tenantId(), e.id(), false).orElseThrow());
                    core.events().publish(ctx, e.facilityId(), "care_plan_visit", cur.id(), "care_plans.visit." + to, json("enrolmentId", e.id(), "visitId", cur.id(), "patientId", e.patientId()));
                    return 1;
                });
            } catch (RuntimeException ignored) { }
        }
        return n;
    }

    /** Runs each configured escalation step once, when afterDays since the planned date have passed. Idempotent: the step counter moves in the same transaction. */
    int escalations(TenantContext ctx, Instant now) {
        int n = 0;
        for (Visit v : core.tx().execute(ctx, () -> core.store().visitsInStatus(ctx.tenantId(), Set.of("missed"), now, batch))) {
            try {
                n += core.tx().execute(ctx, () -> escalate(ctx, v.id(), now));
            } catch (RuntimeException ignored) { }
        }
        return n;
    }

    int escalate(TenantContext ctx, String visitId, Instant now) {
        Visit cur = core.store().visit(ctx.tenantId(), visitId).orElseThrow();
        if (!cur.status().equals("missed")) return 0;
        Enrolment e = core.store().enrolment(ctx.tenantId(), cur.enrolmentId(), false).orElseThrow();
        Offering o = core.store().offering(ctx.tenantId(), e.offeringId()).orElseThrow();
        List<EscalationStep> steps = o.escalationSteps() == null ? List.of() : o.escalationSteps();
        int step = cur.escalationStep();
        String fu = cur.followUpId();
        int ran = 0;
        while (step < steps.size() && !cur.plannedAt().plus(steps.get(step).afterDays(), ChronoUnit.DAYS).isAfter(now)) {
            EscalationStep s = steps.get(step);
            if (s.action().equals("create_follow_up") && fu == null)
                fu = core.followUps().create(ctx, e.id(), e.patientId(), LocalDate.now(ZoneOffset.UTC), "Missed care-plan visit " + cur.seq(), e.primaryClinicianId());
            core.events().publish(ctx, e.facilityId(), "care_plan_visit", cur.id(), "care_plans.visit.escalated",
                    json("enrolmentId", e.id(), "visitId", cur.id(), "action", s.action(), "step", step + 1, "clinicianId", e.primaryClinicianId(), "followUpId", fu));
            step++;
            ran++;
        }
        if (ran == 0) return 0;
        Visit nx = new Visit(cur.id(), cur.enrolmentId(), cur.facilityId(), cur.seq(), cur.plannedAt(), cur.appointmentId(), cur.status(), cur.bookingError(), cur.cancelPending(), cur.missedAt(), step, fu, cur.version() + 1);
        if (!core.store().updateVisit(ctx.tenantId(), nx, cur.version())) throw new CarePlanException(CarePlanException.Kind.VERSION_CONFLICT, "visit changed concurrently");
        core.audit().record(ctx, e.facilityId(), "UPDATE_PATIENT", e.patientId(), "Care plan missed visit " + cur.seq() + " escalated (" + ran + " step(s))");
        return ran;
    }

    int reviews(TenantContext ctx) {
        String period = YearMonth.now(ZoneOffset.UTC).toString();
        int n = 0;
        for (Enrolment e : core.tx().execute(ctx, () -> core.store().enrolmentsByStatus(ctx.tenantId(), Set.of("active"), batch))) {
            try {
                n += core.tx().execute(ctx, () -> {
                    var tv = core.store().version(ctx.tenantId(), e.templateId(), e.templateVersionNo()).orElseThrow();
                    return tv.definition().monthlyReview() && core.createReview(ctx, e, period) ? 1 : 0;
                });
            } catch (RuntimeException ignored) { }
        }
        return n;
    }

    /** The next refill due date per active plan (rhythm from the template), and due refills past the offering's grace become missed. */
    int refills(TenantContext ctx) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        int n = 0;
        for (Enrolment e : core.tx().execute(ctx, () -> core.store().enrolmentsByStatus(ctx.tenantId(), Set.of("active"), batch))) {
            try {
                n += core.tx().execute(ctx, () -> {
                    Integer every = core.store().version(ctx.tenantId(), e.templateId(), e.templateVersionNo()).orElseThrow().definition().refillEveryDays();
                    if (every == null || e.startDate() == null) return 0;
                    LocalDate d = e.startDate();
                    while (d.isBefore(today)) d = d.plusDays(every);
                    if (e.endDate() != null && d.isAfter(e.endDate())) return 0;
                    String id = java.util.UUID.nameUUIDFromBytes((ctx.tenantId() + "|refill|" + e.id() + "|" + d).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
                    if (!core.store().insertRefillIfAbsent(ctx.tenantId(), new Refill(id, e.id(), d, "due", null, null, null, 1))) return 0;
                    core.events().publish(ctx, e.facilityId(), "care_plan_refill", id, "care_plans.refill.due", json("enrolmentId", e.id(), "refillId", id, "dueDate", d.toString()));
                    return 1;
                });
            } catch (RuntimeException ignored) { }
        }
        for (Refill r : core.tx().execute(ctx, () -> core.store().refillsDueBefore(ctx.tenantId(), today, batch))) {
            try {
                n += core.tx().execute(ctx, () -> {
                    Enrolment e = core.store().enrolment(ctx.tenantId(), r.enrolmentId(), false).orElseThrow();
                    Integer grace = core.store().offering(ctx.tenantId(), e.offeringId()).orElseThrow().missedGraceDays();
                    if (grace == null || !today.isAfter(r.dueDate().plusDays(grace))) return 0;
                    if (!core.store().updateRefill(ctx.tenantId(), new Refill(r.id(), r.enrolmentId(), r.dueDate(), "missed", null, null, null, r.version() + 1), r.version())) return 0;
                    core.events().publish(ctx, e.facilityId(), "care_plan_refill", r.id(), "care_plans.refill.missed", json("enrolmentId", e.id(), "refillId", r.id()));
                    return 1;
                });
            } catch (RuntimeException ignored) { }
        }
        return n;
    }

    int cancellations(TenantContext ctx) {
        int n = 0;
        for (Visit v : core.tx().execute(ctx, () -> core.store().visitsToCancel(ctx.tenantId(), batch))) { core.cancelAppointment(ctx, v); n++; }
        return n;
    }
}
