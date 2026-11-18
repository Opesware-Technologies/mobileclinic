package com.opeshealth.diagnostics.application;

import com.opeshealth.diagnostics.application.DiagnosticsException.Kind;
import com.opeshealth.diagnostics.application.W3DiagnosticsRepository.*;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Clinic data of the laboratory and imaging controls (W3, D1051-D1061): the SITE code of each facility, the people authorised to release lab results or sign
 * final imaging reports, the release-separation setting and the per-test reference intervals and critical limits. EVERYTHING here is clinic data that starts
 * EMPTY: nothing is seeded and no value is invented. Writes: admin only, role checked first; every change is audited and optimistic-concurrency guarded.
 */
public class DiagnosticsControlsService {
    public static final Set<String> WRITE_ROLES = Set.of("admin");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin", "lab_technician", "radiographer");
    public static final Set<String> SIGNER_KINDS = Set.of("lab_verifier", "radiologist", "responsible_doctor");
    public static final Pattern SITE = Pattern.compile("^[A-Z0-9]{2,8}$");

    public record SignerInput(String kind, String actorId, String displayName, String licenceNumber) {}
    public record ReferenceInput(String testName, String parameter, String unit, String method, String sex, Integer ageMinYears, Integer ageMaxYears, BigDecimal low, BigDecimal high,
                                 BigDecimal criticalLow, BigDecimal criticalHigh) {}

    private final TenantScopedTransactions tx;
    private final W3DiagnosticsRepository repo;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public DiagnosticsControlsService(TenantScopedTransactions tx, W3DiagnosticsRepository repo, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.idempotency = idempotency; this.clock = clock;
    }

    public DiagnosticsControlsService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a, "audit"); return this; }

    public void requireWrite(TenantContext ctx) { requireRole(ctx, WRITE_ROLES); }
    public void requireRead(TenantContext ctx) { requireRole(ctx, READ_ROLES); }

    // ---- site codes ------------------------------------------------------------------------------------------------------
    public List<SiteCode> siteCodes(TenantContext ctx) { requireRead(ctx); return tx.execute(ctx, () -> repo.siteCodes(ctx.tenantId()).stream().filter(c -> ctx.canAccessFacility(c.facilityId())).toList()); }

    /** Sets the SITE code of a facility ONCE: a number already issued keeps its code, so a code is never changed. */
    public SiteCode setSiteCode(TenantContext ctx, String facilityId, String code) {
        requireWrite(ctx);
        if (facilityId == null || facilityId.isBlank()) throw new DiagnosticsException(Kind.INVALID, "facility is required");
        String c = code == null ? "" : code.trim().toUpperCase(java.util.Locale.ROOT);
        if (!SITE.matcher(c).matches()) throw new DiagnosticsException(Kind.INVALID, "the site code is 2 to 8 letters or digits");
        if (!ctx.canAccessFacility(facilityId)) throw new DiagnosticsException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return tx.execute(ctx, () -> {
            var existing = repo.siteCode(ctx.tenantId(), facilityId);
            if (existing.isPresent()) {
                if (existing.get().equals(c)) return repo.siteCodes(ctx.tenantId()).stream().filter(x -> x.facilityId().equals(facilityId)).findFirst().orElseThrow();
                throw new DiagnosticsException(Kind.VERSION_CONFLICT, "the facility already has a site code; it cannot change once numbers may have been issued");
            }
            SiteCode s = new SiteCode(facilityId, c, ctx.actorId(), now());
            if (!repo.insertSiteCode(ctx.tenantId(), s)) throw new DiagnosticsException(Kind.VERSION_CONFLICT, "the site code belongs to another facility");
            audit.record(ctx, facilityId, "UPDATE_SYSTEM_CONFIG", facilityId, "Set the site code of facility " + facilityId + " to " + c);
            return s;
        });
    }

    // ---- authorised signers ----------------------------------------------------------------------------------------------
    public List<Signer> signers(TenantContext ctx, String kind, boolean activeOnly) {
        requireRead(ctx);
        if (kind != null && !SIGNER_KINDS.contains(kind)) throw new DiagnosticsException(Kind.INVALID, "invalid kind");
        return tx.execute(ctx, () -> repo.signers(ctx.tenantId(), kind, activeOnly));
    }

    public Signer addSigner(TenantContext ctx, SignerInput in, String idempotencyKey) {
        requireWrite(ctx);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new DiagnosticsException(Kind.INVALID, "Idempotency-Key header is required");
        if (in.kind() == null || !SIGNER_KINDS.contains(in.kind())) throw new DiagnosticsException(Kind.INVALID, "kind must be lab_verifier, radiologist or responsible_doctor");
        text(in.actorId(), "actorId", 120);
        text(in.displayName(), "displayName", 200);
        if (in.licenceNumber() != null && in.licenceNumber().length() > 80) throw new DiagnosticsException(Kind.INVALID, "licenceNumber is too long");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("signer|" + in);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new DiagnosticsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return loadSigner(ctx, prior.get().resultId(), false);
            }
            if (repo.activeSigner(ctx.tenantId(), in.kind(), in.actorId().trim())) throw new DiagnosticsException(Kind.VERSION_CONFLICT, "this person is already an active " + in.kind());
            Signer s = new Signer(UUID.randomUUID().toString(), in.kind(), in.actorId().trim(), in.displayName().trim(), blank(in.licenceNumber()), ctx.actorId(), now(), null, null, null, 1);
            repo.insertSigner(ctx.tenantId(), s);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", s.id(), "Authorised a " + s.kind() + " (signer " + s.id() + ")");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, s.id());
            return s;
        });
    }

    public Signer revokeSigner(TenantContext ctx, String id, String reason, long ifMatch) {
        requireWrite(ctx);
        text(reason, "reason", 500);
        return tx.execute(ctx, () -> {
            Signer s = loadSigner(ctx, id, true);
            if (!s.active()) throw new DiagnosticsException(Kind.VERSION_CONFLICT, "already revoked");
            if (s.version() != ifMatch || !repo.revokeSigner(ctx.tenantId(), id, ctx.actorId(), now(), reason.trim(), ifMatch)) throw new DiagnosticsException(Kind.PRECONDITION_FAILED, "version mismatch");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", id, "Revoked the " + s.kind() + " authorisation " + id);
            return loadSigner(ctx, id, false);
        });
    }

    // ---- release setting -------------------------------------------------------------------------------------------------
    /** Absent = separation REQUIRED (the safe default). */
    public Setting setting(TenantContext ctx) {
        requireRead(ctx);
        return tx.execute(ctx, () -> repo.setting(ctx.tenantId()).orElse(new Setting(true, null, null, 0)));
    }

    public Setting saveSetting(TenantContext ctx, boolean requireSeparate, long ifMatch) {
        requireWrite(ctx);
        return tx.execute(ctx, () -> {
            if (!repo.saveSetting(ctx.tenantId(), requireSeparate, ctx.actorId(), now(), ifMatch)) throw new DiagnosticsException(Kind.PRECONDITION_FAILED, "version mismatch");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "lab-workflow-setting", "Lab release separation of duties set to " + (requireSeparate ? "REQUIRED" : "not required"));
            return repo.setting(ctx.tenantId()).orElseThrow();
        });
    }

    // ---- reference intervals ---------------------------------------------------------------------------------------------
    public List<Reference> references(TenantContext ctx, String testName, boolean activeOnly) { requireRead(ctx); return tx.execute(ctx, () -> repo.references(ctx.tenantId(), testName, activeOnly)); }

    public Reference addReference(TenantContext ctx, ReferenceInput in, String idempotencyKey) {
        requireWrite(ctx);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new DiagnosticsException(Kind.INVALID, "Idempotency-Key header is required");
        text(in.testName(), "testName", 200);
        text(in.parameter(), "parameter", 200);
        if (in.unit() == null || in.unit().length() > 60) throw new DiagnosticsException(Kind.INVALID, "unit is required (60 characters at most)");
        String sex = in.sex() == null ? "any" : in.sex();
        if (!Set.of("any", "female", "male").contains(sex)) throw new DiagnosticsException(Kind.INVALID, "sex must be any, female or male");
        if (in.ageMinYears() != null && in.ageMinYears() < 0 || in.ageMaxYears() != null && in.ageMaxYears() < 0) throw new DiagnosticsException(Kind.INVALID, "ages cannot be negative");
        if (in.ageMinYears() != null && in.ageMaxYears() != null && in.ageMinYears() > in.ageMaxYears()) throw new DiagnosticsException(Kind.INVALID, "ageMinYears is above ageMaxYears");
        if (!ordered(in.low(), in.high()) || !ordered(in.criticalLow(), in.criticalHigh())) throw new DiagnosticsException(Kind.INVALID, "a lower limit is above its upper limit");
        if (in.low() == null && in.high() == null && in.criticalLow() == null && in.criticalHigh() == null) throw new DiagnosticsException(Kind.INVALID, "give at least one interval or critical limit");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("lab-reference|" + in);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new DiagnosticsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return loadReference(ctx, prior.get().resultId(), false);
            }
            Reference r = new Reference(UUID.randomUUID().toString(), in.testName().trim(), in.parameter().trim(), in.unit().trim(), blank(in.method()), sex, in.ageMinYears(), in.ageMaxYears(),
                    in.low(), in.high(), in.criticalLow(), in.criticalHigh(), ctx.actorId(), now(), null, null, null, 1);
            repo.insertReference(ctx.tenantId(), r);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", r.id(), "Added a reference interval for a lab test parameter (reference " + r.id() + ")");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, r.id());
            return r;
        });
    }

    /** Retires a reference (its values never change); the replacement is a new reference. Earlier results keep the range they were entered with. */
    public Reference retireReference(TenantContext ctx, String id, String reason, long ifMatch) {
        requireWrite(ctx);
        text(reason, "reason", 500);
        return tx.execute(ctx, () -> {
            Reference r = loadReference(ctx, id, true);
            if (r.retiredAt() != null) throw new DiagnosticsException(Kind.VERSION_CONFLICT, "already retired");
            if (r.version() != ifMatch || !repo.retireReference(ctx.tenantId(), id, ctx.actorId(), now(), reason.trim(), ifMatch)) throw new DiagnosticsException(Kind.PRECONDITION_FAILED, "version mismatch");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", id, "Retired the lab reference " + id);
            return loadReference(ctx, id, false);
        });
    }

    private Signer loadSigner(TenantContext ctx, String id, boolean forUpdate) { return repo.findSigner(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new DiagnosticsException(Kind.NOT_FOUND, "signer not found")); }
    private Reference loadReference(TenantContext ctx, String id, boolean forUpdate) { return repo.findReference(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new DiagnosticsException(Kind.NOT_FOUND, "reference not found")); }

    private static boolean ordered(BigDecimal lo, BigDecimal hi) { return lo == null || hi == null || lo.compareTo(hi) <= 0; }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static void text(String v, String what, int max) {
        if (v == null || v.isBlank()) throw new DiagnosticsException(Kind.INVALID, what + " is required");
        if (v.length() > max) throw new DiagnosticsException(Kind.INVALID, what + " is too long");
    }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new DiagnosticsException(Kind.FORBIDDEN, "role not permitted");
    }
}
