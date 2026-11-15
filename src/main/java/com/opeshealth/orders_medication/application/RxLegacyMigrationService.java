package com.opeshealth.orders_medication.application;

import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.Rx;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Maps the two OLD generic prescription tables ({@code orders_medication.prescriptions} and {@code orders_medication.medication_orders}, V4000 JSON documents) into the new order records.
 * Every record keeps its provenance (origin = the source table, legacy_ref = the old id, migrated_at). The mapping never guesses: a document without a consultation (encounterId), a patient,
 * a facility or at least one usable line is REJECTED with the reason, not repaired. Imported records are closed history (state dispensed, no pharmacist verification on file, no stock record):
 * they can never be dispensed or returned again, so importing cannot move stock or create an invoice. Idempotent (legacy_ref is unique per origin); a re-run reports them as skipped.
 */
public class RxLegacyMigrationService {
    public static final String MODULE = "orders_medication.prescription_orders";
    static final String ACTOR = "legacy-import";

    /** One old document. */
    public record LegacyDoc(String id, String facilityId, String dataJson) {}

    /** Port over the old tables (same module; read inside the caller's tenant transaction). */
    public interface LegacyReader {
        /** Documents of {@code source} ("prescriptions" or "medication_orders") with id greater than {@code afterId}, ordered by id. */
        List<LegacyDoc> read(String tenantId, String source, String afterId, int limit);
    }

    private final TenantScopedTransactions tx;
    private final RxRepository repo;
    private final LegacyReader reader;
    private final MigrationRuns runs;
    private final JsonMapper mapper;
    private final Clock clock;

    public RxLegacyMigrationService(TenantScopedTransactions tx, RxRepository repo, LegacyReader reader, MigrationRuns runs, JsonMapper mapper, Clock clock) {
        this.tx = tx; this.repo = repo; this.reader = reader; this.runs = runs; this.mapper = mapper; this.clock = clock;
    }

    public Reconciliation.Report run(TenantContext ctx, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new StockException(Kind.FORBIDDEN, "role not permitted");
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            List<Reconciliation.EntityReport> reports = new ArrayList<>();
            reports.add(one(ctx, runId, now, dryRun, "prescriptions", Rx.Origin.LEGACY_PRESCRIPTIONS));
            reports.add(one(ctx, runId, now, dryRun, "medication_orders", Rx.Origin.LEGACY_MEDICATION_ORDERS));
            var report = new Reconciliation.Report(runId, MODULE, dryRun, null, reports, Reconciliation.reconciled(reports));
            runs.save(ctx.tenantId(), runId, MODULE, null, ctx.actorId(), dryRun, report);
            return report;
        });
    }

    private Reconciliation.EntityReport one(TenantContext ctx, String runId, Instant now, boolean dryRun, String source, Rx.Origin origin) {
        List<LegacyDoc> docs = new ArrayList<>();
        String after = "";
        while (docs.size() <= Reconciliation.MAX_RECORDS) {
            List<LegacyDoc> page = reader.read(ctx.tenantId(), source, after, 500);
            if (page.isEmpty()) break;
            docs.addAll(page);
            after = page.get(page.size() - 1).id();
        }
        if (docs.size() > Reconciliation.MAX_RECORDS) throw new StockException(Kind.INVALID, "at most " + Reconciliation.MAX_RECORDS + " records per source per run");
        EntityRun er = new EntityRun(source, docs.size());
        for (LegacyDoc d : docs) {
            try {
                Rx.Order o = map(d, origin, now);
                if (!ctx.canAccessFacility(o.facilityId())) { er.reject(d.id(), "facility not allowed for the caller"); continue; }
                String line = "RX|" + origin.db() + "|" + d.id() + "|" + o.encounterId() + "|" + o.patientId() + "|" + o.lines().size();
                if (repoExists(ctx, origin, d.id())) { er.skip(line, line); continue; }
                if (!dryRun) repo.insert(ctx.tenantId(), o);
                er.imported(line, line);
            } catch (RuntimeException e) {
                er.reject(d.id(), e.getMessage());
            }
        }
        return er.finish();
    }

    private boolean repoExists(TenantContext ctx, Rx.Origin origin, String legacyId) {
        // the order id of an imported record is derived from its provenance, so existence is a primary-key lookup
        return repo.find(ctx.tenantId(), orderId(origin, legacyId), false).isPresent();
    }

    static String orderId(Rx.Origin origin, String legacyId) {
        return UUID.nameUUIDFromBytes(("rx-legacy|" + origin.db() + "|" + legacyId).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }

    private Rx.Order map(LegacyDoc d, Rx.Origin origin, Instant now) {
        Reconciliation.validId(d.id());
        if (d.facilityId() == null || d.facilityId().isBlank()) throw new IllegalArgumentException("facilityId is missing on the old record");
        JsonNode n;
        try {
            n = mapper.readTree(d.dataJson());
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("the old record is not readable JSON");
        }
        String patientId = text(n, "patientId");
        String encounterId = text(n, "encounterId");
        if (patientId == null) throw new IllegalArgumentException("patientId is missing: not guessed");
        if (encounterId == null) throw new IllegalArgumentException("encounterId is missing: a prescription must be linked to a consultation, not guessed");
        JsonNode arr = first(n, "items", "lines", "prescriptions", "medications");
        if (arr == null || !arr.isArray() || arr.isEmpty()) throw new IllegalArgumentException("no prescription lines found (looked for items, lines, prescriptions, medications)");
        List<Rx.Line> lines = new ArrayList<>();
        for (JsonNode l : arr) {
            String med = first(l, "medicationId", "itemId", "drugId") == null ? null : first(l, "medicationId", "itemId", "drugId").asString();
            String name = first(l, "medicationName", "name", "drugName") == null ? null : first(l, "medicationName", "name", "drugName").asString();
            JsonNode q = first(l, "quantity", "quantityOrdered", "quantityDispensed");
            if (med == null || med.isBlank() || name == null || name.isBlank() || q == null || !q.isNumber() || q.asDouble() != Math.rint(q.asDouble()) || q.asInt() <= 0)
                throw new IllegalArgumentException("line " + lines.size() + " lacks a medication id, a name or a whole quantity greater than 0");
            JsonNode dur = first(l, "durationDays", "duration");
            int days = dur != null && dur.isNumber() && dur.asInt() >= 0 ? dur.asInt() : 0;
            int qty = q.asInt();
            // history: the old system treated the quantity as supplied; it is kept as ordered AND dispensed so the closed record is internally consistent
            lines.add(new Rx.Line(lines.size(), med, name, str(l, "dosage"), str(l, "frequency"), days, qty, qty, 0, str(l, "instructions")));
        }
        return new Rx.Order(orderId(origin, d.id()), d.facilityId(), patientId, encounterId, Rx.State.DISPENSED, origin, null, null, null, null, null, null, null, d.id(), now, ACTOR, now, now, 1, lines);
    }

    private static JsonNode first(JsonNode n, String... names) {
        for (String f : names) if (n != null && n.has(f) && !n.get(f).isNull()) return n.get(f);
        return null;
    }

    private static String text(JsonNode n, String f) {
        JsonNode v = first(n, f);
        return v == null || v.asString().isBlank() ? null : v.asString().trim();
    }

    private static String str(JsonNode n, String f) {
        JsonNode v = first(n, f);
        return v == null ? "" : v.asString();
    }
}
