package com.opeshealth.platform.application.access;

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
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * feat/rbac-tightening: generic break-glass for admins. {@code POST /platform/break-glass-sessions} (admin only, Idempotency-Key) opens a short session
 * for ONE patient with a configured purpose code and a free-text justification (at least 10 characters). The session is audited as BREAK_GLASS_ACCESS,
 * published to the outbox (platform.break_glass.started) so the tenant's OTHER admins are alerted through the staff notification feed, and every
 * clinical read made under it is written to the sensitive-read log. Sessions are append-only and simply expire; they never widen a write.
 *
 * <p>Configurable DATA, nothing clinical invented: the session length (default 60 minutes, "verification required") and the purpose codes (built-in
 * generic placeholders, "verification required - set per facility", until the tenant saves its own).
 */
public class BreakGlassService implements ClinicalAccessPolicy {
    public static final Set<String> START_ROLES = Set.of(ADMIN);
    public static final Set<String> SETTINGS_ROLES = Set.of(ADMIN);
    public static final int DEFAULT_MINUTES = 60;
    public static final int MIN_PURPOSE_TEXT = 10;
    public static final String VERIFICATION_NOTE = "verification required - set per facility";
    public static final String READ_CATEGORY = "break_glass";
    /** Generic placeholders shown until the tenant saves its own purpose codes (labels only; no clinical rule). */
    public static final List<Purpose> DEFAULT_PURPOSES = List.of(
            new Purpose("emergency_care", "Emergency care continuity", "Continuité des soins d'urgence", true, 1),
            new Purpose("patient_safety", "Patient safety review", "Revue de sécurité du patient", true, 2),
            new Purpose("legal_request", "Legal or regulatory request", "Demande légale ou réglementaire", true, 3),
            new Purpose("complaint_review", "Complaint or incident investigation", "Enquête sur une plainte ou un incident", true, 4));
    private static final Pattern CODE = Pattern.compile("^[a-z][a-z0-9_]{1,39}$");
    private static final Pattern ID = Pattern.compile("^[A-Za-z0-9_.:-]{1,64}$");

    public record Purpose(String code, String labelEn, String labelFr, boolean enabled, int sortOrder) {}
    public record Settings(int sessionMinutes, List<Purpose> purposes, boolean defaults, String updatedBy, Instant updatedAt, long version) {}
    public record Session(String id, String patientId, String facilityId, String actorId, String purposeCode, String purposeText, Instant startedAt, Instant expiresAt) {}
    public record StartRequest(String patientId, String purposeCode, String purposeText) {}
    public record SettingsChange(Integer sessionMinutes, List<Purpose> purposes) {}
    public record Page(List<Session> items, String nextCursor) {}

    /** Persistence port (tenant-scoped by forced RLS; every call runs inside the caller's tenant transaction). */
    public interface Store {
        Optional<Settings> settings(String tenantId);
        List<Purpose> purposes(String tenantId);
        boolean saveSettings(String tenantId, int minutes, String actor, Instant at, long expectedVersion);
        void replacePurposes(String tenantId, List<Purpose> purposes);
        /** The patient's facility, or empty when the patient does not exist in this tenant. */
        Optional<Optional<String>> patientFacility(String tenantId, String patientId);
        void insertSession(String tenantId, Session s, String actorRoles);
        Optional<Session> find(String tenantId, String id);
        boolean anyActive(String tenantId, String actorId, Instant now);
        Optional<Session> activeFor(String tenantId, String actorId, String patientId, Instant now);
        Page list(String tenantId, String cursor, int limit);
        void logRead(String tenantId, String recordKind, String recordId, String patientId, String actorId, String actorRoles, String facilityId, Instant at);
    }

    public interface Events { void publish(TenantContext ctx, String facilityId, String sessionId, String eventType, String payloadJson); }

    private final TenantScopedTransactions tx;
    private final Store store;
    private final IdempotencyKeys idem;
    private final Events events;
    private final AuditRecorder audit;
    private final Clock clock;

    public BreakGlassService(TenantScopedTransactions tx, Store store, IdempotencyKeys idem, Events events, AuditRecorder audit, Clock clock) {
        this.tx = tx; this.store = store; this.idem = idem; this.events = events; this.audit = audit == null ? AuditRecorder.NONE : audit; this.clock = clock;
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    public static void authorizeStart(TenantContext ctx) { role(ctx, START_ROLES); }
    public static void authorizeSettings(TenantContext ctx) { role(ctx, SETTINGS_ROLES); }

    private static void role(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }

    private static String roles(TenantContext ctx) {
        String r = String.join(",", new java.util.TreeSet<>(ctx.roles()));
        return r.length() > 300 ? r.substring(0, 300) : r;
    }

    // ---- settings ------------------------------------------------------------------------------------------------------------
    public Settings settings(TenantContext ctx) {
        authorizeSettings(ctx);
        return tx.execute(ctx, () -> current(ctx.tenantId()));
    }

    private Settings current(String tenantId) {
        List<Purpose> own = store.purposes(tenantId);
        Optional<Settings> s = store.settings(tenantId);
        List<Purpose> purposes = own.isEmpty() ? DEFAULT_PURPOSES : own;
        return s.map(x -> new Settings(x.sessionMinutes(), purposes, own.isEmpty(), x.updatedBy(), x.updatedAt(), x.version()))
                .orElse(new Settings(DEFAULT_MINUTES, purposes, own.isEmpty(), null, null, 0));
    }

    /** PUT: admin, If-Match (0 = never saved), Idempotency-Key. Purposes, when given, replace the tenant's list (at least one enabled). Audited + outbox. */
    public Settings setSettings(TenantContext ctx, Long ifMatch, String idempotencyKey, SettingsChange in) {
        authorizeSettings(ctx);
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 200) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        if (ifMatch == null) throw new Failure(Kind.INVALID, "If-Match header (the current version, 0 when never saved) is required");
        if (in == null) throw new Failure(Kind.INVALID, "a body is required");
        if (in.sessionMinutes() != null && (in.sessionMinutes() < 5 || in.sessionMinutes() > 480)) throw new Failure(Kind.INVALID, "sessionMinutes must be between 5 and 480");
        if (in.purposes() != null) validatePurposes(in.purposes());
        String hash = IdempotencyKeys.sha256("bg-settings|" + ifMatch + "|" + in);
        return tx.execute(ctx, () -> {
            var prior = idem.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return current(ctx.tenantId());
            }
            Settings before = current(ctx.tenantId());
            if (before.version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + before.version());
            int minutes = in.sessionMinutes() == null ? before.sessionMinutes() : in.sessionMinutes();
            if (!store.saveSettings(ctx.tenantId(), minutes, ctx.actorId(), now(), ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "settings changed concurrently");
            if (in.purposes() != null) store.replacePurposes(ctx.tenantId(), in.purposes());
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "break_glass_settings", "Break-glass settings changed: session " + before.sessionMinutes() + " -> " + minutes + " minutes"
                    + (in.purposes() == null ? "" : "; " + in.purposes().size() + " purpose code(s) saved"));
            events.publish(ctx, null, "settings", "platform.break_glass.settings_changed", "{\"sessionMinutes\":" + minutes + ",\"version\":" + (ifMatch + 1) + "}");
            idem.remember(ctx.tenantId(), idempotencyKey, hash, "break_glass_settings");
            return current(ctx.tenantId());
        });
    }

    private static void validatePurposes(List<Purpose> ps) {
        if (ps.isEmpty() || ps.size() > 30) throw new Failure(Kind.INVALID, "purposes must hold 1 to 30 codes");
        Set<String> seen = new HashSet<>();
        boolean anyEnabled = false;
        for (Purpose p : ps) {
            if (p == null || p.code() == null || !CODE.matcher(p.code()).matches()) throw new Failure(Kind.INVALID, "a purpose code is 2-40 characters of a-z, 0-9 and _ starting with a letter");
            if (!seen.add(p.code())) throw new Failure(Kind.INVALID, "duplicate purpose code " + p.code());
            if (blank(p.labelEn()) || blank(p.labelFr()) || p.labelEn().length() > 120 || p.labelFr().length() > 120) throw new Failure(Kind.INVALID, "each purpose needs an English and a French label (120 characters at most)");
            anyEnabled |= p.enabled();
        }
        if (!anyEnabled) throw new Failure(Kind.INVALID, "at least one purpose code must stay enabled");
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    // ---- sessions ------------------------------------------------------------------------------------------------------------
    /** Opens a session for one patient. Admin only (checked before the body); Idempotency-Key required; the patient must exist and be in the caller's facility scope. */
    public Session start(TenantContext ctx, StartRequest in, String idempotencyKey) {
        authorizeStart(ctx);
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 200) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        if (in == null || blank(in.patientId()) || !ID.matcher(in.patientId()).matches()) throw new Failure(Kind.INVALID, "patientId is required");
        if (blank(in.purposeCode())) throw new Failure(Kind.INVALID, "purposeCode is required");
        String text = in.purposeText() == null ? "" : in.purposeText().trim();
        if (text.length() < MIN_PURPOSE_TEXT) throw new Failure(Kind.INVALID, "purposeText is required (at least " + MIN_PURPOSE_TEXT + " characters)");
        if (text.length() > 1000) throw new Failure(Kind.INVALID, "purposeText has 1000 characters at most");
        String hash = IdempotencyKeys.sha256("break-glass|" + in.patientId() + "|" + in.purposeCode() + "|" + text);
        Session s = tx.execute(ctx, () -> {
            var prior = idem.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Session replay = store.find(ctx.tenantId(), prior.get().resultId()).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                if (!replay.actorId().equals(ctx.actorId())) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another user");
                if (!ctx.canAccessFacility(replay.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");   // D521: replay re-checks facility access
                return replay;
            }
            Settings settings = current(ctx.tenantId());
            if (settings.purposes().stream().noneMatch(p -> p.enabled() && p.code().equals(in.purposeCode()))) throw new Failure(Kind.INVALID, "unknown or disabled purposeCode");
            Optional<String> facility = store.patientFacility(ctx.tenantId(), in.patientId()).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
            if (!ctx.canAccessFacility(facility.orElse(null))) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            Instant at = now();
            Session made = new Session(UUID.randomUUID().toString(), in.patientId(), facility.orElse(null), ctx.actorId(), in.purposeCode(), text, at, at.plus(settings.sessionMinutes(), ChronoUnit.MINUTES));
            store.insertSession(ctx.tenantId(), made, roles(ctx));
            audit.record(ctx, made.facilityId(), "BREAK_GLASS_ACCESS", made.id(), "Break-glass session " + made.id() + " opened for patient " + made.patientId() + " until " + made.expiresAt()
                    + " (" + settings.sessionMinutes() + " min); purpose " + made.purposeCode() + ": " + text,
                    // feat/audit-trail: BREAK_GLASS_ACCESS must carry its purpose in the structured (hashed) purpose column
                    new AuditRecorder.Structured(null, null, made.purposeCode() + ": " + text, null, null, null, false));
            // ids only in the event: the producer alerts the OTHER admins of the facility (never the actor), the text stays in the audit trail
            events.publish(ctx, made.facilityId(), made.id(), "platform.break_glass.started", "{\"sessionId\":\"" + made.id() + "\",\"patientId\":\"" + made.patientId()
                    + "\",\"actor\":\"" + json(ctx.actorId()) + "\",\"purposeCode\":\"" + made.purposeCode() + "\",\"expiresAt\":\"" + made.expiresAt() + "\"}");
            idem.remember(ctx.tenantId(), idempotencyKey, hash, made.id());
            return made;
        });
        return s;
    }

    private static String json(String s) { return s.replace("\\", "\\\\").replace("\"", "\\\""); }

    /** Admin oversight: every session of the tenant, newest first. */
    public Page list(TenantContext ctx, String cursor, int limit) {
        authorizeSettings(ctx);
        return tx.execute(ctx, () -> store.list(ctx.tenantId(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    // ---- ClinicalAccessPolicy --------------------------------------------------------------------------------------------------
    @Override
    public Access gate(TenantContext ctx, Set<String> routineRoles) {
        if (ctx.roles().stream().anyMatch(routineRoles::contains)) return Access.ROUTINE;
        if (!ctx.hasRole(ADMIN)) throw new ClinicalAccessDeniedException("role not permitted");
        boolean any = tx.execute(ctx, () -> store.anyActive(ctx.tenantId(), ctx.actorId(), now()));
        if (!any) throw new ClinicalAccessDeniedException("clinical content: an admin needs an active break-glass session for this patient (POST /api/v1/platform/break-glass-sessions)");
        return Access.BREAK_GLASS;
    }

    @Override
    public void check(TenantContext ctx, Access access, String patientId, String facilityId, String recordKind, String recordId) {
        if (access == Access.ROUTINE) return;
        if (patientId == null || patientId.isBlank()) throw new ClinicalAccessDeniedException("this record names no patient, so a break-glass session cannot open it");
        tx.execute(ctx, () -> {
            Instant at = now();
            if (store.activeFor(ctx.tenantId(), ctx.actorId(), patientId, at).isEmpty())
                throw new ClinicalAccessDeniedException("clinical content: no active break-glass session of yours covers this patient");
            String kind = recordKind == null ? "clinical_record" : recordKind;
            store.logRead(ctx.tenantId(), kind.length() > 60 ? kind.substring(0, 60) : kind, recordId == null ? patientId : recordId, patientId, ctx.actorId(), roles(ctx), facilityId, at);
            return null;
        });
    }

    /** For tests and the matrix document: the purposes as codes. */
    public static List<String> codes(List<Purpose> ps) { List<String> l = new ArrayList<>(); for (Purpose p : ps) l.add(p.code()); return l; }
}
