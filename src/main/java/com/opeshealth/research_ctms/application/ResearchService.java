package com.opeshealth.research_ctms.application;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.application.ResearchRepository.LedgerEntry;
import com.opeshealth.research_ctms.application.ResearchRepository.Page;
import com.opeshealth.research_ctms.domain.DeidPipelines.*;
import com.opeshealth.research_ctms.domain.Licensing;
import com.opeshealth.research_ctms.domain.Licensing.*;
import com.opeshealth.research_ctms.domain.ResearchExportPolicy;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.*;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Research data-licensing agreements, scrubbing log and de-identification pipeline configuration (D46-D48). Nothing here exports or releases data; it only records agreements, money movements, audit entries and
 * configuration. Roles (placeholders until a research/finance role set exists): agreements and money are admin-managed; research_officer and saas_admin may read; the scrubbing log follows the existing
 * RESEARCH_DEID_EXPORT permission of {@link ResearchExportPolicy}.
 */
public class ResearchService {
    public static final Set<String> AGREEMENT_READ = Set.of("admin", "research_officer", "saas_admin");
    public static final Set<String> AGREEMENT_MANAGE = Set.of("admin");
    public static final Set<String> PIPELINE_READ = Set.of("admin", "research_officer", "saas_admin");
    public static final Set<String> PIPELINE_MANAGE = Set.of("admin", "research_officer");
    private static final SecureRandom RANDOM = new SecureRandom();

    public record AgreementInput(String facilityId, String facilityName, String facilityCode, LicenseType licenseType, Set<Purpose> purposes, Standard standard, Boolean enforceSafeHarbor, Boolean prohibitReidentification,
                                 Compensation model, Long cashPerHundredRecordsXaf, Integer hybridCashPercentage, Integer hybridInKindPercentage, String preferredPartnerId, InKindCategory preferredCategory) {}
    /** Null fields are left as they are (TypeScript merged only the fields it was given). */
    public record AgreementUpdate(LicenseType licenseType, Set<Purpose> purposes, Standard standard, Compensation model, Integer hybridCashPercentage, Integer hybridInKindPercentage, String preferredPartnerId, InKindCategory preferredCategory) {}
    public record ScrubbingInput(Operation operation, Category category, String categoryLabel, Format format, long recordCount, long piiFieldsScrubbedCount, String complianceStandard, List<String> rulesApplied,
                                 Validation validation, String certificateDigestShort, boolean zeroPhiAttested, Instant occurredAt) {}
    /** pseudonymSalt may be null on creation (a random one is generated) and on update (the stored one is kept). */
    public record PipelineInput(String name, String description, Origin origin, String pseudonymSalt, String pseudonymPrefix, Age age, Temporal temporal, Geo geo, StandardRules standardRules, List<RuleInput> customRules) {}
    public record RuleInput(String id, String name, String description, RuleType ruleType, String pattern, String replacement, Scope scope, boolean caseSensitive, boolean enabled) {}

    private final TenantScopedTransactions tx;
    private final ResearchRepository repo;
    private final ResearchEvents events;
    private final IdempotencyKeys idempotency;
    private final InKindCatalog catalog;
    private final Clock clock;
    private final com.opeshealth.platform.application.AuditRecorder audit;

    public ResearchService(TenantScopedTransactions tx, ResearchRepository repo, ResearchEvents events, IdempotencyKeys idempotency, InKindCatalog catalog, Clock clock) {
        this(tx, repo, events, idempotency, catalog, clock, com.opeshealth.platform.application.AuditRecorder.NONE);
    }

    public ResearchService(TenantScopedTransactions tx, ResearchRepository repo, ResearchEvents events, IdempotencyKeys idempotency, InKindCatalog catalog, Clock clock, com.opeshealth.platform.application.AuditRecorder audit) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.catalog = catalog; this.clock = clock; this.audit = audit;
    }

    /** For the controller: the pipeline-manage role check runs BEFORE the body is validated. */
    public static void requirePipelineManager(TenantContext ctx) { requireRole(ctx, PIPELINE_MANAGE); }

    public InKindCatalog catalog(TenantContext ctx) {
        requireRole(ctx, AGREEMENT_READ);
        return catalog;
    }

    // ---- licensing agreements ---------------------------------------------------------------------------------------------
    public Agreement createAgreement(TenantContext ctx, AgreementInput in, String key) {
        requireRole(ctx, AGREEMENT_MANAGE);
        requireFacility(ctx, in.facilityId());
        return tx.execute(ctx, () -> {
            String material = "agreement|" + in;
            var replay = replay(ctx, key, material);
            if (replay != null) return agreement(ctx, in.facilityId(), false);
            if (repo.findAgreement(ctx.tenantId(), in.facilityId(), false).isPresent()) throw new ResearchException(Kind.INVALID, "the facility already has a licensing agreement");
            partnerOrFail(in.preferredPartnerId());
            Agreement a = valid(() -> Agreement.draft(UUID.randomUUID().toString(), in.facilityId(), in.facilityName(), in.facilityCode(),
                    new Terms(in.licenseType(), in.purposes(), in.standard(), in.enforceSafeHarbor() == null || in.enforceSafeHarbor(), in.prohibitReidentification() == null || in.prohibitReidentification()),
                    new Compensating(in.model(), in.cashPerHundredRecordsXaf() == null ? 0 : in.cashPerHundredRecordsXaf(), in.hybridCashPercentage(), in.hybridInKindPercentage(), in.preferredPartnerId(), in.preferredCategory()), ctx.actorId(), now()));
            repo.insertAgreement(ctx.tenantId(), a);
            events.publish(ctx, a.facilityId(), a.id(), "licensing_agreement", "research_ctms.licence.created", "{\"agreementId\":\"" + a.id() + "\"}");
            remember(ctx, key, material, a.facilityId());
            return a;
        });
    }

    /** Compensation preferences may change at any time; the sealed terms only before signature (or while suspended). */
    public Agreement updateAgreement(TenantContext ctx, String facilityId, AgreementUpdate in) {
        requireRole(ctx, AGREEMENT_MANAGE);
        return tx.execute(ctx, () -> {
            Agreement before = agreement(ctx, facilityId, true);
            partnerOrFail(in.preferredPartnerId());
            Terms t = before.terms();
            Terms newTerms = valid(() -> new Terms(in.licenseType() == null ? t.licenseType() : in.licenseType(), in.purposes() == null ? t.purposesAllowed() : in.purposes(), in.standard() == null ? t.complianceStandard() : in.standard(), t.enforceSafeHarbor(), t.prohibitReidentification()));
            Compensating c = before.compensation();
            Compensating newComp = valid(() -> new Compensating(in.model() == null ? c.model() : in.model(), c.cashPerHundredRecordsXaf(), in.hybridCashPercentage() == null ? c.hybridCashPercentage() : in.hybridCashPercentage(),
                    in.hybridInKindPercentage() == null ? c.hybridInKindPercentage() : in.hybridInKindPercentage(), in.preferredPartnerId() == null ? c.preferredPartnerId() : in.preferredPartnerId(), in.preferredCategory() == null ? c.preferredCategory() : in.preferredCategory()));
            Agreement after = valid(() -> before.withTermsAndCompensation(newTerms, newComp));
            if (!repo.saveAgreement(ctx.tenantId(), before, after)) throw new ResearchException(Kind.VERSION_CONFLICT, "agreement changed concurrently");
            events.publish(ctx, facilityId, before.id(), "licensing_agreement", "research_ctms.licence.updated", "{\"agreementId\":\"" + before.id() + "\"}");
            return agreement(ctx, facilityId, false);
        });
    }

    public Agreement sign(TenantContext ctx, String facilityId, String signatoryName, String signatoryTitle) {
        requireRole(ctx, AGREEMENT_MANAGE);
        return tx.execute(ctx, () -> {
            Agreement before = agreement(ctx, facilityId, true);
            Agreement after = valid(() -> before.signed(signatoryName, signatoryTitle, now()));
            if (!repo.saveAgreement(ctx.tenantId(), before, after)) throw new ResearchException(Kind.VERSION_CONFLICT, "agreement changed concurrently");
            events.publish(ctx, facilityId, before.id(), "licensing_agreement", "research_ctms.licence.signed", "{\"agreementId\":\"" + before.id() + "\"}");
            return agreement(ctx, facilityId, false);
        });
    }

    /** Records an accrual of contributed de-identified records. Service-level only: no REST route may mint balance until the export flow that attests the record count is ported. */
    public Agreement accrueRecords(TenantContext ctx, String facilityId, long count) {
        requireRole(ctx, AGREEMENT_MANAGE);
        return tx.execute(ctx, () -> {
            Agreement before = agreement(ctx, facilityId, true);
            Agreement after = valid(() -> before.accrued(count));
            if (!repo.saveAgreement(ctx.tenantId(), before, after)) throw new ResearchException(Kind.VERSION_CONFLICT, "agreement changed concurrently");
            Instant at = now();
            repo.insertLedger(ctx.tenantId(), new LedgerEntry(UUID.randomUUID().toString(), facilityId, before.id(), "accrual", after.accruedBalanceXaf() - before.accruedBalanceXaf(), count, after.accruedBalanceXaf(),
                    reference(ctx, "ACC", at), null, null, null, null, null, null, null, null, ctx.actorId(), at));
            events.publish(ctx, facilityId, before.id(), "licensing_agreement", "research_ctms.licence.accrued", "{\"agreementId\":\"" + before.id() + "\",\"records\":" + count + "}");
            return agreement(ctx, facilityId, false);
        });
    }

    /**
     * Records a cash payout against the accrued balance. NO payment is executed: there is no mobile-money gateway; the entry is the instruction and its reference is a ledger reference, not a transaction id
     * (TypeScript printed a made-up "PAY-MOMO-..." reference as if a transfer had happened). Only the last four characters of the account are kept.
     */
    public LedgerEntry cashPayout(TenantContext ctx, String facilityId, long amountXaf, String payoutMethod, String accountDetails, String key) {
        requireRole(ctx, AGREEMENT_MANAGE);
        requireFacility(ctx, facilityId);
        return tx.execute(ctx, () -> {
            String material = "payout|" + facilityId + "|" + amountXaf + "|" + payoutMethod + "|" + IdempotencyKeys.sha256(String.valueOf(accountDetails));
            var replay = replay(ctx, key, material);
            if (replay != null) return ledgerEntry(ctx, facilityId, replay);
            if (payoutMethod == null || payoutMethod.isBlank() || payoutMethod.length() > 40) throw new ResearchException(Kind.INVALID, "payoutMethod is required (at most 40 characters)");
            if (accountDetails == null || accountDetails.isBlank()) throw new ResearchException(Kind.INVALID, "accountDetails is required");
            Agreement before = agreement(ctx, facilityId, true);
            Agreement after = valid(() -> before.cashPaid(amountXaf));
            if (!repo.saveAgreement(ctx.tenantId(), before, after)) throw new ResearchException(Kind.VERSION_CONFLICT, "agreement changed concurrently");
            Instant at = now();
            String d = accountDetails.trim();
            LedgerEntry e = new LedgerEntry(UUID.randomUUID().toString(), facilityId, before.id(), "cash_payout", amountXaf, 0, after.accruedBalanceXaf(), reference(ctx, "PAYOUT", at), payoutMethod.trim().toLowerCase(),
                    d.length() <= 4 ? d : "****" + d.substring(d.length() - 4), null, null, null, null, null, null, ctx.actorId(), at);
            repo.insertLedger(ctx.tenantId(), e);
            events.publish(ctx, facilityId, before.id(), "licensing_agreement", "research_ctms.licence.cash_payout_recorded", "{\"agreementId\":\"" + before.id() + "\",\"amountXaf\":" + amountXaf + "}");
            remember(ctx, key, material, e.id());
            return e;
        });
    }

    public LedgerEntry claimInKind(TenantContext ctx, String facilityId, String productId, int quantity, String key) {
        requireRole(ctx, AGREEMENT_MANAGE);
        requireFacility(ctx, facilityId);
        return tx.execute(ctx, () -> {
            String material = "claim|" + facilityId + "|" + productId + "|" + quantity;
            var replay = replay(ctx, key, material);
            if (replay != null) return ledgerEntry(ctx, facilityId, replay);
            Product product = catalog.product(productId).orElseThrow(() -> new ResearchException(Kind.NOT_FOUND, "product not found in the in-kind catalogue"));
            Claim claim = valid(() -> Licensing.claim(product, quantity));
            Agreement before = agreement(ctx, facilityId, true);
            Agreement after = valid(() -> before.inKindClaimed(claim.totalValueXaf()));
            if (!repo.saveAgreement(ctx.tenantId(), before, after)) throw new ResearchException(Kind.VERSION_CONFLICT, "agreement changed concurrently");
            Instant at = now();
            long seq = repo.nextSequence(ctx.tenantId(), "tracking", Licensing.trackingPrefix(product.partnerId()), 10000);
            // TypeScript used a fixed five days; the partner's own lead time is in the catalogue
            int lead = catalog.partner(product.partnerId()).map(Partner::deliveryLeadDays).orElseThrow(() -> new ResearchException(Kind.INVALID, "unknown partner"));
            LedgerEntry e = new LedgerEntry(UUID.randomUUID().toString(), facilityId, before.id(), "in_kind_claim", claim.totalValueXaf(), claim.recordsDeducted(), after.accruedBalanceXaf(),
                    Licensing.trackingPrefix(product.partnerId()) + "-CMR-" + seq + "-SHIP", null, null, product.id(), product.name(), product.partnerName(), quantity, "in_transit", at.plus(lead, ChronoUnit.DAYS), ctx.actorId(), at);
            repo.insertLedger(ctx.tenantId(), e);
            events.publish(ctx, facilityId, before.id(), "licensing_agreement", "research_ctms.licence.in_kind_claimed", "{\"agreementId\":\"" + before.id() + "\",\"productId\":\"" + product.id() + "\",\"quantity\":" + quantity + "}");
            remember(ctx, key, material, e.id());
            return e;
        });
    }

    public Agreement getAgreement(TenantContext ctx, String facilityId) {
        requireRole(ctx, AGREEMENT_READ);
        return tx.execute(ctx, () -> agreement(ctx, facilityId, false));
    }

    public Page<Agreement> agreements(TenantContext ctx, String cursor, int limit) {
        requireRole(ctx, AGREEMENT_READ);
        return tx.execute(ctx, () -> repo.agreements(ctx.tenantId(), ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    public Page<LedgerEntry> ledger(TenantContext ctx, String facilityId, String cursor, int limit) {
        requireRole(ctx, AGREEMENT_READ);
        return tx.execute(ctx, () -> {
            agreement(ctx, facilityId, false);
            return repo.ledger(ctx.tenantId(), facilityId, cursor, bounded(limit));
        });
    }

    // ---- scrubbing log -----------------------------------------------------------------------------------------------------
    public Entry recordScrubbing(TenantContext ctx, ScrubbingInput in) {
        requireScrubbing(ctx);
        return tx.execute(ctx, () -> {
            Instant at = in.occurredAt() == null ? now() : in.occurredAt().truncatedTo(ChronoUnit.MICROS);
            String day = at.atZone(ZoneOffset.UTC).toLocalDate().toString().replace("-", "");
            long seq = repo.nextSequence(ctx.tenantId(), "scrub", day, 101);
            Entry e = valid(() -> new Entry(Entry.logId(at, seq), at, in.operation(), in.category(), in.categoryLabel(), in.format(), in.recordCount(), in.piiFieldsScrubbedCount(), in.complianceStandard(), in.rulesApplied(),
                    in.validation(), in.certificateDigestShort(), in.zeroPhiAttested(), ctx.actorId()));
            repo.insertScrubbing(ctx.tenantId(), e);
            events.publish(ctx, null, e.logId(), "scrubbing_log", "research_ctms.scrubbing_log.recorded", "{\"logId\":\"" + e.logId() + "\"}");
            return e;
        });
    }

    public Page<Entry> scrubbingLog(TenantContext ctx, Category category, Operation operation, String cursor, int limit) {
        requireScrubbing(ctx);
        return tx.execute(ctx, () -> repo.scrubbing(ctx.tenantId(), category, operation, cursor, bounded(limit)));
    }

    // ---- de-identification pipelines ---------------------------------------------------------------------------------------
    public Pipeline savePipeline(TenantContext ctx, PipelineInput in, String key) {
        requireRole(ctx, PIPELINE_MANAGE);
        return tx.execute(ctx, () -> {
            String material = "pipeline|" + new PipelineInput(in.name(), in.description(), in.origin(), IdempotencyKeys.sha256(String.valueOf(in.pseudonymSalt())), in.pseudonymPrefix(), in.age(), in.temporal(), in.geo(), in.standardRules(), in.customRules());
            var replay = replay(ctx, key, material);
            if (replay != null) return pipeline(ctx, replay, false);
            Instant now = now();
            Pipeline p = valid(() -> new Pipeline(UUID.randomUUID().toString(), in.name(), in.description(), in.origin(), salt(in.pseudonymSalt()), in.pseudonymPrefix(), in.age(), in.temporal(), in.geo(), in.standardRules(),
                    rules(in.customRules()), ctx.actorId(), now, now, null, 1));
            if (repo.liveNameTaken(ctx.tenantId(), p.name(), null)) throw new ResearchException(Kind.INVALID, "a pipeline with this name already exists");
            repo.insertPipeline(ctx.tenantId(), p);
            events.publish(ctx, null, p.id(), "deid_pipeline", "research_ctms.pipeline.saved", "{\"pipelineId\":\"" + p.id() + "\"}");
            remember(ctx, key, material, p.id());
            return p;
        });
    }

    /** Updates the pipeline in place. {@code expectedVersion} (If-Match) is required: 428 without it, 412 when the stored version differs. Audited. */
    public Pipeline updatePipeline(TenantContext ctx, String id, PipelineInput in, Long expectedVersion) {
        requireRole(ctx, PIPELINE_MANAGE);
        if (expectedVersion == null) throw new ResearchException(Kind.PRECONDITION_REQUIRED, "If-Match with the pipeline version is required");
        return tx.execute(ctx, () -> {
            Pipeline before = pipeline(ctx, id, true);
            if (before.version() != expectedVersion) throw new ResearchException(Kind.PRECONDITION_FAILED, "the pipeline changed; reload it");
            if (before.retired()) throw new ResearchException(Kind.INVALID, "a retired pipeline cannot be changed");
            Pipeline after = valid(() -> new Pipeline(id, in.name(), in.description(), before.origin(), in.pseudonymSalt() == null || in.pseudonymSalt().isBlank() ? before.pseudonymSalt() : in.pseudonymSalt(), in.pseudonymPrefix(), in.age(),
                    in.temporal(), in.geo(), in.standardRules(), rules(in.customRules()), before.createdByActor(), before.createdAt(), now(), null, before.version()));
            if (repo.liveNameTaken(ctx.tenantId(), after.name(), id)) throw new ResearchException(Kind.INVALID, "a pipeline with this name already exists");
            if (!repo.savePipeline(ctx.tenantId(), before, after)) throw new ResearchException(Kind.VERSION_CONFLICT, "pipeline changed concurrently");
            events.publish(ctx, null, id, "deid_pipeline", "research_ctms.pipeline.saved", "{\"pipelineId\":\"" + id + "\"}");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", id, "De-identification pipeline " + id + " updated (version " + before.version() + ")");
            return pipeline(ctx, id, false);
        });
    }

    /** Replaces the TypeScript hard delete of custom pipelines. */
    public Pipeline retirePipeline(TenantContext ctx, String id) {
        requireRole(ctx, PIPELINE_MANAGE);
        return tx.execute(ctx, () -> {
            Pipeline before = pipeline(ctx, id, true);
            Pipeline after = valid(() -> before.retire(now()));
            if (!repo.savePipeline(ctx.tenantId(), before, after)) throw new ResearchException(Kind.VERSION_CONFLICT, "pipeline changed concurrently");
            events.publish(ctx, null, id, "deid_pipeline", "research_ctms.pipeline.retired", "{\"pipelineId\":\"" + id + "\"}");
            return pipeline(ctx, id, false);
        });
    }

    public Pipeline getPipeline(TenantContext ctx, String id) {
        requireRole(ctx, PIPELINE_READ);
        return tx.execute(ctx, () -> pipeline(ctx, id, false));
    }

    public Page<Pipeline> pipelines(TenantContext ctx, Origin origin, boolean includeRetired, String cursor, int limit) {
        requireRole(ctx, PIPELINE_READ);
        return tx.execute(ctx, () -> repo.pipelines(ctx.tenantId(), origin, includeRetired, cursor, bounded(limit)));
    }

    // ---- helpers -----------------------------------------------------------------------------------------------------------
    private Agreement agreement(TenantContext ctx, String facilityId, boolean forUpdate) {
        requireFacility(ctx, facilityId);
        return repo.findAgreement(ctx.tenantId(), facilityId, forUpdate).orElseThrow(() -> new ResearchException(Kind.NOT_FOUND, "licensing agreement not found"));
    }

    private LedgerEntry ledgerEntry(TenantContext ctx, String facilityId, String id) {
        return repo.findLedger(ctx.tenantId(), facilityId, id).orElseThrow(() -> new ResearchException(Kind.NOT_FOUND, "ledger entry not found"));
    }

    private Pipeline pipeline(TenantContext ctx, String id, boolean forUpdate) {
        return repo.findPipeline(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new ResearchException(Kind.NOT_FOUND, "pipeline not found"));
    }

    private void partnerOrFail(String partnerId) {
        if (partnerId != null && catalog.partner(partnerId).isEmpty()) throw new ResearchException(Kind.INVALID, "unknown preferredPartnerId");
    }

    private static String salt(String given) {
        if (given != null && !given.isBlank()) return given;
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    private static List<CustomRule> rules(List<RuleInput> in) {
        if (in == null) return List.of();
        return in.stream().map(r -> new CustomRule(r.id() == null || r.id().isBlank() ? UUID.randomUUID().toString() : r.id(), r.name(), r.description(), r.ruleType(), r.pattern(), r.replacement(), r.scope(), r.caseSensitive(), r.enabled())).toList();
    }

    private String reference(TenantContext ctx, String prefix, Instant at) {
        String year = String.valueOf(at.atZone(ZoneOffset.UTC).getYear());
        return prefix + "-" + year + "-" + String.format("%06d", repo.nextSequence(ctx.tenantId(), "ref-" + prefix.toLowerCase(), year, 1));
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

    private static <T> T valid(Supplier<T> s) {
        try {
            return s.get();
        } catch (LicensingValidationException | ScrubbingValidationException | PipelineValidationException | IllegalArgumentException | ArithmeticException e) {
            throw new ResearchException(Kind.INVALID, e instanceof ArithmeticException ? "amount out of range" : e.getMessage());
        }
    }

    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (facilityId == null || !ctx.canAccessFacility(facilityId)) throw new ResearchException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new ResearchException(Kind.FORBIDDEN, "role not permitted");
    }

    private static void requireScrubbing(TenantContext ctx) {
        if (ResearchExportPolicy.decideDeidentified(ctx.roles()) != ResearchExportPolicy.Decision.ALLOW) throw new ResearchException(Kind.FORBIDDEN, "role not permitted");
    }
}
