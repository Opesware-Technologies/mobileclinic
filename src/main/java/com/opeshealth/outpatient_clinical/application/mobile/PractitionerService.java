package com.opeshealth.outpatient_clinical.application.mobile;

import com.opeshealth.outpatient_clinical.application.OutpatientEvents;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerReadModel.Acknowledgement;
import com.opeshealth.outpatient_clinical.application.mobile.PractitionerReadModel.Scope;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Mobile practitioner app (flag api.mobile_practitioner): the role home dashboard and lab-result acknowledgement.
 *
 * <p>Dashboard: counts only, per role the caller holds (admin sees every tile). No clinical threshold is defined here: "due" and "overdue" eMAR doses use the
 * clinic's own eMAR administration window (orders_medication.emar_config); without it those tiles say {@code not_configured}. Early-warning (NEWS2) alerts are
 * live only with the clinic's NEWS2 alert window (outpatient_clinical.news2_alert_setting) and escalation levels (inpatient_acute.news2_escalation_level), else
 * {@code not_configured}. Radiographer and cashier homes use existing data only; the cashier sees payment counts and no clinical field. Tiles carry a clinical sort
 * order and a severity; {@code alerts} lists the caller's open emergency/urgent items (emergency codes for their roles; for clinicians, critical results awaiting
 * their acknowledgement and NEWS2 escalations routed to them inside the alert window).
 *
 * <p>Acknowledgement: a clinician acknowledges a COMPLETED lab result at the order version they saw (If-Match = lab order version, 412 when the result was
 * corrected since). Append-only; one acknowledgement per (order version, clinician). Roles are placeholders (D37).
 *
 * <p>Closed loop (C-12): only the ORDERING clinician (lab_order.requested_by_actor) or a covering clinician / delegate the ordering clinician has active at the
 * time of acknowledgement ({@link ResultLoopService}) may acknowledge; anyone else gets 403. The capacity is stored with the acknowledgement.
 */
public class PractitionerService {
    public static final Set<String> DASHBOARD_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist", "lab_technician", "radiographer", "cashier");   // feat/rbac-tightening: + ward_nurse
    /** Roles that see clinical tiles and clinical alerts (cashier is deliberately absent: counts of payments only, no clinical field). */
    static final Set<String> CLINICAL_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist", "lab_technician", "radiographer");
    public static final Set<String> NEWS2_SETTING_READ_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse");
    public static final Set<String> NEWS2_SETTING_WRITE_ROLES = Set.of("admin");
    static final int ALERT_LIMIT = 20;

    /** Clinical sort order (lower first) and severity per tile key; the app sorts by order and colours by severity. Unknown keys sort last as routine. */
    static final Map<String, Object[]> TILE_META = Map.ofEntries(
            Map.entry("critical_results_unacknowledged", new Object[] {10, "urgent"}),
            Map.entry("early_warning_alerts", new Object[] {12, "urgent"}),
            Map.entry("lab_orders_stat_open", new Object[] {14, "urgent"}),
            Map.entry("worklist_imaging_urgent", new Object[] {15, "urgent"}),
            Map.entry("worklist_pharmacy_urgent", new Object[] {16, "urgent"}),
            Map.entry("emar_doses_overdue", new Object[] {20, "important"}),
            Map.entry("early_warning_obs_due", new Object[] {22, "important"}),
            Map.entry("payment_collections_failed_today", new Object[] {24, "important"}),
            Map.entry("queue_waiting", new Object[] {30, "important"}),
            Map.entry("worklist_triage_open", new Object[] {32, "important"}),
            Map.entry("worklist_doctor_open", new Object[] {32, "important"}),
            Map.entry("inbox_unsigned_mine", new Object[] {34, "important"}),
            Map.entry("imaging_reports_pending", new Object[] {36, "important"}),
            Map.entry("payment_collections_pending", new Object[] {38, "important"}),
            Map.entry("emar_doses_due", new Object[] {40, "routine"}),
            Map.entry("worklist_pharmacy_open", new Object[] {42, "routine"}),
            Map.entry("lab_orders_pending", new Object[] {44, "routine"}),
            Map.entry("lab_orders_in_progress", new Object[] {46, "routine"}),
            Map.entry("worklist_lab_open", new Object[] {48, "routine"}),
            Map.entry("imaging_studies_today", new Object[] {50, "routine"}),
            Map.entry("worklist_imaging_open", new Object[] {52, "routine"}),
            Map.entry("worklist_cashier_open", new Object[] {54, "routine"}),
            Map.entry("payments_today_count", new Object[] {60, "routine"}),
            Map.entry("payments_today_amount", new Object[] {61, "routine"}));
    public static final Set<String> ACK_ROLES = Set.of("clinician");
    public static final Set<String> ACK_READ_ROLES = Set.of("admin", "clinician");
    /** feat/rbac-tightening: reading a result's acknowledgements / closed loop is clinical content: clinician routinely, an admin only via break-glass. */
    public static final Set<String> RESULT_READ_ROLES = Set.of("clinician");
    private com.opeshealth.platform.application.access.ClinicalAccessPolicy access = com.opeshealth.platform.application.access.ClinicalAccessPolicy.ROUTINE_ONLY;
    public PractitionerService withClinicalAccess(com.opeshealth.platform.application.access.ClinicalAccessPolicy p) { this.access = java.util.Objects.requireNonNull(p, "access"); return this; }
    public com.opeshealth.platform.application.access.ClinicalAccessPolicy clinicalAccess() { return access; }

    public enum TileStatus { OK, NOT_CONFIGURED, NOT_AVAILABLE;
        public String db() { return name().toLowerCase(); } }
    /** order: clinical sort position (lower first); severity: emergency|urgent|important|routine (the alerting standard). */
    public record Tile(String key, String role, Long count, TileStatus status, String note, int order, String severity) {
        public Tile(String key, String role, Long count, TileStatus status, String note) {
            this(key, role, count, status, note, (int) TILE_META.getOrDefault(key, new Object[] {99, "routine"})[0], (String) TILE_META.getOrDefault(key, new Object[] {99, "routine"})[1]);
        }
    }
    /** alerts: the caller's open emergency/urgent items for the pinned alert strip (ids only). */
    public record Dashboard(Instant generatedAt, String facilityId, List<String> roles, Integer emarWindowMinutes, List<Tile> tiles, List<PractitionerReadModel.AlertItem> alerts) {}
    public record News2SettingInput(Integer alertWindowMinutes, Integer observationIntervalMinutes) {}
    /** status: not_configured | configured; escalationTriggers: the NEWS2 escalation levels configured in inpatient-acute (the thresholds). */
    public record News2SettingView(String status, PractitionerReadModel.News2AlertSetting setting, List<String> escalationTriggers) {}

    private final TenantScopedTransactions tx;
    private final PractitionerReadModel read;
    private final OutpatientEvents events;
    private final IdempotencyKeys idempotency;
    private final AuditRecorder audit;
    private final Clock clock;

    public PractitionerService(TenantScopedTransactions tx, PractitionerReadModel read, OutpatientEvents events, IdempotencyKeys idempotency, AuditRecorder audit, Clock clock) {
        this.tx = tx; this.read = read; this.events = events; this.idempotency = idempotency; this.audit = audit == null ? AuditRecorder.NONE : audit; this.clock = clock;
    }

    private com.opeshealth.outpatient_clinical.application.worklist.WorklistService worklist;

    /** Wave 6: a result acknowledgement also upserts the acknowledger's worklist item (dedupe by source) with a result_ack link. */
    public PractitionerService withWorklist(com.opeshealth.outpatient_clinical.application.worklist.WorklistService w) { this.worklist = w; return this; }

    public void authorizeDashboard(TenantContext ctx) { requireRole(ctx, DASHBOARD_ROLES); }
    public void authorizeAcknowledge(TenantContext ctx) { requireRole(ctx, ACK_ROLES); }

    public Dashboard dashboard(TenantContext ctx, String facilityId) {
        requireRole(ctx, DASHBOARD_ROLES);
        if (facilityId != null && (facilityId.isBlank() || facilityId.length() > 64)) throw new Failure(Kind.INVALID, "invalid facilityId");
        if (facilityId != null && !ctx.canAccessFacility(facilityId)) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        Scope scope = facilityId != null ? new Scope(Set.of(facilityId), true) : new Scope(ctx.allowedFacilityIds(), false);
        boolean admin = ctx.hasRole("admin");
        List<String> roles = new ArrayList<>();
        for (String r : List.of("triage_nurse", "ward_nurse", "clinician", "pharmacist", "lab_technician", "radiographer", "cashier")) if (admin || ctx.hasRole(r)) roles.add(r);
        boolean clinical = ctx.roles().stream().anyMatch(CLINICAL_ROLES::contains);
        Instant now = now();
        Instant today = now.truncatedTo(ChronoUnit.DAYS);   // "today" = since 00:00 UTC
        String t = ctx.tenantId();
        return tx.execute(ctx, () -> {
            Integer window = clinical ? read.emarWindowMinutes(t).orElse(null) : null;
            var news2 = clinical ? read.news2AlertSetting(t) : java.util.Optional.<PractitionerReadModel.News2AlertSetting>empty();
            Set<String> triggers = clinical ? read.news2EscalationTriggers(t) : Set.of();
            Map<String, Tile> tiles = new LinkedHashMap<>();
            for (String role : roles) {
                switch (role) {
                    case "triage_nurse" -> {
                        put(tiles, ok("queue_waiting", role, read.queueTickets(t, scope, "waiting")));
                        put(tiles, ok("worklist_triage_open", role, read.openWorklist(t, scope, "triage", Set.of())));
                        if (window == null) {
                            put(tiles, new Tile("emar_doses_due", role, null, TileStatus.NOT_CONFIGURED, "The clinic has not configured its eMAR administration window"));
                            put(tiles, new Tile("emar_doses_overdue", role, null, TileStatus.NOT_CONFIGURED, "The clinic has not configured its eMAR administration window"));
                        } else {
                            Instant edge = now.minus(window, ChronoUnit.MINUTES);
                            put(tiles, ok("emar_doses_due", role, read.scheduledDoses(t, scope, edge, now.plus(window, ChronoUnit.MINUTES))));
                            put(tiles, ok("emar_doses_overdue", role, read.scheduledDoses(t, scope, null, edge)));
                        }
                        earlyWarning(tiles, role, t, scope, now, news2, triggers);
                    }
                    case "ward_nurse" -> {   // feat/rbac-tightening: the ward tiles of the nurse (eMAR due/overdue, NEWS2), never the triage queue
                        if (window == null) {
                            put(tiles, new Tile("emar_doses_due", role, null, TileStatus.NOT_CONFIGURED, "The clinic has not configured its eMAR administration window"));
                            put(tiles, new Tile("emar_doses_overdue", role, null, TileStatus.NOT_CONFIGURED, "The clinic has not configured its eMAR administration window"));
                        } else {
                            Instant edge = now.minus(window, ChronoUnit.MINUTES);
                            put(tiles, ok("emar_doses_due", role, read.scheduledDoses(t, scope, edge, now.plus(window, ChronoUnit.MINUTES))));
                            put(tiles, ok("emar_doses_overdue", role, read.scheduledDoses(t, scope, null, edge)));
                        }
                        earlyWarning(tiles, role, t, scope, now, news2, triggers);
                    }
                    case "clinician" -> {
                        put(tiles, ok("queue_waiting", role, read.queueTickets(t, scope, "waiting")));
                        put(tiles, ok("worklist_doctor_open", role, read.openWorklist(t, scope, "doctor", Set.of())));
                        put(tiles, ok("critical_results_unacknowledged", role, read.criticalResultsUnacknowledged(t, scope)));
                        put(tiles, ok("inbox_unsigned_mine", role, read.unsignedInboxTasks(t, scope, ctx.actorId())));
                        earlyWarning(tiles, role, t, scope, now, news2, triggers);
                    }
                    case "pharmacist" -> {
                        put(tiles, ok("worklist_pharmacy_open", role, read.openWorklist(t, scope, "pharmacy", Set.of())));
                        put(tiles, ok("worklist_pharmacy_urgent", role, read.openWorklist(t, scope, "pharmacy", Set.of("urgent", "stat"))));
                    }
                    case "lab_technician" -> {
                        put(tiles, ok("lab_orders_pending", role, read.labOrders(t, scope, Set.of("pending"), Set.of())));
                        put(tiles, ok("lab_orders_in_progress", role, read.labOrders(t, scope, Set.of("in_progress"), Set.of())));
                        put(tiles, ok("lab_orders_stat_open", role, read.labOrders(t, scope, Set.of("pending", "in_progress"), Set.of("stat_emergency"))));
                        put(tiles, ok("worklist_lab_open", role, read.openWorklist(t, scope, "lab", Set.of())));
                    }
                    case "radiographer" -> {
                        // urgent/STAT imaging work, today's studies (the schedule), and studies performed but not yet reported/signed (pending checks)
                        put(tiles, ok("worklist_imaging_urgent", role, read.openWorklist(t, scope, "imaging", Set.of("urgent", "stat"))));
                        put(tiles, ok("imaging_studies_today", role, read.radiologyStudies(t, scope, Set.of("ordered", "performed", "interpreted", "completed"), today)));
                        put(tiles, ok("imaging_reports_pending", role, read.radiologyStudies(t, scope, Set.of("performed", "interpreted"), null)));
                        put(tiles, ok("worklist_imaging_open", role, read.openWorklist(t, scope, "imaging", Set.of())));
                    }
                    case "cashier" -> {
                        // payments only: no patient, clinical or order field is read for these tiles
                        put(tiles, ok("payment_collections_pending", role, read.paymentCollections(t, scope, Set.of("pending", "review"), null)));
                        put(tiles, ok("payment_collections_failed_today", role, read.paymentCollections(t, scope, Set.of("failed", "expired"), today)));
                        put(tiles, ok("worklist_cashier_open", role, read.openWorklist(t, scope, "cashier", Set.of())));
                        long[] paid = read.paymentsSince(t, scope, today);
                        put(tiles, ok("payments_today_count", role, paid[0]));
                        put(tiles, new Tile("payments_today_amount", role, paid[1], TileStatus.OK, "Sum of payments recorded since 00:00 UTC, in minor units of the invoice currency"));
                    }
                    default -> { }
                }
            }
            List<PractitionerReadModel.AlertItem> alerts = new ArrayList<>(read.activeEmergencyCodes(t, scope, ctx.roles(), ALERT_LIMIT));
            if (ctx.hasRole("clinician")) {
                alerts.addAll(read.criticalResultsAwaitingAck(t, scope, ctx.actorId(), now, ALERT_LIMIT));
                if (news2.isPresent()) alerts.addAll(read.news2EscalationsFor(t, scope, ctx.actorId(), now.minus(news2.get().alertWindowMinutes(), ChronoUnit.MINUTES), ALERT_LIMIT));
            }
            List<Tile> sorted = tiles.values().stream().sorted(java.util.Comparator.comparingInt(Tile::order)).toList();
            return new Dashboard(now, facilityId, roles, window, sorted, List.copyOf(alerts));
        });
    }

    /** NEWS2 tiles: live only when the clinic configured the alert window (and, for the escalation count, at least one escalation level); else "not configured". */
    private void earlyWarning(Map<String, Tile> tiles, String role, String t, Scope scope, Instant now, java.util.Optional<PractitionerReadModel.News2AlertSetting> setting, Set<String> triggers) {
        if (setting.isEmpty()) {
            put(tiles, new Tile("early_warning_alerts", role, null, TileStatus.NOT_CONFIGURED, "Not configured: the clinic has not set the NEWS2 alert window"));
            put(tiles, new Tile("early_warning_obs_due", role, null, TileStatus.NOT_CONFIGURED, "Not configured: the clinic has not set the NEWS2 alert window"));
            return;
        }
        var s = setting.get();
        if (triggers.isEmpty()) put(tiles, new Tile("early_warning_alerts", role, null, TileStatus.NOT_CONFIGURED, "Not configured: no NEWS2 escalation level is configured"));
        else put(tiles, ok("early_warning_alerts", role, read.news2Escalations(t, scope, now.minus(s.alertWindowMinutes(), ChronoUnit.MINUTES), triggers)));
        if (s.observationIntervalMinutes() == null)
            put(tiles, new Tile("early_warning_obs_due", role, null, TileStatus.NOT_CONFIGURED, "Not configured: the clinic has not set the observation interval"));
        else put(tiles, ok("early_warning_obs_due", role, read.news2ObservationsDue(t, scope, now.minus(s.observationIntervalMinutes(), ChronoUnit.MINUTES))));
    }

    // ---- NEWS2 alert window setting -------------------------------------------------------------------------------------------------
    public void authorizeNews2SettingRead(TenantContext ctx) { requireRole(ctx, NEWS2_SETTING_READ_ROLES); }
    public void authorizeNews2SettingWrite(TenantContext ctx) { requireRole(ctx, NEWS2_SETTING_WRITE_ROLES); }

    public News2SettingView news2Setting(TenantContext ctx) {
        requireRole(ctx, NEWS2_SETTING_READ_ROLES);
        return tx.execute(ctx, () -> new News2SettingView(read.news2AlertSetting(ctx.tenantId()).isPresent() ? "configured" : "not_configured",
                read.news2AlertSetting(ctx.tenantId()).orElse(null), List.copyOf(read.news2EscalationTriggers(ctx.tenantId()))));
    }

    /** Create (no If-Match / If-Match 0) or replace (If-Match = current version). The clinic chooses both intervals; nothing is shipped (verification required). */
    public News2SettingView putNews2Setting(TenantContext ctx, News2SettingInput in, String ifMatch) {
        requireRole(ctx, NEWS2_SETTING_WRITE_ROLES);
        if (in == null || in.alertWindowMinutes() == null || in.alertWindowMinutes() < 1 || in.alertWindowMinutes() > 10080)
            throw new Failure(Kind.INVALID, "alertWindowMinutes is required (1..10080); the clinic chooses it, no default is shipped");
        if (in.observationIntervalMinutes() != null && (in.observationIntervalMinutes() < 1 || in.observationIntervalMinutes() > 10080))
            throw new Failure(Kind.INVALID, "observationIntervalMinutes must be 1..10080");
        Long expected;
        if (ifMatch == null || ifMatch.isBlank()) expected = null;
        else try { expected = Long.parseLong(ifMatch.trim().replace("\"", "")); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "If-Match must be an integer version"); }
        return tx.execute(ctx, () -> {
            String t = ctx.tenantId();
            var cur = read.news2AlertSetting(t);
            var s = new PractitionerReadModel.News2AlertSetting(in.alertWindowMinutes(), in.observationIntervalMinutes(), ctx.actorId(), now(), 1);
            if (cur.isEmpty()) {
                if (expected != null && expected != 0) throw new Failure(Kind.VERSION_CONFLICT, "no setting exists yet (If-Match 0 or none to create)");
                read.insertNews2AlertSetting(t, s);
            } else {
                if (expected == null) throw new Failure(Kind.INVALID, "If-Match header (current version) is required to change the setting");
                if (expected != cur.get().version() || !read.updateNews2AlertSetting(t, s, expected))
                    throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.get().version());
            }
            events.publish(ctx, null, t, "news2_alert_setting", "outpatient_clinical.news2_alert_setting.changed", "{\"alertWindowMinutes\":" + in.alertWindowMinutes() + "}");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", t, "NEWS2 alert window setting changed");
            return new News2SettingView("configured", read.news2AlertSetting(t).orElseThrow(), List.copyOf(read.news2EscalationTriggers(t)));
        });
    }

    public Acknowledgement acknowledge(TenantContext ctx, String labOrderId, String ifMatch, String idempotencyKey, String note) {
        requireRole(ctx, ACK_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        if (ifMatch == null || ifMatch.isBlank()) throw new Failure(Kind.INVALID, "If-Match header (the lab order version you reviewed) is required");
        long version;
        try { version = Long.parseLong(ifMatch.trim().replace("\"", "")); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "If-Match must be the integer lab order version"); }
        if (note != null && note.length() > 1000) throw new Failure(Kind.INVALID, "note too long (max 1000)");
        String n = note == null || note.isBlank() ? null : note;
        String hash = IdempotencyKeys.sha256("result-ack|" + labOrderId + "|" + version + "|" + n);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                var a = read.acknowledgement(ctx.tenantId(), prior.get().resultId()).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                if (!ctx.canAccessFacility(a.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                return a;
            }
            var lo = loadOrder(ctx, labOrderId);
            if (!"completed".equals(lo.status())) throw new Failure(Kind.STATE_CONFLICT, "only a completed lab result can be acknowledged");
            if (lo.version() != version) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current lab order version " + lo.version());
            String actingAs = actingAs(ctx.tenantId(), lo, ctx.actorId(), now());
            if (actingAs == null) throw new Failure(Kind.FORBIDDEN, "only the ordering clinician, or their covering clinician or delegate, can acknowledge this result");
            if (read.acknowledged(ctx.tenantId(), lo.id(), lo.version(), ctx.actorId())) throw new Failure(Kind.STATE_CONFLICT, "you already acknowledged this version of the result");
            var a = new Acknowledgement(UUID.randomUUID().toString(), lo.id(), lo.version(), lo.facilityId(), lo.patientId(), ctx.actorId(), now(), n, actingAs);
            read.insertAcknowledgement(ctx.tenantId(), a);
            record(ctx, lo, a, "Lab result acknowledged (order version " + a.orderVersion() + ")");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, a.id());
            return a;
        });
    }

    /** Event, audit (RESULT_ACK intent; existing action UPDATE_LAB_ORDER until the vocabulary has RESULT_ACK) and the worklist upsert, inside the acknowledging transaction. */
    private void record(TenantContext ctx, PractitionerReadModel.LabResultRef lo, Acknowledgement a, String details) {
        events.publish(ctx, a.facilityId(), a.id(), "result_acknowledgement", "outpatient_clinical.result_acknowledgement.recorded",
                "{\"acknowledgementId\":\"" + a.id() + "\",\"labOrderId\":\"" + a.labOrderId() + "\",\"orderVersion\":" + a.orderVersion() + ",\"patientId\":\"" + a.patientId()
                        + "\",\"critical\":" + lo.hasCritical() + "}");
        audit.record(ctx, a.facilityId(), "UPDATE_LAB_ORDER", a.labOrderId(), details);
        if (worklist != null) worklist.upsert(ctx, new com.opeshealth.outpatient_clinical.application.worklist.WorklistService.Upsert(a.facilityId(), a.patientId(),
                com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem.SourceType.LAB_RESULT, a.labOrderId(), String.valueOf(a.orderVersion()),
                com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem.Origin.RESULT_LOOP,
                lo.hasCritical() ? com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.Priority.CRITICAL : com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.Priority.ROUTINE,
                null, null, com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem.LinkType.RESULT_ACK, a.id()));
    }

    /**
     * A Health Chat acknowledgement of a message quoting this lab result counts as the result acknowledgement (tenant setting chat_ack_counts_as_result_ack, checked
     * by the caller) when, and only when, the acknowledger could acknowledge it here: clinician role, completed result, ordering / covering / delegate, not already
     * acknowledged at the current version, AND the message quoted the result at its CURRENT order version ({@code quotedVersion}, the version-at-quote stored
     * on the message). A quote of an older version (the result was amended since) or one without a version is never a result acknowledgement: the clinician has
     * not seen the current result, so the escalation of the current version must continue. Otherwise nothing happens (empty) and the chat acknowledgement still stands. Joins the caller's transaction, so the
     * escalation timer stops atomically with the chat ack.
     */
    public java.util.Optional<Acknowledgement> acknowledgeFromChat(TenantContext ctx, String labOrderId, String chatMessageId, String quotedVersion) {
        if (ctx.roles().stream().noneMatch(ACK_ROLES::contains) || labOrderId == null || labOrderId.isBlank() || labOrderId.length() > 120) return java.util.Optional.empty();
        return tx.execute(ctx, () -> {
            var lo = read.labOrder(ctx.tenantId(), labOrderId).orElse(null);
            if (lo == null || !ctx.canAccessFacility(lo.facilityId()) || !"completed".equals(lo.status())) return java.util.Optional.<Acknowledgement>empty();
            if (quotedVersion == null || !String.valueOf(lo.version()).equals(quotedVersion.strip())) return java.util.Optional.<Acknowledgement>empty();   // stale or unknown quote
            String actingAs = actingAs(ctx.tenantId(), lo, ctx.actorId(), now());
            if (actingAs == null || read.acknowledged(ctx.tenantId(), lo.id(), lo.version(), ctx.actorId())) return java.util.Optional.<Acknowledgement>empty();
            var a = new Acknowledgement(UUID.randomUUID().toString(), lo.id(), lo.version(), lo.facilityId(), lo.patientId(), ctx.actorId(), now(), null, actingAs);
            read.insertAcknowledgement(ctx.tenantId(), a);
            record(ctx, lo, a, "Lab result acknowledged via Health Chat message " + chatMessageId + " (order version " + a.orderVersion() + ")");
            return java.util.Optional.of(a);
        });
    }

    /**
     * {patientId, facilityId} of a lab result, for attaching a worklist item to it (no clinical content). Empty when the result does not exist OR the caller
     * has no access to the result's own facility (the same facility rule the quoted-item open and {@link #acknowledgeFromChat} apply): a quote seen in a
     * conversation is never a grant, so a reader restricted to another facility learns neither the patient nor the facility. Joins the caller's transaction.
     */
    public java.util.Optional<String[]> labResultContext(TenantContext ctx, String labOrderId) {
        if (labOrderId == null || labOrderId.isBlank() || labOrderId.length() > 120) return java.util.Optional.empty();
        return tx.execute(ctx, () -> read.labOrder(ctx.tenantId(), labOrderId).filter(lo -> ctx.canAccessFacility(lo.facilityId()))
                .map(lo -> new String[] {lo.patientId(), lo.facilityId()}));
    }

    /** Whether {@code actor} could acknowledge this lab result now (ordering / covering / delegate). Joins the caller's transaction. */
    public boolean entitled(TenantContext ctx, String labOrderId, String actor) {
        return tx.execute(ctx, () -> read.labOrder(ctx.tenantId(), labOrderId).filter(lo -> ctx.canAccessFacility(lo.facilityId()))
                .map(lo -> actingAs(ctx.tenantId(), lo, actor, now()) != null).orElse(false));
    }

    public List<Acknowledgement> acknowledgements(TenantContext ctx, String labOrderId) {
        var a = access.gate(ctx, RESULT_READ_ROLES, () -> new Failure(Kind.FORBIDDEN, "role not permitted"));
        return tx.execute(ctx, () -> { var lo = loadOrder(ctx, labOrderId); access.check(ctx, a, lo.patientId(), lo.facilityId(), "lab_result_acknowledgements", lo.id()); return read.acknowledgements(ctx.tenantId(), lo.id()); });
    }

    /** "ordering", "covering", "delegate" or null when the actor may not acknowledge. Runs inside the tenant transaction. */
    String actingAs(String tenantId, PractitionerReadModel.LabResultRef lo, String actor, Instant at) {
        if (actor == null) return null;
        if (actor.equals(lo.orderingActor())) return "ordering";
        return read.activeCovers(tenantId, lo.orderingActor(), at).stream().filter(c -> c.coverActor().equals(actor)).map(PractitionerReadModel.Cover::kind)
                .sorted().findFirst().orElse(null);   // "covering" sorts before "delegate"
    }

    PractitionerReadModel.LabResultRef loadOrder(TenantContext ctx, String id) {
        if (id == null || id.isBlank() || id.length() > 120) throw new Failure(Kind.NOT_FOUND, "lab order not found");
        var lo = read.labOrder(ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "lab order not found"));
        if (!ctx.canAccessFacility(lo.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return lo;
    }

    private static Tile ok(String key, String role, long n) { return new Tile(key, role, n, TileStatus.OK, null); }
    private static void put(Map<String, Tile> m, Tile t) { m.putIfAbsent(t.key(), t); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }
}
