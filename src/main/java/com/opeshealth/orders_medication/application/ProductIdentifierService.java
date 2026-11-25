package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.application.ProductIdentifierRepository.Identifier;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.DispenseSafety;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * C-14: the clinic's product barcode -> stock item mapping (scan-to-dispense) and the drug codes (ATC / SNOMED) that connect a stock item to the medication-safety dataset. Entered by the clinic,
 * never seeded. Register: admin|pharmacist, Idempotency-Key, audited. Barcode lookup: the roles that scan medication (admin, clinician, triage_nurse, pharmacist), facility-scoped.
 */
public class ProductIdentifierService {
    public static final Set<String> WRITE_ROLES = Set.of("admin", "pharmacist");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist");
    public static final Set<String> KINDS = Set.of("barcode", "atc", "snomed");
    private static final Pattern BARCODE = Pattern.compile("[A-Za-z0-9\\-./+%$ ]{4,64}");
    private static final Pattern ATC = Pattern.compile("[A-Z]\\d{2}([A-Z]([A-Z](\\d{2})?)?)?");
    private static final Pattern SNOMED = Pattern.compile("\\d{6,18}");

    public record Input(String facilityId, String itemName, String kind, String value) {}

    private final TenantScopedTransactions tx;
    private final ProductIdentifierRepository repo;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public ProductIdentifierService(TenantScopedTransactions tx, ProductIdentifierRepository repo, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.idempotency = idempotency; this.clock = clock;
    }

    public ProductIdentifierService withAudit(AuditRecorder a) { this.audit = Objects.requireNonNull(a, "audit"); return this; }

    public void authorizeWrite(TenantContext ctx) { requireRole(ctx, WRITE_ROLES); }
    public void authorizeRead(TenantContext ctx) { requireRole(ctx, READ_ROLES); }

    public Identifier register(TenantContext ctx, Input in, String key) {
        requireRole(ctx, WRITE_ROLES);
        if (key == null || key.isBlank()) throw new StockException(Kind.INVALID, "Idempotency-Key header is required");
        if (in == null || in.facilityId() == null || in.facilityId().isBlank()) throw new StockException(Kind.INVALID, "facilityId is required");
        if (in.itemName() == null || in.itemName().isBlank() || in.itemName().trim().length() > 200) throw new StockException(Kind.INVALID, "itemName is required (200 characters at most)");
        String kind = in.kind() == null ? "" : in.kind().trim().toLowerCase();
        if (!KINDS.contains(kind)) throw new StockException(Kind.INVALID, "kind must be barcode, atc or snomed");
        String value = kind.equals("barcode") ? DispenseSafety.normaliseBarcode(in.value()) : in.value() == null ? null : in.value().trim();
        if (value == null || !(kind.equals("barcode") ? BARCODE : kind.equals("atc") ? ATC : SNOMED).matcher(value).matches()) throw new StockException(Kind.INVALID, "value is not a valid " + kind);
        if (!ctx.canAccessFacility(in.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        String hash = IdempotencyKeys.sha256("productid|" + in.facilityId() + "|" + in.itemName().trim() + "|" + kind + "|" + value);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Identifier replayed = repo.find(ctx.tenantId(), in.facilityId(), in.itemName().trim(), kind, value).orElseThrow();
                if (!ctx.canAccessFacility(replayed.facilityId())) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");   // D521: replay re-checks facility access
                return replayed;
            }
            if (kind.equals("barcode")) {
                var taken = repo.findBarcode(ctx.tenantId(), Set.of(in.facilityId()), value);
                if (taken.isPresent()) throw new StockException(Kind.CONFLICT, "this barcode already names " + taken.get().itemName());
            }
            var existing = repo.find(ctx.tenantId(), in.facilityId(), in.itemName().trim(), kind, value);
            if (existing.isPresent()) { idempotency.remember(ctx.tenantId(), key, hash, existing.get().id()); return existing.get(); }
            Identifier i = new Identifier(UUID.randomUUID().toString(), in.facilityId(), in.itemName().trim(), kind, value, ctx.actorId(), Instant.now(clock).truncatedTo(ChronoUnit.MICROS));
            repo.insert(ctx.tenantId(), i);
            audit.record(ctx, i.facilityId(), "UPDATE_SYSTEM_CONFIG", i.id(), "Product identifier " + kind + " " + value + " linked to " + i.itemName());
            idempotency.remember(ctx.tenantId(), key, hash, i.id());
            return i;
        });
    }

    public Identifier byBarcode(TenantContext ctx, String raw) {
        requireRole(ctx, READ_ROLES);
        String code = DispenseSafety.normaliseBarcode(raw);
        if (code == null || code.length() > 64) throw new StockException(Kind.INVALID, "barcode is required");
        return tx.execute(ctx, () -> repo.findBarcode(ctx.tenantId(), ctx.allowedFacilityIds(), code)).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "no product is registered for this barcode"));
    }

    public List<Identifier> forItem(TenantContext ctx, String facilityId, String itemName) {
        requireRole(ctx, READ_ROLES);
        if (facilityId == null || itemName == null) throw new StockException(Kind.INVALID, "facilityId and itemName are required");
        if (!ctx.canAccessFacility(facilityId)) throw new StockException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return tx.execute(ctx, () -> repo.forItem(ctx.tenantId(), facilityId, itemName));
    }

    private static void requireRole(TenantContext ctx, Set<String> roles) {
        if (ctx.roles().stream().noneMatch(roles::contains)) throw new StockException(Kind.FORBIDDEN, "role not permitted");
    }
}
