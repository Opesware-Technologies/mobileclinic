package com.opeshealth.sandbox.application;

import com.opeshealth.diagnostics.application.DiagnosticsControlsService;
import com.opeshealth.diagnostics.application.LabService;
import com.opeshealth.diagnostics.application.RadiologyService;
import com.opeshealth.diagnostics.domain.LabOrder;
import com.opeshealth.diagnostics.domain.RadiologyStudy;
import com.opeshealth.inpatient_acute.application.InpatientService;
import com.opeshealth.inpatient_acute.application.News2Service;
import com.opeshealth.inpatient_acute.domain.Inpatient;
import com.opeshealth.orders_medication.application.EmarService;
import com.opeshealth.orders_medication.application.ProductIdentifierService;
import com.opeshealth.orders_medication.application.RxService;
import com.opeshealth.orders_medication.application.StockService;
import com.opeshealth.orders_medication.domain.StockLot;
import com.opeshealth.outpatient_clinical.application.EncounterService;
import com.opeshealth.outpatient_clinical.application.FollowUpService;
import com.opeshealth.outpatient_clinical.application.TriageService;
import com.opeshealth.outpatient_clinical.application.ConsultationControlsService;
import com.opeshealth.outpatient_clinical.application.flow.QueueService;
import com.opeshealth.outpatient_clinical.application.flow.SchedulingService;
import com.opeshealth.outpatient_clinical.domain.Encounter;
import com.opeshealth.outpatient_clinical.domain.FollowUp;
import com.opeshealth.outpatient_clinical.domain.News2Observations;
import com.opeshealth.outpatient_clinical.domain.Preconsult;
import com.opeshealth.outpatient_clinical.domain.VitalSigns;
import com.opeshealth.outpatient_clinical.domain.flow.Appointment;
import com.opeshealth.outpatient_clinical.domain.flow.QueueTicket;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.platform.application.ClinicalGateService;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.ClinicalGate;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.BillingService;
import com.opeshealth.revenue_cycle.application.CatalogueService;
import com.opeshealth.revenue_cycle.application.ChargePostingService;
import com.opeshealth.revenue_cycle.application.PricingService;
import com.opeshealth.revenue_cycle.application.TariffLedgerService;
import com.opeshealth.revenue_cycle.domain.Billing;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * Loads a SYNTHETIC clinical dataset into a demo/test tenant, only through the public application services, each step executed AS the staff
 * member whose job it is (a TenantContext built from that person's membership: subject, login roles, facilities), so every role check, RLS
 * binding, facility check, outbox event and audit row of the real API applies and the record carries the right actor.
 *
 * <p>Phase 1, institutional data (admin, plus the seeder service account as the PROPOSER of tariff drafts so the clinic admin approves them,
 * maker-checker intact): lab tests (revenue catalogue + tariffs + lab reference ranges), imaging procedures (catalogue + tariffs), 500 drugs
 * (catalogue + tariffs + one pharmacy stock item each + ATC product identifier), service and bed tariffs, wards/beds, queue service points
 * and visit types. Everything lands where the admin screens read and write it.
 *
 * <p>Phase 2, one journey per synthetic patient spread over the last ~90 days: registration, queue ticket, triage with vitals (+ NEWS2
 * observations), consultation, lab orders with specimen and results (some abnormal, a few critical), imaging with a report, prescription
 * verified and dispensed, for ~35% an admission with eMAR injections given at the bedside, nursing notes and a discharge summary, follow-up
 * (completed, missed or upcoming), charges on the patient's invoice and payments (full, partial or none).
 *
 * <p>Deterministic and idempotent: every step is recorded under a {@code clinical-seed:v1:...} idempotency marker with its result id; a re-run
 * replays recorded steps without calling the service again and continues where a failed run stopped. The run marker is written last.
 * Guarded: refuses unless explicitly enabled, outside environments demo/test/local, under a production profile (unless
 * {@code allow-prod-profile} is also set explicitly, for a test server that runs the hardened prod profile), and for a tenant not flagged
 * is_demo.
 */
public class ClinicalJourneySeeder {
    public static final String PREFIX = "clinical-seed:v1";
    public static final String MARKER_KEY = PREFIX + ":done";
    public static final String SYSTEM_ACTOR = "system:clinical-seeder";

    public record Settings(boolean enabled, String environment, Collection<String> profiles, boolean allowProdProfile, String tenantId, String facilityId,
                           int patients, int drugs, List<String> enableGates) {}

    public record Actor(String subjectId, String displayName, Set<String> facilityIds, Set<String> roles) {}

    /** Platform reads the seeder needs (platform tables belong to the kernel). */
    public interface TenantInfo {
        boolean isDemoTenant(TenantContext ctx);
        boolean facilityExists(TenantContext ctx, String facilityId);
        /** Active staff memberships of the tenant (subject, display name, facilities, login roles). */
        List<Actor> staff(TenantContext ctx);
    }

    /** The public services the journeys go through; a null service means its steps are skipped (reported in the summary). */
    public record Services(PatientService patients, QueueService queue, SchedulingService scheduling, TriageService triage, EncounterService encounters, FollowUpService followUps,
                           LabService labs, RadiologyService radiology, DiagnosticsControlsService diagnosticsControls, RxService rx, StockService stock,
                           ProductIdentifierService productIds, EmarService emar, InpatientService inpatient, News2Service news2, ChargePostingService charges,
                           BillingService billing, CatalogueService catalogue, PricingService pricing, TariffLedgerService tariffs, ClinicalGateService gates) {}

    public record Summary(boolean alreadySeeded, Map<String, Integer> created, Map<String, Integer> failed, Map<String, String> firstError, List<String> skipped) {}

    private final Settings s;
    private final TenantScopedTransactions tx;
    private final TenantInfo info;
    private final IdempotencyKeys idem;
    private final SeedClock clock;
    private final Services svc;

    private final Map<String, Integer> created = new TreeMap<>();
    private final Map<String, Integer> failed = new TreeMap<>();
    private final Map<String, String> firstError = new TreeMap<>();
    private final List<String> skipped = new ArrayList<>();

    private TenantContext sys, admin, proposer, clinician, nurse, lab, radio, pharmacist, cashier;
    private Actor clinicianActor, nurseActor, labActor;
    private final Map<String, String> lotByDrug = new LinkedHashMap<>();
    private final List<String> beds = new ArrayList<>();
    private Instant realNow;

    public ClinicalJourneySeeder(Settings settings, TenantScopedTransactions tx, TenantInfo info, IdempotencyKeys idem, SeedClock clock, Services services) {
        this.s = settings; this.tx = tx; this.info = info; this.idem = idem; this.clock = clock; this.svc = services;
    }

    /** The guard alone: explicit enable, allowed environment, no production profile unless explicitly allowed as well. */
    public static void check(Settings s) {
        SandboxSeedGuard.check(s.enabled(), s.environment(), s.allowProdProfile() ? List.of() : s.profiles());
        if (s.allowProdProfile() && (s.profiles() == null || s.profiles().stream().noneMatch(p -> SandboxSeedGuard.FORBIDDEN_PROFILES.contains(p.toLowerCase(Locale.ROOT)))))
            throw new SandboxSeedGuard.Refused("allow-prod-profile is set but no production profile is active: remove it (it may only ever be set for a one-shot run on a test server)");
        if (s.tenantId() == null || s.tenantId().isBlank()) throw new SandboxSeedGuard.Refused("no seed tenant configured (opes.seed.clinical.tenant-id)");
        if (s.facilityId() == null || s.facilityId().isBlank()) throw new SandboxSeedGuard.Refused("no seed facility configured (opes.seed.clinical.facility-id)");
    }

    public Summary seed() {
        check(s);
        sys = new TenantContext(s.tenantId(), Set.of(TenantContext.ALL_FACILITIES), SYSTEM_ACTOR, Set.of("admin"), false);
        if (!info.isDemoTenant(sys)) throw new SandboxSeedGuard.Refused("tenant '" + s.tenantId() + "' is not a demo tenant (platform.tenants.is_demo); refusing to seed");
        if (!info.facilityExists(sys, s.facilityId())) throw new SandboxSeedGuard.Refused("facility " + s.facilityId() + " does not exist in tenant " + s.tenantId());
        if (tx.execute(sys, () -> idem.find(s.tenantId(), MARKER_KEY)).isPresent()) return new Summary(true, Map.of(), Map.of(), Map.of(), List.of());
        resolveStaff();
        realNow = Instant.now().truncatedTo(ChronoUnit.MINUTES);
        LocalDate anchor = LocalDate.parse(once("anchor", () -> LocalDate.ofInstant(realNow, ZoneOffset.UTC).toString()));
        try {
            clock.pin(anchor.minusDays(95).atTime(6, 0).toInstant(ZoneOffset.UTC));
            gates();
            catalogues(anchor);
            facilitiesSetup();
            List<ClinicalSeedJourneys.Plan> plans = ClinicalSeedJourneys.plans(s.patients(), anchor);
            for (ClinicalSeedJourneys.Plan p : plans) {
                try { journey(p); } catch (RuntimeException e) { failed.merge("journey", 1, Integer::sum); firstError.putIfAbsent("journey", e.getClass().getSimpleName() + ": " + e.getMessage()); }
            }
        } finally {
            clock.release();
        }
        if (failed.isEmpty()) tx.execute(sys, () -> { idem.remember(s.tenantId(), MARKER_KEY, "v1", "seeded"); return null; });
        return new Summary(false, Map.copyOf(created), Map.copyOf(failed), Map.copyOf(firstError), List.copyOf(skipped));
    }

    // ---- actors ---------------------------------------------------------------------------------------------------------------
    private void resolveStaff() {
        List<Actor> staff = info.staff(sys);
        admin = ctxOf(pick(staff, "admin"));
        clinicianActor = pick(staff, "clinician");
        clinician = ctxOf(clinicianActor);
        nurseActor = pick(staff, "triage_nurse");
        nurse = ctxOf(nurseActor);
        labActor = pick(staff, "lab_technician");
        lab = ctxOf(labActor);
        radio = ctxOf(pick(staff, "radiographer"));
        pharmacist = ctxOf(pick(staff, "pharmacist"));
        cashier = ctxOf(pick(staff, "cashier"));
        proposer = new TenantContext(s.tenantId(), Set.of(TenantContext.ALL_FACILITIES), SYSTEM_ACTOR, Set.of("admin"), false);
    }

    private Actor pick(List<Actor> staff, String role) {
        return staff.stream().filter(a -> a.roles().contains(role)).sorted(java.util.Comparator.comparing(Actor::subjectId)).findFirst()
                .orElseThrow(() -> new SandboxSeedGuard.Refused("no active staff member with login role '" + role + "' in tenant " + s.tenantId()));
    }

    private TenantContext ctxOf(Actor a) {
        return new TenantContext(s.tenantId(), a.facilityIds(), a.subjectId(), a.roles(), true);
    }

    // ---- step bookkeeping -----------------------------------------------------------------------------------------------------
    /** Runs the step once: a recorded step returns its stored result id; a failed step is counted and returns null. */
    private String once(String key, Supplier<String> action) {
        String k = PREFIX + ":step:" + key;
        var prior = tx.execute(sys, () -> idem.find(s.tenantId(), k));
        if (prior.isPresent()) {
            // D521: a replayed step re-checks facility access like a fresh one (the seed facility must still be reachable)
            if (!sys.canAccessFacility(s.facilityId())) throw new SandboxSeedGuard.Refused("seed facility " + s.facilityId() + " is not accessible");
            return prior.get().resultId();
        }
        String kind = key.contains(":") ? key.substring(0, key.indexOf(':')) : key;
        try {
            String id = action.get();
            String stored = id == null ? "-" : id;
            tx.execute(sys, () -> { idem.remember(s.tenantId(), k, "clinical-seed", stored); return null; });
            created.merge(kind, 1, Integer::sum);
            return stored;
        } catch (RuntimeException e) {
            failed.merge(kind, 1, Integer::sum);
            firstError.putIfAbsent(kind, e.getClass().getSimpleName() + ": " + String.valueOf(e.getMessage()));
            return null;
        }
    }

    private static String key(String... parts) { return String.join(":", parts); }

    private void at(Instant t) { clock.pin(t.truncatedTo(ChronoUnit.SECONDS)); }

    private boolean inPast(Instant t) { return t.isBefore(realNow); }

    // ---- phase 1: gates and institutional data -----------------------------------------------------------------------------------
    private void gates() {
        if (svc.gates() == null) { skipped.add("clinical gates (service absent)"); return; }
        for (String g : s.enableGates()) {
            if (g.isBlank()) continue;
            ClinicalGate gate = java.util.Arrays.stream(ClinicalGate.values()).filter(x -> x.key().equals(g.trim())).findFirst().orElseThrow(() -> new IllegalArgumentException("unknown gate " + g));
            once(key("gate", gate.key()), () -> {
                if (svc.gates().isOn(admin, gate)) return "already-on";
                return svc.gates().set(admin, gate, true, "SYNTHETIC-TEST-CLINIC-SEED", "synthetic-dataset-v1", 0, PREFIX + ":gate:" + gate.key()).gate().key();
            });
        }
    }

    private void catalogues(LocalDate anchor) {
        var labs = ClinicalSeedData.labTests();
        var imaging = ClinicalSeedData.imaging();
        var drugs = ClinicalSeedData.drugs().subList(0, Math.min(s.drugs(), 500));
        if (svc.catalogue() != null && svc.pricing() != null && svc.tariffs() != null) {
            List<CatalogueService.ImportRow> rows = new ArrayList<>();
            StringBuilder csv = new StringBuilder("kind,code,tariffCode,name,category,standardPriceXaf\n");
            for (var t : labs) { rows.add(new CatalogueService.ImportRow("lab_test", t.code(), t.name(), t.code(), true)); csv.append(line("lab_test", t.code(), t.name(), "laboratory", t.priceXaf())); }
            for (var t : imaging) {
                boolean proc = "PROCEDURE".equals(t.type());
                rows.add(new CatalogueService.ImportRow(proc ? "service" : "imaging", t.code(), t.name(), t.code(), true));
                csv.append(line(proc ? "service" : "imaging", t.code(), t.name(), proc ? "procedure" : "imaging", t.priceXaf()));
            }
            for (var d : drugs) { rows.add(new CatalogueService.ImportRow("medication", d.code(), d.displayName(), d.code(), true)); csv.append(line("medication", d.code(), d.displayName(), "pharmacy", d.priceXaf())); }
            for (String[] sv : ClinicalSeedJourneys.SERVICES) { rows.add(new CatalogueService.ImportRow(sv[0], sv[1], sv[2], sv[1], true)); csv.append(line(sv[0], sv[1], sv[2], sv[3], Long.parseLong(sv[4]))); }
            at(anchor.minusDays(95).atTime(7, 0).toInstant(ZoneOffset.UTC));
            once("catalogue:items", () -> { var r = svc.catalogue().importItems(admin, rows, false); return "created=" + r.created() + ",updated=" + r.updated(); });
            once("catalogue:prices", () -> { var r = svc.pricing().importPrices(proposer, csv.toString(), false); return "drafts=" + r.created(); });
            once("catalogue:approvals", () -> {
                int n = 0;
                for (int guard = 0; guard < 100; guard++) {
                    var page = svc.tariffs().changes(admin, "draft", null, 200);
                    var mine = page.items().stream().filter(c -> SYSTEM_ACTOR.equals(c.maker())).toList();
                    if (mine.isEmpty()) break;
                    for (var c : mine) { svc.tariffs().approve(admin, c.id(), "Synthetic institutional price list (test clinic seed)"); n++; }
                }
                return "approved=" + n;
            });
        } else skipped.add("revenue catalogue / tariffs (service absent)");

        if (svc.diagnosticsControls() != null) {
            for (var t : labs) for (var p : t.params()) {
                if (p.low().isBlank() && p.high().isBlank()) continue;
                once(key("labref", t.code(), p.name()), () -> svc.diagnosticsControls().addReference(admin, new DiagnosticsControlsService.ReferenceInput(t.name(), p.name(), p.unit(),
                        "Institutional reference (synthetic seed)", "any", null, null, dec(p.low()), dec(p.high()), dec(p.criticalLow()), dec(p.criticalHigh())), PREFIX + ":labref:" + t.code() + ":" + p.name()).id());
            }
        } else skipped.add("lab reference ranges (service absent)");

        if (svc.stock() != null) {
            LocalDate expiry = anchor.plusYears(2).withDayOfMonth(1);
            for (var d : drugs) {
                String lot = once(key("stock", d.code()), () -> {
                    boolean inj = "INJECTION".equals(d.stockForm());
                    return svc.stock().receive(admin, new StockService.ReceiveInput(s.facilityId(), d.displayName(), d.inn(), StockLot.Category.valueOf(d.stockCategory()),
                            StockLot.Form.valueOf(d.stockForm()), d.form(), inj ? 600 : 3000, inj ? 40 : 100, "SYN-" + d.code(), expiry), PREFIX + ":stock:" + d.code()).id();
                });
                if (lot != null) lotByDrug.put(d.code(), lot);
                if (svc.productIds() != null && lot != null)
                    once(key("atc", d.code()), () -> svc.productIds().register(pharmacist, new ProductIdentifierService.Input(s.facilityId(), d.displayName(), "atc", d.atc()), PREFIX + ":atc:" + d.code()).id());
            }
        } else skipped.add("pharmacy stock items (service absent)");
    }

    private static String line(String kind, String code, String name, String category, long price) {
        return kind + "," + code + "," + code + ",\"" + name.replace("\"", "\"\"") + "\"," + category + "," + price + "\n";
    }

    private static BigDecimal dec(String v) { return v == null || v.isBlank() ? null : new BigDecimal(v); }

    private void facilitiesSetup() {
        if (svc.inpatient() != null) {
            String[][] wards = {{"Synthetic Medical Ward", "GENERAL", "M"}, {"Synthetic Paediatric Ward", "PEDIATRIC", "P"}, {"Synthetic Maternity Ward", "MATERNITY", "O"}};
            for (String[] w : wards) {
                String wardId = once(key("ward", w[2]), () -> svc.inpatient().createWard(admin, s.facilityId(), w[0], Inpatient.WardCategory.valueOf(w[1]), 16).id());
                if (wardId == null) continue;
                for (int b = 1; b <= 16; b++) {
                    final int n = b;
                    String bed = once(key("bed", w[2], String.valueOf(b)), () -> svc.inpatient().addBed(admin, wardId, w[2] + "-" + String.format("%02d", n)).id());
                    if (bed != null) beds.add(w[2] + "|" + wardId + "|" + bed);
                }
            }
        } else skipped.add("wards and beds (service absent)");
        if (svc.queue() != null) {
            once("servicepoint:TRIAGE", () -> svc.queue().createServicePoint(admin, new QueueService.ServicePointInput("TRIAGE", "Triage", "Triage", true, "triage"), PREFIX + ":sp:TRIAGE").code());
            once("servicepoint:CONSULT", () -> svc.queue().createServicePoint(admin, new QueueService.ServicePointInput("CONSULT", "Consultation", "Consultation", true, "consultation"), PREFIX + ":sp:CONSULT").code());
        } else skipped.add("queue (service absent)");
        if (svc.scheduling() != null) {
            once("visittype:FOLLOWUP", () -> svc.scheduling().createVisitType(admin, new SchedulingService.VisitTypeInput("FOLLOWUP", "Follow-up visit", "Visite de suivi", "#2E7D32", 20, true), PREFIX + ":vt:FOLLOWUP").code());
            once("visittype:ANC", () -> svc.scheduling().createVisitType(admin, new SchedulingService.VisitTypeInput("ANC", "Antenatal check-up", "Consultation prenatale", "#AD1457", 30, true), PREFIX + ":vt:ANC").code());
        } else skipped.add("appointments (service absent)");
    }

    // ---- phase 2: one journey ------------------------------------------------------------------------------------------------
    private void journey(ClinicalSeedJourneys.Plan p) {
        String n = p.no();
        Instant t0 = p.arrival();
        if (!inPast(t0)) return;
        at(t0);
        String patientId = once(key("patient", n), () -> svc.patients().register(admin, s.facilityId(), new Patient(null, null, null, null, p.fullName(), p.age(), p.female() ? Patient.Gender.FEMALE : Patient.Gender.MALE,
                p.phone(), p.town(), null, null, null, null, p.allergies(), p.chronic(), p.age() < 15 || p.no().hashCode() % 3 == 0 ? Patient.Language.FR : Patient.Language.EN, null, 0), PREFIX + ":patient:" + n).id());
        if (patientId == null) return;
        var sc = p.scenario();

        if (svc.queue() != null) {
            at(t0.plusSeconds(5 * 60));
            String ticket = once(key("ticket", n), () -> svc.queue().checkIn(nurse, new QueueService.CheckInInput(s.facilityId(), patientId, "TRIAGE", null), PREFIX + ":ticket:" + n).ticket().id());
            if (ticket != null) {
                at(t0.plusSeconds(12 * 60));
                once(key("ticketcall", n), () -> { var v = svc.queue().get(nurse, ticket); return svc.queue().transition(nurse, ticket, QueueTicket.Action.CALL, null, null, v.ticket().version()).ticket().status().name(); });
                at(t0.plusSeconds(14 * 60));
                once(key("ticketserve", n), () -> { var v = svc.queue().get(nurse, ticket); return svc.queue().transition(nurse, ticket, QueueTicket.Action.SERVE, null, null, v.ticket().version()).ticket().status().name(); });
                at(t0.plusSeconds(30 * 60));
                once(key("ticketroute", n), () -> { var v = svc.queue().get(nurse, ticket); return svc.queue().transition(nurse, ticket, QueueTicket.Action.ROUTE, "CONSULT", "triage done", v.ticket().version()).ticket().status().name(); });
            }
        }

        String preconsultId = null;
        if (svc.triage() != null) {
            at(t0.plusSeconds(15 * 60));
            var v = p.vitals();
            preconsultId = once(key("triage", n), () -> svc.triage().record(nurse, new TriageService.TriageInput(patientId, sc.complaint(), sc.symptoms(), sc.symptomNotes(), sc.durationDays(), Preconsult.DurationUnit.DAYS,
                    p.priorMeds(), p.priorMeds() ? "Paracetamol at home" : null, p.pain(), v, new News2Observations(p.avpu(), p.onO2(), p.onO2() ? "nasal_cannula" : null, p.onO2() ? 2.0 : null, "SCALE_1",
                    p.female() && p.age() >= 15 && p.age() <= 45 ? (sc.antenatal() ? "PREGNANT" : "NOT_PREGNANT") : null)), PREFIX + ":triage:" + n, ConsultationControlsService.NURSING_ROLES).preconsult().id());
        }

        // consultation
        at(t0.plusSeconds(45 * 60));
        LocalDate visitDay = LocalDate.ofInstant(t0, ZoneOffset.UTC);
        LocalDate followUp = sc.followUpDays() > 0 ? visitDay.plusDays(sc.followUpDays()) : null;
        List<Encounter.PrescribedItem> items = new ArrayList<>();
        List<RxService.LineInput> lines = new ArrayList<>();
        for (var rxl : p.prescriptions()) {
            String lot = lotByDrug.get(rxl.drugCode());
            if (lot == null) continue;
            items.add(new Encounter.PrescribedItem(lot, rxl.name(), rxl.dosage(), rxl.frequency(), rxl.days(), rxl.quantity(), rxl.instructions()));
            lines.add(new RxService.LineInput(lot, rxl.name(), rxl.dosage(), rxl.frequency(), rxl.days(), rxl.quantity(), rxl.instructions()));
        }
        final String pre = preconsultId;
        String encounterId = svc.encounters() == null ? null : once(key("encounter", n), () -> svc.encounters().record(clinician, new EncounterService.EncounterInput(patientId, pre, clinicianActor.displayName(),
                Encounter.ClinicianRole.DOCTOR, sc.complaint(), p.examination(), sc.diagnosis(), sc.secondary(), p.vitals(), List.of(), items, followUp != null, followUp,
                followUp == null ? null : sc.followUpReason(), p.plan()), PREFIX + ":encounter:" + n).encounter().id());
        if (encounterId == null) return;
        charge(n, "consult", patientId, "service", "SRV-CONSULT", "General consultation", 1, t0.plusSeconds(50 * 60));

        // labs
        int li = 0;
        for (var lo : p.labs()) {
            final int idx = ++li;
            final var t = lo.test();
            at(t0.plusSeconds((50 + idx) * 60L));
            String orderId = svc.labs() == null ? null : once(key("laborder", n, String.valueOf(idx)), () -> svc.labs().order(clinician, new LabService.OrderInput(patientId, LabOrder.Category.valueOf(t.category()), t.name(),
                    LabOrder.SpecimenType.valueOf(t.specimen()), LabOrder.SpecimenStatus.PENDING_COLLECTION, lo.urgency(), sc.diagnosis(), clinicianActor.displayName()), PREFIX + ":laborder:" + n + ":" + idx).id());
            if (orderId == null) continue;
            charge(n, "lab" + idx, patientId, "lab_test", t.code(), t.name(), 1, t0.plusSeconds((52 + idx) * 60L));
            at(t0.plusSeconds((60 + idx) * 60L));
            once(key("specimen", n, String.valueOf(idx), "collected"), () -> svc.labs().updateSpecimen(lab, orderId, LabOrder.SpecimenStatus.COLLECTED, "Collected at the bench").specimenStatus().name());
            at(t0.plusSeconds((70 + idx) * 60L));
            once(key("specimen", n, String.valueOf(idx), "received"), () -> svc.labs().updateSpecimen(lab, orderId, LabOrder.SpecimenStatus.RECEIVED, null).specimenStatus().name());
            Instant resultAt = t0.plusSeconds((110 + idx * 7) * 60L);
            if (!inPast(resultAt)) continue;
            at(resultAt);
            once(key("labresult", n, String.valueOf(idx)), () -> svc.labs().recordResults(lab, orderId, lo.results(), lo.interpretation(), labActor.displayName()).status().name());
        }

        // imaging
        if (p.imaging() != null && svc.radiology() != null) {
            var im = p.imaging();
            at(t0.plusSeconds(58 * 60));
            if ("PROCEDURE".equals(im.type())) {
                charge(n, "proc", patientId, "service", im.code(), im.name(), 1, t0.plusSeconds(59 * 60));
            } else {
                String studyId = once(key("imaging", n), () -> svc.radiology().order(clinician, patientId, RadiologyStudy.Type.valueOf(im.type()), im.bodyPart(), PREFIX + ":imaging:" + n).id());
                if (studyId != null) {
                    charge(n, "img", patientId, "imaging", im.code(), im.name(), 1, t0.plusSeconds(59 * 60));
                    Instant rep = t0.plusSeconds(100 * 60);
                    if (inPast(rep)) { at(rep); once(key("imagingreport", n), () -> svc.radiology().complete(radio, studyId, p.imagingFindings(), p.imagingImpression()).status().name()); }
                }
            }
        }

        // prescription: ordered by the clinician, verified and dispensed by the pharmacist
        if (!lines.isEmpty() && svc.rx() != null) {
            at(t0.plusSeconds(130 * 60));
            String rxId = once(key("rx", n), () -> svc.rx().create(clinician, new RxService.CreateInput(encounterId, lines, "SYN-LIC-CM-0001", "synthetic-signature:" + clinicianActor.subjectId()), PREFIX + ":rx:" + n).id());
            if (rxId != null) {
                at(t0.plusSeconds(150 * 60));
                once(key("rxverify", n), () -> { var o = svc.rx().get(pharmacist, rxId); return svc.rx().verify(pharmacist, rxId, o.version()).state().name(); });
                at(t0.plusSeconds(160 * 60));
                once(key("rxdispense", n), () -> {
                    var o = svc.rx().get(pharmacist, rxId);
                    List<RxService.DispenseItem> di = o.lines().stream().map(l -> new RxService.DispenseItem(l.lineNo(), l.quantityOrdered())).toList();
                    return String.valueOf(svc.rx().dispense(pharmacist, rxId, o.version(), di, PREFIX + ":rxdispense:" + n).dispensings().size());
                });
            }
        }

        Instant end = t0.plusSeconds(170 * 60);
        // admission
        if (p.admission() != null && svc.inpatient() != null) end = admission(p, patientId, t0);

        // payment at the cash desk
        if (svc.billing() != null && inPast(end)) {
            at(end.plusSeconds(15 * 60));
            once(key("payment", n), () -> {
                var invoices = svc.billing().invoices(admin, patientId, null, null, 20);
                long paid = 0;
                int k = 0;
                for (var inv : invoices.items()) {
                    if (inv.balanceDue() <= 0) continue;
                    long amount = switch (p.payment()) {
                        case FULL -> inv.balanceDue();
                        case PARTIAL -> Math.max(500, (inv.balanceDue() / 2) / 100 * 100);
                        case NONE -> 0;
                    };
                    if (amount <= 0 || amount > inv.balanceDue()) continue;
                    svc.billing().recordPayment(cashier, new BillingService.PaymentInput(inv.id(), amount, Billing.Method.CASH, null, "SYN-RCPT-" + n + "-" + (++k)), PREFIX + ":payment:" + n + ":" + inv.id());
                    paid += amount;
                }
                return p.payment().name() + ":" + paid;
            });
        }

        // follow-up / check-up
        if (followUp != null && svc.scheduling() != null) {
            at(t0.plusSeconds(175 * 60));
            Instant start = followUp.atTime(9, 0).toInstant(ZoneOffset.UTC).plusSeconds((Integer.parseInt(n) % 8) * 20L * 60);
            String apptId = once(key("appointment", n), () -> svc.scheduling().create(nurse, new SchedulingService.CreateInput(s.facilityId(), patientId, sc.antenatal() ? "ANC" : "FOLLOWUP", clinicianActor.subjectId(), null,
                    start, start.plusSeconds(20 * 60), Appointment.Channel.DESK), PREFIX + ":appointment:" + n).id());
            if (apptId != null && inPast(start.plusSeconds(3600))) {
                if (p.followUpAttended()) {
                    at(start.minusSeconds(24 * 3600));
                    once(key("apptconfirm", n), () -> { var a = svc.scheduling().get(nurse, apptId); return svc.scheduling().transition(nurse, apptId, Appointment.Action.CONFIRM, null, a.version()).status().name(); });
                    at(start.minusSeconds(10 * 60));
                    once(key("apptcheckin", n), () -> { var a = svc.scheduling().get(nurse, apptId); return svc.scheduling().transition(nurse, apptId, Appointment.Action.CHECK_IN, null, a.version()).status().name(); });
                    at(start.plusSeconds(25 * 60));
                    charge(n, "review", patientId, "service", "SRV-REVIEW", "Follow-up review", 1, start.plusSeconds(26 * 60));
                    if (svc.followUps() != null) once(key("followupdone", n), () -> {
                        var fu = svc.followUps().list(clinician, FollowUp.Status.PENDING, null, 200).items().stream().filter(f -> f.patientId().equals(patientId)).findFirst();
                        return fu.map(f -> svc.followUps().updateStatus(clinician, f.id(), FollowUp.Status.RESOLVED, "Seen at the follow-up visit: " + sc.followUpOutcome()).status().name()).orElse("none");
                    });
                } else {
                    at(start.minusSeconds(24 * 3600));
                    once(key("apptconfirm", n), () -> { var a = svc.scheduling().get(nurse, apptId); return svc.scheduling().transition(nurse, apptId, Appointment.Action.CONFIRM, null, a.version()).status().name(); });
                    at(start.plusSeconds(4 * 3600));
                    once(key("apptnoshow", n), () -> { var a = svc.scheduling().get(nurse, apptId); return svc.scheduling().transition(nurse, apptId, Appointment.Action.NO_SHOW, "Did not attend", a.version()).status().name(); });
                    if (svc.followUps() != null) {
                        at(start.plusSeconds(26 * 3600));
                        once(key("followupcall", n), () -> {
                            var fu = svc.followUps().list(clinician, FollowUp.Status.PENDING, null, 200).items().stream().filter(f -> f.patientId().equals(patientId)).findFirst();
                            return fu.map(f -> svc.followUps().updateStatus(clinician, f.id(), FollowUp.Status.CONTACTED, "Phoned after a missed visit; will come next week").status().name()).orElse("none");
                        });
                    }
                }
            }
        }
    }

    private Instant admission(ClinicalSeedJourneys.Plan p, String patientId, Instant t0) {
        String n = p.no();
        var adm = p.admission();
        Instant admitAt = t0.plusSeconds(180 * 60);
        at(admitAt);
        String wardKey = p.age() < 15 ? "P" : p.scenario().antenatal() ? "O" : "M";
        String admissionId = once(key("admission", n), () -> {
            String[] bed = freeBed(wardKey);
            return svc.inpatient().admit(clinician, new InpatientService.AdmitInput(patientId, bed[2], bed[1], p.scenario().diagnosis(), clinicianActor.displayName()), PREFIX + ":admission:" + n).id();
        });
        if (admissionId == null) return admitAt;
        charge(n, "admission", patientId, "service", "SRV-ADMISSION", "Admission and nursing care", 1, admitAt.plusSeconds(60));

        // eMAR: injections (IV/IM) ordered by the clinician, given at the bedside by the nurse with the C-02 checks
        if (svc.emar() != null) {
            int oi = 0;
            for (var inj : adm.injections()) {
                final int idx = ++oi;
                List<Instant> times = new ArrayList<>();
                for (int d = 0; d < adm.days(); d++) for (int h : inj.hours()) times.add(admitAt.truncatedTo(ChronoUnit.DAYS).plus(Duration.ofDays(d)).plus(Duration.ofHours(h)));
                times.removeIf(x -> x.isBefore(admitAt.plusSeconds(1800)));
                if (times.isEmpty()) times.add(admitAt.plusSeconds(3600));
                at(admitAt.plusSeconds(20L * 60 + idx * 60));
                String orderId = once(key("emarorder", n, String.valueOf(idx)), () -> svc.emar().createOrder(clinician, new EmarService.OrderInput(patientId, inj.drugCode(), inj.name(), inj.drugClass(), inj.dose(), inj.unit(),
                        inj.route(), inj.timeCritical(), times), PREFIX + ":emarorder:" + n + ":" + idx).order().id());
                if (orderId == null) continue;
                var tasks = svc.emar().order(clinician, orderId).tasks();
                int ti = 0;
                for (var task : tasks) {
                    ti++;
                    Instant due = task.scheduledAt();
                    if (!inPast(due.plusSeconds(3600))) continue;
                    boolean missed = (Integer.parseInt(n) + ti) % 17 == 0;
                    at(due.plusSeconds(((Integer.parseInt(n) + ti) % 4) * 5L * 60));
                    final int tno = ti;
                    if (missed) {
                        once(key("emarnotgiven", n, String.valueOf(idx), String.valueOf(tno)), () -> svc.emar().notGiven(nurse, task.id(), "refused", "patient_refused", "Patient vomiting, refused dose; clinician informed").status());
                    } else {
                        once(key("emargiven", n, String.valueOf(idx), String.valueOf(tno)), () -> svc.emar().administer(nurse, task.id(), new EmarService.Presented("manual_override", null, patientId,
                                "Synthetic test clinic: wristbands not printed", true, null, "Synthetic test clinic: pack barcodes not registered", inj.drugCode(), inj.dose(), inj.unit(), inj.route(), null, null, null),
                                PREFIX + ":emargiven:" + n + ":" + idx + ":" + tno).status());
                        charge(n, "inj" + idx + "-" + tno, patientId, "service", "SRV-INJECTION", "Injection / infusion administration", 1, due.plusSeconds(1800));
                    }
                }
            }
        } else skipped.add("eMAR (service absent)");

        // nursing observations with NEWS2, once or twice a day
        for (int d = 0; d < adm.days(); d++) {
            for (int half = 0; half < 2; half++) {
                Instant obsAt = admitAt.truncatedTo(ChronoUnit.DAYS).plus(Duration.ofDays(d)).plus(Duration.ofHours(half == 0 ? 8 : 20));
                if (obsAt.isBefore(admitAt) || !inPast(obsAt)) continue;
                final int day = d, h = half;
                double recovery = Math.min(1.0, (d * 2 + half) / (double) Math.max(1, adm.days() * 2 - 1));
                var v = ClinicalSeedJourneys.recoveringVitals(p, recovery);
                at(obsAt);
                once(key("nursingnote", n, String.valueOf(day), String.valueOf(h)), () -> {
                    String scoreText = "";
                    if (svc.news2() != null) {
                        var r = svc.news2().scoreRecordedVitals(clinician, new News2Service.Input(p.age(), v.respiratoryRate(), v.spO2Percent(), "SCALE_1", false, v.systolicBp(), v.heartRate(), v.temperatureC(), "A", null));
                        scoreText = "computed".equals(r.status()) ? " NEWS2 " + r.score() + " (" + r.riskLevel() + ")." : " NEWS2 not scored: " + r.status() + ".";
                    }
                    String vj = String.format(Locale.ROOT, "{\"systolicBp\":%.0f,\"diastolicBp\":%.0f,\"heartRate\":%.0f,\"respiratoryRate\":%.0f,\"temperatureC\":%.1f,\"spO2Percent\":%.0f,\"avpu\":\"A\"}",
                            v.systolicBp(), v.diastolicBp(), v.heartRate(), v.respiratoryRate(), v.temperatureC(), v.spO2Percent());
                    return svc.inpatient().addNote(clinician, new InpatientService.NoteInput(admissionId, nurseActor.displayName(), vj, (recovery < 0.5 ? "Still unwell, monitored closely." : "Improving, tolerating oral intake.") + scoreText,
                            recovery < 0.5 ? "Vital signs, fluids and medication as charted" : "Encouraged mobilisation and oral fluids"), PREFIX + ":note:" + n + ":" + day + ":" + h).id();
                });
            }
            Instant bedDay = admitAt.plus(Duration.ofDays(d)).plusSeconds(23 * 3600);
            if (inPast(bedDay)) charge(n, "bed" + d, patientId, "bed", wardKey.equals("P") ? "BED-PAED" : "BED-GENERAL", "Bed day", 1, bedDay);
        }

        Instant dischargeAt = admitAt.truncatedTo(ChronoUnit.DAYS).plus(Duration.ofDays(adm.days())).plus(Duration.ofHours(11));
        if (!inPast(dischargeAt)) return admitAt;     // still admitted today
        at(dischargeAt);
        once(key("discharge", n), () -> svc.inpatient().discharge(clinician, admissionId, p.dischargeSummary()).status().name());
        at(dischargeAt.plusSeconds(2 * 3600));
        once(key("bedclean", n), () -> {
            var a = svc.inpatient().getAdmission(clinician, admissionId);
            return svc.inpatient().markBedClean(clinician, a.bedId()).status().name();
        });
        return dischargeAt;
    }

    private String[] freeBed(String wardKey) {
        for (String b : beds) {
            String[] f = b.split("\\|");
            if (!f[0].equals(wardKey)) continue;
            var bed = svc.inpatient().beds(admin, f[1], Inpatient.BedStatus.AVAILABLE, null, 100).items().stream().filter(x -> x.id().equals(f[2])).findFirst();
            if (bed.isPresent()) return f;
        }
        for (String b : beds) {   // the ward is full: any available bed
            String[] f = b.split("\\|");
            var bed = svc.inpatient().beds(admin, f[1], Inpatient.BedStatus.AVAILABLE, null, 100).items().stream().filter(x -> x.id().equals(f[2])).findFirst();
            if (bed.isPresent()) return f;
        }
        throw new IllegalStateException("no available bed");
    }

    /** One charge on the patient's open invoice, posted by the clinician (the dispense posts the pharmacy lines itself). */
    private void charge(String n, String what, String patientId, String kind, String code, String description, int qty, Instant when) {
        if (svc.charges() == null) return;
        if (!inPast(when)) return;
        at(when);
        once(key("charge", n, what), () -> {
            var r = svc.charges().post(clinician, new ChargePostingService.ChargeRequest(patientId, chargeKind(kind), List.of(code, description), description, qty, PREFIX + ":charge:" + n + ":" + what));
            return r.invoiceId() == null ? "duplicate" : r.invoiceId();
        });
    }

    private static ChargePostingService.ChargeKind chargeKind(String kind) {
        return ChargePostingService.ChargeKind.valueOf(kind.toUpperCase(Locale.ROOT));
    }

    /** One log line for the summary (counts and the first error per step kind; no patient data). */
    public static String describe(Summary s) {
        return "alreadySeeded=" + s.alreadySeeded() + " created=" + s.created() + " failed=" + s.failed() + " firstError=" + s.firstError() + " skipped=" + s.skipped();
    }
}
