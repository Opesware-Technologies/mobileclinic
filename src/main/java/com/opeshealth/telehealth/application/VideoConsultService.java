package com.opeshealth.telehealth.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.DocumentStoreException;
import com.opeshealth.platform.application.DocumentStoreException.Kind;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.telehealth.application.TelehealthExceptions.Forbidden;
import com.opeshealth.telehealth.application.TelehealthExceptions.State;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Module 47 video consultation. Records the session, its roster, the consent captured BEFORE the session may start, single-use short-lived join tokens and a
 * relay for the WebRTC signalling messages (SDP offer/answer and ICE candidates, RFC 8825 overview, RFC 8829 JSEP, RFC 8839 ICE in SDP). The server relays
 * signalling only: media flows peer to peer or through the configured TURN relay (RFC 8656) and is never stored here. Recording is a tenant setting that is
 * OFF unless an admin turns it on, and then needs its own consent. Flag {@code api.video_consultation} (default OFF) answers 404 before the role or body.
 * Order everywhere: flag (404), role (403), body (400), facility scope, state.
 */
public class VideoConsultService {
    public static final String FLAG = "api.video_consultation";
    static final Set<String> CLINICAL = Set.of("admin", "clinician");
    static final Set<String> ADMIN = Set.of("admin");
    static final Set<String> PARTICIPANT_ROLES = Set.of("admin", "clinician", "patient");
    public static final Set<String> ROSTER_ROLES = Set.of("CLINICIAN", "PATIENT", "INTERPRETER", "OBSERVER");
    public static final Set<String> SIGNAL_KINDS = Set.of("OFFER", "ANSWER", "PRANSWER", "ROLLBACK", "CANDIDATE", "BYE");
    static final Duration DEFAULT_TOKEN_TTL = Duration.ofMinutes(5);
    static final Duration MAX_TOKEN_TTL = Duration.ofMinutes(15);
    static final int MAX_SIGNALS_PER_SESSION = 2000;
    static final int MAX_PAYLOAD = 16384;
    private static final SecureRandom RANDOM = new SecureRandom();

    public record Session(UUID id, String facilityId, String patientId, String consultRef, Instant scheduledFor, String status, boolean recordingRequested, String createdBy,
                          Instant startedAt, Instant endedAt, long version, Instant createdAt, String requestHash) {}
    public record Participant(UUID id, UUID sessionId, String role, String displayName, String userRef, String joinedActor, Instant joinedAt, String addedBy, Instant createdAt) {}
    public record Consent(UUID id, UUID sessionId, boolean video, boolean recording, String givenBy, String relationship, String statementVersion, String capturedBy, Instant capturedAt) {}
    public record Settings(boolean recordingAllowed, String updatedBy, Instant updatedAt, long version) {}
    public record Signal(long seq, UUID sessionId, UUID from, UUID to, String kind, String payload, Instant createdAt) {}
    public record IssuedToken(String token, UUID sessionId, UUID participantId, Instant expiresAt) {}
    public record Joined(Session session, Participant participant, List<IceConfig.IceServer> iceServers) {}
    public record Page<T>(List<T> items, String nextCursor) {}

    public interface Store {
        Optional<Session> findSessionByKey(String tenantId, String key);
        void insert(String tenantId, String key, Session s);
        Optional<Session> findSession(String tenantId, UUID id);
        Page<Session> listSessions(String tenantId, String patientId, String cursor, int limit);
        boolean updateSession(String tenantId, UUID id, long expectedVersion, String status, Instant startedAt, Instant endedAt);
        Optional<Participant> findParticipant(String tenantId, UUID id);
        List<Participant> participants(String tenantId, UUID sessionId);
        void insert(String tenantId, Participant p);
        boolean markJoined(String tenantId, UUID participantId, String actor, Instant at);
        Optional<Consent> findConsent(String tenantId, UUID id);
        List<Consent> consents(String tenantId, UUID sessionId);
        void insert(String tenantId, Consent c);
        void insertToken(String tenantId, UUID tokenId, UUID sessionId, UUID participantId, String tokenHash, String issuedBy, Instant expiresAt);
        /** Atomically consumes an unused, unexpired token; empty when unknown, used or expired. */
        Optional<UUID[]> consumeToken(String tenantId, String tokenHash, Instant now);
        long countSignals(String tenantId, UUID sessionId);
        long insert(String tenantId, Signal s);
        List<Signal> signalsFor(String tenantId, UUID sessionId, UUID toParticipant, long after, int limit);
        int purgeSignals(String tenantId, UUID sessionId);
        Optional<Settings> settings(String tenantId);
        boolean saveSettings(String tenantId, long expectedVersion, boolean recordingAllowed, String by, Instant at);
    }

    private final TenantFeatureFlags flags;
    private final TenantScopedTransactions tx;
    private final Store store;
    private final AuditRecorder audit;
    private final IceConfig ice;
    private final Duration tokenTtl;

    public VideoConsultService(TenantFeatureFlags flags, TenantScopedTransactions tx, Store store, AuditRecorder audit, IceConfig ice, Duration tokenTtl) {
        this.flags = flags; this.tx = tx; this.store = store; this.audit = audit; this.ice = ice;
        Duration t = tokenTtl == null ? DEFAULT_TOKEN_TTL : tokenTtl;
        this.tokenTtl = t.compareTo(MAX_TOKEN_TTL) > 0 ? MAX_TOKEN_TTL : t.isNegative() || t.isZero() ? DEFAULT_TOKEN_TTL : t;
    }

    // ---- guards and validation ------------------------------------------------------------------------------------------------------------------------
    private void gate(TenantContext ctx, Set<String> roles) {
        if (!flags.isEnabled(ctx, FLAG)) throw new DocumentStoreException(Kind.NOT_FOUND, "video consultation API not enabled for this tenant");
        if (ctx.roles().stream().noneMatch(roles::contains)) throw new Forbidden("role not permitted");
    }
    private static String t(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static String need(String s, String name, int max) {
        String v = t(s);
        if (v == null) throw new DocumentStoreException(Kind.INVALID, name + " is required");
        if (v.length() > max) throw new DocumentStoreException(Kind.INVALID, name + " is too long");
        return v;
    }
    private static String opt(String s, String name, int max) {
        String v = t(s);
        if (v != null && v.length() > max) throw new DocumentStoreException(Kind.INVALID, name + " is too long");
        return v;
    }
    private static String key(String k) {
        if (k == null || k.isBlank()) throw new DocumentStoreException(Kind.INVALID, "Idempotency-Key header is required");
        if (k.length() > 120) throw new DocumentStoreException(Kind.INVALID, "Idempotency-Key is too long");
        return k;
    }
    private static long version(Long ifMatch) {
        if (ifMatch == null) throw new DocumentStoreException(Kind.INVALID, "If-Match header (version) is required");
        if (ifMatch < 0) throw new DocumentStoreException(Kind.INVALID, "invalid If-Match");
        return ifMatch;
    }
    private static void facility(TenantContext ctx, String f) {
        if (f != null && !ctx.canAccessFacility(f)) throw new DocumentStoreException(Kind.FACILITY_FORBIDDEN, "facility not permitted");
    }
    private static UUID derived(String tenant, String scope, UUID session, String key) {
        return UUID.nameUUIDFromBytes((tenant + "|" + scope + "|" + session + "|" + key).getBytes(StandardCharsets.UTF_8));
    }
    private Session session(TenantContext ctx, UUID id) {
        Session s = store.findSession(ctx.tenantId(), id).orElseThrow(() -> new DocumentStoreException(Kind.NOT_FOUND, "video session not found"));
        facility(ctx, s.facilityId());
        return s;
    }
    private static boolean recordingAllowed(Optional<Settings> s) { return s.map(Settings::recordingAllowed).orElse(false); }

    // ---- sessions -------------------------------------------------------------------------------------------------------------------------------------
    public Session create(TenantContext ctx, String idemKey, String facilityId, String patientId, String consultRef, String scheduledFor, boolean recordingRequested) {
        gate(ctx, CLINICAL);
        String k = key(idemKey);
        String fac = opt(facilityId, "facilityId", 64), pat = need(patientId, "patientId", 120), ref = opt(consultRef, "consultRef", 200);
        Instant when;
        try { when = t(scheduledFor) == null ? null : Instant.parse(scheduledFor.trim()); } catch (java.time.format.DateTimeParseException e) { throw new DocumentStoreException(Kind.INVALID, "scheduledFor must be an ISO-8601 instant"); }
        facility(ctx, fac);
        String hash = IdempotencyKeys.sha256("vsession|" + fac + "|" + pat + "|" + ref + "|" + when + "|" + recordingRequested);
        return tx.execute(ctx, () -> {
            var prior = store.findSessionByKey(ctx.tenantId(), k);
            if (prior.isPresent()) {
                if (prior.get().facilityId() != null && !ctx.canAccessFacility(prior.get().facilityId())) throw new DocumentStoreException(Kind.FACILITY_FORBIDDEN, "facility not permitted");   // D521 replay re-check
                if (!prior.get().requestHash().equals(hash)) throw new DocumentStoreException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return prior.get();
            }
            if (recordingRequested && !recordingAllowed(store.settings(ctx.tenantId()))) throw new DocumentStoreException(Kind.INVALID, "recording is not enabled for this tenant");
            Instant now = Instant.now();
            Session s = new Session(UUID.randomUUID(), fac, pat, ref, when, "SCHEDULED", recordingRequested, ctx.actorId(), null, null, 1, now, hash);
            store.insert(ctx.tenantId(), k, s);
            audit.record(ctx, fac, "CREATE_ENCOUNTER", s.id().toString(), "Video consultation session created");
            return s;
        });
    }

    public Session get(TenantContext ctx, UUID id) {
        gate(ctx, CLINICAL);
        return tx.execute(ctx, () -> session(ctx, id));
    }

    public Page<Session> list(TenantContext ctx, String patientId, String cursor, int limit) {
        gate(ctx, CLINICAL);
        var p = tx.execute(ctx, () -> store.listSessions(ctx.tenantId(), t(patientId), t(cursor), Math.max(1, Math.min(limit, 200))));
        return new Page<>(p.items().stream().filter(s -> ctx.canAccessFacility(s.facilityId())).toList(), p.nextCursor());
    }

    public List<Participant> roster(TenantContext ctx, UUID sessionId) {
        gate(ctx, CLINICAL);
        return tx.execute(ctx, () -> { session(ctx, sessionId); return store.participants(ctx.tenantId(), sessionId); });
    }

    public List<Consent> consents(TenantContext ctx, UUID sessionId) {
        gate(ctx, CLINICAL);
        return tx.execute(ctx, () -> { session(ctx, sessionId); return store.consents(ctx.tenantId(), sessionId); });
    }

    public Participant addParticipant(TenantContext ctx, UUID sessionId, String idemKey, String role, String displayName, String userRef) {
        gate(ctx, CLINICAL);
        String k = key(idemKey);
        String r = role == null ? null : role.trim().toUpperCase();
        if (r == null || !ROSTER_ROLES.contains(r)) throw new DocumentStoreException(Kind.INVALID, "role must be CLINICIAN, PATIENT, INTERPRETER or OBSERVER");
        String name = need(displayName, "displayName", 120), ref = opt(userRef, "userRef", 120);
        return tx.execute(ctx, () -> {
            Session s = session(ctx, sessionId);
            UUID id = derived(ctx.tenantId(), "participant", sessionId, k);
            var prior = store.findParticipant(ctx.tenantId(), id);
            if (prior.isPresent()) {
                Participant p = prior.get();
                if (s.facilityId() != null && !ctx.canAccessFacility(s.facilityId())) throw new DocumentStoreException(Kind.FACILITY_FORBIDDEN, "facility not permitted");   // D521 replay re-check
                if (!p.role().equals(r) || !p.displayName().equals(name) || !java.util.Objects.equals(p.userRef(), ref)) throw new DocumentStoreException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return p;
            }
            if (!Set.of("SCHEDULED", "ACTIVE").contains(s.status())) throw new State("session is " + s.status());
            Participant p = new Participant(id, sessionId, r, name, ref, null, null, ctx.actorId(), Instant.now());
            store.insert(ctx.tenantId(), p);
            audit.record(ctx, s.facilityId(), "CREATE_ENCOUNTER", sessionId.toString(), "Video consultation participant added (" + r + ")");
            return p;
        });
    }

    /** Consent is captured BEFORE the session may start; it is insert-only (a withdrawal is a new decision made by cancelling or ending the session). */
    public Consent captureConsent(TenantContext ctx, UUID sessionId, String idemKey, boolean video, boolean recording, String givenBy, String relationship, String statementVersion) {
        gate(ctx, CLINICAL);
        String k = key(idemKey);
        if (!video) throw new DocumentStoreException(Kind.INVALID, "consentToVideo must be true to record a consent (decline by cancelling the session)");
        String by = need(givenBy, "givenBy", 200), rel = need(relationship, "relationship", 60), ver = need(statementVersion, "statementVersion", 60);
        return tx.execute(ctx, () -> {
            Session s = session(ctx, sessionId);
            UUID id = derived(ctx.tenantId(), "consent", sessionId, k);
            var prior = store.findConsent(ctx.tenantId(), id);
            if (prior.isPresent()) {
                Consent c = prior.get();
                if (s.facilityId() != null && !ctx.canAccessFacility(s.facilityId())) throw new DocumentStoreException(Kind.FACILITY_FORBIDDEN, "facility not permitted");   // D521 replay re-check
                if (c.recording() != recording || !c.givenBy().equals(by) || !c.relationship().equals(rel) || !c.statementVersion().equals(ver)) throw new DocumentStoreException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return c;
            }
            if (!s.status().equals("SCHEDULED")) throw new State("consent can only be captured before the session starts");
            if (recording && !recordingAllowed(store.settings(ctx.tenantId()))) throw new DocumentStoreException(Kind.INVALID, "recording is not enabled for this tenant");
            Consent c = new Consent(id, sessionId, true, recording, by, rel, ver, ctx.actorId(), Instant.now());
            store.insert(ctx.tenantId(), c);
            audit.record(ctx, s.facilityId(), "CREATE_ENCOUNTER", sessionId.toString(), "Video consultation consent captured (statement " + ver + ", recording " + recording + ")");
            return c;
        });
    }

    public Session start(TenantContext ctx, UUID sessionId, Long ifMatch) {
        gate(ctx, CLINICAL);
        long v = version(ifMatch);
        return tx.execute(ctx, () -> {
            Session s = session(ctx, sessionId);
            if (s.version() != v) throw new DocumentStoreException(Kind.VERSION_CONFLICT, "version mismatch");
            if (!s.status().equals("SCHEDULED")) throw new State("session is " + s.status());
            if (store.consents(ctx.tenantId(), sessionId).stream().noneMatch(Consent::video)) throw new State("consent to video must be captured before the session starts");
            if (s.recordingRequested()) {
                if (!recordingAllowed(store.settings(ctx.tenantId()))) throw new State("recording is no longer enabled for this tenant");
                if (store.consents(ctx.tenantId(), sessionId).stream().noneMatch(Consent::recording)) throw new State("consent to recording must be captured before the session starts");
            }
            if (store.participants(ctx.tenantId(), sessionId).stream().noneMatch(p -> p.role().equals("CLINICIAN"))) throw new State("a clinician participant is required");
            Instant now = Instant.now();
            if (!store.updateSession(ctx.tenantId(), sessionId, v, "ACTIVE", now, null)) throw new DocumentStoreException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, s.facilityId(), "CREATE_ENCOUNTER", sessionId.toString(), "Video consultation started");
            return session(ctx, sessionId);
        });
    }

    public Session end(TenantContext ctx, UUID sessionId, Long ifMatch) {
        gate(ctx, CLINICAL);
        long v = version(ifMatch);
        return tx.execute(ctx, () -> {
            Session s = session(ctx, sessionId);
            if (s.version() != v) throw new DocumentStoreException(Kind.VERSION_CONFLICT, "version mismatch");
            if (!s.status().equals("ACTIVE")) throw new State("session is " + s.status());
            if (!store.updateSession(ctx.tenantId(), sessionId, v, "ENDED", s.startedAt(), Instant.now())) throw new DocumentStoreException(Kind.VERSION_CONFLICT, "version mismatch");
            store.purgeSignals(ctx.tenantId(), sessionId);   // SDP/ICE hold network addresses: not kept after the call
            audit.record(ctx, s.facilityId(), "CREATE_ENCOUNTER", sessionId.toString(), "Video consultation ended; signalling messages purged");
            return session(ctx, sessionId);
        });
    }

    public Session cancel(TenantContext ctx, UUID sessionId, Long ifMatch) {
        gate(ctx, CLINICAL);
        long v = version(ifMatch);
        return tx.execute(ctx, () -> {
            Session s = session(ctx, sessionId);
            if (s.version() != v) throw new DocumentStoreException(Kind.VERSION_CONFLICT, "version mismatch");
            if (!s.status().equals("SCHEDULED")) throw new State("session is " + s.status());
            if (!store.updateSession(ctx.tenantId(), sessionId, v, "CANCELLED", null, Instant.now())) throw new DocumentStoreException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, s.facilityId(), "CREATE_ENCOUNTER", sessionId.toString(), "Video consultation cancelled");
            return session(ctx, sessionId);
        });
    }

    // ---- join tokens ----------------------------------------------------------------------------------------------------------------------------------
    /** 256 random bits (SecureRandom), base64url (RFC 4648 s5). Only the SHA-256 is stored; the plaintext is returned once. Each call issues a NEW token, by design. */
    public IssuedToken issueToken(TenantContext ctx, UUID sessionId, UUID participantId) {
        gate(ctx, CLINICAL);
        return tx.execute(ctx, () -> {
            Session s = session(ctx, sessionId);
            Participant p = store.findParticipant(ctx.tenantId(), participantId).filter(x -> x.sessionId().equals(sessionId))
                    .orElseThrow(() -> new DocumentStoreException(Kind.NOT_FOUND, "participant not found"));
            if (!Set.of("SCHEDULED", "ACTIVE").contains(s.status())) throw new State("session is " + s.status());
            byte[] raw = new byte[32];
            RANDOM.nextBytes(raw);
            String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
            Instant expires = Instant.now().plus(tokenTtl);
            store.insertToken(ctx.tenantId(), UUID.randomUUID(), sessionId, p.id(), IdempotencyKeys.sha256(token), ctx.actorId(), expires);
            audit.record(ctx, s.facilityId(), "CREATE_ENCOUNTER", sessionId.toString(), "Video join token issued for participant " + p.id());
            return new IssuedToken(token, sessionId, p.id(), expires);
        });
    }

    /** Redeems a token exactly once. Unknown, used, expired or wrong-user tokens all answer the same 403. The session must be ACTIVE. */
    public Joined redeem(TenantContext ctx, String token) {
        gate(ctx, PARTICIPANT_ROLES);
        String tok = need(token, "token", 200);
        return tx.execute(ctx, () -> {
            Instant now = Instant.now();
            UUID[] ids = store.consumeToken(ctx.tenantId(), IdempotencyKeys.sha256(tok), now).orElseThrow(() -> new Forbidden("join token is invalid, expired or already used"));
            Participant p = store.findParticipant(ctx.tenantId(), ids[1]).orElseThrow(() -> new Forbidden("join token is invalid, expired or already used"));
            if (p.userRef() != null && !p.userRef().equals(ctx.actorId())) throw new Forbidden("join token is invalid, expired or already used");
            Session s = store.findSession(ctx.tenantId(), ids[0]).orElseThrow(() -> new Forbidden("join token is invalid, expired or already used"));
            if (!s.status().equals("ACTIVE")) throw new State("session is " + s.status());
            if (!store.markJoined(ctx.tenantId(), p.id(), ctx.actorId(), now)) throw new State("participant has already joined");
            audit.record(ctx, s.facilityId(), "CREATE_ENCOUNTER", s.id().toString(), "Video join token redeemed by participant " + p.id());
            return new Joined(s, store.findParticipant(ctx.tenantId(), p.id()).orElse(p), ice.serversFor(p.id().toString(), now));
        });
    }

    // ---- signalling relay -----------------------------------------------------------------------------------------------------------------------------
    private Participant me(TenantContext ctx, UUID sessionId) {
        return store.participants(ctx.tenantId(), sessionId).stream().filter(p -> ctx.actorId().equals(p.joinedActor())).findFirst()
                .orElseThrow(() -> new Forbidden("the caller has not joined this session"));
    }

    public Signal send(TenantContext ctx, UUID sessionId, UUID to, String kind, String payload) {
        gate(ctx, PARTICIPANT_ROLES);
        String k = kind == null ? null : kind.trim().toUpperCase();
        if (k == null || !SIGNAL_KINDS.contains(k)) throw new DocumentStoreException(Kind.INVALID, "kind must be OFFER, ANSWER, PRANSWER, ROLLBACK, CANDIDATE or BYE");
        if (to == null) throw new DocumentStoreException(Kind.INVALID, "toParticipantId is required");
        String body = payload == null ? "" : payload;
        if (body.length() > MAX_PAYLOAD) throw new DocumentStoreException(Kind.INVALID, "payload is too long");
        if (Set.of("OFFER", "ANSWER", "PRANSWER").contains(k) && !body.startsWith("v=0")) throw new DocumentStoreException(Kind.INVALID, "an SDP description must start with v=0 (RFC 8866)");
        if (k.equals("CANDIDATE") && !(body.isEmpty() || body.startsWith("candidate:") || body.startsWith("a=candidate:"))) throw new DocumentStoreException(Kind.INVALID, "a candidate must be a candidate-attribute (RFC 8839) or empty for end-of-candidates");
        return tx.execute(ctx, () -> {
            Session s = store.findSession(ctx.tenantId(), sessionId).orElseThrow(() -> new DocumentStoreException(Kind.NOT_FOUND, "video session not found"));
            Participant from = me(ctx, sessionId);
            if (!s.status().equals("ACTIVE")) throw new State("session is " + s.status());
            Participant target = store.findParticipant(ctx.tenantId(), to).filter(x -> x.sessionId().equals(sessionId)).orElseThrow(() -> new DocumentStoreException(Kind.INVALID, "toParticipantId is not on the roster"));
            if (target.id().equals(from.id())) throw new DocumentStoreException(Kind.INVALID, "a participant cannot signal itself");
            if (store.countSignals(ctx.tenantId(), sessionId) >= MAX_SIGNALS_PER_SESSION) throw new State("signalling limit reached for this session");
            Signal sig = new Signal(0, sessionId, from.id(), target.id(), k, body, Instant.now());
            long seq = store.insert(ctx.tenantId(), sig);
            return new Signal(seq, sessionId, from.id(), target.id(), k, body, sig.createdAt());
        });
    }

    /** Messages addressed to the caller's participant after {@code after}; polling, oldest first. */
    public List<Signal> receive(TenantContext ctx, UUID sessionId, long after, int limit) {
        gate(ctx, PARTICIPANT_ROLES);
        return tx.execute(ctx, () -> {
            store.findSession(ctx.tenantId(), sessionId).orElseThrow(() -> new DocumentStoreException(Kind.NOT_FOUND, "video session not found"));
            Participant me = me(ctx, sessionId);
            return store.signalsFor(ctx.tenantId(), sessionId, me.id(), Math.max(0, after), Math.max(1, Math.min(limit, 200)));
        });
    }

    // ---- tenant setting -------------------------------------------------------------------------------------------------------------------------------
    public Settings settings(TenantContext ctx) {
        gate(ctx, ADMIN);
        return tx.execute(ctx, () -> store.settings(ctx.tenantId()).orElse(new Settings(false, "-", Instant.EPOCH, 0)));
    }

    public Settings saveSettings(TenantContext ctx, Long ifMatch, Boolean recordingAllowed) {
        gate(ctx, ADMIN);
        long v = version(ifMatch);
        if (recordingAllowed == null) throw new DocumentStoreException(Kind.INVALID, "recordingAllowed is required");
        return tx.execute(ctx, () -> {
            Instant now = Instant.now();
            if (!store.saveSettings(ctx.tenantId(), v, recordingAllowed, ctx.actorId(), now)) throw new DocumentStoreException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", ctx.tenantId(), "Video consultation recording setting set to " + recordingAllowed);
            return store.settings(ctx.tenantId()).orElseThrow();
        });
    }
}
