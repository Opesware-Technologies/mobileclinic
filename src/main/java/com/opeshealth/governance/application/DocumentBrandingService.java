package com.opeshealth.governance.application;

import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Document letterhead (audit fix E): organisation / facility name, address, phone, e-mail, tax and registration ids, logo and watermark, per tenant
 * ({@code facilityId = "*"}) with optional per-facility overrides. Every printed document reads it, so nothing is hard-coded in the client. When nothing is
 * configured the names fall back to the tenant and facility records. Read: any staff role; write: admin only, If-Match guarded, audited.
 */
public class DocumentBrandingService {
    public static final String ORG = "*";
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin", "triage_nurse", "ward_nurse", "pharmacist", "lab_technician", "radiographer", "cashier");
    public static final Set<String> WRITE_ROLES = Set.of("admin");
    private static final Pattern LOGO = Pattern.compile("^data:image/(png|jpeg);base64,[A-Za-z0-9+/=]+$");
    private static final Pattern FACILITY = Pattern.compile("\\*|[A-Za-z0-9_.:-]{1,64}");

    public record Branding(String facilityId, String organisationName, String facilityName, String address, String phone, String email, String taxId,
                           String registrationId, String logoDataUrl, String watermarkText, Instant updatedAt, String updatedBy, long version) {}

    public record Input(String organisationName, String facilityName, String address, String phone, String email, String taxId, String registrationId, String logoDataUrl,
                        String watermarkText) {}

    /** Persistence port (RLS-scoped). */
    public interface Repository {
        Optional<Branding> find(String tenantId, String facilityId);
        Optional<String> tenantName(String tenantId);
        Optional<String> facilityName(String tenantId, String facilityId);
        void insert(String tenantId, Branding b);
        boolean update(String tenantId, Branding b, long expectedVersion);
    }

    private final TenantScopedTransactions tx;
    private final Repository repo;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public DocumentBrandingService(TenantScopedTransactions tx, Repository repo, Clock clock) { this.tx = tx; this.repo = repo; this.clock = clock; }

    public DocumentBrandingService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a); return this; }

    public void authorizeWrite(TenantContext ctx) { requireRole(ctx, WRITE_ROLES); }

    /** The effective letterhead of a facility: facility row over organisation row over the tenant / facility record names. */
    public Branding effective(TenantContext ctx, String facilityId) {
        requireRole(ctx, READ_ROLES);
        String f = facilityId == null || facilityId.isBlank() ? ORG : checkFacility(facilityId);
        if (!ORG.equals(f) && !ctx.canAccessFacility(f)) throw new GovernanceException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return tx.execute(ctx, () -> {
            Branding org = repo.find(ctx.tenantId(), ORG).orElse(null);
            Branding fac = ORG.equals(f) ? null : repo.find(ctx.tenantId(), f).orElse(null);
            String orgName = first(fac == null ? null : fac.organisationName(), org == null ? null : org.organisationName(), repo.tenantName(ctx.tenantId()).orElse(null));
            String facName = first(fac == null ? null : fac.facilityName(), ORG.equals(f) ? null : repo.facilityName(ctx.tenantId(), f).orElse(null), org == null ? null : org.facilityName());
            Branding base = fac != null ? fac : org;
            return new Branding(f, orgName, facName, pick(fac, org, Branding::address), pick(fac, org, Branding::phone), pick(fac, org, Branding::email),
                    pick(fac, org, Branding::taxId), pick(fac, org, Branding::registrationId), pick(fac, org, Branding::logoDataUrl),
                    first(pick(fac, org, Branding::watermarkText), orgName), base == null ? null : base.updatedAt(), base == null ? null : base.updatedBy(),
                    fac != null ? fac.version() : 0);
        });
    }

    /** Creates (If-Match 0) or replaces (If-Match = current version) the letterhead row of the organisation ("*") or of one facility. */
    public Branding put(TenantContext ctx, String facilityId, Input in, Long ifMatch) {
        requireRole(ctx, WRITE_ROLES);
        String f = checkFacility(facilityId);
        if (!ORG.equals(f) && !ctx.canAccessFacility(f)) throw new GovernanceException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        if (in == null) throw new GovernanceException(Kind.INVALID, "request body is required");
        if (ifMatch == null) throw new GovernanceException(Kind.INVALID, "If-Match is required (0 to create)");
        String logo = opt(in.logoDataUrl(), "logoDataUrl", 300_000);
        if (logo != null && !LOGO.matcher(logo).matches()) throw new GovernanceException(Kind.INVALID, "logoDataUrl must be a base64 PNG or JPEG data URL");
        Instant at = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
        return tx.execute(ctx, () -> {
            var cur = repo.find(ctx.tenantId(), f);
            long next = cur.map(c -> c.version() + 1).orElse(1L);
            Branding b = new Branding(f, opt(in.organisationName(), "organisationName", 200), opt(in.facilityName(), "facilityName", 200), opt(in.address(), "address", 400),
                    opt(in.phone(), "phone", 60), opt(in.email(), "email", 200), opt(in.taxId(), "taxId", 80), opt(in.registrationId(), "registrationId", 80), logo,
                    opt(in.watermarkText(), "watermarkText", 80), at, ctx.actorId(), next);
            if (cur.isEmpty()) {
                if (ifMatch != 0) throw new GovernanceException(Kind.VERSION_CONFLICT, "no letterhead yet: use If-Match 0");
                repo.insert(ctx.tenantId(), b);
            } else if (cur.get().version() != ifMatch || !repo.update(ctx.tenantId(), b, ifMatch)) {
                throw new GovernanceException(Kind.VERSION_CONFLICT, "letterhead was changed (version " + cur.get().version() + ")");
            }
            audit.record(ctx, ORG.equals(f) ? null : f, "UPDATE_SYSTEM_CONFIG", f, "Document letterhead " + f + " set (version " + next + ")");
            return b;
        });
    }

    private static String checkFacility(String f) {
        if (f == null || !FACILITY.matcher(f).matches()) throw new GovernanceException(Kind.INVALID, "invalid facilityId");
        return f;
    }

    private static String pick(Branding a, Branding b, java.util.function.Function<Branding, String> g) {
        return first(a == null ? null : g.apply(a), b == null ? null : g.apply(b));
    }

    private static String first(String... v) {
        for (String s : v) if (s != null && !s.isBlank()) return s;
        return null;
    }

    private static String opt(String v, String f, int max) {
        if (v == null || v.isBlank()) return null;
        String t = v.strip();
        if (t.length() > max) throw new GovernanceException(Kind.INVALID, f + " is too long");
        return t;
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new GovernanceException(Kind.FORBIDDEN, "role not permitted");
    }
}
