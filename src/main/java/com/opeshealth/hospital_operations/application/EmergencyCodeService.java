package com.opeshealth.hospital_operations.application;

import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Emergency codes (alerting standard, flag api.hospital_operations). A TENANT catalogue: the platform ships no code and no meaning (nothing is seeded; examples
 * live only in docs, disabled, "verification required - set per facility"). Admins manage the catalogue (create with Idempotency-Key, replace with If-Match;
 * codes are disabled, never deleted). A broadcast names the code, the facility and a free-text location only (no patient data); it may be raised only by the
 * roles the code allows (default admin, clinician, triage_nurse), only for an enabled code, and pushes severity EMERGENCY to the code's audience roles at that
 * facility. Audience members acknowledge (idempotent). Audit: the vocabulary has no EMERGENCY_BROADCAST / EMERGENCY_ACK yet, so the closest existing action
 * {@link #AUDIT_BROADCAST} / {@link #AUDIT_ACK} (UPDATE_SYSTEM_CONFIG, like the legacy broadcast) is used until feat/audit-trail lands. Outbox events carry ids only.
 */
public class EmergencyCodeService {
    /** Swap to "EMERGENCY_BROADCAST" / "EMERGENCY_ACK" once the audit vocabulary (feat/audit-trail) contains them. */
    public static final String AUDIT_BROADCAST = "UPDATE_SYSTEM_CONFIG";
    public static final String AUDIT_ACK = "UPDATE_SYSTEM_CONFIG";
    public static final String AUDIT_CATALOGUE = "UPDATE_SYSTEM_CONFIG";

    /** Staff roles that may read the catalogue, receive codes and be named as audience/trigger roles (placeholders, D37). */
    public static final Set<String> STAFF_ROLES = Set.of("admin", "clinician", "triage_nurse", "pharmacist", "lab_technician", "radiographer", "cashier");
    public static final Set<String> CATALOGUE_WRITE_ROLES = Set.of("admin");
    public static final List<String> DEFAULT_TRIGGER_ROLES = List.of("admin", "clinician", "triage_nurse");
    public static final Set<String> SEVERITIES = Set.of("emergency", "urgent", "important", "routine");
    static final Pattern CODE = Pattern.compile("^[A-Za-z0-9_-]{1,40}$");
    static final Pattern COLOUR = Pattern.compile("^[a-z][a-z0-9_.-]{0,39}$");

    public record Code(String id, String code, String labelEn, String labelFr, String colourToken, String severity, List<String> audienceRoles, List<String> triggerRoles,
                       String responseEn, String responseFr, boolean enabled, String createdBy, Instant createdAt, String updatedBy, Instant updatedAt, long version) {}
    public record CodeInput(String code, String labelEn, String labelFr, String colourToken, String severity, List<String> audienceRoles, List<String> triggerRoles,
                            String responseEn, String responseFr, Boolean enabled) {}
    public record Broadcast(String id, String codeId, long codeVersion, String facilityId, String locationText, String severity, String raisedBy, Instant raisedAt,
                            int recipients, String status, String endedBy, Instant endedAt, long version) {}
    /** A broadcast as one viewer sees it: the code's labels and response text, how many acknowledged, and whether the viewer did. */
    public record BroadcastView(Broadcast broadcast, Code code, long acknowledgements, boolean acknowledgedByMe) {}
    public record CodePage(List<Code> items, String nextCursor) {}

    /** Port: persistence (hospital_operations.emergency_code*) and the staff directory lookup of the audience. Runs inside the tenant transaction. */
    public interface Repository {
        Optional<Code> find(String tenantId, String id);
        boolean codeTaken(String tenantId, String code, String exceptId);
        List<Code> page(String tenantId, String afterCode, String afterId, int limit);
        void insert(String tenantId, Code c);
        boolean update(String tenantId, Code c, long expectedVersion);
        Optional<Broadcast> findBroadcast(String tenantId, String id);
        void insertBroadcast(String tenantId, Broadcast b);
        void setRecipients(String tenantId, String id, int recipients);
        boolean endBroadcast(String tenantId, String id, String actor, Instant at, long expectedVersion);
        List<Broadcast> active(String tenantId, Set<String> facilityScope, int limit);
        boolean insertAck(String tenantId, String broadcastId, String actor, Instant at);
        long acks(String tenantId, String broadcastId);
        boolean acked(String tenantId, String broadcastId, String actor);
        /** Active members at the facility (or all facilities) currently holding one of {@code roles} (bounded). */
        List<String> audience(String tenantId, Set<String> roles, String facilityId);
    }

    /** Port: deliver the generic key "emergency.code_called" at severity EMERGENCY (feed entry + push). Ids only. */
    public interface Alerts { int send(TenantContext ctx, List<String> recipients, String facilityId, String broadcastId); }

    private final TenantScopedTransactions tx;
    private final Repository repo;
    private final OperationsEvents events;
    private final IdempotencyKeys idempotency;
    private final AuditRecorder audit;
    private final Alerts alerts;
    private final Clock clock;

    public EmergencyCodeService(TenantScopedTransactions tx, Repository repo, OperationsEvents events, IdempotencyKeys idempotency, AuditRecorder audit, Alerts alerts, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.audit = audit == null ? AuditRecorder.NONE : audit; this.alerts = alerts; this.clock = clock;
    }

    public void authorizeRead(TenantContext ctx) { requireRole(ctx, STAFF_ROLES); }
    public void authorizeWrite(TenantContext ctx) { requireRole(ctx, CATALOGUE_WRITE_ROLES); }

    // ---- catalogue ----------------------------------------------------------------------------------------------------------------
    public CodePage list(TenantContext ctx, String cursor, int limit) {
        requireRole(ctx, STAFF_ROLES);
        String afterCode = null, afterId = null;
        if (cursor != null && !cursor.isBlank()) {
            int i = cursor.indexOf('|');
            if (i < 1 || cursor.length() > 200) throw new OperationsException(Kind.INVALID, "invalid cursor");
            afterCode = cursor.substring(0, i); afterId = cursor.substring(i + 1);
        }
        int lim = Math.max(1, Math.min(limit, 200));
        String ac = afterCode, ai = afterId;
        List<Code> rows = tx.execute(ctx, () -> repo.page(ctx.tenantId(), ac, ai, lim + 1));
        String next = rows.size() > lim ? rows.get(lim - 1).code().toLowerCase() + "|" + rows.get(lim - 1).id() : null;
        return new CodePage(List.copyOf(rows.subList(0, Math.min(lim, rows.size()))), next);
    }

    public Code get(TenantContext ctx, String id) {
        requireRole(ctx, STAFF_ROLES);
        return tx.execute(ctx, () -> code(ctx, id));
    }

    public Code create(TenantContext ctx, CodeInput in, String key) {
        requireRole(ctx, CATALOGUE_WRITE_ROLES);
        if (key == null || key.isBlank()) throw new OperationsException(Kind.INVALID, "Idempotency-Key header is required");
        CodeInput v = validate(in);
        String hash = IdempotencyKeys.sha256("emergency-code|" + v);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new OperationsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return repo.find(ctx.tenantId(), prior.get().resultId()).orElseThrow(() -> new OperationsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
            }
            if (repo.codeTaken(ctx.tenantId(), v.code(), null)) throw new OperationsException(Kind.CONFLICT, "an emergency code with this code already exists");
            Instant now = now();
            Code c = new Code(UUID.randomUUID().toString(), v.code(), v.labelEn(), v.labelFr(), v.colourToken(), v.severity(), v.audienceRoles(), v.triggerRoles(), v.responseEn(),
                    v.responseFr(), v.enabled(), ctx.actorId(), now, ctx.actorId(), now, 1);
            repo.insert(ctx.tenantId(), c);
            events.publish(ctx, null, c.id(), "emergency_code", "hospital_operations.emergency_code.created", "{\"codeId\":\"" + c.id() + "\",\"enabled\":" + c.enabled() + "}");
            audit.record(ctx, null, AUDIT_CATALOGUE, c.id(), "Emergency code " + c.code() + " created (" + (c.enabled() ? "enabled" : "disabled") + ")");
            idempotency.remember(ctx.tenantId(), key, hash, c.id());
            return c;
        });
    }

    /** Full replacement; If-Match (the current version) is required. Disabling is how a code is retired. */
    public Code replace(TenantContext ctx, String id, CodeInput in, String ifMatch) {
        requireRole(ctx, CATALOGUE_WRITE_ROLES);
        long expected = version(ifMatch);
        CodeInput v = validate(in);
        return tx.execute(ctx, () -> {
            Code cur = code(ctx, id);
            if (cur.version() != expected) throw new OperationsException(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.version());
            if (repo.codeTaken(ctx.tenantId(), v.code(), cur.id())) throw new OperationsException(Kind.CONFLICT, "an emergency code with this code already exists");
            Code c = new Code(cur.id(), v.code(), v.labelEn(), v.labelFr(), v.colourToken(), v.severity(), v.audienceRoles(), v.triggerRoles(), v.responseEn(), v.responseFr(),
                    v.enabled(), cur.createdBy(), cur.createdAt(), ctx.actorId(), now(), cur.version() + 1);
            if (!repo.update(ctx.tenantId(), c, expected)) throw new OperationsException(Kind.VERSION_CONFLICT, "emergency code changed concurrently");
            events.publish(ctx, null, c.id(), "emergency_code", "hospital_operations.emergency_code.updated", "{\"codeId\":\"" + c.id() + "\",\"enabled\":" + c.enabled() + "}");
            audit.record(ctx, null, AUDIT_CATALOGUE, c.id(), "Emergency code " + c.code() + " updated (" + (c.enabled() ? "enabled" : "disabled") + ")");
            return repo.find(ctx.tenantId(), c.id()).orElseThrow();
        });
    }

    // ---- broadcasts ---------------------------------------------------------------------------------------------------------------
    /** Raise a code at a facility. The caller's role must be one of the code's trigger roles. Idempotency-Key required: a replay returns the same broadcast and pushes nothing. */
    public BroadcastView broadcast(TenantContext ctx, String codeId, String facilityId, String locationText, String key) {
        requireRole(ctx, STAFF_ROLES);
        if (key == null || key.isBlank()) throw new OperationsException(Kind.INVALID, "Idempotency-Key header is required");
        if (facilityId == null || facilityId.isBlank() || facilityId.length() > 64) throw new OperationsException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new OperationsException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        String loc = locationText == null ? "" : locationText.trim();
        if (loc.isEmpty() || loc.length() > 200) throw new OperationsException(Kind.INVALID, "locationText is required (1-200 characters, a place only: never patient details)");
        String hash = IdempotencyKeys.sha256("emergency-code-broadcast|" + codeId + "|" + facilityId + "|" + loc);
        record Raised(BroadcastView view, List<String> audience) {}
        Raised r = tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new OperationsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Broadcast b = repo.findBroadcast(ctx.tenantId(), prior.get().resultId()).orElseThrow(() -> new OperationsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                if (!ctx.canAccessFacility(b.facilityId())) throw new OperationsException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                return new Raised(view(ctx, b), List.of());
            }
            Code c = code(ctx, codeId);
            if (ctx.roles().stream().noneMatch(c.triggerRoles()::contains)) throw new OperationsException(Kind.FORBIDDEN, "your role may not raise this emergency code");
            if (!c.enabled()) throw new OperationsException(Kind.CONFLICT, "this emergency code is disabled");
            Broadcast b = new Broadcast(UUID.randomUUID().toString(), c.id(), c.version(), facilityId, loc, c.severity(), ctx.actorId(), now(), 0, "active", null, null, 1);
            repo.insertBroadcast(ctx.tenantId(), b);
            List<String> audience = new ArrayList<>(new LinkedHashSet<>(repo.audience(ctx.tenantId(), Set.copyOf(c.audienceRoles()), facilityId)));
            audience.remove(ctx.actorId());
            repo.setRecipients(ctx.tenantId(), b.id(), audience.size());
            events.publish(ctx, facilityId, b.id(), "emergency_code_broadcast", "hospital_operations.emergency_code.broadcast",
                    "{\"broadcastId\":\"" + b.id() + "\",\"codeId\":\"" + c.id() + "\",\"recipients\":" + audience.size() + "}");
            audit.record(ctx, facilityId, AUDIT_BROADCAST, b.id(), "Emergency code " + c.code() + " broadcast to " + audience.size() + " recipient(s)");
            idempotency.remember(ctx.tenantId(), key, hash, b.id());
            return new Raised(view(ctx, repo.findBroadcast(ctx.tenantId(), b.id()).orElseThrow()), audience);
        });
        if (!r.audience().isEmpty()) {
            try { alerts.send(ctx, r.audience(), facilityId, r.view().broadcast().id()); } catch (RuntimeException ignored) { /* stored and audited; delivery is best effort */ }
        }
        return r.view();
    }

    /** Acknowledge as a member of the code's audience (or an admin). Idempotent: a second acknowledgement changes and audits nothing. */
    public BroadcastView acknowledge(TenantContext ctx, String broadcastId) {
        requireRole(ctx, STAFF_ROLES);
        return tx.execute(ctx, () -> {
            Broadcast b = broadcastForAudience(ctx, broadcastId);
            if (!"active".equals(b.status())) throw new OperationsException(Kind.CONFLICT, "this broadcast has ended");
            if (repo.insertAck(ctx.tenantId(), b.id(), ctx.actorId(), now())) {
                events.publish(ctx, b.facilityId(), b.id(), "emergency_code_broadcast", "hospital_operations.emergency_code.acknowledged", "{\"broadcastId\":\"" + b.id() + "\"}");
                audit.record(ctx, b.facilityId(), AUDIT_ACK, b.id(), "Emergency code broadcast acknowledged");
            }
            return view(ctx, b);
        });
    }

    /** End (stand down) a broadcast: the raiser, a trigger role of the code, or an admin. If-Match required. */
    public BroadcastView end(TenantContext ctx, String broadcastId, String ifMatch) {
        requireRole(ctx, STAFF_ROLES);
        long expected = version(ifMatch);
        return tx.execute(ctx, () -> {
            Broadcast b = findBroadcast(ctx, broadcastId);   // not the audience rule: a trigger-role member outside the audience may stand a code down
            Code c = repo.find(ctx.tenantId(), b.codeId()).orElseThrow();
            if (!ctx.hasRole("admin") && !ctx.actorId().equals(b.raisedBy()) && ctx.roles().stream().noneMatch(c.triggerRoles()::contains))
                throw new OperationsException(Kind.FORBIDDEN, "your role may not end this emergency code");
            if (b.version() != expected) throw new OperationsException(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + b.version());
            if (!"active".equals(b.status())) throw new OperationsException(Kind.CONFLICT, "this broadcast has already ended");
            if (!repo.endBroadcast(ctx.tenantId(), b.id(), ctx.actorId(), now(), expected)) throw new OperationsException(Kind.VERSION_CONFLICT, "broadcast changed concurrently");
            events.publish(ctx, b.facilityId(), b.id(), "emergency_code_broadcast", "hospital_operations.emergency_code.ended", "{\"broadcastId\":\"" + b.id() + "\"}");
            audit.record(ctx, b.facilityId(), AUDIT_BROADCAST, b.id(), "Emergency code broadcast ended");
            return view(ctx, repo.findBroadcast(ctx.tenantId(), b.id()).orElseThrow());
        });
    }

    /** Active broadcasts the caller may see: facilities in scope, and (unless admin) only codes whose audience includes one of the caller's roles. */
    public List<BroadcastView> active(TenantContext ctx, String facilityId) {
        requireRole(ctx, STAFF_ROLES);
        if (facilityId != null && !ctx.canAccessFacility(facilityId)) throw new OperationsException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        Set<String> scope = facilityId != null ? Set.of(facilityId) : ctx.allowedFacilityIds();
        return tx.execute(ctx, () -> repo.active(ctx.tenantId(), scope, 100).stream().filter(b -> ctx.canAccessFacility(b.facilityId())).map(b -> view(ctx, b))
                .filter(v -> inAudience(ctx, v.code())).toList());
    }

    // ---- helpers --------------------------------------------------------------------------------------------------------------------
    /** Lookup with facility validation only (no audience check): callers apply their own rule (audience for acknowledge, raiser/trigger/admin for end). */
    private Broadcast findBroadcast(TenantContext ctx, String id) {
        if (id == null || id.isBlank() || id.length() > 120) throw new OperationsException(Kind.NOT_FOUND, "broadcast not found");
        Broadcast b = repo.findBroadcast(ctx.tenantId(), id).orElseThrow(() -> new OperationsException(Kind.NOT_FOUND, "broadcast not found"));
        if (!ctx.canAccessFacility(b.facilityId())) throw new OperationsException(Kind.NOT_FOUND, "broadcast not found");
        return b;
    }

    /** Acknowledgement rule: a member of the code's audience, an admin, or the raiser. */
    private Broadcast broadcastForAudience(TenantContext ctx, String id) {
        Broadcast b = findBroadcast(ctx, id);
        Code c = repo.find(ctx.tenantId(), b.codeId()).orElseThrow();
        if (!inAudience(ctx, c) && !ctx.actorId().equals(b.raisedBy())) throw new OperationsException(Kind.FORBIDDEN, "you are not in this code's audience");
        return b;
    }

    private static boolean inAudience(TenantContext ctx, Code c) { return ctx.hasRole("admin") || ctx.roles().stream().anyMatch(c.audienceRoles()::contains); }

    private BroadcastView view(TenantContext ctx, Broadcast b) {
        return new BroadcastView(b, repo.find(ctx.tenantId(), b.codeId()).orElseThrow(), repo.acks(ctx.tenantId(), b.id()), repo.acked(ctx.tenantId(), b.id(), ctx.actorId()));
    }

    private Code code(TenantContext ctx, String id) {
        if (id == null || id.isBlank() || id.length() > 120) throw new OperationsException(Kind.NOT_FOUND, "emergency code not found");
        return repo.find(ctx.tenantId(), id).orElseThrow(() -> new OperationsException(Kind.NOT_FOUND, "emergency code not found"));
    }

    static CodeInput validate(CodeInput in) {
        if (in == null) throw new OperationsException(Kind.INVALID, "request body is required");
        if (in.code() == null || !CODE.matcher(in.code().trim()).matches()) throw new OperationsException(Kind.INVALID, "code must match ^[A-Za-z0-9_-]{1,40}$");
        String en = text(in.labelEn(), "labelEn", 120, true), fr = text(in.labelFr(), "labelFr", 120, true);
        if (in.colourToken() == null || !COLOUR.matcher(in.colourToken()).matches()) throw new OperationsException(Kind.INVALID, "colourToken must be a design token name (^[a-z][a-z0-9_.-]{0,39}$)");
        if (in.severity() == null || !SEVERITIES.contains(in.severity())) throw new OperationsException(Kind.INVALID, "severity must be one of emergency, urgent, important, routine");
        List<String> audience = roles(in.audienceRoles(), "audienceRoles", null);
        List<String> trigger = roles(in.triggerRoles(), "triggerRoles", DEFAULT_TRIGGER_ROLES);
        return new CodeInput(in.code().trim(), en, fr, in.colourToken(), in.severity(), audience, trigger, text(in.responseEn(), "responseEn", 1000, false),
                text(in.responseFr(), "responseFr", 1000, false), in.enabled() != null && in.enabled());
    }

    private static List<String> roles(List<String> in, String field, List<String> dflt) {
        if (in == null || in.isEmpty()) {
            if (dflt != null) return dflt;
            throw new OperationsException(Kind.INVALID, field + " is required (at least one staff role)");
        }
        if (in.size() > 20) throw new OperationsException(Kind.INVALID, field + ": at most 20 roles");
        for (String r : in) if (r == null || !STAFF_ROLES.contains(r)) throw new OperationsException(Kind.INVALID, field + " must contain staff roles only: " + new java.util.TreeSet<>(STAFF_ROLES));
        return List.copyOf(new LinkedHashSet<>(in)).stream().sorted().toList();
    }

    private static String text(String v, String field, int max, boolean required) {
        String s = v == null ? "" : v.trim();
        if (required && s.isEmpty()) throw new OperationsException(Kind.INVALID, field + " is required");
        if (s.length() > max) throw new OperationsException(Kind.INVALID, field + " too long (max " + max + ")");
        return s;
    }

    private static long version(String ifMatch) {
        if (ifMatch == null || ifMatch.isBlank()) throw new OperationsException(Kind.INVALID, "If-Match header (current version) is required");
        try { return Long.parseLong(ifMatch.replace("W/", "").replace("\"", "").trim()); } catch (NumberFormatException e) { throw new OperationsException(Kind.INVALID, "If-Match must be an integer version"); }
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new OperationsException(Kind.FORBIDDEN, "role not permitted");
    }
}
