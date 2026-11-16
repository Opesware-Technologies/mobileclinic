package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.safety.MedicationSafetyEngine;
import com.opeshealth.orders_medication.domain.safety.SafetyDataset;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.ClinicalGates;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.ClinicalGate;
import com.opeshealth.platform.domain.TenantContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * Imports and applies the clinic's medication safety dataset. Role first, then the per-tenant gate {@code medication_safety} (default OFF, FEATURE_NOT_ENABLED), then the body.
 * Import: admin or pharmacist, Idempotency-Key required (same key and same content returns the first result, other content is 409), validated completely before anything is written,
 * versioned and append-only, audited. Check: admin, clinician or pharmacist; 422 NOT_CONFIGURED while no dataset is imported.
 */
public class MedicationSafetyService {
    public static final Set<String> IMPORT_ROLES = Set.of("admin", "pharmacist");
    public static final Set<String> CHECK_ROLES = Set.of("admin", "clinician", "pharmacist");

    public record DatasetMeta(String id, int version, String source, String sourceVersion, String licence, int entryCount, boolean active, String importedBy, Instant importedAt, String contentSha256) {}
    public record StoredDataset(DatasetMeta meta, String idempotencyKey, String content) {}
    public record ImportResult(DatasetMeta dataset, boolean replay) {}

    public interface Repository {
        Optional<StoredDataset> findByKey(String tenantId, String key);
        Optional<StoredDataset> findActive(String tenantId);
        int maxVersion(String tenantId);
        /** Transaction-scoped per-tenant lock; blocks until concurrent importers for the tenant finish. */
        default void lockTenant(String tenantId) {}
        void deactivateAll(String tenantId);
        void insert(String tenantId, StoredDataset d);
        List<DatasetMeta> list(String tenantId, int limit);
    }

    private final TenantScopedTransactions tx;
    private final Repository repo;
    private final Clock clock;
    private final tools.jackson.databind.json.JsonMapper mapper = tools.jackson.databind.json.JsonMapper.builder().build();
    private ClinicalGates gates = ClinicalGates.ALL_OFF;
    private AuditRecorder audit = AuditRecorder.NONE;

    public MedicationSafetyService(TenantScopedTransactions tx, Repository repo, Clock clock) { this.tx = tx; this.repo = repo; this.clock = clock; }
    public MedicationSafetyService withGates(ClinicalGates g) { this.gates = Objects.requireNonNull(g, "gates"); return this; }
    public MedicationSafetyService withAudit(AuditRecorder a) { this.audit = Objects.requireNonNull(a, "audit"); return this; }

    private void allow(TenantContext ctx, Set<String> roles) {
        if (ctx.roles().stream().noneMatch(roles::contains)) throw new StockException(Kind.FORBIDDEN, "role not permitted");
        gates.require(ctx, ClinicalGate.MEDICATION_SAFETY);
    }

    /** Role then gate for the check endpoint; the controller calls it before validating the body. */
    public void authorizeCheck(TenantContext ctx) { allow(ctx, CHECK_ROLES); }

    public ImportResult importDataset(TenantContext ctx, JsonNode body, String idempotencyKey) {
        allow(ctx, IMPORT_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new StockException(Kind.INVALID, "Idempotency-Key header is required");
        SafetyDataset.Parsed parsed;
        try { parsed = SafetyDataset.parse(body); } catch (SafetyDataset.Invalid e) { throw new StockException(Kind.INVALID, e.getMessage()); }
        String canonical = body.toString();
        String sha = sha256(canonical);
        return tx.execute(ctx, () -> {
            repo.lockTenant(ctx.tenantId());
            var prior = repo.findByKey(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().meta().contentSha256().equals(sha)) throw new StockException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key was used with a different dataset");
                return new ImportResult(prior.get().meta(), true);
            }
            int version = repo.maxVersion(ctx.tenantId()) + 1;
            var meta = new DatasetMeta(UUID.randomUUID().toString(), version, parsed.source(), parsed.sourceVersion(), parsed.licence(), parsed.entryCount(), true, ctx.actorId(), clock.instant(), sha);
            repo.deactivateAll(ctx.tenantId());
            repo.insert(ctx.tenantId(), new StoredDataset(meta, idempotencyKey, canonical));
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", meta.id(), "Medication safety dataset version " + version + " imported (" + parsed.entryCount() + " entries); source " + parsed.source() + " " + parsed.sourceVersion());
            return new ImportResult(meta, false);
        });
    }

    public Optional<DatasetMeta> active(TenantContext ctx) {
        allow(ctx, CHECK_ROLES);
        return tx.execute(ctx, () -> repo.findActive(ctx.tenantId()).map(StoredDataset::meta));
    }

    public List<DatasetMeta> list(TenantContext ctx, int limit) {
        allow(ctx, CHECK_ROLES);
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(), Math.max(1, Math.min(limit, 100))));
    }

    public record CheckOutput(DatasetMeta dataset, MedicationSafetyEngine.Result result) {}

    public CheckOutput check(TenantContext ctx, MedicationSafetyEngine.Request rq) {
        allow(ctx, CHECK_ROLES);
        var stored = tx.execute(ctx, () -> repo.findActive(ctx.tenantId()))
                .orElseThrow(() -> new StockException(Kind.NOT_CONFIGURED, "no medication safety dataset has been imported for this clinic (UNSET); nothing was checked"));
        SafetyDataset.Parsed ds;
        try { ds = SafetyDataset.parse(mapper.readTree(stored.content())); } catch (RuntimeException e) { throw new StockException(Kind.NOT_CONFIGURED, "the stored dataset cannot be read; re-import it"); }
        return new CheckOutput(stored.meta(), MedicationSafetyEngine.check(ds, rq));
    }

    private static String sha256(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
