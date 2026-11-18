package com.opeshealth.research_ctms.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.research_ctms.application.FhirIngestRepository.DeadLetter;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.domain.FhirDispenseIngest;
import com.opeshealth.research_ctms.domain.FhirDispenseIngest.Dispense;
import com.opeshealth.research_ctms.domain.ResearchExportPolicy;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/**
 * Module 86 FHIR R4 bundle ingest with dead-letter queue and replay (BR-021, D1650). Port of {@code offlineSqlEngine.ingestFhirR4Bundle / replayFhirDeadLetter / dismissFhirDeadLetter}: a bundle that fails
 * validation is stored whole in the dead-letter queue (status pending_replay) and nothing is ingested; a valid bundle is ingested idempotently (a dispense whose {@code facility::id} key is known is skipped). A pending entry
 * can be replayed (optionally with a corrected bundle) or dismissed; both clear the stored payload. Role: FHIR_INGEST ({@link ResearchExportPolicy}), checked before anything else.
 */
public class FhirIngestService {
    public static final int MAX_DISPENSES = 5_000;
    /** Tenant audit-trail action. The TypeScript wrote DISPENSATION_AUDIT to the platform master log; that action exists only on the platform chain, which a tenant actor cannot write (D1657). */
    static final String AUDIT_ACTION = "IMPORT_DATA";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** {@code deadLetterId} is set when the bundle was rejected. */
    public record Outcome(int ingestedCount, int skippedDuplicatesCount, List<String> recordIds, String deadLetterId, List<String> errors) {
        public boolean rejected() { return deadLetterId != null || !errors.isEmpty(); }
    }

    private final TenantScopedTransactions tx;
    private final FhirIngestRepository repo;
    private final ResearchEvents events;
    private final IdempotencyKeys idempotency;
    private final AuditRecorder audit;
    private final Clock clock;

    public FhirIngestService(TenantScopedTransactions tx, FhirIngestRepository repo, ResearchEvents events, IdempotencyKeys idempotency, AuditRecorder audit, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.audit = audit; this.clock = clock;
    }

    public static boolean permitted(TenantContext ctx) { return ResearchExportPolicy.hasPermission(ctx.roles(), ResearchExportPolicy.FHIR_INGEST); }

    public static void requireRole(TenantContext ctx) {
        if (!permitted(ctx)) throw new ResearchException(Kind.FORBIDDEN, "role not permitted");
    }

    public Outcome ingest(TenantContext ctx, String facilityId, String facilityRegion, Object bundle, String key) {
        requireRole(ctx);
        if (key == null || key.isBlank()) throw new ResearchException(Kind.INVALID, "Idempotency-Key header is required");
        if (facilityId == null || facilityId.isBlank()) throw new ResearchException(Kind.INVALID, "facilityId is required");
        if (facilityId.length() > 64) throw new ResearchException(Kind.INVALID, "facilityId must be at most 64 characters");
        if (facilityRegion != null && (facilityRegion.isBlank() || facilityRegion.length() > 80)) throw new ResearchException(Kind.INVALID, "facilityRegion must be 1 to 80 characters when given");
        if (!ctx.canAccessFacility(facilityId)) throw new ResearchException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        String payloadJson = json(bundle);
        String hash = IdempotencyKeys.sha256("fhir-ingest|" + facilityId + "|" + facilityRegion + "|" + payloadJson);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!ctx.canAccessFacility(facilityId)) throw new ResearchException(Kind.FACILITY_FORBIDDEN, "facility not allowed");   // D521: the replay re-checks the facility
                if (!prior.get().requestHash().equals(hash)) throw new ResearchException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return decode(prior.get().resultId());
            }
            Instant now = now();
            var parsed = FhirDispenseIngest.parse(bundle, facilityId, facilityRegion);
            Outcome out;
            if (!parsed.errors().isEmpty()) {
                String id = "FHIR-DLQ-" + UUID.randomUUID();
                repo.insertDeadLetter(ctx.tenantId(), id, facilityId, now, ctx.actorId(), parsed.errors(), payloadJson);
                events.publish(ctx, facilityId, id, "fhir_dead_letter", "research_ctms.fhir_dead_letter.created", "{\"deadLetterId\":\"" + id + "\"}");
                out = new Outcome(0, 0, List.of(), id, parsed.errors());
            } else {
                out = store(ctx, facilityId, parsed.records(), now);
                events.publish(ctx, facilityId, "FHIR-ING-" + UUID.randomUUID(), "fhir_ingest", "research_ctms.fhir_ingest.completed", "{\"ingestedCount\":" + out.ingestedCount() + ",\"skippedDuplicatesCount\":" + out.skippedDuplicatesCount() + "}");
                audit.record(ctx, facilityId, AUDIT_ACTION, null, "FHIR bundle ingested: " + out.ingestedCount() + " new, " + out.skippedDuplicatesCount() + " duplicate(s) skipped");
            }
            idempotency.remember(ctx.tenantId(), key, hash, encode(out));
            return out;
        });
    }

    private Outcome store(TenantContext ctx, String facilityId, List<Dispense> records, Instant now) {
        if (records.size() > MAX_DISPENSES) throw new ResearchException(Kind.INVALID, "a bundle may carry at most " + MAX_DISPENSES + " MedicationDispense resources");
        Set<String> keys = new HashSet<>();
        for (Dispense d : records) if (d.externalKey() != null) keys.add(d.externalKey());
        Set<String> known = new HashSet<>(repo.knownExternalKeys(ctx.tenantId(), keys));
        List<String> ids = new ArrayList<>();
        int skipped = 0;
        for (Dispense d : records) {
            if (d.externalKey() != null && known.contains(d.externalKey())) { skipped++; continue; }
            String id = "fhir-disp-" + UUID.randomUUID();
            if (repo.insertDispense(ctx.tenantId(), id, facilityId, d, ctx.actorId(), now)) {
                ids.add(id);
                if (d.externalKey() != null) known.add(d.externalKey());
            } else {
                skipped++;
            }
        }
        return new Outcome(ids.size(), skipped, List.copyOf(ids), null, List.of());
    }

    public List<DeadLetter> list(TenantContext ctx, String status, String cursor, int limit) {
        requireRole(ctx);
        return tx.execute(ctx, () -> repo.deadLetters(ctx.tenantId(), status, cursor, Math.max(1, Math.min(limit, 200))).stream().filter(d -> ctx.canAccessFacility(d.facilityId())).toList());
    }

    public DeadLetter get(TenantContext ctx, String id) {
        requireRole(ctx);
        return tx.execute(ctx, () -> visible(ctx, id));
    }

    private DeadLetter visible(TenantContext ctx, String id) {
        DeadLetter d = repo.findDeadLetter(ctx.tenantId(), id).orElseThrow(() -> new ResearchException(Kind.NOT_FOUND, "dead-letter entry not found"));
        if (!ctx.canAccessFacility(d.facilityId())) throw new ResearchException(Kind.NOT_FOUND, "dead-letter entry not found");
        return d;
    }

    /** Replays a pending entry, with its stored bundle or a corrected one. A bundle that still fails leaves the entry pending and reports the errors. */
    public Outcome replay(TenantContext ctx, String id, Object correctedBundle, String key) {
        requireRole(ctx);
        if (key == null || key.isBlank()) throw new ResearchException(Kind.INVALID, "Idempotency-Key header is required");
        String hash = IdempotencyKeys.sha256("fhir-replay|" + id + "|" + (correctedBundle == null ? "" : json(correctedBundle)));
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                visible(ctx, id);   // D521: the replay re-checks the facility of the entry
                if (!prior.get().requestHash().equals(hash)) throw new ResearchException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return decode(prior.get().resultId());
            }
            DeadLetter d = visible(ctx, id);   // facility re-checked for the entry's own facility
            if (!"pending_replay".equals(d.status())) throw new ResearchException(Kind.VERSION_CONFLICT, "dead-letter entry is not pending replay");
            Object payload = correctedBundle;
            if (payload == null) {
                String stored = repo.pendingPayload(ctx.tenantId(), id).orElseThrow(() -> new ResearchException(Kind.INVALID, "no stored payload: supply a corrected bundle"));
                payload = JSON.readValue(stored, Object.class);
            }
            Instant now = now();
            var parsed = FhirDispenseIngest.parse(payload, d.facilityId(), null);
            Outcome out;
            if (!parsed.errors().isEmpty()) {
                out = new Outcome(0, 0, List.of(), null, parsed.errors());
            } else {
                out = store(ctx, d.facilityId(), parsed.records(), now);
                if (!repo.resolveDeadLetter(ctx.tenantId(), id, "replayed", ctx.actorId(), now)) throw new ResearchException(Kind.VERSION_CONFLICT, "dead-letter entry changed concurrently");
                events.publish(ctx, d.facilityId(), id, "fhir_dead_letter", "research_ctms.fhir_dead_letter.replayed", "{\"deadLetterId\":\"" + id + "\",\"ingestedCount\":" + out.ingestedCount() + "}");
                audit.record(ctx, d.facilityId(), AUDIT_ACTION, id, "FHIR dead-letter replayed: " + out.ingestedCount() + " new, " + out.skippedDuplicatesCount() + " duplicate(s) skipped");
            }
            idempotency.remember(ctx.tenantId(), key, hash, encode(out));
            return out;
        });
    }

    public DeadLetter dismiss(TenantContext ctx, String id) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            DeadLetter d = visible(ctx, id);
            if (!repo.resolveDeadLetter(ctx.tenantId(), id, "dismissed", ctx.actorId(), now())) throw new ResearchException(Kind.VERSION_CONFLICT, "dead-letter entry is not pending replay");
            events.publish(ctx, d.facilityId(), id, "fhir_dead_letter", "research_ctms.fhir_dead_letter.dismissed", "{\"deadLetterId\":\"" + id + "\"}");
            return repo.findDeadLetter(ctx.tenantId(), id).orElse(d);
        });
    }

    private static String json(Object o) {
        try { return JSON.writeValueAsString(o); } catch (RuntimeException e) { throw new ResearchException(Kind.INVALID, "body is not valid JSON"); }
    }

    /** The original outcome is kept in the idempotency record as base64url of its JSON: the record's body is {"id": ...}, a plain string that must not need escaping. */
    private static String encode(Outcome o) {
        return "o1:" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(JSON.writeValueAsString(o).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static Outcome decode(String s) {
        return JSON.readValue(new String(java.util.Base64.getUrlDecoder().decode(s.substring(3)), java.nio.charset.StandardCharsets.UTF_8), Outcome.class);
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
}
