package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.DispenseSafety;
import com.opeshealth.orders_medication.domain.Emar;
import com.opeshealth.orders_medication.domain.Emar.*;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Typed eMAR (module 19). Five rights (patient, drug, dose, route, time) are verified by the SERVER against the order: the caller presents what was scanned/read at the bedside,
 * and a mismatch refuses the administration (422) naming the failed rights. Time uses the server clock against the clinic's configured window (defaults per CMS 42 CFR 482.23(c) /
 * ISMP timing guidelines); outside the window the administration needs a late reason and is flagged. High-alert drugs (clinic data seeded from the ISMP 2024 list) need an independent
 * second checker who is a different person from the administering user. Roles: administer/not-given/read = triage_nurse|clinician|admin; orders = clinician|admin; config and high-alert data = admin.
 * Administration records are never deleted and a decided task is final.
 * PRN (as-needed) orders may have no scheduled task: the nurse gives a dose on demand ({@link #administerPrn}), no closer than the prescriber's minimum interval,
 * and the dose goes through the same bedside checks as a scheduled one (the time window does not apply; the minimum interval replaces it).
 */
public class EmarService {
    /** feat/rbac-tightening: who gives and reads medication administrations routinely. No admin (an admin reads one patient's eMAR only through break-glass); + ward_nurse. */
    public static final Set<String> GIVE_ROLES = Set.of("clinician", "triage_nurse", "ward_nurse");
    /** Medication orders are written by a clinician (feat/rbac-tightening: admin removed). */
    public static final Set<String> ORDER_ROLES = Set.of("clinician");
    public static final Set<String> CONFIG_ROLES = Set.of("admin");
    /** The administration window and the high-alert list are settings, not patient content: the givers plus admin. */
    public static final Set<String> CONFIG_READ_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse");
    private com.opeshealth.platform.application.access.ClinicalAccessPolicy access = com.opeshealth.platform.application.access.ClinicalAccessPolicy.ROUTINE_ONLY;
    public EmarService withClinicalAccess(com.opeshealth.platform.application.access.ClinicalAccessPolicy p) { this.access = java.util.Objects.requireNonNull(p, "access"); return this; }
    public record PatientRef(String id, String facilityId) {}
    public record OrderInput(String patientId, String drugCode, String drugName, String drugClass, BigDecimal doseValue, String doseUnit, String route, boolean timeCritical, List<Instant> scheduledTimes, boolean prn, Integer prnMinIntervalMinutes) {
        public OrderInput(String patientId, String drugCode, String drugName, String drugClass, BigDecimal doseValue, String doseUnit, String route, boolean timeCritical, List<Instant> scheduledTimes) {
            this(patientId, drugCode, drugName, drugClass, doseValue, doseUnit, route, timeCritical, scheduledTimes, false, null);
        }
    }
    /**
     * What the nurse presents at the bedside. Patient: identificationMethod "wristband_scan" with the scanned wristbandCode (server resolves it), or "manual_override"
     * with the patientId and an identificationOverrideReason (audited). identityConfirmed = the nurse confirmed two identifiers (name + DOB/MRN) with the patient.
     * Drug: productBarcode as scanned (server maps it to a drug), or productOverrideReason + drugCode when the pack cannot be scanned (audited). Dose and route are
     * the values read from the label. High-alert: witnessToken from {@link #witness}. allergyOverrideReason answers a server allergy warning.
     */
    public record Presented(String identificationMethod, String wristbandCode, String patientId, String identificationOverrideReason, boolean identityConfirmed,
                            String productBarcode, String productOverrideReason, String drugCode, BigDecimal doseValue, String doseUnit, String route,
                            String witnessToken, String lateReason, String allergyOverrideReason) {}
    /** Server-side pre-administration safety view: is the drug high-alert (from the clinic list), and the allergy check result. */
    public record SafetyCheck(String taskId, String patientId, boolean highAlert, String highAlertLabel, String allergyLevel, List<String> allergyMatches, boolean allergiesRecorded) {}
    public record WitnessGrant(String witnessToken, String witnessUserId, Instant expiresAt) {}
    /** A staff member as the tenant's membership directory knows them. */
    public record Staff(String id, boolean active, Set<String> roles, Set<String> facilityIds) {}
    public interface StaffDirectory { Optional<Staff> find(TenantContext ctx, String subjectId); }
    /** Roles that may act as the independent second checker: doctors and nurses only (owner decision 2026-11-19). */
    public static final Set<String> WITNESS_ROLES = Set.of("clinician", "triage_nurse", "ward_nurse");   // feat/rbac-tightening: + ward_nurse
    /** Offline double check: the witness typed their PIN on the giver's device while offline; the server verifies it at sync. witnessedAt = bedside time. */
    public record OfflineWitness(String witnessUserId, String pin, Instant witnessedAt) {}
    public static final Set<String> BARCODE_ROLES = Set.of("admin", "pharmacist");
    public static final Set<String> BARCODE_READ_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist");
    public static final Duration WITNESS_TTL = Duration.ofMinutes(5);
    public static final int PIN_MAX_FAILURES = 5;
    public static final Duration PIN_LOCKOUT = Duration.ofMinutes(15);
    public record OrderWithTasks(Order order, List<Administration> tasks) {}
    /**
     * An order with its PRN dosing state. lastGivenAt = the latest 'given' dose of the order (any, scheduled or on demand); nextDoseAllowedAt = lastGivenAt plus the
     * prescriber's prnMinIntervalMinutes, null when nothing restricts the next dose (never given, or no interval on the order). Both null for a non-PRN order.
     */
    public record OrderState(Order order, Instant lastGivenAt, Instant nextDoseAllowedAt) {}
    /** Server-side pre-administration safety view of a PRN order (no task exists until the dose is given). */
    public record PrnSafetyCheck(String orderId, String patientId, boolean highAlert, String highAlertLabel, String allergyLevel, List<String> allergyMatches, boolean allergiesRecorded) {}
    /**
     * C-05: when the write happened on the device. eventAt = givenAt / recordedAt captured at the bedside; deviceSentAt = the device clock when this request was sent
     * (server receive time minus it = device clock skew); recordedOffline = replayed from the offline queue. NONE = online write, event time = server receive time.
     */
    public record Timing(Instant eventAt, Instant deviceSentAt, boolean recordedOffline) { public static final Timing NONE = new Timing(null, null, false); }
    public record ResolvedTime(Instant eventAt, EmarRepository.Receipt receipt) {}
    public record OfflineReviewInput(String taskId, String writeKind, String idempotencyKey, Integer errorStatus, String errorDetail, String resolution, String note, Instant eventAt) {}
    public static final Set<String> REVIEW_KINDS = Set.of("emar_administer", "emar_not_given", "triage");
    public static final Set<String> REVIEW_RESOLUTIONS = Set.of("documented_elsewhere", "not_given", "entered_in_error", "other");
    /** Operational defaults, NOT clinical numbers - verification required per clinic; override with opes.emar.offline.max-age-minutes / clock-skew-tolerance-seconds. */
    public static final Duration DEFAULT_MAX_OFFLINE_AGE = Duration.ofHours(12);
    public static final Duration DEFAULT_CLOCK_SKEW_TOLERANCE = Duration.ofMinutes(5);

    private AuditRecorder audit = AuditRecorder.NONE;
    private final TenantScopedTransactions tx;
    private final EmarRepository repo;
    private final PatientLookup lookup;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private Duration maxOfflineAge = DEFAULT_MAX_OFFLINE_AGE;
    private Duration clockSkewTolerance = DEFAULT_CLOCK_SKEW_TOLERANCE;

    public interface PatientLookup {
        Optional<PatientRef> find(TenantContext ctx, String patientId);
        /** Patient id of an ACTIVE wristband code; empty when unknown or revoked. */
        default Optional<String> wristbandPatient(TenantContext ctx, String code) { return Optional.empty(); }
        /** The patient's recorded allergy entries; null when the record cannot be read (treated as not recorded). */
        default List<String> allergies(TenantContext ctx, String patientId) { return null; }
    }
    private StaffDirectory staff = (c, id) -> Optional.empty();   // fails closed: no directory => no witness can be verified
    public EmarService withStaff(StaffDirectory d) { this.staff = java.util.Objects.requireNonNull(d); return this; }

    public EmarService(TenantScopedTransactions tx, EmarRepository repo, PatientLookup lookup, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.lookup = lookup; this.idempotency = idempotency; this.clock = clock;
    }

    /**
     * Product master (W5, orders_medication.product_identifier): a scanned barcode resolves to a facility stock item, whose ATC / SNOMED identifiers
     * are its drug codes. eMAR checks this first and falls back to the legacy eMAR barcode table (emar_product_barcode, W1) when the barcode is not
     * registered there or its item carries no drug code. Follow-up: retire emar_product_barcode once every row has been carried over (see V60550).
     */
    private ProductIdentifierRepository products;
    public EmarService withProductIdentifiers(ProductIdentifierRepository r) { this.products = r; return this; }

    /** The product a scan names: label for messages, the drug codes it satisfies, and a registered expiry (legacy table only). */
    record ResolvedProduct(String label, List<String> drugCodes, java.time.LocalDate expiry) {}

    /** Candidate spellings of one scan in the product master: GTIN-14, the shorter GTIN-13/12/8 forms, and the raw (symbology-stripped) text. */
    static List<String> barcodeCandidates(String raw, Scanned scan) {
        java.util.LinkedHashSet<String> c = new java.util.LinkedHashSet<>();
        if (scan.key() != null && !scan.key().isEmpty()) {
            c.add(scan.key());
            if (scan.key().matches("\\d{14}")) {
                String k = scan.key();
                if (k.startsWith("0")) c.add(k.substring(1));
                if (k.startsWith("00")) c.add(k.substring(2));
                if (k.startsWith("000000")) c.add(k.substring(6));
            }
        }
        String n = DispenseSafety.normaliseBarcode(raw);
        if (n != null) c.add(n);
        return List.copyOf(c);
    }

    private Optional<ResolvedProduct> resolveProduct(TenantContext ctx, String facilityId, String raw, Scanned scan) {
        if (products != null && facilityId != null) {
            for (String code : barcodeCandidates(raw, scan)) {
                var hit = products.findBarcode(ctx.tenantId(), Set.of(facilityId), code);
                if (hit.isEmpty()) continue;
                List<String> drugCodes = products.forItem(ctx.tenantId(), hit.get().facilityId(), hit.get().itemName()).stream()
                        .filter(i -> !"barcode".equals(i.kind())).map(ProductIdentifierRepository.Identifier::value).toList();
                if (!drugCodes.isEmpty()) return Optional.of(new ResolvedProduct(hit.get().itemName(), drugCodes, null));
                break;   // the item has no drug code yet: the legacy eMAR table may still map it
            }
        }
        return repo.productBarcode(ctx.tenantId(), scan.key()).map(pb -> new ResolvedProduct(pb.label(), List.of(pb.drugCode()), pb.expiry()));
    }

    public EmarService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a); return this; }

    public EmarService withOfflinePolicy(Duration maxAge, Duration skewTolerance) {
        if (maxAge.isNegative() || maxAge.isZero() || skewTolerance.isNegative()) throw new IllegalArgumentException("offline policy durations must be positive");
        this.maxOfflineAge = maxAge; this.clockSkewTolerance = skewTolerance; return this;
    }

    /**
     * C-05: resolves the clinical event time of a (possibly offline-queued) write against the server clock. A device clock that differs from the server by more than the
     * tolerance is flagged and the event time corrected by the measured skew; an event in the future is refused; one older than the max offline age is refused (the dose
     * must be reconciled by the downtime procedure - the device keeps the item in its needs-review list).
     */
    public ResolvedTime resolveTime(Timing t, Instant now) {
        if (t == null || t.eventAt() == null) return new ResolvedTime(now, new EmarRepository.Receipt(now, t != null && t.recordedOffline(), null, false));
        Long skew = t.deviceSentAt() == null ? null : Duration.between(t.deviceSentAt(), now).getSeconds();
        boolean flagged = skew != null && Duration.ofSeconds(Math.abs(skew)).compareTo(clockSkewTolerance) > 0;
        Instant event = (flagged ? t.eventAt().plusSeconds(skew) : t.eventAt()).truncatedTo(ChronoUnit.MICROS);
        if (event.isAfter(now.plus(clockSkewTolerance))) throw new StockException(Kind.INVALID, "event time is in the future; check the device clock");
        if (Duration.between(event, now).compareTo(maxOfflineAge) > 0)
            throw new StockException(Kind.RESOLUTION_REFUSED, "offline record is older than the maximum offline age (" + maxOfflineAge.toMinutes() + " min); reconcile it with the downtime procedure");
        if (event.isAfter(now)) event = now;
        return new ResolvedTime(event, new EmarRepository.Receipt(now, t.recordedOffline(), skew, flagged));
    }

    // ---- configuration (administration windows) ----
    public Config config(TenantContext ctx) {
        requireRole(ctx, CONFIG_READ_ROLES);
        return tx.execute(ctx, () -> repo.config(ctx.tenantId()).orElse(new Config(0, Emar.DEFAULT_WINDOW_MIN, Emar.DEFAULT_TIME_CRITICAL_WINDOW_MIN, false, null, null)));
    }

    public Config putConfig(TenantContext ctx, long ifMatch, int window, int timeCritical) {
        requireRole(ctx, CONFIG_ROLES);
        if (window < 0 || window > 720 || timeCritical < 0 || timeCritical > 720) throw new StockException(Kind.INVALID, "windows are 0-720 minutes");
        return tx.execute(ctx, () -> {
            if (!repo.saveConfig(ctx.tenantId(), ifMatch, window, timeCritical, ctx.actorId(), now())) throw new StockException(Kind.PRECONDITION_FAILED, "If-Match does not match the current configuration version");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "emar-config", "eMAR administration windows set to " + window + "/" + timeCritical + " minutes");
            return repo.config(ctx.tenantId()).orElseThrow();
        });
    }

    // ---- high-alert drug list (ISMP, as data) ----
    public List<HighAlert> highAlerts(TenantContext ctx) { requireRole(ctx, CONFIG_READ_ROLES); return tx.execute(ctx, () -> repo.highAlerts(ctx.tenantId())); }

    public HighAlert addHighAlert(TenantContext ctx, String drugKey, String label, String source) {
        requireRole(ctx, CONFIG_ROLES);
        if (drugKey == null || drugKey.isBlank() || drugKey.length() > 120) throw new StockException(Kind.INVALID, "drugKey is required (max 120)");
        HighAlert h = new HighAlert(drugKey.trim().toLowerCase(Locale.ROOT), label == null || label.isBlank() ? drugKey.trim() : label.trim(), source == null || source.isBlank() ? "clinic-entered" : source.trim(), ctx.actorId(), now());
        return tx.execute(ctx, () -> { repo.addHighAlert(ctx.tenantId(), h); audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", h.drugKey(), "High-alert drug list: added " + h.drugKey()); return h; });
    }

    public int importIsmp(TenantContext ctx) {
        requireRole(ctx, CONFIG_ROLES);
        return tx.execute(ctx, () -> {
            int n = 0;
            for (String c : Emar.ISMP_CLASSES) if (repo.addHighAlert(ctx.tenantId(), new HighAlert(c.toLowerCase(Locale.ROOT), c, Emar.ISMP_SOURCE, ctx.actorId(), now()))) n++;
            audit.record(ctx, null, "IMPORT_DATA", "emar-high-alert", "Imported " + n + " ISMP high-alert classes");
            return n;
        });
    }

    public void removeHighAlert(TenantContext ctx, String key) {
        requireRole(ctx, CONFIG_ROLES);
        tx.execute(ctx, () -> { if (!repo.removeHighAlert(ctx.tenantId(), key.trim().toLowerCase(Locale.ROOT))) throw new StockException(Kind.NOT_FOUND, "entry not found"); audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", key, "High-alert drug list: removed " + key); return null; });
    }

    // ---- orders and scheduled tasks ----
    public OrderWithTasks createOrder(TenantContext ctx, OrderInput in, String key) {
        requireRole(ctx, ORDER_ROLES);
        if (in == null || blank(in.patientId()) || blank(in.drugCode()) || blank(in.drugName()) || blank(in.doseUnit()) || blank(in.route())) throw new StockException(Kind.INVALID, "patientId, drugCode, drugName, doseUnit and route are required");
        if (in.doseValue() == null || in.doseValue().signum() <= 0) throw new StockException(Kind.INVALID, "doseValue must be positive");
        if (!in.prn() && in.prnMinIntervalMinutes() != null) throw new StockException(Kind.INVALID, "prnMinIntervalMinutes is only allowed on a PRN order");
        if (in.prnMinIntervalMinutes() != null && (in.prnMinIntervalMinutes() < 1 || in.prnMinIntervalMinutes() > 10080)) throw new StockException(Kind.INVALID, "prnMinIntervalMinutes must be 1-10080");
        int times = in.scheduledTimes() == null ? 0 : in.scheduledTimes().size();
        if (in.prn() ? times > 200 : times < 1 || times > 200) throw new StockException(Kind.INVALID, in.prn() ? "a PRN order takes 0-200 scheduledTimes" : "1-200 scheduledTimes are required");
        if (in.scheduledTimes() != null && in.scheduledTimes().stream().anyMatch(java.util.Objects::isNull)) throw new StockException(Kind.INVALID, "scheduledTimes must not contain null");
        return tx.execute(ctx, () -> {
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("emar-order|" + in);
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    var replayed = repo.order(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                    if (!ctx.canAccessFacility(replayed.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                    return withTasks(ctx, replayed);
                }
            }
            PatientRef p = lookup.find(ctx, in.patientId()).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "patient not found"));
            if (!ctx.canAccessFacility(p.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            Order o = new Order(UUID.randomUUID().toString(), p.facilityId(), p.id(), in.drugCode().trim(), in.drugName().trim(), blank(in.drugClass()) ? null : in.drugClass().trim(), in.doseValue(), in.doseUnit().trim(), in.route().trim(), in.timeCritical(), ctx.actorId(), now(), in.prn(), in.prnMinIntervalMinutes());
            repo.insertOrder(ctx.tenantId(), o);
            for (Instant at : in.scheduledTimes() == null ? List.<Instant>of() : in.scheduledTimes()) repo.insertAdministration(ctx.tenantId(), new Administration(UUID.randomUUID().toString(), o.id(), o.facilityId(), o.patientId(), at.truncatedTo(ChronoUnit.MICROS), "scheduled", null, null, null, null, null, null, null));
            audit.record(ctx, o.facilityId(), "UPDATE_PATIENT", o.patientId(), "eMAR order " + o.id() + " created with " + times + " scheduled administrations" + (in.prn() ? " (PRN" + (in.prnMinIntervalMinutes() == null ? "" : ", minimum interval " + in.prnMinIntervalMinutes() + " min") + ")" : ""));
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, o.id());
            return withTasks(ctx, o);
        });
    }

    private OrderWithTasks withTasks(TenantContext ctx, Order o) { return new OrderWithTasks(o, repo.administrationsForOrder(ctx.tenantId(), o.id(), 500)); }

    public OrderWithTasks order(TenantContext ctx, String id) {
        var acc = access.gate(ctx, GIVE_ROLES, () -> new StockException(StockException.Kind.FORBIDDEN, "role not permitted"));
        return tx.execute(ctx, () -> {
            Order o = repo.order(ctx.tenantId(), id).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "order not found"));
            if (!ctx.canAccessFacility(o.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            access.check(ctx, acc, o.patientId(), o.facilityId(), "emar_order", o.id());
            return withTasks(ctx, o);
        });
    }

    public List<Order> orders(TenantContext ctx, String patientId, int limit) {
        patientScoped(ctx, patientId, "emar_orders");
        return tx.execute(ctx, () -> repo.orders(ctx.tenantId(), patientId, ctx.allowedFacilityIds(), bound(limit)));
    }

    /** Orders with their PRN state (one query for the last given doses); prn = true lists only PRN orders, false only scheduled ones, null all. */
    public List<OrderState> orderStates(TenantContext ctx, String patientId, Boolean prn, int limit) {
        requireRole(ctx, GIVE_ROLES);
        return tx.execute(ctx, () -> {
            List<Order> os = repo.orders(ctx.tenantId(), blank(patientId) ? null : patientId, prn, ctx.allowedFacilityIds(), bound(limit));
            var last = repo.lastGiven(ctx.tenantId(), os.stream().filter(Order::prn).map(Order::id).toList());
            return os.stream().map(o -> state(o, last.get(o.id()))).toList();
        });
    }

    /** The PRN state of one order given its latest 'given' dose time. */
    public static OrderState state(Order o, Instant lastGiven) {
        if (!o.prn()) return new OrderState(o, null, null);
        return new OrderState(o, lastGiven, lastGiven == null || o.prnMinIntervalMinutes() == null ? null : lastGiven.plus(Duration.ofMinutes(o.prnMinIntervalMinutes())));
    }

    public List<Administration> tasks(TenantContext ctx, String patientId, String status, Instant dueBefore, int limit) {
        patientScoped(ctx, patientId, "emar_administrations");
        return tx.execute(ctx, () -> repo.administrations(ctx.tenantId(), patientId, status, dueBefore, ctx.allowedFacilityIds(), bound(limit)));
    }

    /** feat/rbac-tightening: a list for ONE patient may be opened by break-glass (logged); a cross-patient list only by the routine givers. */
    private void patientScoped(TenantContext ctx, String patientId, String kind) {
        if (patientId == null || patientId.isBlank()) { access.routineOnly(ctx, GIVE_ROLES, () -> new StockException(StockException.Kind.FORBIDDEN, "role not permitted")); return; }
        var acc = access.gate(ctx, GIVE_ROLES, () -> new StockException(StockException.Kind.FORBIDDEN, "role not permitted"));
        if (acc == com.opeshealth.platform.application.access.ClinicalAccessPolicy.Access.ROUTINE) return;
        var p = lookup.find(ctx, patientId).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "patient not found"));
        if (!ctx.canAccessFacility(p.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        access.check(ctx, acc, p.id(), p.facilityId(), kind, p.id());
    }

    // ---- bedside safety: high-alert + allergy pre-check (C-04, C-07) ----
    public SafetyCheck safety(TenantContext ctx, String taskId) {
        var acc = access.gate(ctx, GIVE_ROLES, () -> new StockException(StockException.Kind.FORBIDDEN, "role not permitted"));
        return tx.execute(ctx, () -> {
            Administration a = repo.administration(ctx.tenantId(), taskId).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "administration task not found"));
            if (!ctx.canAccessFacility(a.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            access.check(ctx, acc, a.patientId(), a.facilityId(), "emar_safety_check", a.id());
            Order o = repo.order(ctx.tenantId(), a.orderId()).orElseThrow();
            PrnSafetyCheck s = safetyOf(ctx, o);
            return new SafetyCheck(a.id(), a.patientId(), s.highAlert(), s.highAlertLabel(), s.allergyLevel(), s.allergyMatches(), s.allergiesRecorded());
        });
    }

    /** The same pre-administration safety view for a PRN order, before its dose (and task) exists. */
    public PrnSafetyCheck prnSafety(TenantContext ctx, String orderId) {
        requireRole(ctx, GIVE_ROLES);
        return tx.execute(ctx, () -> safetyOf(ctx, prnOrder(ctx, orderId)));
    }

    private PrnSafetyCheck safetyOf(TenantContext ctx, Order o) {
        List<String> allergies = lookup.allergies(ctx, o.patientId());
        AllergyCheck ac = Emar.checkAllergies(allergies, o.drugName(), o.drugCode(), o.drugClass());
        String label = highAlertLabel(ctx, o);
        return new PrnSafetyCheck(o.id(), o.patientId(), label != null, label, ac.level(), ac.matches(), allergies != null && !allergies.isEmpty());
    }

    /** A PRN order the caller may act on: 404 unknown, 403 other facility, 409 when the order is not PRN. */
    private Order prnOrder(TenantContext ctx, String orderId) {
        Order o = repo.order(ctx.tenantId(), orderId == null ? "" : orderId).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "order not found"));
        if (!ctx.canAccessFacility(o.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        if (!o.prn()) throw new StockException(Kind.CONFLICT, "this order is not PRN (as needed): give its scheduled doses from the administration list");
        return o;
    }

    private String highAlertLabel(TenantContext ctx, Order o) {
        if (!repo.isHighAlert(ctx.tenantId(), o.drugCode(), o.drugClass())) return null;
        String code = o.drugCode().trim().toLowerCase(Locale.ROOT), cls = o.drugClass() == null ? "" : o.drugClass().trim().toLowerCase(Locale.ROOT);
        return repo.highAlerts(ctx.tenantId()).stream().filter(h -> h.drugKey().equals(code) || h.drugKey().equals(cls)).map(HighAlert::label).findFirst().orElse(o.drugName());
    }

    // ---- C-07: the second checker authenticates with their own PIN on the giver's device ----
    public void setWitnessPin(TenantContext ctx, String pin, String currentPin) {
        requireRole(ctx, WITNESS_ROLES);
        if (pin == null || !pin.matches("\\d{6,12}") || pin.chars().distinct().count() < 3) throw new StockException(Kind.INVALID, "pin must be 6-12 digits with at least 3 different digits");
        PinOutcome r = tx.execute(ctx, () -> {
            var existing = repo.witnessPin(ctx.tenantId(), ctx.actorId());
            if (existing.isPresent()) {
                PinOutcome check = checkPin(ctx, existing.get(), currentPin);
                if (check != PinOutcome.OK) return check;
            }
            repo.upsertWitnessPin(ctx.tenantId(), ctx.actorId(), WitnessPins.hash(pin), now());
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", ctx.actorId(), "eMAR second-checker PIN " + (existing.isPresent() ? "changed" : "set"));
            return PinOutcome.OK;
        });
        if (r != PinOutcome.OK) throw pinRefusal(r, "current PIN");
    }

    public void resetWitnessPin(TenantContext ctx, String subjectId) {
        requireRole(ctx, CONFIG_ROLES);
        tx.execute(ctx, () -> {
            if (!repo.deleteWitnessPin(ctx.tenantId(), subjectId == null ? "" : subjectId)) throw new StockException(Kind.NOT_FOUND, "no PIN set for this user");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", subjectId, "eMAR second-checker PIN reset by admin");
            return null;
        });
    }

    private enum PinOutcome { OK, WRONG, LOCKED, NOT_SET }

    /** Verifies a PIN and persists the failure counter (the caller returns the outcome so the counter commits even though the request is then refused). */
    private PinOutcome checkPin(TenantContext ctx, EmarRepository.WitnessPin p, String pin) {
        Instant at = now();
        if (p.lockedUntil() != null && p.lockedUntil().isAfter(at)) return PinOutcome.LOCKED;
        if (pin != null && WitnessPins.matches(pin, p.pinHash())) {
            if (p.failedAttempts() > 0) repo.recordPinFailure(ctx.tenantId(), p.subjectId(), 0, null, at);
            return PinOutcome.OK;
        }
        int f = p.failedAttempts() + 1;
        repo.recordPinFailure(ctx.tenantId(), p.subjectId(), f >= PIN_MAX_FAILURES ? 0 : f, f >= PIN_MAX_FAILURES ? at.plus(PIN_LOCKOUT) : null, at);
        return f >= PIN_MAX_FAILURES ? PinOutcome.LOCKED : PinOutcome.WRONG;
    }

    private static StockException pinRefusal(PinOutcome r, String what) {
        return switch (r) {
            case LOCKED -> new StockException(Kind.RESOLUTION_REFUSED, "too many wrong PIN attempts: the second checker's PIN is locked for " + PIN_LOCKOUT.toMinutes() + " minutes");
            case NOT_SET -> new StockException(Kind.RESOLUTION_REFUSED, "the second checker has not set an eMAR PIN yet");
            default -> new StockException(Kind.RESOLUTION_REFUSED, "wrong " + what);
        };
    }

    private record WitnessOutcome(PinOutcome pin, WitnessGrant grant) {}

    /**
     * Issues a one-time witness token (5 minutes) for this task after the second checker authenticated with THEIR OWN PIN. The server verifies the witness is a real,
     * active member of this tenant with a checking role and access to the task's facility, and is not the administering user. Called by the giver's session.
     */
    public WitnessGrant witness(TenantContext ctx, String taskId, String witnessUserId, String pin) {
        requireRole(ctx, GIVE_ROLES);
        if (blank(witnessUserId) || witnessUserId.length() > 120) throw new StockException(Kind.INVALID, "witnessUserId is required");
        if (blank(pin)) throw new StockException(Kind.INVALID, "pin is required");
        String wid = witnessUserId.trim();
        WitnessOutcome r = tx.execute(ctx, () -> {
            Administration a = repo.administration(ctx.tenantId(), taskId).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "administration task not found"));
            if (!ctx.canAccessFacility(a.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (!"scheduled".equals(a.status())) throw new StockException(Kind.CONFLICT, "task is already " + a.status());
            return issueWitness(ctx, a.facilityId(), a.patientId(), "administration " + a.id(), wid, pin,
                    (hash, at) -> repo.insertWitnessToken(ctx.tenantId(), hash, a.id(), wid, ctx.actorId(), at, at.plus(WITNESS_TTL)));
        });
        if (r.grant() == null) throw pinRefusal(r.pin(), "PIN for the second checker");
        return r.grant();
    }

    /** PRN: the same second check before a high-alert dose given on demand; the one-time token is bound to the ORDER and the giver (no task exists yet). */
    public WitnessGrant witnessPrn(TenantContext ctx, String orderId, String witnessUserId, String pin) {
        requireRole(ctx, GIVE_ROLES);
        if (blank(witnessUserId) || witnessUserId.length() > 120) throw new StockException(Kind.INVALID, "witnessUserId is required");
        if (blank(pin)) throw new StockException(Kind.INVALID, "pin is required");
        String wid = witnessUserId.trim();
        WitnessOutcome r = tx.execute(ctx, () -> {
            Order o = prnOrder(ctx, orderId);
            return issueWitness(ctx, o.facilityId(), o.patientId(), "PRN order " + o.id(), wid, pin,
                    (hash, at) -> repo.insertPrnWitnessToken(ctx.tenantId(), hash, o.id(), wid, ctx.actorId(), at, at.plus(WITNESS_TTL)));
        });
        if (r.grant() == null) throw pinRefusal(r.pin(), "PIN for the second checker");
        return r.grant();
    }

    /** Verifies the witness and their PIN (the failure counter commits with the returned outcome), then stores the hashed one-time token through {@code store}. */
    private WitnessOutcome issueWitness(TenantContext ctx, String facilityId, String patientId, String subject, String wid, String pin, java.util.function.BiConsumer<String, Instant> store) {
        verifyWitnessIdentity(ctx, facilityId, wid);
        var pinRow = repo.witnessPin(ctx.tenantId(), wid);
        if (pinRow.isEmpty()) return new WitnessOutcome(PinOutcome.NOT_SET, null);
        PinOutcome check = checkPin(ctx, pinRow.get(), pin);
        if (check != PinOutcome.OK) {
            audit.record(ctx, facilityId, "DISPENSE_INVENTORY", patientId, "eMAR second-check PIN refused for " + subject + " (" + check.name().toLowerCase(Locale.ROOT) + ")");
            return new WitnessOutcome(check, null);
        }
        String token = WitnessPins.newToken();
        Instant at = now();
        store.accept(IdempotencyKeys.sha256(token), at);
        audit.record(ctx, facilityId, "DISPENSE_INVENTORY", patientId, "eMAR second check authenticated for " + subject + " by " + wid);
        return new WitnessOutcome(PinOutcome.OK, new WitnessGrant(token, wid, at.plus(WITNESS_TTL)));
    }

    /** The witness is a real, active member of this tenant, a doctor or nurse, works at the dose's facility, and is not the giver. */
    private void verifyWitnessIdentity(TenantContext ctx, String facilityId, String wid) {
        if (wid.equals(ctx.actorId())) throw new StockException(Kind.RESOLUTION_REFUSED, "the second checker must be a different person from the administering user");
        Staff w = staff.find(ctx, wid).orElseThrow(() -> new StockException(Kind.RESOLUTION_REFUSED, "second checker is not a user of this clinic"));
        if (!w.active()) throw new StockException(Kind.RESOLUTION_REFUSED, "second checker's account is not active");
        if (w.roles().stream().noneMatch(WITNESS_ROLES::contains)) throw new StockException(Kind.RESOLUTION_REFUSED, "second checker must be a doctor or nurse (clinician or triage_nurse)");
        if (facilityId != null && !w.facilityIds().contains(TenantContext.ALL_FACILITIES) && !w.facilityIds().contains(facilityId))
            throw new StockException(Kind.RESOLUTION_REFUSED, "second checker does not work at this facility");
    }

    // ---- product barcodes (C-01) ----
    public List<ProductBarcode> productBarcodes(TenantContext ctx, String drugCode, int limit) {
        requireRole(ctx, BARCODE_READ_ROLES);
        return tx.execute(ctx, () -> repo.productBarcodes(ctx.tenantId(), blank(drugCode) ? null : drugCode.trim(), bound(limit)));
    }

    public ProductBarcode addProductBarcode(TenantContext ctx, String barcode, String drugCode, String label, String lot, java.time.LocalDate expiry) {
        requireRole(ctx, BARCODE_ROLES);
        if (blank(barcode) || blank(drugCode) || drugCode.length() > 120) throw new StockException(Kind.INVALID, "barcode and drugCode are required");
        Scanned sc = Emar.parseScan(barcode);
        if (sc.key().isBlank() || sc.key().length() > 80) throw new StockException(Kind.INVALID, "barcode is not readable (max 80)");
        if (lot != null && lot.length() > 40) throw new StockException(Kind.INVALID, "lotNumber max 40");
        ProductBarcode b = new ProductBarcode(UUID.randomUUID().toString(), sc.key(), drugCode.trim(), blank(label) ? drugCode.trim() : label.trim(), blank(lot) ? sc.lot() : lot.trim(), expiry == null ? sc.expiry() : expiry, ctx.actorId(), now());
        return tx.execute(ctx, () -> {
            if (!repo.addProductBarcode(ctx.tenantId(), b)) throw new StockException(Kind.CONFLICT, "this barcode is already mapped");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", b.barcode(), "eMAR product barcode mapped to drug " + b.drugCode());
            return b;
        });
    }

    public void removeProductBarcode(TenantContext ctx, String id) {
        requireRole(ctx, BARCODE_ROLES);
        tx.execute(ctx, () -> {
            if (!repo.removeProductBarcode(ctx.tenantId(), id == null ? "" : id.trim())) throw new StockException(Kind.NOT_FOUND, "barcode mapping not found");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", id, "eMAR product barcode mapping removed");
            return null;
        });
    }

    // ---- the five rights, verified by the server from independent evidence ----
    public Administration administer(TenantContext ctx, String taskId, Presented in, String key) { return administer(ctx, taskId, in, key, Timing.NONE); }

    public Administration administer(TenantContext ctx, String taskId, Presented in, String key, Timing timing) { return administer(ctx, taskId, in, key, timing, null); }

    public Administration administer(TenantContext ctx, String taskId, Presented in, String key, Timing timing, OfflineWitness offline) {
        requireRole(ctx, GIVE_ROLES);
        // offline high-alert double check: verify the witness PIN in its OWN transaction first, so a wrong-PIN counter (lockout) commits even though the dose is refused
        String offlineWitness = null;
        if (offline != null && blank(in == null ? null : in.witnessToken())) {
            if (timing == null || !timing.recordedOffline()) throw new StockException(Kind.INVALID, "offlineWitness is only accepted on a write replayed from the offline queue (recordedOffline=true); online, use POST .../witness");
            if (blank(offline.witnessUserId()) || offline.witnessUserId().length() > 120 || blank(offline.pin())) throw new StockException(Kind.INVALID, "offlineWitness needs witnessUserId and pin");
            String wid = offline.witnessUserId().trim();
            WitnessOutcome r = tx.execute(ctx, () -> {
                Administration a = repo.administration(ctx.tenantId(), taskId).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "administration task not found"));
                if (!ctx.canAccessFacility(a.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                if (!"scheduled".equals(a.status())) return new WitnessOutcome(PinOutcome.OK, null);   // decided already: the replay path below answers it
                verifyWitnessIdentity(ctx, a.facilityId(), wid);
                var pinRow = repo.witnessPin(ctx.tenantId(), wid);
                if (pinRow.isEmpty()) return new WitnessOutcome(PinOutcome.NOT_SET, null);
                PinOutcome check = checkPin(ctx, pinRow.get(), offline.pin());
                if (check != PinOutcome.OK) {
                    audit.record(ctx, a.facilityId(), "DISPENSE_INVENTORY", a.patientId(), "eMAR OFFLINE second-check PIN refused at sync for administration " + a.id() + " (" + check.name().toLowerCase(Locale.ROOT) + "); dose not recorded, needs review; admins notified");
                    // admins are told through the C-06 offline-review record (the staff notification producer reads it); the device keeps the item in needs-review
                    repo.insertOfflineReview(ctx.tenantId(), new EmarRepository.OfflineReview(UUID.randomUUID().toString(), a.id(), a.facilityId(), a.patientId(), "emar_administer",
                            "witness-refused:" + a.id() + ":" + UUID.randomUUID(), 422, "offline high-alert second check refused at sync: " + check.name().toLowerCase(Locale.ROOT), "other",
                            "PENDING: offline second-checker PIN (" + wid + ") failed verification at sync; dose NOT recorded; reconcile with the giver and the witness",
                            offline.witnessedAt() == null ? null : offline.witnessedAt().truncatedTo(ChronoUnit.MICROS), ctx.actorId(), now()));
                }
                return new WitnessOutcome(check, null);
            });
            if (r.pin() != PinOutcome.OK) throw pinRefusal(r.pin(), "PIN for the second checker (offline double check)");
            offlineWitness = wid;
        }
        final String verifiedOffline = offlineWitness;
        validatePresented(in);
        return tx.execute(ctx, () -> {
            String receiptKey = scheduledReceiptKey(key);
            String hash = intentHash("given", taskId, ctx.actorId(), timing == null ? null : timing.eventAt(),
                    in.identificationMethod(), in.wristbandCode(), in.patientId(), in.identificationOverrideReason(), in.identityConfirmed(),
                    in.productBarcode(), in.productOverrideReason(), in.drugCode(), in.doseValue() == null ? null : in.doseValue().stripTrailingZeros(),
                    in.doseUnit(), in.route(), in.witnessToken(), in.lateReason(), in.allergyOverrideReason(),
                    offline == null ? null : offline.witnessUserId(), offline == null ? null : offline.witnessedAt());
            Administration a = scheduledDecision(ctx, taskId, receiptKey, hash);
            if (!"scheduled".equals(a.status())) return a;
            Order o = repo.order(ctx.tenantId(), a.orderId()).orElseThrow();
            Administration done = give(ctx, a, o, in, timing, verifiedOffline, offline, false);
            if (receiptKey != null) idempotency.remember(ctx.tenantId(), receiptKey, hash, done.id());
            return done;
        });
    }

    private String scheduledReceiptKey(String key) {
        return idempotency == null || blank(key) ? null : "emar-scheduled:" + IdempotencyKeys.sha256(key);
    }

    // Keep versioned, unambiguous field boundaries. Bedside event evidence is stable across replays.
    // The send time, online/queued transport state and the witness's secret PIN are never replay evidence.
    private static String intentHash(Object... fields) {
        StringBuilder encoded = new StringBuilder("emar-scheduled-v1|");
        for (Object field : fields) {
            if (field == null) {
                encoded.append("-1:");
            } else {
                String value = field.toString();
                encoded.append(value.length()).append(':').append(value);
            }
        }
        return IdempotencyKeys.sha256(encoded.toString());
    }

    private Administration scheduledDecision(TenantContext ctx, String taskId, String receiptKey, String hash) {
        Administration task = repo.administrationForDecision(ctx.tenantId(), taskId, receiptKey)
                .orElseThrow(() -> new StockException(Kind.NOT_FOUND, "administration task not found"));
        var prior = receiptKey == null ? Optional.<IdempotencyKeys.Prior>empty() : idempotency.find(ctx.tenantId(), receiptKey);
        if (prior.isPresent()) {
            requireFacilityAndDecisionOwner(ctx, task);
            if (!"scheduled".equals(task.status()) && task.id().equals(prior.get().resultId()) && hash.equals(prior.get().requestHash())) return task;
            throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key is already bound to a different decision; reconcile the medication record");
        }
        requireFacilityAndDecisionOwner(ctx, task);
        if (!"scheduled".equals(task.status())) throw new StockException(Kind.CONFLICT, "task is already " + task.status() + "; this submission cannot be matched to its receipt; reconcile the medication record");
        return task;
    }

    private static void requireFacilityAndDecisionOwner(TenantContext ctx, Administration task) {
        if (!ctx.canAccessFacility(task.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        if (!"scheduled".equals(task.status()) && !ctx.actorId().equals(task.administeredBy())) {
            throw new StockException(Kind.CONFLICT, "task is already " + task.status());
        }
    }

    /**
     * PRN dose on demand: refuses a non-PRN order (409) and a dose inside the prescriber's minimum interval since the last given dose of the order (422, naming
     * when the next dose is allowed); then creates the administration at the server's now and runs the SAME bedside checks as a scheduled dose (wristband or
     * reasoned manual id, two identifiers, barcode or reasoned manual product, dose and route, allergy stop/override, high-alert witness token from
     * {@link #witnessPrn}). The time window and late reasons do not apply. Online only. A replay with the same Idempotency-Key returns the recorded dose.
     */
    public Administration administerPrn(TenantContext ctx, String orderId, Presented in, String key) {
        requireRole(ctx, GIVE_ROLES);
        validatePresented(in);
        if (!blank(in.lateReason())) throw new StockException(Kind.INVALID, "lateReason does not apply to a PRN dose (no scheduled time)");
        return tx.execute(ctx, () -> {
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("emar-prn|" + orderId + "|" + ctx.actorId() + "|" + in);
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    Administration done = repo.administration(ctx.tenantId(), prior.get().resultId()).orElseThrow();
                    if (!ctx.canAccessFacility(done.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                    return done;
                }
            }
            Order o = prnOrder(ctx, orderId);
            repo.lockOrder(ctx.tenantId(), o.id());   // two nurses giving the same PRN at once: the second waits, then sees the first dose
            Instant at = now();
            Instant last = repo.lastGiven(ctx.tenantId(), List.of(o.id())).get(o.id());
            Instant next = state(o, last).nextDoseAllowedAt();
            if (next != null && at.isBefore(next))
                throw new StockException(Kind.RESOLUTION_REFUSED, "PRN minimum interval of " + o.prnMinIntervalMinutes() + " minutes not reached: last dose given at " + last + "; the next dose is allowed from " + next + "; nothing was recorded as given");
            Administration a = new Administration(UUID.randomUUID().toString(), o.id(), o.facilityId(), o.patientId(), at, "scheduled", null, null, null, null, null, null, null);
            repo.insertAdministration(ctx.tenantId(), a);
            Administration done = give(ctx, a, o, in, new Timing(at, null, false), null, null, true);   // given at the time it was created (online, server clock)
            audit.record(ctx, o.facilityId(), "DISPENSE_INVENTORY", o.patientId(), "eMAR PRN dose " + a.id() + " of order " + o.id() + " given on demand"
                    + (o.prnMinIntervalMinutes() == null ? " (no minimum interval on the order)" : " (minimum interval " + o.prnMinIntervalMinutes() + " min)")
                    + (last == null ? "; first dose" : "; previous dose at " + last));
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, a.id());
            return done;
        });
    }

    private static void validatePresented(Presented in) {
        if (in == null) throw new StockException(Kind.INVALID, "body is required");
        if (!"wristband_scan".equals(in.identificationMethod()) && !"manual_override".equals(in.identificationMethod()))
            throw new StockException(Kind.INVALID, "identificationMethod must be wristband_scan or manual_override");
        for (String r : new String[]{in.identificationOverrideReason(), in.productOverrideReason(), in.allergyOverrideReason(), in.lateReason()})
            if (r != null && r.length() > 300) throw new StockException(Kind.INVALID, "reasons are limited to 300 characters");
        if (in.productBarcode() != null && in.productBarcode().length() > 200) throw new StockException(Kind.INVALID, "productBarcode is too long");
    }

    /** The bedside checks of one dose, inside the caller's transaction, on a still-scheduled administration row. prn: no time window; the witness token is bound to the order. */
    private Administration give(TenantContext ctx, Administration a, Order o, Presented in, Timing timing, String verifiedOffline, OfflineWitness offline, boolean prn) {
        List<String> failed = new ArrayList<>();
        // right patient (C-02): the wristband is resolved by the server; a manual identification needs a reason and is audited
        boolean manualPatient = "manual_override".equals(in.identificationMethod());
        if (manualPatient) {
            if (blank(in.identificationOverrideReason())) throw new StockException(Kind.RESOLUTION_REFUSED, "manual patient identification needs a reason (wristband not scanned)");
            if (blank(in.patientId()) || !in.patientId().trim().equals(o.patientId())) failed.add("patient");
        } else {
            if (blank(in.wristbandCode())) throw new StockException(Kind.RESOLUTION_REFUSED, "wristbandCode is required for a wristband scan");
            Optional<String> banded = lookup.wristbandPatient(ctx, in.wristbandCode().trim());
            if (banded.isEmpty()) throw new StockException(Kind.RESOLUTION_REFUSED, "wristband not recognised or no longer active: re-scan or identify the patient manually with a reason; nothing was recorded as given");
            if (!banded.get().equals(o.patientId())) failed.add("patient");
        }
        if (!in.identityConfirmed()) throw new StockException(Kind.RESOLUTION_REFUSED, "confirm two patient identifiers (name and date of birth or MRN) before giving");
        // right drug (C-01): the scanned product is mapped to a drug by the server
        Scanned scan = null;
        boolean manualProduct = blank(in.productBarcode());
        if (manualProduct) {
            if (blank(in.productOverrideReason())) throw new StockException(Kind.RESOLUTION_REFUSED, "scan the medication barcode, or give a reason it cannot be scanned");
            if (blank(in.drugCode()) || !in.drugCode().trim().equalsIgnoreCase(o.drugCode())) failed.add("drug");
        } else {
            scan = Emar.parseScan(in.productBarcode());
            ResolvedProduct pb = resolveProduct(ctx, a.facilityId(), in.productBarcode(), scan).orElse(null);
            if (pb == null) throw new StockException(Kind.RESOLUTION_REFUSED, "scanned medication barcode is not registered for this clinic: wrong drug cannot be excluded; nothing was recorded as given");
            if (pb.drugCodes().stream().noneMatch(c -> c.equalsIgnoreCase(o.drugCode()))) throw new StockException(Kind.RESOLUTION_REFUSED, "five-rights check failed: wrong drug (scanned " + pb.label() + ", ordered " + o.drugName() + "); nothing was recorded as given");
            java.time.LocalDate exp = scan.expiry() != null ? scan.expiry() : pb.expiry();
            if (exp != null && exp.isBefore(java.time.LocalDate.ofInstant(now(), java.time.ZoneOffset.UTC))) throw new StockException(Kind.RESOLUTION_REFUSED, "scanned medication is expired (" + exp + "); nothing was recorded as given");
        }
        if (in.doseValue() == null || in.doseValue().compareTo(o.doseValue()) != 0 || blank(in.doseUnit()) || !in.doseUnit().trim().equalsIgnoreCase(o.doseUnit())) failed.add("dose");
        if (blank(in.route()) || !in.route().trim().equalsIgnoreCase(o.route())) failed.add("route");
        if (!failed.isEmpty()) throw new StockException(Kind.RESOLUTION_REFUSED, "five-rights check failed: wrong " + String.join(", ", failed) + "; nothing was recorded as given");
        // allergy (C-04)
        AllergyCheck ac = Emar.checkAllergies(lookup.allergies(ctx, o.patientId()), o.drugName(), o.drugCode(), o.drugClass());
        if ("stop".equals(ac.level())) throw new StockException(Kind.RESOLUTION_REFUSED, "allergy hard stop: the patient has a recorded allergy to this drug (" + String.join("; ", ac.matches()) + "); contact the prescriber; nothing was recorded as given");
        if ("warning".equals(ac.level()) && blank(in.allergyOverrideReason())) throw new StockException(Kind.RESOLUTION_REFUSED, "allergy warning: recorded allergy " + String.join("; ", ac.matches()) + " may cross-react; an allergyOverrideReason is required");
        // time
        Config cfg = repo.config(ctx.tenantId()).orElse(new Config(0, Emar.DEFAULT_WINDOW_MIN, Emar.DEFAULT_TIME_CRITICAL_WINDOW_MIN, false, null, null));
        ResolvedTime rt = resolveTime(timing, now());
        Instant at = rt.eventAt();   // C-05: the window is judged against the bedside event time, not the sync time
        long limit = o.timeCritical() ? cfg.timeCriticalWindowMinutes() : cfg.windowMinutes();
        boolean within = prn || Duration.between(a.scheduledAt(), at).abs().compareTo(Duration.ofMinutes(limit)) <= 0;   // PRN: given on demand, no window (the minimum interval was checked)
        if (!within && blank(in.lateReason())) throw new StockException(Kind.RESOLUTION_REFUSED, "five-rights check failed: wrong time (outside the +-" + limit + " minute window); a lateReason is required to record it");
        // high-alert independent double check (C-07): only an authenticated witness token counts
        String checker = null;
        if (repo.isHighAlert(ctx.tenantId(), o.drugCode(), o.drugClass()) && verifiedOffline != null) {
            checker = verifiedOffline;
            if (checker.equals(ctx.actorId())) throw new StockException(Kind.RESOLUTION_REFUSED, "the second checker must be a different person from the administering user");
        } else if (repo.isHighAlert(ctx.tenantId(), o.drugCode(), o.drugClass())) {
            if (blank(in.witnessToken())) throw new StockException(Kind.RESOLUTION_REFUSED, "high-alert drug: an independent double check by a second person is required (second checker must authenticate with their PIN)");
            String tokenHash = IdempotencyKeys.sha256(in.witnessToken().trim());
            checker = (prn ? repo.consumePrnWitnessToken(ctx.tenantId(), tokenHash, o.id(), ctx.actorId(), at) : repo.consumeWitnessToken(ctx.tenantId(), tokenHash, a.id(), ctx.actorId(), at))
                    .orElseThrow(() -> new StockException(Kind.RESOLUTION_REFUSED, "second-check authorisation is invalid, used or expired: the second checker must authenticate again"));
        }
        repo.saveEvidence(ctx.tenantId(), a.id(), new EmarRepository.Evidence(in.identificationMethod(), manualPatient ? in.identificationOverrideReason().trim() : null, true,
                manualProduct ? "manual_override" : "barcode_scan", manualProduct ? in.productOverrideReason().trim() : null, scan == null ? null : scan.key(), scan == null ? null : scan.lot(),
                "warning".equals(ac.level()) ? in.allergyOverrideReason().trim() : null, checker == null ? null : verifiedOffline != null ? "witness_pin_offline" : "witness_pin",
                checker == null ? null : verifiedOffline != null ? (offline.witnessedAt() != null ? offline.witnessedAt().truncatedTo(ChronoUnit.MICROS) : at) : at));
        Administration done = new Administration(a.id(), a.orderId(), a.facilityId(), a.patientId(), a.scheduledAt(), "given", null, null, at, ctx.actorId(), checker, within, within ? null : in.lateReason().trim());
        repo.recordReceipt(ctx.tenantId(), a.id(), rt.receipt());
        if (!repo.decide(ctx.tenantId(), done)) throw new StockException(Kind.CONFLICT, "task was decided concurrently");
        StringBuilder d = new StringBuilder("eMAR administration " + a.id() + " given" + (prn ? " (PRN, on demand)" : within ? "" : " outside window") + receiptNote(rt));
        d.append("; patient id: ").append(in.identificationMethod()).append("; product id: ").append(manualProduct ? "manual_override" : "barcode_scan");
        if (checker != null) d.append("; second check: ").append(verifiedOffline != null ? "witness_pin_offline (PIN entered at the bedside, verified at sync)" : "witness_pin").append(" by ").append(checker);
        if ("warning".equals(ac.level())) d.append("; allergy warning overridden");
        audit.record(ctx, a.facilityId(), "DISPENSE_INVENTORY", a.patientId(), d.toString());
        if (manualPatient) audit.record(ctx, a.facilityId(), "DISPENSE_INVENTORY", a.patientId(), "eMAR manual_override of wristband scan for administration " + a.id() + ": " + in.identificationOverrideReason().trim());
        if (manualProduct) audit.record(ctx, a.facilityId(), "DISPENSE_INVENTORY", a.patientId(), "eMAR manual_override of medication barcode scan for administration " + a.id() + ": " + in.productOverrideReason().trim());
        return done;
    }

    public Administration notGiven(TenantContext ctx, String taskId, String status, String reasonCode, String note) { return notGiven(ctx, taskId, status, reasonCode, note, null, Timing.NONE); }

    /** C-08: status is derived by the server from the reason when omitted; a replay with the same Idempotency-Key by the same user returns the recorded decision. */
    public static String statusFor(String reasonCode) {
        if ("patient_refused".equals(reasonCode)) return "refused";
        if ("clinical_hold".equals(reasonCode)) return "held";
        return "omitted";
    }

    public Administration notGiven(TenantContext ctx, String taskId, String requestedStatus, String reasonCode, String note, String key, Timing timing) {
        requireRole(ctx, GIVE_ROLES);
        String status = requestedStatus == null && reasonCode != null && Emar.REASONS.contains(reasonCode) ? statusFor(reasonCode) : requestedStatus;
        if (status == null || !Emar.NOT_GIVEN.contains(status)) throw new StockException(Kind.INVALID, "status must be held, refused or omitted");
        if (reasonCode == null || !Emar.REASONS.contains(reasonCode)) throw new StockException(Kind.INVALID, "reasonCode is required (" + String.join(", ", new java.util.TreeSet<>(Emar.REASONS)) + ")");
        if ("other".equals(reasonCode) && blank(note)) throw new StockException(Kind.INVALID, "a note is required when the reason is other");
        if (note != null && note.length() > 500) throw new StockException(Kind.INVALID, "note is too long");
        return tx.execute(ctx, () -> {
            String receiptKey = scheduledReceiptKey(key);
            String hash = intentHash("not-given", taskId, ctx.actorId(), timing == null ? null : timing.eventAt(),
                    status, reasonCode, blank(note) ? null : note.trim());
            Administration a = scheduledDecision(ctx, taskId, receiptKey, hash);
            if (!"scheduled".equals(a.status())) return a;
            ResolvedTime rt = resolveTime(timing, now());
            Administration d = new Administration(a.id(), a.orderId(), a.facilityId(), a.patientId(), a.scheduledAt(), status, reasonCode, blank(note) ? null : note.trim(), rt.eventAt(), ctx.actorId(), null, null, null);
            repo.recordReceipt(ctx.tenantId(), a.id(), rt.receipt());
            if (!repo.decide(ctx.tenantId(), d)) throw new StockException(Kind.CONFLICT, "task was decided concurrently");
            audit.record(ctx, a.facilityId(), "DISPENSE_INVENTORY", a.patientId(), "eMAR administration " + a.id() + " " + status + " (" + reasonCode + ")" + receiptNote(rt));
            if (receiptKey != null) idempotency.remember(ctx.tenantId(), receiptKey, hash, d.id());
            return d;
        });
    }

    /** Role check callers run before parsing request fields (403 before 400). */
    public void requireGiver(TenantContext ctx) { requireRole(ctx, GIVE_ROLES); }

    private static String receiptNote(ResolvedTime rt) {
        var r = rt.receipt();
        return (r.recordedOffline() ? "; recorded offline at " + rt.eventAt() + ", received " + r.receivedAt() : "") + (r.clockSkewFlagged() ? "; device clock skew " + r.deviceClockSkewSeconds() + "s flagged" : "");
    }

    public java.util.Optional<EmarRepository.Receipt> receipt(TenantContext ctx, String taskId) {
        var acc = access.gate(ctx, GIVE_ROLES, () -> new StockException(StockException.Kind.FORBIDDEN, "role not permitted"));
        return tx.execute(ctx, () -> {
            Administration a = repo.administration(ctx.tenantId(), taskId).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "administration task not found"));
            if (!ctx.canAccessFacility(a.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            access.check(ctx, acc, a.patientId(), a.facilityId(), "emar_receipt", a.id());
            return repo.receipt(ctx.tenantId(), taskId);
        });
    }

    // ---- C-06: refused offline writes are never silently discarded ----
    public EmarRepository.OfflineReview reportOfflineReview(TenantContext ctx, OfflineReviewInput in) {
        requireRole(ctx, GIVE_ROLES);
        if (in == null || in.writeKind() == null || !REVIEW_KINDS.contains(in.writeKind())) throw new StockException(Kind.INVALID, "writeKind must be one of " + new java.util.TreeSet<>(REVIEW_KINDS));
        if (blank(in.idempotencyKey()) || in.idempotencyKey().length() > 200) throw new StockException(Kind.INVALID, "idempotencyKey of the queued write is required");
        if (in.resolution() == null || !REVIEW_RESOLUTIONS.contains(in.resolution())) throw new StockException(Kind.INVALID, "resolution must be one of " + new java.util.TreeSet<>(REVIEW_RESOLUTIONS));
        if ("other".equals(in.resolution()) && blank(in.note())) throw new StockException(Kind.INVALID, "a note is required when the resolution is other");
        if (in.note() != null && in.note().length() > 500) throw new StockException(Kind.INVALID, "note is too long");
        return tx.execute(ctx, () -> {
            var prior = repo.offlineReview(ctx.tenantId(), ctx.actorId(), in.idempotencyKey().trim());
            if (prior.isPresent()) {
                if (!ctx.canAccessFacility(prior.get().facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                return prior.get();
            }
            String facility = null, patient = null;
            if (!blank(in.taskId())) {
                Administration a = repo.administration(ctx.tenantId(), in.taskId()).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "administration task not found"));
                if (!ctx.canAccessFacility(a.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                facility = a.facilityId(); patient = a.patientId();
            }
            String detail = in.errorDetail() == null ? null : in.errorDetail().length() > 500 ? in.errorDetail().substring(0, 500) : in.errorDetail();
            var r = new EmarRepository.OfflineReview(UUID.randomUUID().toString(), blank(in.taskId()) ? null : in.taskId(), facility, patient, in.writeKind(), in.idempotencyKey().trim(), in.errorStatus(), detail,
                    in.resolution(), blank(in.note()) ? null : in.note().trim(), in.eventAt() == null ? null : in.eventAt().truncatedTo(ChronoUnit.MICROS), ctx.actorId(), now());
            if (!repo.insertOfflineReview(ctx.tenantId(), r)) return repo.offlineReview(ctx.tenantId(), ctx.actorId(), r.idempotencyKey()).orElseThrow();
            audit.record(ctx, facility, "UPDATE_PATIENT", patient == null ? r.id() : patient, "Refused offline " + r.writeKind() + " resolved on device as " + r.resolution() + " (review " + r.id() + "); supervisors notified");
            return r;
        });
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static int bound(int l) { return Math.max(1, Math.min(l, 200)); }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
    /** Role check the controller runs before reading headers or the body. */
    public void authorize(TenantContext ctx, Set<String> allowed) { requireRole(ctx, allowed); }
    private static void requireRole(TenantContext ctx, Set<String> allowed) { if (ctx.roles().stream().noneMatch(allowed::contains)) throw new StockException(Kind.FORBIDDEN, "role not permitted"); }
}
