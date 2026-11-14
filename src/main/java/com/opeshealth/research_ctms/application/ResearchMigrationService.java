package com.opeshealth.research_ctms.application;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.application.ResearchRepository.LedgerEntry;
import com.opeshealth.research_ctms.domain.DeidPipelines;
import com.opeshealth.research_ctms.domain.DeidPipelines.CustomRule;
import com.opeshealth.research_ctms.domain.DeidPipelines.Pipeline;
import com.opeshealth.research_ctms.domain.DeidPipelines.PipelineValidationException;
import com.opeshealth.research_ctms.domain.Licensing;
import com.opeshealth.research_ctms.domain.Licensing.Agreement;
import com.opeshealth.research_ctms.domain.Licensing.LicensingValidationException;
import com.opeshealth.research_ctms.domain.ScrubbingLogs;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.Entry;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.ScrubbingValidationException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import static com.opeshealth.platform.application.migration.Reconciliation.blank;
import static com.opeshealth.platform.application.migration.Reconciliation.n;
import static com.opeshealth.platform.application.migration.Reconciliation.nz;

/**
 * Imports the legacy research collections of the offline state ({@code licensingAgreements}, {@code scrubbingLogs}, {@code deidentificationPipelines}; TypeScript
 * FacilityDataLicensingAgreement types/index.ts:987, ScrubbingAuditLogEntry :1413, DeidentificationPipelineConfig :1270) into the typed tables (Pass 6J, D214-D216).
 * Admin only; facility-scoped (ABAC); idempotent (existing ids skipped, never overwritten); dry run writes nothing; reconciled through {@link Reconciliation}.
 *
 * <ul>
 *   <li>Licensing (D214): money is whole XAF; a fractional or negative amount is rejected, never rounded. An agreement that carries a signature (active, or suspended
 *   with a seal) is re-sealed in memory with {@link Licensing#seal} and compared with the legacy hash; a difference rejects the record ("seal mismatch") and the
 *   record is never re-sealed. Each legacy in-kind delivery becomes one INSERT-ONLY ledger row; nothing in the ledger is ever updated or deleted.</li>
 *   <li>Scrubbing log (D215): insert-only; free text (labels, standards, rule names) never appears in a rejection reason, which names the field only.</li>
 *   <li>De-identification pipelines (D216): a pipeline without a salt, or whose salt the table cannot store as given, is rejected; no salt is ever generated. Salts never
 *   appear in a reason, event, report or checksum line in clear (the canonical line carries its SHA-256).</li>
 * </ul>
 * Every failure reason is built from field names only; any other failure is reported with a fixed generic reason.
 */
public class ResearchMigrationService {
    public static final String MODULE = "research_ctms";
    public static final String LEGACY_ACTOR = "legacy-import";
    private static final String GENERIC = "record could not be imported";

    public record LegacyDelivery(String id, String agreementId, String facilityId, String productId, String productName, String partnerName, Double quantity, Double totalEquivalentValueXaf,
                                 Double recordsDeducted, String orderedAt, String status, String trackingNumber, String estimatedArrival) {}
    public record LegacyAgreement(String id, String facilityId, String facilityName, String facilityCode, String status, String licenseType, List<String> purposesAllowed, String complianceStandard,
                                  Boolean enforceSafeHarborDeidentification, Boolean prohibitReidentificationClause, String compensationModel, Double cashPerHundredRecordsXaf, Double hybridCashPercentage,
                                  Double hybridInKindPercentage, String preferredPartnerId, String preferredInKindCategory, Double totalRecordsContributed, Double accruedCompensationBalanceXaf,
                                  Double totalCashDisbursedXaf, Double totalInKindClaimedValueXaf, List<LegacyDelivery> deliveries, String signatoryDirectorName, String signatoryTitle, String signedDate,
                                  String legalContractHash) {}
    public record LegacyScrubbing(String logId, String timestamp, String operationType, String selectedCategory, String categoryLabel, String outputFormat, Double recordCount, Double piiFieldsScrubbedCount,
                                  String complianceStandard, List<String> rulesApplied, String schemaValidationStatus, String certificateDigestShort, Boolean zeroPhiAttested) {}
    public record LegacyStandardRules(Boolean scrubNames, Boolean scrubPhones, Boolean scrubEmails, Boolean scrubDates, Boolean scrubNationalIds, Boolean scrubLocations, Boolean clampOver89) {}
    public record LegacyRule(String id, String name, String description, String ruleType, String pattern, String replacement, String scope, Boolean caseSensitive, Boolean enabled) {}
    public record LegacyPipeline(String id, String name, String description, String presetOrigin, String pseudonymSalt, String pseudonymPrefix, String ageStrategy, String temporalStrategy, String geoStrategy,
                                 LegacyStandardRules standardRules, List<LegacyRule> customRules, String createdAt, String updatedAt) {}
    public record LegacyExport(List<LegacyAgreement> licensingAgreements, List<LegacyScrubbing> scrubbingLogs, List<LegacyPipeline> deidentificationPipelines) {}

    /** A reason built only from field names, never from a value. */
    private static final class Reject extends RuntimeException {
        Reject(String m) { super(m, null, false, false); }
    }

    private static final int MAX_SALT = 128, MAX_LOG_ID = 40, MAX_REFERENCE = 60;

    private final TenantScopedTransactions tx;
    private final ResearchRepository repo;
    private final InKindCatalog catalog;
    private final ResearchEvents events;
    private final MigrationRuns runs;
    private final Clock clock;

    public ResearchMigrationService(TenantScopedTransactions tx, ResearchRepository repo, InKindCatalog catalog, ResearchEvents events, MigrationRuns runs, Clock clock) {
        this.tx = tx; this.repo = repo; this.catalog = catalog; this.events = events; this.runs = runs; this.clock = clock;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new ResearchException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new ResearchException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new ResearchException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacyAgreement> ags = nz(export == null ? null : export.licensingAgreements());
        List<LegacyScrubbing> logs = nz(export == null ? null : export.scrubbingLogs());
        List<LegacyPipeline> pipes = nz(export == null ? null : export.deidentificationPipelines());
        try {
            Reconciliation.checkSizes(ags, logs, pipes);
        } catch (IllegalArgumentException e) {
            throw new ResearchException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            List<String> warnings = new ArrayList<>();
            var a = agreements(ctx, facilityId, ags, now, dryRun, warnings);
            var s = scrubbing(ctx, logs, dryRun);
            var p = pipelines(ctx, pipes, now, dryRun);
            var all = List.of(a.finish(), s.finish(), p.finish());
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all), warnings);
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "migration_run", "research_ctms.migration.completed",
                        "{\"runId\":\"" + runId + "\",\"licensingAgreements\":" + all.get(0).imported() + ",\"scrubbingLogs\":" + all.get(1).imported() + ",\"deidentificationPipelines\":" + all.get(2).imported() + "}");
            }
            return report;
        });
    }

    // ---- licensing agreements + insert-only ledger (D214) ------------------------------------------------------------------------
    private record Mapped(Agreement agreement, List<LedgerEntry> ledger, boolean droppedUnsignedSignature) {}

    private EntityRun agreements(TenantContext ctx, String facility, List<LegacyAgreement> in, Instant now, boolean dryRun, List<String> warnings) {
        EntityRun run = new EntityRun("licensingAgreements", in.size());
        Map<String, Mapped> seen = new HashMap<>();
        Set<String> seenFacilities = new HashSet<>(), seenLedgerKeys = new HashSet<>();
        int dropped = 0;
        for (LegacyAgreement la : in) {
            String id = la == null ? null : la.id();
            try {
                Mapped m = toAgreement(facility, la, now);
                Agreement ag = m.agreement();
                Optional<Agreement> existing = seen.containsKey(ag.id()) ? Optional.of(seen.get(ag.id()).agreement()) : repo.findAgreementById(ctx.tenantId(), ag.id());
                if (existing.isPresent()) {
                    if (!existing.get().facilityId().equals(ag.facilityId())) { run.reject(id, "id already exists for another facility"); continue; }
                    run.skip(identity(ag), identity(existing.get()));
                    continue;
                }
                if (!seenFacilities.add(ag.facilityId()) || repo.findAgreement(ctx.tenantId(), ag.facilityId(), false).isPresent()) { run.reject(id, "the facility already has another agreement"); continue; }
                for (LedgerEntry e : m.ledger()) {
                    if (!seenLedgerKeys.add("id:" + e.id()) || !seenLedgerKeys.add("ref:" + e.reference()) || repo.ledgerIdOrReferenceTaken(ctx.tenantId(), e.id(), e.reference())) throw new Reject("delivery id or trackingNumber already exists");
                }
                seen.put(ag.id(), m);
                if (m.droppedUnsignedSignature()) dropped++;
                if (dryRun) { run.imported(line(ag, m.ledger()), line(ag, m.ledger())); continue; }
                if (!repo.importAgreement(ctx.tenantId(), ag)) throw new Reject("the facility already has another agreement");
                for (LedgerEntry e : m.ledger()) repo.insertLedger(ctx.tenantId(), e);   // insert-only: the ledger is never updated or deleted
                run.imported(line(ag, m.ledger()), line(repo.findAgreementById(ctx.tenantId(), ag.id()).orElseThrow(), repo.ledgerOfAgreement(ctx.tenantId(), ag.id())));
            } catch (Reject e) {
                run.reject(id, e.getMessage());
            } catch (RuntimeException e) {
                run.reject(id, GENERIC);
            }
        }
        if (dropped > 0) warnings.add(dropped + " pending_signature agreement(s) carried legacy signature metadata that was not imported: an unsigned agreement has no seal (D46)");
        return run;
    }

    private Mapped toAgreement(String facility, LegacyAgreement la, Instant now) {
        if (la == null) throw new Reject("empty record");
        id(la.id(), "id");
        req(la.facilityId(), "facilityId");
        if (!facility.equals(la.facilityId())) throw new Reject("record belongs to another facility");
        req(la.facilityName(), "facilityName"); len(la.facilityName(), 200, "facilityName");
        req(la.facilityCode(), "facilityCode"); len(la.facilityCode(), 60, "facilityCode");
        Licensing.Status status = vocab(la.status(), "status", Licensing.Status::fromDb);
        Licensing.LicenseType type = vocab(la.licenseType(), "licenseType", Licensing.LicenseType::fromDb);
        Set<Licensing.Purpose> purposes = new LinkedHashSet<>();
        for (String p : nz(la.purposesAllowed())) purposes.add(vocab(p, "purposesAllowed", x -> Licensing.Purpose.fromDb(exact(x, Licensing.Purpose.values(), Licensing.Purpose::db))));
        Licensing.Standard standard = vocab(la.complianceStandard(), "complianceStandard", x -> Licensing.Standard.fromDb(exact(x, Licensing.Standard.values(), Licensing.Standard::db)));
        if (la.enforceSafeHarborDeidentification() == null || la.prohibitReidentificationClause() == null) throw new Reject("enforceSafeHarborDeidentification and prohibitReidentificationClause are required");
        Licensing.Compensation model = vocab(la.compensationModel(), "compensationModel", x -> Licensing.Compensation.fromDb(exact(x, Licensing.Compensation.values(), Licensing.Compensation::db)));
        long rate = xaf(la.cashPerHundredRecordsXaf(), "cashPerHundredRecordsXaf", true);
        Integer cashPct = pct(la.hybridCashPercentage(), "hybridCashPercentage"), kindPct = pct(la.hybridInKindPercentage(), "hybridInKindPercentage");
        String partner = blank(la.preferredPartnerId());
        if (partner != null && catalog.partner(partner).isEmpty()) throw new Reject("unknown preferredPartnerId");
        Licensing.InKindCategory cat = blank(la.preferredInKindCategory()) == null ? null : vocab(la.preferredInKindCategory(), "preferredInKindCategory", Licensing.InKindCategory::fromDb);
        long records = whole(la.totalRecordsContributed(), "totalRecordsContributed");
        long balance = xaf(la.accruedCompensationBalanceXaf(), "accruedCompensationBalanceXaf", false);
        long cash = xaf(la.totalCashDisbursedXaf(), "totalCashDisbursedXaf", false);
        long inKind = xaf(la.totalInKindClaimedValueXaf(), "totalInKindClaimedValueXaf", false);

        String name = null, title = null, hash = null;
        Instant signedAt = null;
        boolean dropped = false;
        boolean hasSignature = blank(la.legalContractHash()) != null;
        if (status == Licensing.Status.ACTIVE || (status == Licensing.Status.SUSPENDED && hasSignature)) {
            name = req(la.signatoryDirectorName(), "signatoryDirectorName"); len(name, 200, "signatoryDirectorName");
            title = req(la.signatoryTitle(), "signatoryTitle"); len(title, 200, "signatoryTitle");
            signedAt = instant(la.signedDate(), "signedDate", true);
            hash = req(la.legalContractHash(), "legalContractHash");
        } else if (status == Licensing.Status.PENDING_SIGNATURE && (hasSignature || blank(la.signedDate()) != null)) {
            dropped = true;   // TypeScript fabricated a signed date and placeholder hash on creation; an unsigned agreement carries no seal
        }
        Agreement ag;
        try {
            var terms = new Licensing.Terms(type, purposes, standard, la.enforceSafeHarborDeidentification(), la.prohibitReidentificationClause());
            var comp = new Licensing.Compensating(model, rate, cashPct, kindPct, partner, cat);
            ag = new Agreement(la.id(), la.facilityId(), la.facilityName().trim(), la.facilityCode().trim(), status, terms, comp, records, 0, balance, cash, inKind, name, title, signedAt, hash, LEGACY_ACTOR, now, 1);
        } catch (LicensingValidationException e) {
            throw new Reject(e.getMessage());   // domain messages name fields only
        }
        if (hash != null) {
            String expected = Licensing.seal(ag, name, title, signedAt);
            if (!expected.equals(hash)) throw new Reject("seal mismatch");   // re-verified with the server algorithm; never re-sealed
        }

        List<LedgerEntry> ledger = new ArrayList<>();
        long deliveredValue = 0;
        for (LegacyDelivery d : nz(la.deliveries())) {
            if (d == null) throw new Reject("empty delivery");
            id(d.id(), "delivery id");
            if (!la.id().equals(d.agreementId())) throw new Reject("delivery agreementId does not match the agreement");
            if (!la.facilityId().equals(d.facilityId())) throw new Reject("delivery facilityId does not match the agreement");
            String product = req(d.productId(), "delivery productId"); len(product, 60, "delivery productId");
            len(d.productName(), 300, "delivery productName"); len(d.partnerName(), 200, "delivery partnerName");
            long qty = whole(d.quantity(), "delivery quantity");
            if (qty <= 0 || qty > Integer.MAX_VALUE) throw new Reject("delivery quantity must be a positive whole number");
            long value = xaf(d.totalEquivalentValueXaf(), "delivery totalEquivalentValueXaf", true);
            long deducted = whole(d.recordsDeducted(), "delivery recordsDeducted");
            String ds = req(d.status(), "delivery status");
            if (!List.of("pending_dispatch", "in_transit", "delivered").contains(ds)) throw new Reject("invalid delivery status");
            String ref = req(d.trackingNumber(), "delivery trackingNumber"); len(ref, MAX_REFERENCE, "delivery trackingNumber");
            Instant ordered = instant(d.orderedAt(), "delivery orderedAt", true);
            Instant eta = instant(d.estimatedArrival(), "delivery estimatedArrival", false);
            deliveredValue = Math.addExact(deliveredValue, value);
            // balance_after_xaf: the legacy state keeps no running balance, so each rebuilt row carries the agreement balance at migration time (D214)
            ledger.add(new LedgerEntry(d.id(), la.facilityId(), la.id(), "in_kind_claim", value, deducted, balance, ref, null, null, product, blank(d.productName()), blank(d.partnerName()), (int) qty, ds, eta, LEGACY_ACTOR, ordered));
        }
        if (deliveredValue != inKind) throw new Reject("totalInKindClaimedValueXaf does not equal the sum of the deliveries");
        return new Mapped(ag, ledger, dropped);
    }

    static String identity(Agreement a) { return String.join("|", "AGR-ID", a.id(), a.facilityId()); }

    static String line(Agreement a, List<LedgerEntry> ledger) {
        var c = a.compensation();
        List<String> parts = new ArrayList<>(List.of("AGR", a.id(), a.facilityId(), a.facilityName(), a.facilityCode(), a.status().db(), a.terms().licenseType().db(),
                String.join(",", a.terms().purposesAllowed().stream().map(Licensing.Purpose::db).sorted().toList()), a.terms().complianceStandard().db(), String.valueOf(a.terms().enforceSafeHarbor()),
                String.valueOf(a.terms().prohibitReidentification()), c.model().db(), String.valueOf(c.cashPerHundredRecordsXaf()), n(c.hybridCashPercentage()), n(c.hybridInKindPercentage()), n(c.preferredPartnerId()),
                c.preferredCategory() == null ? "" : c.preferredCategory().db(), String.valueOf(a.totalRecordsContributed()), String.valueOf(a.accruedBalanceXaf()), String.valueOf(a.totalCashDisbursedXaf()),
                String.valueOf(a.totalInKindClaimedXaf()), n(a.signatoryName()), n(a.signatoryTitle()), a.signedAt() == null ? "" : String.valueOf(a.signedAt().toEpochMilli()), n(a.contractHash()), n(a.createdByActor())));
        ledger.stream().map(e -> String.join("~", e.id(), e.kind(), String.valueOf(e.amountXaf()), String.valueOf(e.records()), String.valueOf(e.balanceAfterXaf()), e.reference(), n(e.productId()), n(e.quantity()),
                n(e.deliveryStatus()), e.estimatedArrival() == null ? "" : String.valueOf(e.estimatedArrival().toEpochMilli()), String.valueOf(e.createdAt().toEpochMilli()))).sorted().forEach(parts::add);
        return String.join("|", parts);
    }

    // ---- scrubbing log (D215) ----------------------------------------------------------------------------------------------------
    private EntityRun scrubbing(TenantContext ctx, List<LegacyScrubbing> in, boolean dryRun) {
        EntityRun run = new EntityRun("scrubbingLogs", in.size());
        Map<String, Entry> seen = new HashMap<>();
        for (LegacyScrubbing ls : in) {
            String id = ls == null ? null : ls.logId();
            try {
                Entry e = toScrubbing(ls);
                Optional<Entry> existing = seen.containsKey(e.logId()) ? Optional.of(seen.get(e.logId())) : repo.findScrubbing(ctx.tenantId(), e.logId());
                if (existing.isPresent()) { run.skip(identity(e), identity(existing.get())); continue; }
                seen.put(e.logId(), e);
                if (dryRun) { run.imported(line(e), line(e)); continue; }
                repo.insertScrubbing(ctx.tenantId(), e);
                run.imported(line(e), line(repo.findScrubbing(ctx.tenantId(), e.logId()).orElseThrow()));
            } catch (Reject e) {
                run.reject(safeId(id, MAX_LOG_ID), e.getMessage());
            } catch (RuntimeException e) {
                run.reject(safeId(id, MAX_LOG_ID), GENERIC);
            }
        }
        return run;
    }

    private static Entry toScrubbing(LegacyScrubbing ls) {
        if (ls == null) throw new Reject("empty record");
        id(ls.logId(), "logId");
        if (ls.logId().length() > MAX_LOG_ID) throw new Reject("logId is longer than " + MAX_LOG_ID + " characters");
        Instant at = instant(ls.timestamp(), "timestamp", true);
        var op = vocab(ls.operationType(), "operationType", ScrubbingLogs.Operation::valueOf);
        var cat = vocab(ls.selectedCategory(), "selectedCategory", x -> ScrubbingLogs.Category.fromDb(exact(x, ScrubbingLogs.Category.values(), ScrubbingLogs.Category::db)));
        var fmt = vocab(ls.outputFormat(), "outputFormat", x -> ScrubbingLogs.Format.fromDb(exact(x, ScrubbingLogs.Format.values(), ScrubbingLogs.Format::db)));
        var val = vocab(ls.schemaValidationStatus(), "schemaValidationStatus", ScrubbingLogs.Validation::valueOf);
        long count = whole(ls.recordCount(), "recordCount"), pii = whole(ls.piiFieldsScrubbedCount(), "piiFieldsScrubbedCount");
        len(ls.categoryLabel(), 200, "categoryLabel"); len(ls.complianceStandard(), 120, "complianceStandard"); len(ls.certificateDigestShort(), 64, "certificateDigestShort");
        if (ls.zeroPhiAttested() == null) throw new Reject("zeroPhiAttested is required");
        for (String r : nz(ls.rulesApplied())) if (r == null) throw new Reject("rulesApplied contains an empty entry");
        try {
            return new Entry(ls.logId(), at, op, cat, ls.categoryLabel(), fmt, count, pii, ls.complianceStandard(), ls.rulesApplied(), val, ls.certificateDigestShort(), ls.zeroPhiAttested(), LEGACY_ACTOR);
        } catch (ScrubbingValidationException e) {
            throw new Reject(e.getMessage());   // domain messages name fields only
        }
    }

    static String identity(Entry e) { return "SCRUB-ID|" + e.logId(); }

    static String line(Entry e) {
        return String.join("|", "SCRUB", e.logId(), String.valueOf(e.occurredAt().toEpochMilli()), e.operation().name(), e.category().db(), e.categoryLabel(), e.format().db(), String.valueOf(e.recordCount()),
                String.valueOf(e.piiFieldsScrubbedCount()), e.complianceStandard(), String.join("~", e.rulesApplied()), e.validation().name(), e.certificateDigestShort(), String.valueOf(e.zeroPhiAttested()), e.recordedByActor());
    }

    // ---- de-identification pipelines (D216) -------------------------------------------------------------------------------------
    private EntityRun pipelines(TenantContext ctx, List<LegacyPipeline> in, Instant now, boolean dryRun) {
        EntityRun run = new EntityRun("deidentificationPipelines", in.size());
        Map<String, Pipeline> seen = new HashMap<>();
        Set<String> names = new HashSet<>();
        for (LegacyPipeline lp : in) {
            String id = lp == null ? null : lp.id();
            try {
                Pipeline p = toPipeline(lp);
                Optional<Pipeline> existing = seen.containsKey(p.id()) ? Optional.of(seen.get(p.id())) : repo.findPipeline(ctx.tenantId(), p.id(), false);
                if (existing.isPresent()) { run.skip(identity(p), identity(existing.get())); continue; }
                if (!names.add(p.name().toLowerCase()) || repo.liveNameTaken(ctx.tenantId(), p.name(), null)) { run.reject(id, "a live pipeline with this name already exists"); continue; }
                seen.put(p.id(), p);
                if (dryRun) { run.imported(line(p), line(p)); continue; }
                repo.insertPipeline(ctx.tenantId(), p);
                run.imported(line(p), line(repo.findPipeline(ctx.tenantId(), p.id(), false).orElseThrow()));
            } catch (Reject e) {
                run.reject(safeId(id, 120), e.getMessage());
            } catch (RuntimeException e) {
                run.reject(safeId(id, 120), GENERIC);   // never e.getMessage(): a lower layer could quote the salt
            }
        }
        return run;
    }

    private static Pipeline toPipeline(LegacyPipeline lp) {
        if (lp == null) throw new Reject("empty record");
        id(lp.id(), "id");
        String salt = lp.pseudonymSalt();
        if (salt == null || salt.isBlank()) throw new Reject("pseudonymSalt is required (no salt is generated for a legacy pipeline)");
        if (salt.length() > MAX_SALT || !salt.equals(salt.trim())) throw new Reject("pseudonymSalt cannot be stored as given");
        req(lp.name(), "name"); len(lp.name(), 200, "name");
        len(lp.description(), 1000, "description");
        String prefix = req(lp.pseudonymPrefix(), "pseudonymPrefix"); len(prefix, 20, "pseudonymPrefix");
        if (!prefix.equals(lp.pseudonymPrefix())) throw new Reject("pseudonymPrefix cannot be stored as given");
        var origin = vocab(lp.presetOrigin(), "presetOrigin", x -> DeidPipelines.Origin.fromDb(exact(x, DeidPipelines.Origin.values(), DeidPipelines.Origin::db)));
        var age = vocab(lp.ageStrategy(), "ageStrategy", x -> DeidPipelines.Age.fromDb(exact(x, DeidPipelines.Age.values(), DeidPipelines.Age::db)));
        var temporal = vocab(lp.temporalStrategy(), "temporalStrategy", x -> DeidPipelines.Temporal.fromDb(exact(x, DeidPipelines.Temporal.values(), DeidPipelines.Temporal::db)));
        var geo = vocab(lp.geoStrategy(), "geoStrategy", x -> DeidPipelines.Geo.fromDb(exact(x, DeidPipelines.Geo.values(), DeidPipelines.Geo::db)));
        var sr = lp.standardRules();
        if (sr == null || sr.scrubNames() == null || sr.scrubPhones() == null || sr.scrubEmails() == null || sr.scrubDates() == null || sr.scrubNationalIds() == null || sr.scrubLocations() == null || sr.clampOver89() == null) {
            throw new Reject("standardRules are required");
        }
        List<CustomRule> rules = new ArrayList<>();
        for (LegacyRule r : nz(lp.customRules())) {
            if (r == null) throw new Reject("empty custom rule");
            var type = vocab(r.ruleType(), "customRules.ruleType", x -> DeidPipelines.RuleType.fromDb(exact(x, DeidPipelines.RuleType.values(), DeidPipelines.RuleType::db)));
            var scope = vocab(r.scope(), "customRules.scope", x -> DeidPipelines.Scope.fromDb(exact(x, DeidPipelines.Scope.values(), DeidPipelines.Scope::db)));
            if (r.caseSensitive() == null || r.enabled() == null) throw new Reject("customRules caseSensitive and enabled are required");
            if (type == DeidPipelines.RuleType.REGEX && r.pattern() != null) {
                try { java.util.regex.Pattern.compile(r.pattern()); } catch (java.util.regex.PatternSyntaxException e) { throw new Reject("customRules pattern is not a valid regular expression"); }
            }
            try {
                rules.add(new CustomRule(r.id(), r.name(), r.description(), type, r.pattern(), r.replacement(), scope, r.caseSensitive(), r.enabled()));
            } catch (PipelineValidationException e) {
                throw new Reject("customRules: " + e.getMessage());
            }
        }
        Instant created = instant(lp.createdAt(), "createdAt", true), updated = instant(lp.updatedAt(), "updatedAt", true);
        if (updated.isBefore(created)) throw new Reject("updatedAt is before createdAt");
        try {
            return new Pipeline(lp.id(), lp.name().trim(), lp.description(), origin, salt, prefix, age, temporal, geo,
                    new DeidPipelines.StandardRules(sr.scrubNames(), sr.scrubPhones(), sr.scrubEmails(), sr.scrubDates(), sr.scrubNationalIds(), sr.scrubLocations(), sr.clampOver89()), rules, LEGACY_ACTOR, created, updated, null, 1);
        } catch (PipelineValidationException e) {
            throw new Reject(e.getMessage());
        }
    }

    static String identity(Pipeline p) { return "PIPE-ID|" + p.id(); }

    /** The salt enters the canonical line only as its SHA-256. */
    static String line(Pipeline p) {
        List<String> rules = p.customRules().stream().map(r -> String.join("~", r.id(), r.name(), n(r.description()), r.ruleType().db(), r.pattern(), r.replacement(), r.scope().db(), String.valueOf(r.caseSensitive()),
                String.valueOf(r.enabled()))).toList();
        var s = p.standardRules();
        return String.join("|", "PIPE", p.id(), p.name(), p.description(), p.origin().db(), IdempotencyKeys.sha256(p.pseudonymSalt()), p.pseudonymPrefix(), p.age().db(), p.temporal().db(), p.geo().db(),
                s.scrubNames() + "," + s.scrubPhones() + "," + s.scrubEmails() + "," + s.scrubDates() + "," + s.scrubNationalIds() + "," + s.scrubLocations() + "," + s.clampOver89(), String.join("^", rules),
                p.createdByActor(), String.valueOf(p.createdAt().toEpochMilli()), String.valueOf(p.updatedAt().toEpochMilli()), n(p.retiredAt()));
    }

    // ---- helpers: every message names a field, never a value ---------------------------------------------------------------------
    private static String safeId(String id, int max) { return id != null && Reconciliation.ID.matcher(id).matches() && id.length() <= max ? id : null; }

    private static void id(String v, String field) {
        if (v == null || !Reconciliation.ID.matcher(v).matches()) throw new Reject("invalid " + field);
    }

    private static String req(String v, String field) {
        if (v == null || v.isBlank()) throw new Reject(field + " is required");
        return v.trim();
    }

    private static void len(String v, int max, String field) {
        if (v != null && v.length() > max) throw new Reject(field + " is longer than " + max + " characters");
    }

    /** Vocabulary values are matched verbatim (no case folding, no trimming); an unknown value is rejected without echoing it. */
    private static <E> E vocab(String v, String field, Function<String, E> f) {
        if (v == null || v.isBlank()) throw new Reject(field + " is required");
        try { return f.apply(v); } catch (RuntimeException e) { throw new Reject("invalid " + field); }
    }

    private static <E> String exact(String v, E[] values, Function<E, String> db) {
        for (E e : values) if (db.apply(e).equals(v)) return v;
        throw new IllegalArgumentException("unknown");
    }

    private static long whole(Double d, String field) {
        if (d == null) throw new Reject(field + " is required");
        if (d.isNaN() || d.isInfinite() || d != Math.rint(d) || d < 0 || d > 9.0e15) throw new Reject(field + " must be a non-negative whole number");
        return d.longValue();
    }

    /** Whole XAF: a fractional or negative amount is rejected, never rounded. */
    private static long xaf(Double d, String field, boolean positive) {
        if (d == null) throw new Reject(field + " is required");
        if (d.isNaN() || d.isInfinite() || d != Math.rint(d) || d < 0 || d > 9.0e15) throw new Reject(field + " must be a whole, non-negative XAF amount");
        if (positive && d == 0) throw new Reject(field + " must be positive");
        return d.longValue();
    }

    private static Integer pct(Double d, String field) {
        if (d == null) return null;
        if (d.isNaN() || d.isInfinite() || d != Math.rint(d) || d < 0 || d > 100) throw new Reject(field + " must be a whole number between 0 and 100");
        return d.intValue();
    }

    private static Instant instant(String s, String field, boolean required) {
        if (blank(s) == null) {
            if (required) throw new Reject(field + " is required");
            return null;
        }
        try { return Instant.parse(s).truncatedTo(ChronoUnit.MICROS); } catch (RuntimeException e) { throw new Reject("invalid " + field); }
    }
}
