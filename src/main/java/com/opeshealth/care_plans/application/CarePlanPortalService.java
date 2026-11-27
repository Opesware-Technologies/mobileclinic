package com.opeshealth.care_plans.application;

import static com.opeshealth.care_plans.application.CarePlanSupport.*;

import com.opeshealth.care_plans.application.CarePlanException.Kind;
import com.opeshealth.care_plans.application.CarePlanModels.*;
import com.opeshealth.care_plans.application.CarePlanPorts.*;
import com.opeshealth.care_plans.domain.CarePlans;
import com.opeshealth.care_plans.domain.CarePlans.Education;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Care plans, patient side (role patient; own linked patient only, D421 portal link: another patient's id answers 404). Flags api.care_plans AND
 * api.patient_engagement; paying also needs api.provider_adapters. Self-subscription stays pending until a clinician accepts (D5); renewal is manual with
 * reminders, never an auto-debit (D6). The Health Chat is the enrolment's portal thread with its care team: for data sharing and follow-up, NOT emergencies
 * (facility banner and emergency number shown, blank until the facility sets them). A patient may share only its own RELEASED results; every share is logged.
 */
public class CarePlanPortalService {
    public static final Set<String> PORTAL_ROLES = Set.of("patient");
    static final String ENGAGEMENT_FLAG = "api.patient_engagement";
    static final String PAY_FLAG = "api.provider_adapters";

    private final CarePlanService core;
    private final Patients patients;
    private final Records records;

    public CarePlanPortalService(CarePlanService core, Patients patients, Records records) { this.core = core; this.patients = patients; this.records = records; }

    public void authorize(TenantContext ctx) {
        core.authorize(ctx, PORTAL_ROLES);
        if (!core.flags().isEnabled(ctx, ENGAGEMENT_FLAG)) throw new CarePlanException(Kind.NOT_FOUND, "patient portal is not enabled for this tenant");
    }

    private Store store() { return core.store(); }

    // ---------------------------------------------------------------------------------------------------------- my plans
    public record Task(String kind, String titleEn, String titleFr, Instant dueAt) {}
    public record MyPlan(Enrolment enrolment, Template template, Optional<Subscription> subscription, Instant nextVisitAt, List<Task> tasks, boolean chatOpen, boolean patientMayOpenChat) {}
    public record CatalogueItem(String offeringId, String templateId, String nameEn, String nameFr, String conditionTag, Long priceXaf, String billingPeriod, Integer durationMonths, String facilityId) {}

    public List<MyPlan> myPlans(TenantContext ctx, String patientId) {
        authorize(ctx);
        return core.tx().execute(ctx, () -> {
            patients.requireLinked(ctx, patientId);
            List<MyPlan> out = new ArrayList<>();
            for (Enrolment e : store().enrolmentsOfPatient(ctx.tenantId(), patientId)) {
                if (e.status().equals("declined")) continue;
                Template t = core.loadTemplate(ctx, e.templateId(), false);
                TemplateVersion tv = store().version(ctx.tenantId(), e.templateId(), e.templateVersionNo()).orElseThrow();
                List<Task> tasks = new ArrayList<>();
                if (e.nextVisitAt() != null) tasks.add(new Task("visit", "Your care-plan visit", "Votre visite du plan de soins", e.nextVisitAt()));
                store().refills(ctx.tenantId(), e.id()).stream().filter(r -> r.status().equals("due")).findFirst()
                        .ifPresent(r -> tasks.add(new Task("refill", "Collect your medicines", "Retirez vos médicaments", r.dueDate().atStartOfDay().toInstant(ZoneOffset.UTC))));
                if (!tv.definition().education().isEmpty()) tasks.add(new Task("education", "Read your plan's guidance", "Lisez les conseils de votre plan", null));
                Optional<Subscription> sub = store().openSubscriptionOf(ctx.tenantId(), e.id());
                sub.filter(s -> s.status().equals("pending_payment") || s.status().equals("past_due"))
                        .ifPresent(s -> tasks.add(new Task("payment", "Payment due", "Paiement à effectuer", null)));
                boolean open = e.status().equals("active") && store().chatLink(ctx.tenantId(), e.id()).filter(c -> c.closedAt() == null).isPresent();
                out.add(new MyPlan(e, t, sub, e.nextVisitAt(), tasks, open, e.status().equals("active") && tv.definition().allowPatientChat()));
            }
            return out;
        });
    }

    /** Published, patient-subscribable, active offerings at the facility where the patient is registered. */
    public List<CatalogueItem> catalogue(TenantContext ctx, String patientId) {
        authorize(ctx);
        return core.tx().execute(ctx, () -> {
            patients.requireLinked(ctx, patientId);
            String fac = patients.facilityOf(ctx, patientId).orElse(null);
            List<CatalogueItem> out = new ArrayList<>();
            for (Offering o : store().offerings(ctx.tenantId(), Set.of(TenantContext.ALL_FACILITIES), null)) {
                if (!o.status().equals("active") || (fac != null && !fac.equals(o.facilityId()))) continue;
                Template t = store().template(ctx.tenantId(), o.templateId(), false).orElse(null);
                if (t == null || !t.status().equals("published") || !t.visibility().equals("patient_subscribable")) continue;
                Integer months = store().version(ctx.tenantId(), t.id(), t.publishedVersionNo()).map(v -> v.definition().durationMonths()).orElse(null);
                out.add(new CatalogueItem(o.id(), t.id(), t.nameEn(), t.nameFr(), t.conditionTag(), o.priceXaf(), o.billingPeriod(), months, o.facilityId()));
            }
            return out;
        });
    }

    /** D5: creates a pending_acceptance enrolment (origin self_subscribe) and, when priced, a pending_payment subscription. Idempotent on the key. */
    public MyPlan subscribe(TenantContext ctx, String patientId, String offeringId, String idemKey) {
        authorize(ctx);
        String k = key(idemKey);
        String oid = need(offeringId, "offeringId", 120);
        String hash = IdempotencyKeys.sha256("cp-subscribe|" + patientId + "|" + oid + "|" + ctx.actorId());
        String enrolmentId = core.tx().execute(ctx, () -> {
            patients.requireLinked(ctx, patientId);
            var prior = core.idempotency().find(ctx.tenantId(), k);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new CarePlanException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return loadOwn(ctx, patientId, prior.get().resultId()).id();
            }
            CatalogueItem item = catalogueItems(ctx, patientId).stream().filter(c -> c.offeringId().equals(oid)).findFirst()
                    .orElseThrow(() -> new CarePlanException(Kind.NOT_FOUND, "offering not found"));
            Offering o = store().offering(ctx.tenantId(), oid).orElseThrow();
            if (o.capacity() != null && store().openEnrolmentCount(ctx.tenantId(), o.id()) >= o.capacity()) throw new CarePlanException(Kind.STATE_CONFLICT, "this plan is full");
            Template t = store().template(ctx.tenantId(), o.templateId(), false).orElseThrow();
            Instant now = now();
            Enrolment e = new Enrolment(UUID.randomUUID().toString(), o.facilityId(), patientId, t.id(), t.publishedVersionNo(), o.id(), "self_subscribe", "pending_acceptance", null, List.of(), null,
                    null, null, null, null, null, null, 0, 0, null, null, null, ctx.actorId(), now, 1);
            try {
                store().insertEnrolment(ctx.tenantId(), e);
            } catch (org.springframework.dao.DuplicateKeyException d) {
                throw new CarePlanException(Kind.STATE_CONFLICT, "you already have an open enrolment in this plan");
            }
            if (item.priceXaf() != null && item.priceXaf() > 0)
                store().insertSubscription(ctx.tenantId(), new Subscription(UUID.randomUUID().toString(), e.id(), o.id(), o.facilityId(), patientId, "pending_payment", item.priceXaf(), item.billingPeriod(),
                        null, null, null, null, null, null, now, 1));
            core.idempotency().remember(ctx.tenantId(), k, hash, e.id());
            core.audit().record(ctx, o.facilityId(), "UPDATE_PATIENT", patientId, "Portal: patient subscribed to care plan " + t.code() + " (enrolment " + e.id() + ", pending clinician acceptance)");
            core.events().publish(ctx, o.facilityId(), "care_plan_enrolment", e.id(), "care_plans.enrolment.subscribed", json("enrolmentId", e.id(), "patientId", patientId, "origin", "self_subscribe"));
            return e.id();
        });
        return myPlans(ctx, patientId).stream().filter(p -> p.enrolment().id().equals(enrolmentId)).findFirst().orElseThrow();
    }

    private List<CatalogueItem> catalogueItems(TenantContext ctx, String patientId) {
        String fac = patients.facilityOf(ctx, patientId).orElse(null);
        List<CatalogueItem> out = new ArrayList<>();
        for (Offering o : store().offerings(ctx.tenantId(), Set.of(TenantContext.ALL_FACILITIES), null)) {
            if (!o.status().equals("active") || (fac != null && !fac.equals(o.facilityId()))) continue;
            Template t = store().template(ctx.tenantId(), o.templateId(), false).orElse(null);
            if (t == null || !t.status().equals("published") || !t.visibility().equals("patient_subscribable")) continue;
            out.add(new CatalogueItem(o.id(), t.id(), t.nameEn(), t.nameFr(), t.conditionTag(), o.priceXaf(), o.billingPeriod(), null, o.facilityId()));
        }
        return out;
    }

    /** Unsubscribe: the subscription is cancelled, the enrolment withdrawn and its future appointments cancelled by the job (history kept). If-Match = enrolment version. */
    public MyPlan unsubscribe(TenantContext ctx, String patientId, String enrolmentId, Long ifMatch) {
        authorize(ctx);
        long v = version(ifMatch);
        core.tx().execute(ctx, () -> {
            Enrolment e = loadOwn(ctx, patientId, enrolmentId);
            sameVersion(e.version(), v);
            if (!CarePlans.OPEN.contains(e.status())) throw new CarePlanException(Kind.STATE_CONFLICT, "enrolment is already " + e.status());
            if (!store().updateEnrolment(ctx.tenantId(), CarePlanService.withStatus(e, "withdrawn", "patient unsubscribed"), v)) throw new CarePlanException(Kind.VERSION_CONFLICT, "version mismatch");
            store().openSubscriptionOf(ctx.tenantId(), e.id()).ifPresent(s -> core.cancelSubscription(ctx, s));
            store().chatLink(ctx.tenantId(), e.id()).filter(c -> c.closedAt() == null).ifPresent(c -> store().closeChat(ctx.tenantId(), e.id(), now()));
            Instant now = now();
            for (Visit x : store().visits(ctx.tenantId(), e.id())) {
                if (!Set.of("planned", "booked").contains(x.status()) || !x.plannedAt().isAfter(now)) continue;
                store().updateVisit(ctx.tenantId(), new Visit(x.id(), x.enrolmentId(), x.facilityId(), x.seq(), x.plannedAt(), x.appointmentId(), "cancelled", x.bookingError(), x.appointmentId() != null,
                        x.missedAt(), x.escalationStep(), x.followUpId(), x.version() + 1), x.version());
            }
            core.audit().record(ctx, e.facilityId(), "UPDATE_PATIENT", patientId, "Portal: patient unsubscribed from care plan enrolment " + e.id());
            core.events().publish(ctx, e.facilityId(), "care_plan_enrolment", e.id(), "care_plans.enrolment.withdrawn", json("enrolmentId", e.id(), "patientId", patientId, "status", "withdrawn"));
            return null;
        });
        return myPlans(ctx, patientId).stream().filter(p -> p.enrolment().id().equals(enrolmentId)).findFirst().orElseThrow();
    }

    // ---------------------------------------------------------------------------------------------------------- payment
    /**
     * Pays the subscription's current invoice by mobile money (portal path, own invoice only, registered phone only, pending until the provider confirms). The
     * invoice is issued once per period (derived key) and the collection is idempotent on the caller's key. The amount is the offering price, never the client's.
     */
    public Billing.Payment pay(TenantContext ctx, String patientId, String subscriptionId, String provider, String payerPhone, String idemKey) {
        authorize(ctx);
        if (!core.flags().isEnabled(ctx, PAY_FLAG)) throw new CarePlanException(Kind.NOT_FOUND, "mobile money is not enabled for this tenant");
        String k = key(idemKey);
        String prov = need(provider, "provider", 40), phone = need(payerPhone, "payerPhone", 40);
        Subscription s = core.tx().execute(ctx, () -> {
            Subscription cur = loadOwnSubscription(ctx, patientId, subscriptionId);
            if (cur.status().equals("cancelled")) throw new CarePlanException(Kind.STATE_CONFLICT, "subscription is cancelled");
            if (cur.amountXaf() == null || cur.amountXaf() <= 0) throw new CarePlanException(Kind.STATE_CONFLICT, "this plan is not charged");
            if (cur.invoiceId() != null && cur.invoiceId().equals(cur.paidInvoiceId())) throw new CarePlanException(Kind.STATE_CONFLICT, "nothing to pay: the current period is paid (use renew for the next one)");
            if (cur.invoiceId() != null) return cur;
            Enrolment e = loadOwn(ctx, patientId, cur.enrolmentId());
            Template t = core.loadTemplate(ctx, e.templateId(), false);
            String inv = core.billing().issueInvoice(ctx, patientId, "Care plan " + t.code() + " (" + cur.billingPeriod() + ")", cur.amountXaf(), LocalDate.now(ZoneOffset.UTC), "cp-sub-" + cur.id() + "-1");
            Subscription n = withInvoice(cur, inv, null);
            if (!store().updateSubscription(ctx.tenantId(), n, cur.version())) throw new CarePlanException(Kind.VERSION_CONFLICT, "subscription changed concurrently");
            return n;
        });
        Billing.Payment p = core.billing().pay(ctx, patientId, s.invoiceId(), s.amountXaf(), prov, phone, "cp-pay|" + s.id() + "|" + k);
        core.tx().execute(ctx, () -> {
            Subscription cur = store().subscription(ctx.tenantId(), s.id()).orElseThrow();
            if (!p.collectionId().equals(cur.collectionId())) store().updateSubscription(ctx.tenantId(), withInvoice(cur, cur.invoiceId(), p.collectionId()), cur.version());
            core.audit().record(ctx, s.facilityId(), "RECORD_PAYMENT", s.id(), "Portal: care plan subscription mobile-money collection " + p.collectionId() + " (" + p.status() + ")");
            core.events().publish(ctx, s.facilityId(), "care_plan_subscription", s.id(), "care_plans.subscription.payment_started", json("subscriptionId", s.id(), "collectionId", p.collectionId(), "status", p.status()));
            return null;
        });
        return p;
    }

    /** D6 manual renewal: issues the next period's invoice (once per period); the patient then pays it. */
    public Subscription renew(TenantContext ctx, String patientId, String subscriptionId, String idemKey) {
        authorize(ctx);
        key(idemKey);
        return core.tx().execute(ctx, () -> {
            Subscription cur = loadOwnSubscription(ctx, patientId, subscriptionId);
            if (!Set.of("active", "past_due").contains(cur.status())) throw new CarePlanException(Kind.STATE_CONFLICT, "only an active or past-due subscription can be renewed");
            if (cur.invoiceId() != null && !cur.invoiceId().equals(cur.paidInvoiceId())) return cur;   // the renewal invoice already exists
            Enrolment e = loadOwn(ctx, patientId, cur.enrolmentId());
            Template t = core.loadTemplate(ctx, e.templateId(), false);
            String inv = core.billing().issueInvoice(ctx, patientId, "Care plan " + t.code() + " renewal", cur.amountXaf(), cur.periodEnd() == null ? LocalDate.now(ZoneOffset.UTC) : cur.periodEnd(),
                    "cp-sub-" + cur.id() + "-renew-" + cur.periodEnd());
            Subscription n = withInvoice(cur, inv, null);
            if (!store().updateSubscription(ctx.tenantId(), n, cur.version())) throw new CarePlanException(Kind.VERSION_CONFLICT, "subscription changed concurrently");
            core.audit().record(ctx, cur.facilityId(), "CREATE_INVOICE", cur.id(), "Portal: care plan subscription renewal invoice issued");
            core.events().publish(ctx, cur.facilityId(), "care_plan_subscription", cur.id(), "care_plans.subscription.renewal_requested", json("subscriptionId", cur.id()));
            return n;
        });
    }

    private static Subscription withInvoice(Subscription s, String invoiceId, String collectionId) {
        return new Subscription(s.id(), s.enrolmentId(), s.offeringId(), s.facilityId(), s.patientId(), s.status(), s.amountXaf(), s.billingPeriod(), s.periodStart(), s.periodEnd(),
                invoiceId, s.paidInvoiceId(), collectionId, s.remindedAt(), s.createdAt(), s.version() + 1);
    }

    // ---------------------------------------------------------------------------------------------------------- progress, education
    public CarePlanService.Progress progress(TenantContext ctx, String patientId, String enrolmentId) {
        authorize(ctx);
        return core.tx().execute(ctx, () -> core.progressOf(ctx, loadOwn(ctx, patientId, enrolmentId)));
    }

    public List<Education> education(TenantContext ctx, String patientId, String enrolmentId) {
        authorize(ctx);
        return core.tx().execute(ctx, () -> {
            Enrolment e = loadOwn(ctx, patientId, enrolmentId);
            return store().version(ctx.tenantId(), e.templateId(), e.templateVersionNo()).orElseThrow().definition().education();
        });
    }

    public List<Visit> visits(TenantContext ctx, String patientId, String enrolmentId) {
        authorize(ctx);
        return core.tx().execute(ctx, () -> store().visits(ctx.tenantId(), loadOwn(ctx, patientId, enrolmentId).id()));
    }

    // ---------------------------------------------------------------------------------------------------------- Health Chat
    public CarePlanService.ChatView chat(TenantContext ctx, String patientId, String enrolmentId, String cursor, int limit) {
        authorize(ctx);
        return core.tx().execute(ctx, () -> {
            Enrolment e = loadOwn(ctx, patientId, enrolmentId);
            core.chat().markRead(ctx, e.id(), true);
            var v = core.chatView(ctx, e, cursor, limit, false);
            // the patient sees its own shares, never who on the team opened them
            return new CarePlanService.ChatView(v.enrolmentId(), v.open(), v.bannerEn(), v.bannerFr(), v.emergencyNumber(), v.replyTimeEn(), v.replyTimeFr(), v.messages(), List.of());
        });
    }

    /** Opens the chat from the patient side, only when the template allows it (D7). */
    public CarePlanService.ChatView openChat(TenantContext ctx, String patientId, String enrolmentId) {
        authorize(ctx);
        return core.tx().execute(ctx, () -> {
            Enrolment e = loadOwn(ctx, patientId, enrolmentId);
            if (!e.status().equals("active")) throw new CarePlanException(Kind.STATE_CONFLICT, "a Health Chat needs an active enrolment");
            if (!store().version(ctx.tenantId(), e.templateId(), e.templateVersionNo()).orElseThrow().definition().allowPatientChat())
                throw new CarePlanException(Kind.STATE_CONFLICT, "your care team opens the Health Chat for this plan");
            if (store().chatLink(ctx.tenantId(), e.id()).filter(c -> c.closedAt() == null).isEmpty()) {
                store().openChat(ctx.tenantId(), e.id(), ctx.actorId(), now());
                core.audit().record(ctx, e.facilityId(), "UPDATE_PATIENT", patientId, "Portal: patient opened the Health Chat of care plan " + e.id());
                core.events().publish(ctx, e.facilityId(), "care_plan_enrolment", e.id(), "care_plans.chat.opened", json("enrolmentId", e.id(), "by", "patient"));
            }
            return core.chatView(ctx, e, null, 50, false);
        });
    }

    /**
     * The patient writes to its care team; optionally shares one of its OWN released results (lab_result or imaging_result). Each share is written to the
     * append-only disclosure log once per care-team recipient. Idempotent on the key.
     */
    public Chat.Message post(TenantContext ctx, String patientId, String enrolmentId, String body, String shareKind, String shareId, String idemKey) {
        authorize(ctx);
        String k = key(idemKey);
        String b = need(body, "body", 4000);
        String sk = opt(shareKind, "share.kind", 20), sid = opt(shareId, "share.id", 200);
        if ((sk == null) != (sid == null)) throw new CarePlanException(Kind.INVALID, "share.kind and share.id go together");
        if (sk != null && !Set.of("lab_result", "imaging_result").contains(sk)) throw new CarePlanException(Kind.INVALID, "share.kind must be lab_result or imaging_result");
        String hash = IdempotencyKeys.sha256("cp-chat-patient|" + patientId + "|" + enrolmentId + "|" + b + "|" + sk + "|" + sid);
        return core.tx().execute(ctx, () -> {
            Enrolment e = loadOwn(ctx, patientId, enrolmentId);
            var prior = core.idempotency().find(ctx.tenantId(), k);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new CarePlanException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return core.findMessage(ctx, loadOwn(ctx, patientId, enrolmentId).id(), prior.get().resultId());
            }
            core.requireOpenChat(ctx, e);
            if (sk != null && !records.releasedOwn(ctx, patientId, sk.equals("lab_result") ? "lab" : "imaging", sid)) throw new CarePlanException(Kind.NOT_FOUND, "record not found");
            Chat.Message m = core.chat().post(ctx, e.facilityId(), patientId, e.id(), true, b, sk, sid);
            if (sk != null) {
                Instant now = now();
                List<String> recipients = new ArrayList<>();
                if (e.primaryClinicianId() != null) recipients.add(e.primaryClinicianId());
                e.careTeam().stream().filter(x -> !recipients.contains(x)).forEach(recipients::add);
                for (String r : recipients)
                    store().insertDisclosure(ctx.tenantId(), new Disclosure(UUID.randomUUID(), e.facilityId(), e.id(), m.id(), ctx.actorId(), "patient", r, r.equals(e.primaryClinicianId()) ? "primary_clinician" : "care_team",
                            patientId, sk, sid, "care_plan_follow_up", "Shared by the patient in the care-plan Health Chat", now, null));
                core.audit().record(ctx, e.facilityId(), "EXPORT_DATA", patientId, "Portal: patient shared " + sk + " " + sid + " with the care team (" + recipients.size() + " recipients) of care plan " + e.id());
                core.events().publish(ctx, e.facilityId(), "care_plan_enrolment", e.id(), "care_plans.chat.record_shared", json("enrolmentId", e.id(), "messageId", m.id(), "kind", sk));
            }
            core.idempotency().remember(ctx.tenantId(), k, hash, m.id());
            return m;
        });
    }

    // ---------------------------------------------------------------------------------------------------------- internals
    /** The caller's own linked patient's enrolment, else 404 (never 403, so another patient's ids cannot be probed). */
    Enrolment loadOwn(TenantContext ctx, String patientId, String enrolmentId) {
        patients.requireLinked(ctx, patientId);
        return store().enrolment(ctx.tenantId(), enrolmentId, false).filter(e -> e.patientId().equals(patientId))
                .orElseThrow(() -> new CarePlanException(Kind.NOT_FOUND, "care plan not found"));
    }

    private Subscription loadOwnSubscription(TenantContext ctx, String patientId, String id) {
        patients.requireLinked(ctx, patientId);
        return store().subscription(ctx.tenantId(), id).filter(s -> s.patientId().equals(patientId)).orElseThrow(() -> new CarePlanException(Kind.NOT_FOUND, "subscription not found"));
    }
}
