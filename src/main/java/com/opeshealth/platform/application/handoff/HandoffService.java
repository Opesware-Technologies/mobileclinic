package com.opeshealth.platform.application.handoff;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.handoff.HandoffRepository.Link;
import com.opeshealth.platform.application.handoff.HandoffRepository.Pairing;
import com.opeshealth.platform.application.handoff.HandoffRepository.Transfer;
import com.opeshealth.platform.application.ratelimit.RateLimiter;
import com.opeshealth.platform.domain.TenantContext;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * "Continue on another device" (flag api.mobile_practitioner, checked by the controller). Pairing NEVER signs anyone in: the PC and the phone must already be
 * signed in as the SAME user of the SAME tenant (actor and tenant from the verified token, never from the request). Pattern: WhatsApp Web QR / typed code
 * plus number matching (RFC 8628 user code; Microsoft-style 2-digit match number shown on the PC, chosen on the phone).
 * <ul>
 * <li>PC: {@link #createPairing} returns an 8-character Crockford base32 code (expires after {@code codeTtl}, default 120 s) and the match number; only their
 * SHA-256 hashes are stored. 5 pairings per 10 minutes per user (configurable).</li>
 * <li>Phone: {@link #claim} with the code (single use; 10 claims per minute per IP). A claim by another user, or a wrong code, counts as a failed claim against
 * the pairings involved; the third failure burns the pairing.</li>
 * <li>Phone: {@link #approve} with the number the PC shows. A wrong number burns the pairing. Success creates a device link valid up to {@code linkTtl}
 * (default 12 h). {@link #deny} refuses it.</li>
 * <li>Transfers move "where I am" (resource type, id, version, form step) across a link; they expire after {@code transferTtl} (default 5 min), are accepted
 * once, and the resource's facility is re-checked on acceptance.</li>
 * </ul>
 * Every step is audited (see {@link HandoffAudit}) and nothing secret (code, number, IP) is written into audit details or outbox payloads.
 */
public class HandoffService implements DeviceLinkLookup {
    public static final Set<String> ROLES = Set.of("admin", "clinician", "triage_nurse", "pharmacist", "lab_technician", "radiographer");
    public static final Set<String> RESOURCE_TYPES = Set.of("encounter", "treatment", "progress_note");
    public static final Set<String> TARGETS = Set.of("pc", "phone");
    public static final int MAX_FAILED_CLAIMS = 3;
    static final String CROCKFORD = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    static final Pattern CODE = Pattern.compile("^[0-9A-HJKMNP-TV-Z]{8}$");
    static final Pattern STEP = Pattern.compile("^[a-z0-9_-]{1,60}$");
    static final Pattern RESOURCE_ID = Pattern.compile("^[A-Za-z0-9._:-]{1,120}$");
    static final Pattern UUID_RE = Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    public record Settings(Duration codeTtl, Duration linkTtl, Duration transferTtl) {
        public static Settings defaults() { return new Settings(Duration.ofSeconds(120), Duration.ofHours(12), Duration.ofMinutes(5)); }
    }
    public record PcInfo(String userAgent, String ip, String sessionId) {}
    public record Created(Pairing pairing, String code, int matchNumber, String qrPayload) {}
    public record Claimed(Pairing pairing, List<Integer> choices) {}
    public record TransferInput(String linkId, String target, String resourceType, String resourceId, Long resourceVersion, String step) {}

    /** Outbox port (ids only). */
    public interface Events { void publish(TenantContext ctx, String facilityId, String aggregateType, String aggregateId, String eventType, String payloadJson); }

    private final TenantScopedTransactions tx;
    private final HandoffRepository repo;
    private final HandoffResources resources;
    private final Events events;
    private final IdempotencyKeys idempotency;
    private final AuditRecorder audit;
    private final Clock clock;
    private final Settings settings;
    private final RateLimiter pairLimiter;
    private final RateLimiter claimLimiter;
    private final SecureRandom random = new SecureRandom();

    public HandoffService(TenantScopedTransactions tx, HandoffRepository repo, HandoffResources resources, Events events, IdempotencyKeys idempotency, AuditRecorder audit,
                          Clock clock, Settings settings, RateLimiter pairLimiter, RateLimiter claimLimiter) {
        this.tx = tx; this.repo = repo; this.resources = resources == null ? HandoffResources.NONE : resources; this.events = events; this.idempotency = idempotency;
        this.audit = audit == null ? AuditRecorder.NONE : audit; this.clock = clock; this.settings = settings; this.pairLimiter = pairLimiter; this.claimLimiter = claimLimiter;
    }

    public void authorize(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }

    // ---- pairing ----------------------------------------------------------------------------------------------------------------
    public Created createPairing(TenantContext ctx, PcInfo pc) {
        authorize(ctx);
        pairLimiter.acquireOrThrow(IdempotencyKeys.sha256("pair|" + ctx.tenantId() + "|" + ctx.actorId()));
        UserAgents.Parsed ua = UserAgents.parse(pc == null ? null : pc.userAgent());
        String ip = pc == null ? null : clip(pc.ip(), 64);
        String sid = pc == null ? null : clip(pc.sessionId(), 128);
        return tx.execute(ctx, () -> {
            Instant now = now();
            String id = UUID.randomUUID().toString();
            String code;
            int attempts = 0;
            do {
                code = newCode();
                if (++attempts > 5) throw new Failure(Kind.STATE_CONFLICT, "could not allocate a pairing code; try again");
            } while (repo.findPairingsByCode(ctx.tenantId(), codeHash(ctx.tenantId(), code)).stream().anyMatch(p -> open(p, now)));
            int number = 10 + random.nextInt(90);
            Pairing p = new Pairing(id, ctx.actorId(), singleFacility(ctx), codeHash(ctx.tenantId(), code), matchHash(id, number), "pending", 0, ua.browser(), ua.os(), ip, sid,
                    null, now, now.plus(settings.codeTtl()), null, null, null, 1);
            repo.insertPairing(ctx.tenantId(), p);
            events.publish(ctx, p.facilityId(), "handoff_pairing", id, "platform.handoff.pairing_requested", "{\"pairingId\":\"" + id + "\"}");
            audit.record(ctx, p.facilityId(), HandoffAudit.PAIR_REQUEST.action(), "handoff-pairing:" + id, HandoffAudit.PAIR_REQUEST.details("pairing requested from " + ua.label()));
            return new Created(p, code, number, "medicabria://pair?p=" + id + "&c=" + code);
        });
    }

    /** The PC polls its pairing. Bound to the actor and, when both are known, to the browser session that created it. */
    public Pairing pairing(TenantContext ctx, String id, String sessionId) {
        authorize(ctx);
        return tx.execute(ctx, () -> ownPairing(ctx, id, sessionId));
    }

    public Claimed claim(TenantContext ctx, String rawCode, String phoneLabel, String ip) {
        authorize(ctx);
        claimLimiter.acquireOrThrow(IdempotencyKeys.sha256("claim|" + (ip == null ? "unknown" : ip)));
        String code = normalize(rawCode);
        if (code == null) throw new Failure(Kind.INVALID, "code must be 8 characters (Crockford base32)");
        String label = phoneLabel == null || phoneLabel.isBlank() ? "Phone" : clip(phoneLabel.strip(), 80);
        record Outcome(Claimed ok, Failure fail) {}
        Outcome o = tx.execute(ctx, () -> {
            Instant now = now();
            List<Pairing> hits = repo.findPairingsByCode(ctx.tenantId(), codeHash(ctx.tenantId(), code));
            Pairing mine = hits.stream().filter(p -> p.actorId().equals(ctx.actorId())).filter(p -> open(p, now)).findFirst().orElse(null);
            if (mine != null && ctx.canAccessFacility(mine.facilityId())) {
                Pairing c = mine.with("claimed", mine.failedClaims(), label, now.plus(settings.codeTtl()), now, null, null);
                if (!repo.updatePairing(ctx.tenantId(), c, mine.version())) return new Outcome(null, new Failure(Kind.STATE_CONFLICT, "pairing changed concurrently"));
                audit.record(ctx, c.facilityId(), HandoffAudit.PAIR_CLAIM.action(), "handoff-pairing:" + c.id(), HandoffAudit.PAIR_CLAIM.details("pairing code claimed by a phone"));
                return new Outcome(new Claimed(c, choices(c)), null);
            }
            // a failed claim: count it against every open pairing the code matched (another user's) AND the caller's own open pairings (guessing)
            List<Pairing> counted = new ArrayList<>();
            for (Pairing p : hits) if (open(p, now)) counted.add(p);
            for (Pairing p : repo.openPairingsOf(ctx.tenantId(), ctx.actorId(), now)) if (counted.stream().noneMatch(x -> x.id().equals(p.id()))) counted.add(p);
            for (Pairing p : counted) {
                int f = p.failedClaims() + 1;
                repo.updatePairing(ctx.tenantId(), p.with(f >= MAX_FAILED_CLAIMS ? "burned" : p.status(), f, p.phoneLabel(), p.expiresAt(), p.claimedAt(),
                        f >= MAX_FAILED_CLAIMS ? now : p.decidedAt(), null), p.version());
            }
            boolean ownUsed = hits.stream().anyMatch(p -> p.actorId().equals(ctx.actorId()));
            audit.record(ctx, null, HandoffAudit.PAIR_CLAIM.action(), "handoff-pairing:" + (hits.size() == 1 ? hits.get(0).id() : "unknown"),
                    HandoffAudit.PAIR_CLAIM.details("pairing claim refused"));
            return new Outcome(null, ownUsed ? new Failure(Kind.STATE_CONFLICT, "this pairing code has expired or was already used; start pairing again on the PC")
                    : new Failure(Kind.NOT_FOUND, "pairing code not recognised"));
        });
        if (o.fail() != null) throw o.fail();
        return o.ok();
    }

    public Link approve(TenantContext ctx, String id, Integer number) {
        authorize(ctx);
        if (number == null || number < 10 || number > 99) throw new Failure(Kind.INVALID, "number must be the 2-digit number shown on the PC");
        record Outcome(Link ok, Failure fail) {}
        Outcome o = tx.execute(ctx, () -> {
            Instant now = now();
            Pairing p = ownPairing(ctx, id, null);
            if (!"claimed".equals(p.status()) || !p.expiresAt().isAfter(now)) return new Outcome(null, new Failure(Kind.STATE_CONFLICT, "pairing is not waiting for approval"));
            if (!p.matchHash().equals(matchHash(p.id(), number))) {
                repo.updatePairing(ctx.tenantId(), p.with("burned", p.failedClaims(), p.phoneLabel(), p.expiresAt(), p.claimedAt(), now, null), p.version());
                audit.record(ctx, p.facilityId(), HandoffAudit.PAIR_APPROVE.action(), "handoff-pairing:" + p.id(), HandoffAudit.PAIR_APPROVE.details("wrong number chosen; pairing cancelled"));
                return new Outcome(null, new Failure(Kind.UNPROCESSABLE, "the number did not match; pairing cancelled. Start again on the PC."));
            }
            String linkId = UUID.randomUUID().toString();
            Link l = new Link(linkId, ctx.actorId(), p.id(), p.facilityId(), p.pcBrowser(), p.pcOs(), p.pcIp(), p.pcSessionId(), p.phoneLabel(), now, now.plus(settings.linkTtl()),
                    null, null, 1);
            repo.insertLink(ctx.tenantId(), l);
            if (!repo.updatePairing(ctx.tenantId(), p.with("approved", p.failedClaims(), p.phoneLabel(), p.expiresAt(), p.claimedAt(), now, linkId), p.version()))
                throw new Failure(Kind.STATE_CONFLICT, "pairing changed concurrently");
            events.publish(ctx, l.facilityId(), "device_link", linkId, "platform.handoff.device_linked", "{\"linkId\":\"" + linkId + "\",\"pairingId\":\"" + p.id() + "\"}");
            audit.record(ctx, p.facilityId(), HandoffAudit.PAIR_APPROVE.action(), "device-link:" + linkId, HandoffAudit.PAIR_APPROVE.details("phone linked to " + pcLabel(l)));
            return new Outcome(l, null);
        });
        if (o.fail() != null) throw o.fail();
        return o.ok();
    }

    public Pairing deny(TenantContext ctx, String id) {
        authorize(ctx);
        return tx.execute(ctx, () -> {
            Instant now = now();
            Pairing p = ownPairing(ctx, id, null);
            if (!"pending".equals(p.status()) && !"claimed".equals(p.status())) throw new Failure(Kind.STATE_CONFLICT, "pairing already decided");
            Pairing d = p.with("denied", p.failedClaims(), p.phoneLabel(), p.expiresAt(), p.claimedAt(), now, null);
            if (!repo.updatePairing(ctx.tenantId(), d, p.version())) throw new Failure(Kind.STATE_CONFLICT, "pairing changed concurrently");
            audit.record(ctx, p.facilityId(), HandoffAudit.PAIR_DENY.action(), "handoff-pairing:" + p.id(), HandoffAudit.PAIR_DENY.details("pairing denied on the phone"));
            return d;
        });
    }

    // ---- links ------------------------------------------------------------------------------------------------------------------
    public List<Link> links(TenantContext ctx) {
        authorize(ctx);
        return tx.execute(ctx, () -> repo.activeLinks(ctx.tenantId(), ctx.actorId(), now(), 50));
    }

    public Link revoke(TenantContext ctx, String id) {
        authorize(ctx);
        return tx.execute(ctx, () -> {
            Link l = ownLink(ctx, id);
            if (l.revokedAt() != null) return l;   // idempotent
            Instant now = now();
            repo.revokeLink(ctx.tenantId(), ctx.actorId(), l.id(), now, "user");
            events.publish(ctx, l.facilityId(), "device_link", l.id(), "platform.handoff.device_link_revoked", "{\"linkId\":\"" + l.id() + "\"}");
            audit.record(ctx, l.facilityId(), HandoffAudit.LINK_REVOKE.action(), "device-link:" + l.id(), HandoffAudit.LINK_REVOKE.details("linked device signed out"));
            return new Link(l.id(), l.actorId(), l.pairingId(), l.facilityId(), l.pcBrowser(), l.pcOs(), l.pcIp(), l.pcSessionId(), l.phoneLabel(), l.createdAt(), l.expiresAt(),
                    now, "user", l.version() + 1);
        });
    }

    /** Sign-out on any device: every link of the caller ends. */
    public int revokeAll(TenantContext ctx) {
        authorize(ctx);
        return tx.execute(ctx, () -> {
            int n = repo.revokeAllLinks(ctx.tenantId(), ctx.actorId(), now(), "sign_out");
            if (n > 0) audit.record(ctx, null, HandoffAudit.LINK_REVOKE.action(), "device-link:all", HandoffAudit.LINK_REVOKE.details(n + " linked device(s) signed out"));
            return n;
        });
    }

    @Override
    public Optional<LinkLabels> activeLink(TenantContext ctx, String linkId) {
        if (linkId == null || !UUID_RE.matcher(linkId).matches()) return Optional.empty();
        return tx.execute(ctx, () -> repo.findLink(ctx.tenantId(), linkId.toLowerCase())
                .filter(l -> l.actorId().equals(ctx.actorId()) && l.activeAt(now()))
                .map(l -> new LinkLabels(l.id(), pcLabel(l), l.phoneLabel())));
    }

    // ---- transfers --------------------------------------------------------------------------------------------------------------
    public Transfer send(TenantContext ctx, TransferInput in, String idempotencyKey) {
        authorize(ctx);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        if (in == null) throw new Failure(Kind.INVALID, "body is required");
        if (in.target() == null || !TARGETS.contains(in.target())) throw new Failure(Kind.INVALID, "target must be pc or phone");
        if (in.resourceType() == null || !RESOURCE_TYPES.contains(in.resourceType())) throw new Failure(Kind.INVALID, "resource.type must be encounter, treatment or progress_note");
        if (in.resourceId() == null || !RESOURCE_ID.matcher(in.resourceId()).matches()) throw new Failure(Kind.INVALID, "resource.id is required");
        if (in.resourceVersion() == null || in.resourceVersion() < 0) throw new Failure(Kind.INVALID, "resource.version is required");
        if (in.step() != null && !STEP.matcher(in.step()).matches()) throw new Failure(Kind.INVALID, "step must match ^[a-z0-9_-]{1,60}$");
        if (in.linkId() == null || !UUID_RE.matcher(in.linkId()).matches()) throw new Failure(Kind.NOT_FOUND, "device link not found");
        String hash = IdempotencyKeys.sha256("handoff-transfer|" + in);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Transfer replay = ownTransfer(ctx, prior.get().resultId());
                if (!ctx.canAccessFacility(replay.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");   // D521
                return replay;
            }
            Instant now = now();
            Link l = ownLink(ctx, in.linkId());
            if (!l.activeAt(now)) throw new Failure(Kind.STATE_CONFLICT, "device link is no longer active");
            String facility = accessibleResource(ctx, in.resourceType(), in.resourceId());
            Transfer t = new Transfer(UUID.randomUUID().toString(), ctx.actorId(), l.id(), in.target(), in.resourceType(), in.resourceId(), in.resourceVersion(), in.step(), facility,
                    now, now.plus(settings.transferTtl()), null, 1);
            repo.insertTransfer(ctx.tenantId(), t);
            events.publish(ctx, facility, "handoff_transfer", t.id(), "platform.handoff.transfer_sent", "{\"transferId\":\"" + t.id() + "\",\"linkId\":\"" + l.id() + "\"}");
            audit.record(ctx, facility, HandoffAudit.TRANSFER_SEND.action(), "handoff-transfer:" + t.id(),
                    HandoffAudit.TRANSFER_SEND.details(in.resourceType() + " " + in.resourceId() + " sent to " + in.target()));
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, t.id());
            return t;
        });
    }

    public List<Transfer> pending(TenantContext ctx, String target, String sessionId) {
        authorize(ctx);
        if (target == null || !TARGETS.contains(target)) throw new Failure(Kind.INVALID, "target must be pc or phone");
        return tx.execute(ctx, () -> repo.pendingTransfers(ctx.tenantId(), ctx.actorId(), target, "pc".equals(target) ? clip(sessionId, 128) : null, now(), 20));
    }

    /** Accepted once, before it expires, over a still-active link; the resource's facility is checked AGAIN (access may have changed since it was sent). */
    public Transfer accept(TenantContext ctx, String id) {
        authorize(ctx);
        return tx.execute(ctx, () -> {
            Instant now = now();
            Transfer t = ownTransfer(ctx, id);
            if (t.acceptedAt() != null) throw new Failure(Kind.STATE_CONFLICT, "transfer already accepted");
            if (!t.expiresAt().isAfter(now)) throw new Failure(Kind.STATE_CONFLICT, "transfer expired");
            Link l = ownLink(ctx, t.linkId());
            if (!l.activeAt(now)) throw new Failure(Kind.STATE_CONFLICT, "device link is no longer active");
            String facility = accessibleResource(ctx, t.resourceType(), t.resourceId());
            if (!repo.acceptTransfer(ctx.tenantId(), t.id(), now)) throw new Failure(Kind.STATE_CONFLICT, "transfer already accepted");
            audit.record(ctx, facility, HandoffAudit.TRANSFER_ACCEPT.action(), "handoff-transfer:" + t.id(),
                    HandoffAudit.TRANSFER_ACCEPT.details(t.resourceType() + " " + t.resourceId() + " opened on " + t.target()));
            return new Transfer(t.id(), t.actorId(), t.linkId(), t.target(), t.resourceType(), t.resourceId(), t.resourceVersion(), t.step(), facility, t.createdAt(), t.expiresAt(),
                    now, t.version() + 1);
        });
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------------------
    public static String pcLabel(Link l) { return new UserAgents.Parsed(nz(l.pcBrowser(), "Browser"), nz(l.pcOs(), "Unknown OS")).label(); }

    /** "expired" is derived: a pending or claimed pairing past its expiry. */
    public String statusAt(Pairing p) {
        return ("pending".equals(p.status()) || "claimed".equals(p.status())) && !p.expiresAt().isAfter(now()) ? "expired" : p.status();
    }

    private String accessibleResource(TenantContext ctx, String type, String id) {
        HandoffResources.Resolved r = resources.resolve(ctx, type, id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "resource not found"));
        if (r.ownerActor() != null && !r.ownerActor().equals(ctx.actorId())) throw new Failure(Kind.NOT_FOUND, "resource not found");
        if (!ctx.canAccessFacility(r.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return r.facilityId();
    }

    private Pairing ownPairing(TenantContext ctx, String id, String sessionId) {
        if (id == null || !UUID_RE.matcher(id).matches()) throw new Failure(Kind.NOT_FOUND, "pairing not found");
        Pairing p = repo.findPairing(ctx.tenantId(), id.toLowerCase()).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "pairing not found"));
        if (!p.actorId().equals(ctx.actorId())) throw new Failure(Kind.NOT_FOUND, "pairing not found");
        if (sessionId != null && p.pcSessionId() != null && !p.pcSessionId().equals(sessionId)) throw new Failure(Kind.NOT_FOUND, "pairing not found");
        if (!ctx.canAccessFacility(p.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return p;
    }

    private Link ownLink(TenantContext ctx, String id) {
        if (id == null || !UUID_RE.matcher(id).matches()) throw new Failure(Kind.NOT_FOUND, "device link not found");
        Link l = repo.findLink(ctx.tenantId(), id.toLowerCase()).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "device link not found"));
        if (!l.actorId().equals(ctx.actorId())) throw new Failure(Kind.NOT_FOUND, "device link not found");
        return l;
    }

    private Transfer ownTransfer(TenantContext ctx, String id) {
        if (id == null || !UUID_RE.matcher(id).matches()) throw new Failure(Kind.NOT_FOUND, "transfer not found");
        Transfer t = repo.findTransfer(ctx.tenantId(), id.toLowerCase()).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "transfer not found"));
        if (!t.actorId().equals(ctx.actorId())) throw new Failure(Kind.NOT_FOUND, "transfer not found");
        return t;
    }

    private static boolean open(Pairing p, Instant now) { return "pending".equals(p.status()) && p.expiresAt().isAfter(now); }

    private List<Integer> choices(Pairing p) {
        int right = -1;
        for (int n = 10; n <= 99; n++) if (p.matchHash().equals(matchHash(p.id(), n))) { right = n; break; }
        List<Integer> out = new ArrayList<>(List.of(right));
        while (out.size() < 3) { int c = 10 + random.nextInt(90); if (!out.contains(c)) out.add(c); }
        Collections.shuffle(out, random);
        return out;
    }

    String newCode() {
        StringBuilder b = new StringBuilder(8);
        for (int i = 0; i < 8; i++) b.append(CROCKFORD.charAt(random.nextInt(32)));
        return b.toString();
    }

    /** Crockford decoding rules: case-insensitive, hyphens/spaces ignored, O->0, I/L->1. Null when not a valid 8-character code. */
    public static String normalize(String raw) {
        if (raw == null || raw.length() > 32) return null;
        String c = raw.toUpperCase().replaceAll("[\\s-]", "").replace('O', '0').replace('I', '1').replace('L', '1');
        return CODE.matcher(c).matches() ? c : null;
    }

    static String codeHash(String tenantId, String code) { return IdempotencyKeys.sha256("handoff-code|" + tenantId + "|" + code); }
    static String matchHash(String pairingId, int number) { return IdempotencyKeys.sha256("handoff-match|" + pairingId + "|" + number); }

    private static String singleFacility(TenantContext ctx) {
        var f = ctx.allowedFacilityIds();
        return f.size() == 1 && !f.contains(TenantContext.ALL_FACILITIES) ? f.iterator().next() : null;
    }

    private static String clip(String v, int max) { return v == null ? null : v.length() > max ? v.substring(0, max) : v; }
    private static String nz(String v, String d) { return v == null || v.isBlank() ? d : v; }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
}
