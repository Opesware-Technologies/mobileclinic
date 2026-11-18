package com.opeshealth.clinical_photography.application;

import com.opeshealth.clinical_photography.application.MediaExceptions.Forbidden;
import com.opeshealth.clinical_photography.application.MediaExceptions.State;
import com.opeshealth.clinical_photography.application.StoragePort.SignedUrl;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.DocumentStoreException;
import com.opeshealth.platform.application.DocumentStoreException.Kind;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Module 100 clinical photography / media registry. Registers METADATA ONLY: patient, encounter, consent link and scope, content type, size and the SHA-256 of
 * the bytes (FIPS 180-4 / RFC 6234), plus an object-storage KEY (never bytes). The client uploads straight to object storage with a short-lived signed URL; the
 * server then confirms size and SHA-256 reported by storage before the asset is VERIFIED. A download URL is also short-lived and is issued (and audited) per request.
 * Flag {@code api.clinical_photography} (default OFF) answers 404 before the role or body.
 */
public class ClinicalMediaService {
    public static final String FLAG = "api.clinical_photography";
    static final Set<String> ROLES = Set.of("admin", "clinician");
    public static final Set<String> CONSENT_SCOPES = Set.of("CLINICAL_RECORD", "EDUCATION", "PUBLICATION");
    /** content type -> media type. */
    public static final Map<String, String> CONTENT_TYPES = Map.of("image/jpeg", "IMAGE", "image/png", "IMAGE", "image/webp", "IMAGE", "image/heic", "IMAGE", "image/tiff", "IMAGE",
            "video/mp4", "VIDEO", "video/webm", "VIDEO");
    static final long MAX_IMAGE_BYTES = 50L * 1024 * 1024;
    static final long MAX_VIDEO_BYTES = 500L * 1024 * 1024;
    static final Duration MAX_UPLOAD_TTL = Duration.ofMinutes(15), MAX_DOWNLOAD_TTL = Duration.ofMinutes(5);

    public record Asset(UUID id, String facilityId, String patientId, String encounterRef, String mediaType, String contentType, String bodySite, String description, String consentRef,
                        String consentScope, String sha256, long sizeBytes, String storageKey, String status, String retireReason, String capturedBy, Instant capturedAt, long version,
                        Instant createdAt, Instant updatedAt, String requestHash) {}
    public record Registered(Asset asset, SignedUrl upload) {}
    public record Page<T>(List<T> items, String nextCursor) {}

    public interface Store {
        Optional<Asset> findByKey(String tenantId, String idemKey);
        void insert(String tenantId, String idemKey, Asset a);
        Optional<Asset> find(String tenantId, UUID id);
        Page<Asset> list(String tenantId, String patientId, String status, String cursor, int limit);
        boolean update(String tenantId, UUID id, long expectedVersion, String status, String bodySite, String description, String retireReason);
    }

    private final TenantFeatureFlags flags;
    private final TenantScopedTransactions tx;
    private final Store store;
    private final AuditRecorder audit;
    private final StoragePort storage;
    private final Duration uploadTtl, downloadTtl;

    public ClinicalMediaService(TenantFeatureFlags flags, TenantScopedTransactions tx, Store store, AuditRecorder audit, StoragePort storage, Duration uploadTtl, Duration downloadTtl) {
        this.flags = flags; this.tx = tx; this.store = store; this.audit = audit; this.storage = storage;
        this.uploadTtl = clamp(uploadTtl, Duration.ofMinutes(10), MAX_UPLOAD_TTL);
        this.downloadTtl = clamp(downloadTtl, Duration.ofMinutes(2), MAX_DOWNLOAD_TTL);
    }

    private static Duration clamp(Duration d, Duration dflt, Duration max) {
        if (d == null || d.isNegative() || d.isZero()) return dflt;
        return d.compareTo(max) > 0 ? max : d;
    }
    private void gate(TenantContext ctx) {
        if (!flags.isEnabled(ctx, FLAG)) throw new DocumentStoreException(Kind.NOT_FOUND, "clinical photography API not enabled for this tenant");
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new Forbidden("role not permitted");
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
    private static long version(Long v) {
        if (v == null) throw new DocumentStoreException(Kind.INVALID, "If-Match header (version) is required");
        if (v < 0) throw new DocumentStoreException(Kind.INVALID, "invalid If-Match");
        return v;
    }
    private static void facility(TenantContext ctx, String f) {
        if (f != null && !ctx.canAccessFacility(f)) throw new DocumentStoreException(Kind.FACILITY_FORBIDDEN, "facility not permitted");
    }
    private Asset load(TenantContext ctx, UUID id) {
        Asset a = store.find(ctx.tenantId(), id).orElseThrow(() -> new DocumentStoreException(Kind.NOT_FOUND, "media asset not found"));
        facility(ctx, a.facilityId());
        return a;
    }

    public Registered register(TenantContext ctx, String idemKey, String facilityId, String patientId, String encounterRef, String contentType, String bodySite, String description,
                               String consentRef, String consentScope, String sha256, Long sizeBytes, String capturedAt) {
        gate(ctx);
        String k = key(idemKey);
        String fac = opt(facilityId, "facilityId", 64), pat = need(patientId, "patientId", 120), enc = opt(encounterRef, "encounterRef", 200), site = opt(bodySite, "bodySite", 120), desc = opt(description, "description", 1000);
        String ct = need(contentType, "contentType", 60).toLowerCase(), media = CONTENT_TYPES.get(ct);
        if (media == null) throw new DocumentStoreException(Kind.INVALID, "contentType is not an accepted image or video type");
        String consent = need(consentRef, "consentRef", 200), scope = consentScope == null ? null : consentScope.trim().toUpperCase();
        if (scope == null || !CONSENT_SCOPES.contains(scope)) throw new DocumentStoreException(Kind.INVALID, "consentScope must be CLINICAL_RECORD, EDUCATION or PUBLICATION");
        String hash = need(sha256, "sha256", 64).toLowerCase();
        if (!hash.matches("[0-9a-f]{64}")) throw new DocumentStoreException(Kind.INVALID, "sha256 must be 64 lowercase hex characters");
        if (sizeBytes == null || sizeBytes <= 0) throw new DocumentStoreException(Kind.INVALID, "sizeBytes must be positive");
        if (sizeBytes > (media.equals("IMAGE") ? MAX_IMAGE_BYTES : MAX_VIDEO_BYTES)) throw new DocumentStoreException(Kind.INVALID, "sizeBytes exceeds the limit for this media type");
        Instant captured;
        try { captured = t(capturedAt) == null ? Instant.now() : Instant.parse(capturedAt.trim()); } catch (java.time.format.DateTimeParseException e) { throw new DocumentStoreException(Kind.INVALID, "capturedAt must be an ISO-8601 instant"); }
        if (captured.isAfter(Instant.now().plusSeconds(300))) throw new DocumentStoreException(Kind.INVALID, "capturedAt is in the future");
        facility(ctx, fac);
        String req = IdempotencyKeys.sha256("media|" + fac + "|" + pat + "|" + enc + "|" + ct + "|" + site + "|" + desc + "|" + consent + "|" + scope + "|" + hash + "|" + sizeBytes + "|" + t(capturedAt));
        return tx.execute(ctx, () -> {
            var prior = store.findByKey(ctx.tenantId(), k);
            if (prior.isPresent()) {
                Asset a = prior.get();
                if (a.facilityId() != null && !ctx.canAccessFacility(a.facilityId())) throw new DocumentStoreException(Kind.FACILITY_FORBIDDEN, "facility not permitted");   // D521 replay re-check
                if (!a.requestHash().equals(req)) throw new DocumentStoreException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return new Registered(a, a.status().equals("REGISTERED") ? storage.signUpload(a.storageKey(), a.contentType(), a.sizeBytes(), uploadTtl) : null);
            }
            UUID id = UUID.randomUUID();
            Instant now = Instant.now();
            Asset a = new Asset(id, fac, pat, enc, media, ct, site, desc, consent, scope, hash, sizeBytes, "t/" + ctx.tenantId() + "/media/" + id, "REGISTERED", null, ctx.actorId(), captured, 1, now, now, req);
            store.insert(ctx.tenantId(), k, a);
            audit.record(ctx, fac, "CREATE_ENCOUNTER", id.toString(), "Clinical media registered (" + media + ", consent scope " + scope + ")");
            return new Registered(a, storage.signUpload(a.storageKey(), ct, sizeBytes, uploadTtl));
        });
    }

    /** Compares storage's reported size and SHA-256 with the registered values. A mismatch never marks the asset verified. */
    public Asset confirmUpload(TenantContext ctx, UUID id, Long ifMatch) {
        gate(ctx);
        long v = version(ifMatch);
        return tx.execute(ctx, () -> {
            Asset a = load(ctx, id);
            if (a.version() != v) throw new DocumentStoreException(Kind.VERSION_CONFLICT, "version mismatch");
            if (!a.status().equals("REGISTERED")) throw new State("asset is " + a.status());
            var info = storage.head(a.storageKey()).orElseThrow(() -> new State("the object has not been uploaded"));
            if (info.sizeBytes() != a.sizeBytes()) throw new State("uploaded size does not match the registered size");
            if (info.sha256Hex() == null) throw new State("storage did not report a SHA-256; the asset cannot be verified");
            if (!info.sha256Hex().equalsIgnoreCase(a.sha256())) throw new State("uploaded SHA-256 does not match the registered hash");
            if (!store.update(ctx.tenantId(), id, v, "VERIFIED", a.bodySite(), a.description(), null)) throw new DocumentStoreException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, a.facilityId(), "CREATE_ENCOUNTER", id.toString(), "Clinical media integrity verified (SHA-256)");
            return load(ctx, id);
        });
    }

    public Asset get(TenantContext ctx, UUID id) {
        gate(ctx);
        return tx.execute(ctx, () -> load(ctx, id));
    }

    public Page<Asset> list(TenantContext ctx, String patientId, String status, String cursor, int limit) {
        gate(ctx);
        String st = t(status) == null ? null : status.trim().toUpperCase();
        if (st != null && !Set.of("REGISTERED", "VERIFIED", "RETIRED").contains(st)) throw new DocumentStoreException(Kind.INVALID, "invalid status");
        var p = tx.execute(ctx, () -> store.list(ctx.tenantId(), t(patientId), st, t(cursor), Math.max(1, Math.min(limit, 200))));
        return new Page<>(p.items().stream().filter(a -> ctx.canAccessFacility(a.facilityId())).toList(), p.nextCursor());
    }

    /** Only descriptive metadata may change; hash, size, consent link and storage key are immutable (retire and re-register instead). */
    public Asset update(TenantContext ctx, UUID id, Long ifMatch, String bodySite, String description) {
        gate(ctx);
        long v = version(ifMatch);
        String site = opt(bodySite, "bodySite", 120), desc = opt(description, "description", 1000);
        return tx.execute(ctx, () -> {
            Asset a = load(ctx, id);
            if (a.version() != v) throw new DocumentStoreException(Kind.VERSION_CONFLICT, "version mismatch");
            if (a.status().equals("RETIRED")) throw new State("asset is RETIRED");
            if (!store.update(ctx.tenantId(), id, v, a.status(), site, desc, null)) throw new DocumentStoreException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, a.facilityId(), "UPDATE_PATIENT", id.toString(), "Clinical media metadata updated");
            return load(ctx, id);
        });
    }

    public Asset retire(TenantContext ctx, UUID id, Long ifMatch, String reason) {
        gate(ctx);
        long v = version(ifMatch);
        String why = need(reason, "reason", 1000);
        return tx.execute(ctx, () -> {
            Asset a = load(ctx, id);
            if (a.version() != v) throw new DocumentStoreException(Kind.VERSION_CONFLICT, "version mismatch");
            if (a.status().equals("RETIRED")) throw new State("asset is already RETIRED");
            if (!store.update(ctx.tenantId(), id, v, "RETIRED", a.bodySite(), a.description(), why)) throw new DocumentStoreException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, a.facilityId(), "UPDATE_PATIENT", id.toString(), "Clinical media retired");
            return load(ctx, id);
        });
    }

    /** A short-lived signed GET for a VERIFIED asset; every issuance is audited (the URL itself is never logged or stored). */
    public SignedUrl downloadUrl(TenantContext ctx, UUID id) {
        gate(ctx);
        return tx.execute(ctx, () -> {
            Asset a = load(ctx, id);
            if (!a.status().equals("VERIFIED")) throw new State("asset is " + a.status() + "; only a VERIFIED asset can be downloaded");
            SignedUrl u = storage.signDownload(a.storageKey(), downloadTtl);
            audit.record(ctx, a.facilityId(), "EXPORT_DATA", id.toString(), "Clinical media download URL issued");
            return u;
        });
    }
}
