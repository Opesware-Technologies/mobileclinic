package com.opeshealth.research_ctms.application;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.domain.PharmacyIngest;
import com.opeshealth.research_ctms.domain.ResearchExportPolicy;
import com.opeshealth.research_ctms.domain.ScrubbingLogExport;
import com.opeshealth.research_ctms.domain.StudySalts;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import tools.jackson.databind.JsonNode;

/** Module 81 behaviours (D1610-D1616): idempotent pharmacy dispensation ingest, study-salt rotation, scrubbing-log export. Nothing licenses, sells or pays out data. */
public class PharmacyIngestService {
    public static final Set<String> INGEST = Set.of("admin", "research_officer");
    public static final Set<String> ROTATE = Set.of("admin");
    private static final SecureRandom RANDOM = new SecureRandom();

    public record IngestOutcome(int ingestedCount, int skippedDuplicatesCount, boolean deadLettered, List<String> errors) {}
    public record RotationOutcome(String protocolId, int keyVersion, Instant rotatedAt) {}

    private final TenantScopedTransactions tx;
    private final ResearchRepository repo;
    private final ResearchEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private final String masterKey;
    private final BigDecimal unitPrice;

    /** masterKey: configuration only (blank => rotation refuses); unitPrice: configured, null => costs stay null (no invented prices). */
    public PharmacyIngestService(TenantScopedTransactions tx, ResearchRepository repo, ResearchEvents events, IdempotencyKeys idempotency, Clock clock, String masterKey, BigDecimal unitPrice) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock; this.masterKey = masterKey; this.unitPrice = unitPrice;
    }

    public static final int MAX_DISPENSES = 5_000;

    /**
     * The facility every record of this call is written to, authorised BEFORE any write. An explicit facilityId must be accessible to the actor. When omitted: a facility-scoped actor
     * with exactly one facility gets that one; in every other case the call is rejected (400 / 403). There is no default facility (D1658): a tenant-wide actor must name one.
     */
    static String effectiveFacility(TenantContext ctx, String requested) {
        if (requested != null && !requested.isBlank()) {
            String f = requested.trim();
            if (f.length() > 64) throw new ResearchException(Kind.INVALID, "facilityId must be at most 64 characters");
            if (!ctx.canAccessFacility(f)) throw new ResearchException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return f;
        }
        var allowed = ctx.allowedFacilityIds();
        if (allowed.contains(TenantContext.ALL_FACILITIES)) throw new ResearchException(Kind.INVALID, "facilityId is required");
        if (allowed.isEmpty()) throw new ResearchException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        if (allowed.size() == 1) return allowed.iterator().next();
        throw new ResearchException(Kind.INVALID, "facilityId is required for an actor with access to several facilities");
    }

    public IngestOutcome ingest(TenantContext ctx, JsonNode bundle, String requestedFacilityId, String key) {
        role(ctx, INGEST);
        final String facilityId = effectiveFacility(ctx, requestedFacilityId);
        return tx.execute(ctx, () -> {
            String material = "ingest|" + facilityId + "|" + bundle;
            var prior = replay(ctx, key, material);
            if (prior != null) return decode(prior);
            var parsed = PharmacyIngest.parse(bundle, facilityId, unitPrice);
            if (parsed.records().size() > MAX_DISPENSES) throw new ResearchException(Kind.INVALID, "a bundle may carry at most " + MAX_DISPENSES + " MedicationDispense resources");
            Set<String> keys = parsed.records().stream().map(PharmacyIngest.Record::fhirExternalKey).filter(k -> k != null).collect(Collectors.toSet());
            var result = PharmacyIngest.ingest(parsed, repo.knownIngestKeys(ctx.tenantId(), keys));
            int ingested = result.ingestedCount(), skipped = result.skippedDuplicatesCount();
            if (result.deadLettered()) {
                String id = UUID.randomUUID().toString();
                repo.insertIngestDeadLetter(ctx.tenantId(), id, facilityId, new tools.jackson.databind.json.JsonMapper().writeValueAsString(result.errors()), com.opeshealth.platform.application.IdempotencyKeys.sha256(String.valueOf(bundle)));
                events.publish(ctx, facilityId, id, "pharmacy_ingest", "research_ctms.pharmacy_ingest.dead_lettered", "{\"id\":\"" + id + "\"}");
            } else {
                Instant now = Instant.now(clock);
                for (var r : result.accepted()) {
                    String id = UUID.randomUUID().toString();
                    // a concurrent transaction may have claimed the key since knownIngestKeys: then this record is a duplicate, not an ingest
                    if (r.fhirExternalKey() != null && !repo.insertIngestKey(ctx.tenantId(), r.fhirExternalKey(), r.facilityId(), id)) { ingested--; skipped++; continue; }
                    repo.insertDispensation(ctx.tenantId(), id, r, now, ctx.actorId());
                }
                events.publish(ctx, facilityId, UUID.randomUUID().toString(), "pharmacy_ingest", "research_ctms.pharmacy_ingest.ingested", "{\"ingested\":" + ingested + ",\"skipped\":" + skipped + "}");
            }
            var outcome = new IngestOutcome(ingested, skipped, result.deadLettered(), result.errors());
            remember(ctx, key, material, encode(outcome));
            return outcome;
        });
    }

    private static final tools.jackson.databind.json.JsonMapper MAPPER = new tools.jackson.databind.json.JsonMapper();

    /** The original outcome is kept in the idempotency record (base64url of its JSON: the record's body is {"id": ...}, a plain string). */
    private static String encode(IngestOutcome o) {
        return "o1:" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(MAPPER.writeValueAsString(o).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private static IngestOutcome decode(String stored) {
        if (!stored.startsWith("o1:")) return new IngestOutcome(0, 0, false, List.of("replayed")); // record written before outcomes were kept
        JsonNode n = MAPPER.readTree(new String(java.util.Base64.getUrlDecoder().decode(stored.substring(3)), java.nio.charset.StandardCharsets.UTF_8));
        List<String> errs = new java.util.ArrayList<>();
        n.path("errors").forEach(e -> errs.add(e.asString("")));
        return new IngestOutcome(n.path("ingestedCount").asInt(), n.path("skippedDuplicatesCount").asInt(), n.path("deadLettered").asBoolean(), errs);
    }

    /** Rotation: version n+1, the retired salt is overwritten (D1616) but the rotation (version, actor, time) is kept insert-only. */
    public RotationOutcome rotate(TenantContext ctx, String protocolId, String key) {
        role(ctx, ROTATE);
        if (masterKey == null || masterKey.isBlank()) throw new ResearchException(Kind.INVALID, "study salt master key is not configured");
        return tx.execute(ctx, () -> {
            String id = StudySalts.cleanProtocol(protocolId);
            String material = "rotate|" + id;
            var prior = replay(ctx, key, material);
            Instant now = Instant.now(clock);
            if (prior != null) return new RotationOutcome(id, Integer.parseInt(prior), now);
            var current = repo.findSalt(ctx.tenantId(), id, true).orElseGet(() -> {
                var init = StudySalts.initial(id, masterKey);
                repo.upsertSalt(ctx.tenantId(), init, ctx.actorId());
                repo.insertSaltRotation(ctx.tenantId(), id, 1, ctx.actorId());
                return init;
            });
            byte[] b = new byte[16];
            RANDOM.nextBytes(b);
            var next = StudySalts.rotate(current, HexFormat.of().formatHex(b));
            repo.upsertSalt(ctx.tenantId(), next, ctx.actorId());
            repo.insertSaltRotation(ctx.tenantId(), id, next.keyVersion(), ctx.actorId());
            events.publish(ctx, null, id, "study_salt", "research_ctms.study_salt.rotated", "{\"protocolId\":\"" + id.replace("\"", "") + "\",\"keyVersion\":" + next.keyVersion() + "}");
            remember(ctx, key, material, String.valueOf(next.keyVersion()));
            return new RotationOutcome(id, next.keyVersion(), now);
        });
    }

    public String exportScrubbing(TenantContext ctx, boolean csv) {
        if (ResearchExportPolicy.decideDeidentified(ctx.roles()) != ResearchExportPolicy.Decision.ALLOW) throw new ResearchException(Kind.FORBIDDEN, "role not permitted");
        return tx.execute(ctx, () -> {
            var logs = repo.allScrubbing(ctx.tenantId(), 10000);
            events.publish(ctx, null, UUID.randomUUID().toString(), "scrubbing_log", "research_ctms.scrubbing_log.exported", "{\"entries\":" + logs.size() + ",\"format\":\"" + (csv ? "csv" : "json") + "\"}");
            return csv ? ScrubbingLogExport.csv(logs) : ScrubbingLogExport.json(logs, Instant.now(clock));
        });
    }

    private String replay(TenantContext ctx, String key, String material) {
        if (key == null || idempotency == null) return null;
        var prior = idempotency.find(ctx.tenantId(), key);
        if (prior.isEmpty()) return null;
        if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new ResearchException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
        return prior.get().resultId();
    }

    private void remember(TenantContext ctx, String key, String material, String resultId) {
        if (key != null && idempotency != null) idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), resultId);
    }

    private static void role(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new ResearchException(Kind.FORBIDDEN, "role not permitted");
    }
}
