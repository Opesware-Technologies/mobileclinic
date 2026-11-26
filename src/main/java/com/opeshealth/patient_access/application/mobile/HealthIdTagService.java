package com.opeshealth.patient_access.application.mobile;

import com.opeshealth.patient_access.application.PatientRepository;
import com.opeshealth.patient_access.application.PatientService;
import com.opeshealth.patient_access.application.network.DisabledHealthNetworkAdapter;
import com.opeshealth.patient_access.application.network.HealthNetworkPort;
import com.opeshealth.patient_access.domain.Patient;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.application.ratelimit.RateLimiter;
import com.opeshealth.platform.domain.TenantContext;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * NFC patient health ID tags (OPES Health Network patient ID). Flag api.mobile_practitioner (checked by the controller); also needs the deployment key
 * {@code OPES_NFC_TAG_KEY} (otherwise every call answers 404 "not configured"). Roles (placeholders, D37): issue / revoke / list admin|clinician|triage_nurse;
 * resolve = the banner read roles. The role check always runs first. Every resolve (accepted, rejected or delegated to the network) is audited NFC_RESOLVE
 * with ids only (never the token) and rate limited per user. A tag of another facility, an expired tag and a bad signature all answer 404 alike.
 */
public class HealthIdTagService {
    public static final Set<String> ISSUE_ROLES = PatientBannerService.ISSUE_ROLES;
    public static final Set<String> RESOLVE_ROLES = PatientBannerService.READ_ROLES;
    public static final Set<String> REVOKE_REASONS = Set.of("lost", "damaged", "other");

    public record TagView(String id, String patientId, String facilityId, String keyId, String issuedBy, Instant issuedAt, Instant expiresAt, boolean active,
                          Instant revokedAt, String revokedBy, String revokeReason, long version) {}
    /** What the app writes: ONE NDEF record, either the URI or the external type {@value HealthIdTagCodec#EXTERNAL_TYPE} with the token as payload. */
    public record NdefPayload(String uri, String externalType, String token) {}
    public record IssuedTag(TagView tag, NdefPayload ndef) {}
    /** outcome: local (banner set), network (network set), network_not_configured (valid tag, unknown here, no network configured). */
    public record Resolution(String outcome, TagView tag, PatientBannerService.Banner banner, HealthNetworkPort.NetworkPatientSummary network) {}
    public record TagPage(List<TagView> items, String nextCursor) {}

    private final TenantScopedTransactions tx;
    private final PatientRepository patients;
    private final HealthIdTagRepository tags;
    private final PatientBannerService banners;
    private final HealthIdTagCodec codec;
    private final IdempotencyKeys idempotency;
    private final AuditRecorder audit;
    private final PatientService.Events events;
    private final Clock clock;
    private HealthNetworkPort network = new DisabledHealthNetworkAdapter();
    private RateLimiter resolveLimiter;
    private Duration ttl;
    private String uriBase;

    public HealthIdTagService(TenantScopedTransactions tx, PatientRepository patients, HealthIdTagRepository tags, PatientBannerService banners, HealthIdTagCodec codec,
                              IdempotencyKeys idempotency, AuditRecorder audit, PatientService.Events events, Clock clock) {
        this.tx = tx; this.patients = patients; this.tags = tags; this.banners = banners; this.codec = codec; this.idempotency = idempotency;
        this.audit = audit == null ? AuditRecorder.NONE : audit; this.events = events; this.clock = clock;
    }

    public HealthIdTagService withNetwork(HealthNetworkPort n) { this.network = n == null ? new DisabledHealthNetworkAdapter() : n; return this; }
    public HealthIdTagService withResolveLimiter(RateLimiter l) { this.resolveLimiter = l; return this; }
    /** Lifetime of a new tag (null or zero = no expiry). */
    public HealthIdTagService withTtl(Duration d) { this.ttl = d == null || d.isZero() || d.isNegative() ? null : d; return this; }
    /** Base of the NDEF URI, e.g. https://id.example.org (the token is appended as /h/&lt;token&gt;); null = external record only. */
    public HealthIdTagService withUriBase(String base) {
        String b = base == null ? "" : base.trim();
        if (!b.isEmpty() && !b.startsWith("https://")) throw new IllegalArgumentException("opes.nfc.uri-base must be https");
        this.uriBase = b.isEmpty() ? null : (b.endsWith("/") ? b.substring(0, b.length() - 1) : b);
        return this;
    }

    public void authorizeIssue(TenantContext ctx) { requireRole(ctx, ISSUE_ROLES); }
    public void authorizeResolve(TenantContext ctx) { requireRole(ctx, RESOLVE_ROLES); }

    private void requireConfigured() {
        if (!codec.configured()) throw new Failure(Kind.NOT_FOUND, "NFC health ID tags are not configured on this server");
    }

    // ---- issue -----------------------------------------------------------------------------------------------------------------
    /** New tag for the patient; revokes the patient's previous active tag (reason replaced). Idempotency-Key required. */
    public IssuedTag issue(TenantContext ctx, String patientId, String idempotencyKey) {
        requireRole(ctx, ISSUE_ROLES);
        requireConfigured();
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new Failure(Kind.INVALID, "Idempotency-Key header is required");
        String hash = IdempotencyKeys.sha256("health-id-tag|" + patientId);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                var t = tags.find(ctx.tenantId(), prior.get().resultId()).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                if (!ctx.canAccessFacility(t.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                if (!t.active() || !codec.knows(t.keyId())) throw new Failure(Kind.STATE_CONFLICT, "this tag was revoked or its key retired: issue a new one");
                return issued(t);
            }
            Patient p = load(ctx, patientId);
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            int revoked = tags.revokeActive(ctx.tenantId(), p.id(), ctx.actorId(), now);
            var t = new HealthIdTagRepository.Tag(UUID.randomUUID().toString(), HealthIdTagCodec.newHealthIdRef(), codec.activeKeyId(), p.id(), p.facilityId(), ctx.actorId(), now,
                    ttl == null ? null : now.plus(ttl), null, null, null, 1);
            tags.insert(ctx.tenantId(), t);
            events.publish(ctx, p.facilityId(), p.id(), "patient_access.health_id_tag.issued", "{\"patientId\":\"" + p.id() + "\",\"tagId\":\"" + t.id() + "\",\"revokedPrevious\":" + (revoked > 0) + "}");
            audit.record(ctx, p.facilityId(), "ISSUE_HEALTH_ID_TAG", p.id(), "NFC health ID tag " + t.id() + " issued" + (revoked > 0 ? " (previous tag revoked)" : ""));
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, t.id());
            return issued(t);
        });
    }

    private IssuedTag issued(HealthIdTagRepository.Tag t) {
        String token = codec.token(t.healthIdRef(), t.keyId());
        return new IssuedTag(view(t), new NdefPayload(uriBase == null ? null : uriBase + "/h/" + token, HealthIdTagCodec.EXTERNAL_TYPE, token));
    }

    // ---- resolve ---------------------------------------------------------------------------------------------------------------
    /**
     * Verifies the scanned payload (HMAC, constant time), then: local tag -> banner; revoked -> 409; expired / other facility -> 404; valid signature but
     * not a tag of this tenant -> the OPES Health Network (purpose of use required, default treatment) or network_not_configured.
     */
    public Resolution resolve(TenantContext ctx, String scanned, String purposeOfUse) {
        requireRole(ctx, RESOLVE_ROLES);
        if (resolveLimiter != null) resolveLimiter.acquireOrThrow(ctx.tenantId() + "|" + ctx.actorId());   // after the role check, before validation (probes count)
        requireConfigured();
        String purpose = purposeOfUse == null || purposeOfUse.isBlank() ? "treatment" : purposeOfUse;
        if (!HealthNetworkPort.PURPOSES.contains(purpose)) throw new Failure(Kind.INVALID, "purposeOfUse must be treatment or emergency");
        var verified = HealthIdTagCodec.extractToken(scanned).flatMap(codec::verify);
        if (verified.isEmpty()) {
            audit.record(ctx, null, "NFC_RESOLVE", "rejected", "NFC tag rejected (malformed, unknown key or bad signature)");
            throw new Failure(Kind.NOT_FOUND, "health ID tag not found");
        }
        String ref = verified.get()[0];
        Instant now = Instant.now(clock);
        var local = tx.execute(ctx, () -> tags.findByRef(ctx.tenantId(), ref));
        if (local.isPresent()) {
            var t = local.get();
            if (!ctx.canAccessFacility(t.facilityId()) || t.expired(now)) {
                audit.record(ctx, null, "NFC_RESOLVE", t.id(), "NFC tag refused (expired or other facility)");
                throw new Failure(Kind.NOT_FOUND, "health ID tag not found");
            }
            if (!t.active()) {
                audit.record(ctx, t.facilityId(), "NFC_RESOLVE", t.id(), "NFC tag refused: revoked (" + t.revokeReason() + ")");
                throw new Failure(Kind.STATE_CONFLICT, "health ID tag revoked: the card was reported lost or replaced");
            }
            var b = banners.banner(ctx, t.patientId());
            audit.record(ctx, t.facilityId(), "NFC_RESOLVE", t.patientId(), "NFC tag " + t.id() + " resolved locally (purpose " + purpose + ")");
            return new Resolution("local", view(t), b, null);
        }
        if (!network.configured()) {
            audit.record(ctx, null, "NFC_RESOLVE", "network", "NFC tag valid but not registered here; OPES Health Network not configured");
            return new Resolution("network_not_configured", null, null, null);
        }
        String facility = ctx.allowedFacilityIds().size() == 1 ? ctx.allowedFacilityIds().iterator().next() : null;
        var summary = network.resolveHealthId(ref, new HealthNetworkPort.NetworkRequest(ctx.tenantId(), "*".equals(facility) ? null : facility, ctx.actorId(), purpose));
        // the network answer is shown, never stored (import is an explicit clinician action, not built yet)
        audit.record(ctx, null, "NFC_RESOLVE", summary.map(HealthNetworkPort.NetworkPatientSummary::networkPatientId).orElse("network"),
                "NFC tag looked up on the OPES Health Network (purpose " + purpose + "): " + (summary.isPresent() ? "found" : "not found"));
        return summary.map(s -> new Resolution("network", null, null, s)).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "health ID tag not found"));
    }

    // ---- revoke ----------------------------------------------------------------------------------------------------------------
    public TagView revoke(TenantContext ctx, String tagId, String ifMatch, String reason) {
        requireRole(ctx, ISSUE_ROLES);
        if (ifMatch == null || ifMatch.isBlank()) throw new Failure(Kind.INVALID, "If-Match header (tag version) is required");
        long v;
        try { v = Long.parseLong(ifMatch.replace("W/", "").replace("\"", "").trim()); } catch (NumberFormatException e) { throw new Failure(Kind.INVALID, "invalid If-Match"); }
        String r = reason == null || reason.isBlank() ? "lost" : reason;
        if (!REVOKE_REASONS.contains(r)) throw new Failure(Kind.INVALID, "reason must be one of lost, damaged, other");
        return tx.execute(ctx, () -> {
            var t = tags.find(ctx.tenantId(), tagId == null || tagId.length() > 64 ? "" : tagId).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "health ID tag not found"));
            if (!ctx.canAccessFacility(t.facilityId())) throw new Failure(Kind.NOT_FOUND, "health ID tag not found");
            if (!t.active()) throw new Failure(Kind.STATE_CONFLICT, "health ID tag already revoked");
            if (t.version() != v) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + t.version());
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            if (!tags.revoke(ctx.tenantId(), t.id(), ctx.actorId(), now, r, v)) throw new Failure(Kind.VERSION_CONFLICT, "health ID tag changed concurrently");
            events.publish(ctx, t.facilityId(), t.patientId(), "patient_access.health_id_tag.revoked", "{\"patientId\":\"" + t.patientId() + "\",\"tagId\":\"" + t.id() + "\",\"reason\":\"" + r + "\"}");
            audit.record(ctx, t.facilityId(), "REVOKE_HEALTH_ID_TAG", t.patientId(), "NFC health ID tag " + t.id() + " revoked (" + r + ")");
            return view(new HealthIdTagRepository.Tag(t.id(), t.healthIdRef(), t.keyId(), t.patientId(), t.facilityId(), t.issuedBy(), t.issuedAt(), t.expiresAt(), now, ctx.actorId(), r, v + 1));
        });
    }

    // ---- list ------------------------------------------------------------------------------------------------------------------
    public TagPage list(TenantContext ctx, String patientId, String cursor, int limit) {
        requireRole(ctx, ISSUE_ROLES);
        int l = Math.max(1, Math.min(limit, 100));
        Instant afterAt = null;
        String afterId = null;
        if (cursor != null && !cursor.isBlank()) {
            try {
                String[] c = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\|", 2);
                if (c.length != 2) throw new IllegalArgumentException();
                afterAt = Instant.parse(c[0]);
                afterId = c[1];
            } catch (RuntimeException e) { throw new Failure(Kind.INVALID, "invalid cursor"); }
        }
        Instant a = afterAt;
        String i = afterId;
        return tx.execute(ctx, () -> {
            Patient p = load(ctx, patientId);
            var rows = tags.forPatient(ctx.tenantId(), p.id(), a, i, l + 1);
            boolean more = rows.size() > l;
            var page = more ? rows.subList(0, l) : rows;
            String next = more ? Base64.getUrlEncoder().withoutPadding().encodeToString((page.get(l - 1).issuedAt() + "|" + page.get(l - 1).id()).getBytes(StandardCharsets.UTF_8)) : null;
            return new TagPage(page.stream().map(HealthIdTagService::view).toList(), next);
        });
    }

    private Patient load(TenantContext ctx, String id) {
        if (id == null || id.isBlank() || id.length() > 120) throw new Failure(Kind.NOT_FOUND, "patient not found");
        Patient p = patients.find(ctx.tenantId(), id, false).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
        if (!ctx.canAccessFacility(p.facilityId())) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return p;
    }

    static TagView view(HealthIdTagRepository.Tag t) {
        return new TagView(t.id(), t.patientId(), t.facilityId(), t.keyId(), t.issuedBy(), t.issuedAt(), t.expiresAt(), t.active(), t.revokedAt(), t.revokedBy(), t.revokeReason(), t.version());
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }
}
