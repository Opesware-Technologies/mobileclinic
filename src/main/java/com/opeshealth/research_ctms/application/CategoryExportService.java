package com.opeshealth.research_ctms.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.research_ctms.application.CategoryExportRepository.JobRow;
import com.opeshealth.research_ctms.application.ExportEngineException.Kind;
import com.opeshealth.research_ctms.domain.CategoryExports;
import com.opeshealth.research_ctms.domain.CategoryExports.Failure;
import com.opeshealth.research_ctms.domain.CategoryExports.PrivacyConfig;
import com.opeshealth.research_ctms.domain.CategoryExports.Status;
import com.opeshealth.research_ctms.domain.ExportJobs;
import com.opeshealth.research_ctms.domain.KAnonymity;
import com.opeshealth.research_ctms.domain.ResearchExportPolicy;
import com.opeshealth.research_ctms.domain.ResearchFhirBundle;
import com.opeshealth.research_ctms.domain.StudySalts;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/**
 * Asynchronous category export job engine (flag {@code api.export_jobs}, default OFF). Ports the TypeScript {@code POST /api/exports/jobs}, {@code GET /api/exports/jobs/:id}, {@code GET .../download} and the
 * de-identified branch of {@code POST /api/exports/generate} (the synchronous generate is the same job, polled).
 *
 * <p>Gates, in order: role (RESEARCH_DEID_EXPORT) before anything is read; facility scope; more than one facility needs a research role and an ACTIVE licensing agreement for every facility; the category must have a
 * Java source (otherwise 409 SOURCE_NOT_MODELLED or PRODUCER_NOT_WIRED, nothing stored); the clinic privacy configuration must exist (otherwise 409 PRIVACY_CONFIG_UNSET: k and the small-cell threshold are never defaulted); the study-protocol salt must exist
 * (otherwise 409, it is never derived here). The worker then de-identifies through the study pseudonymiser, enforces k-anonymity, suppresses small cells, scans for residual identifiers and applies the row and size
 * limits. Identified (raw PHI) export is NOT ported. Every submission, download-link issue and download writes {@code EXPORT_DATA} to the tenant audit trail. Log lines and filenames carry no patient data.
 */
public class CategoryExportService {
    public static final String AUDIT_ACTION = "EXPORT_DATA";
    public static final Set<String> CONFIG_ROLES = Set.of("admin", "saas_admin");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Deployment settings: hard row and byte caps, download-reference lifetime and payload retention. */
    public record Settings(String signingSecret, Duration downloadTtl, Duration retention, int maxRows, long maxBytes) {
        public Settings {
            if (downloadTtl == null || downloadTtl.isNegative() || downloadTtl.isZero() || downloadTtl.compareTo(Duration.ofHours(1)) > 0) throw new IllegalArgumentException("download TTL must be between 1 second and 1 hour");
            if (retention == null || retention.isNegative() || retention.isZero()) throw new IllegalArgumentException("retention must be positive");
            if (maxRows < 1 || maxBytes < 1) throw new IllegalArgumentException("limits must be positive");
        }
    }

    public record Submit(String category, String domain, String format, String irbProtocol, String intendedUse, Set<String> facilityIds) {}

    public record DownloadLink(String ref, Instant expiresAt) {}

    public record Download(String filename, String mimeType, String payload) {}

    public record Page(List<JobRow> items, String nextCursor) {}

    private final TenantScopedTransactions tx;
    private final CategoryExportRepository repo;
    private final ResearchRepository research;
    private final CategoryDatasets datasets;
    private final IdempotencyKeys idempotency;
    private final AuditRecorder audit;
    private final Clock clock;
    private final Settings settings;

    public CategoryExportService(TenantScopedTransactions tx, CategoryExportRepository repo, ResearchRepository research, CategoryDatasets datasets, IdempotencyKeys idempotency, AuditRecorder audit, Clock clock,
                                 Settings settings) {
        this.tx = tx; this.repo = repo; this.research = research; this.datasets = datasets; this.idempotency = idempotency; this.audit = audit; this.clock = clock; this.settings = settings;
    }

    // ---- roles (called by the controller BEFORE any body or parameter is read) -------------------------------------------------------------------------------------------------------------------
    public static void requireRole(TenantContext ctx) {
        if (ResearchExportPolicy.decideDeidentified(ctx.roles()) != ResearchExportPolicy.Decision.ALLOW) throw new ExportEngineException(Kind.FORBIDDEN, "FORBIDDEN", "role not permitted");
    }

    public static void requireConfigRole(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(CONFIG_ROLES::contains)) throw new ExportEngineException(Kind.FORBIDDEN, "FORBIDDEN", "role not permitted");
    }

    private static ExportEngineException invalid(String msg) { return new ExportEngineException(Kind.INVALID, "INVALID", msg); }

    public static Submit request(String category, String domain, String format, String irbProtocol, String intendedUse, Set<String> facilityIds) {
        if (category == null || !CategoryExports.CATEGORIES.contains(category)) throw invalid("exportCategory is required and must be one of " + new TreeSet<>(CategoryExports.CATEGORIES));
        if (domain == null || !CategoryExports.DOMAINS.contains(domain)) throw invalid("domain is required and must be one of " + new TreeSet<>(CategoryExports.DOMAINS));
        String f = format == null ? "json" : format;
        if (!CategoryExports.FORMATS.contains(f)) throw invalid("format must be json, csv or fhir");
        if (irbProtocol == null || irbProtocol.isBlank() || irbProtocol.length() > 120) throw invalid("irbProtocol is required (at most 120 characters); there is no default protocol");
        if (intendedUse == null || intendedUse.isBlank() || intendedUse.length() > 300) throw invalid("intendedUse is required (at most 300 characters)");
        if (facilityIds == null || facilityIds.isEmpty()) throw invalid("facilityIds is required (at least one facility)");
        if (facilityIds.size() > ExportJobs.MAX_FACILITIES) throw invalid("at most " + ExportJobs.MAX_FACILITIES + " facilities");
        for (String id : facilityIds) if (id == null || id.isBlank() || id.length() > 64) throw invalid("invalid facility id");
        return new Submit(category, domain, f, irbProtocol.trim(), intendedUse.trim(), Set.copyOf(new TreeSet<>(facilityIds)));
    }

    // ---- privacy configuration -------------------------------------------------------------------------------------------------------------------------------------------------------------------
    public Optional<PrivacyConfig> privacyConfig(TenantContext ctx) {
        requireRole(ctx);
        return tx.execute(ctx, () -> repo.privacyConfig(ctx.tenantId()));
    }

    public PrivacyConfig savePrivacyConfig(TenantContext ctx, Integer k, Integer smallCell, Integer maxRows, Long ifMatch) {
        requireConfigRole(ctx);
        if (k == null || smallCell == null) throw invalid("kThreshold and smallCellThreshold are required; there are no defaults");
        PrivacyConfig cfg;
        try { cfg = new PrivacyConfig(k, smallCell, maxRows, 0); } catch (IllegalArgumentException e) { throw invalid(e.getMessage()); }
        return tx.execute(ctx, () -> {
            Optional<PrivacyConfig> current = repo.privacyConfig(ctx.tenantId());
            if (current.isPresent() && ifMatch == null) throw new ExportEngineException(Kind.PRECONDITION_FAILED, "IF_MATCH_REQUIRED", "If-Match with the current version is required to change the configuration");
            if (current.isPresent() && current.get().version() != ifMatch) throw new ExportEngineException(Kind.PRECONDITION_FAILED, "VERSION_MISMATCH", "the configuration changed; reload it");
            if (!repo.savePrivacyConfig(ctx.tenantId(), cfg, current.map(PrivacyConfig::version).orElse(null), ctx.actorId(), now()))
                throw new ExportEngineException(Kind.PRECONDITION_FAILED, "VERSION_MISMATCH", "the configuration changed; reload it");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "export-privacy-config", "Export privacy configuration set (k=" + k + ", small-cell threshold=" + smallCell + ")");
            return repo.privacyConfig(ctx.tenantId()).orElseThrow();
        });
    }

    // ---- submission ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------
    public JobRow submit(TenantContext ctx, Submit req, String key) {
        requireRole(ctx);
        for (String f : req.facilityIds()) if (!ctx.canAccessFacility(f)) throw new ExportEngineException(Kind.FORBIDDEN, "FACILITY_FORBIDDEN", "facility not allowed");
        boolean cross = req.facilityIds().size() > 1;
        if (cross && !ResearchExportPolicy.mayExportCrossFacility(ctx.roles())) throw new ExportEngineException(Kind.FORBIDDEN, "FORBIDDEN", "a cross-facility export needs a research role");
        producer(req.category(), req.domain(), req.format());   // 409 for a category with no Java source: nothing is stored
        return tx.execute(ctx, () -> {
            String material = "category-export|" + req.category() + "|" + req.domain() + "|" + req.format() + "|" + req.irbProtocol() + "|" + req.intendedUse() + "|" + new TreeSet<>(req.facilityIds());
            if (key != null) {
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new ExportEngineException(Kind.CONFLICT, "IDEMPOTENCY_CONFLICT", "Idempotency-Key reused with a different request");
                    return visible(ctx, repo.find(ctx.tenantId(), prior.get().resultId()));
                }
            }
            if (cross) {
                Map<String, String> consent = research.consentByFacility(ctx.tenantId(), req.facilityIds());
                if (!ResearchExportPolicy.eligibleFacilities(consent).containsAll(req.facilityIds()))
                    throw new ExportEngineException(Kind.CONFLICT, "CONSENT_MISSING", "every facility of a cross-facility export needs an active licensing agreement");
            }
            PrivacyConfig cfg = repo.privacyConfig(ctx.tenantId()).orElseThrow(() -> new ExportEngineException(Kind.CONFLICT, "PRIVACY_CONFIG_UNSET",
                    "the clinic has not configured the export privacy thresholds (k-anonymity and small-cell suppression); exports are refused until an administrator sets them"));
            if (research.findSalt(ctx.tenantId(), StudySalts.cleanProtocol(req.irbProtocol()), false).isEmpty())
                throw new ExportEngineException(Kind.CONFLICT, "STUDY_SALT_MISSING", "no study salt exists for this protocol; an administrator must create it first");
            int maxRows = cfg.maxRows() == null ? settings.maxRows() : Math.min(cfg.maxRows(), settings.maxRows());
            Instant now = now();
            JobRow row = new JobRow(UUID.randomUUID().toString(), req.category(), req.domain(), req.format(), req.irbProtocol(), req.intendedUse(), List.copyOf(new TreeSet<>(req.facilityIds())), cfg.kThreshold(),
                    cfg.smallCellThreshold(), maxRows, settings.maxBytes(), ctx.actorId(), List.copyOf(new TreeSet<>(ctx.roles())), now, Status.QUEUED, null, null, null, null, null, null, null, null, null, null, null, null,
                    null, null, null, 1);
            repo.insert(ctx.tenantId(), row);
            audit.record(ctx, null, AUDIT_ACTION, row.id(), "Queued category export job " + row.id() + " (" + row.category() + "/" + row.domain() + ", " + row.facilityIds().size() + " facilities)");
            if (key != null) idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), row.id());
            return row;
        });
    }

    // ---- reads and cancellation -----------------------------------------------------------------------------------------------------------------------------------------------------------------
    public JobRow get(TenantContext ctx, String id) {
        requireRole(ctx);
        return tx.execute(ctx, () -> visible(ctx, repo.find(ctx.tenantId(), id)));
    }

    public Page list(TenantContext ctx, String cursor, int limit) {
        requireRole(ctx);
        Instant beforeAt = null;
        String beforeId = null;
        if (cursor != null && !cursor.isBlank()) {
            try {
                String c = new String(java.util.Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
                int bar = c.indexOf('|');
                beforeAt = Instant.parse(c.substring(0, bar));
                beforeId = c.substring(bar + 1);
            } catch (RuntimeException e) {
                throw invalid("invalid cursor");
            }
        }
        int n = Math.max(1, Math.min(limit, 200));
        Instant ba = beforeAt;
        String bi = beforeId;
        return tx.execute(ctx, () -> {
            List<JobRow> rows = repo.list(ctx.tenantId(), ba, bi, n + 1);
            boolean more = rows.size() > n;
            List<JobRow> page = more ? rows.subList(0, n) : rows;
            String next = more ? java.util.Base64.getUrlEncoder().withoutPadding().encodeToString((page.get(page.size() - 1).requestedAt() + "|" + page.get(page.size() - 1).id()).getBytes(StandardCharsets.UTF_8)) : null;
            return new Page(page.stream().filter(j -> canSee(ctx, j)).toList(), next);
        });
    }

    public JobRow cancel(TenantContext ctx, String id) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            JobRow j = visible(ctx, repo.find(ctx.tenantId(), id));
            if (!(j.status() == Status.QUEUED || j.status() == Status.RUNNING)) throw new ExportEngineException(Kind.CONFLICT, "NOT_CANCELLABLE", "only a queued or running export job can be cancelled");
            if (!repo.cancel(ctx.tenantId(), id, j.version(), ctx.actorId(), now())) throw new ExportEngineException(Kind.CONFLICT, "VERSION_CONFLICT", "the export job changed concurrently; reload it");
            audit.record(ctx, null, AUDIT_ACTION, id, "Cancelled category export job " + id);
            return repo.find(ctx.tenantId(), id).orElseThrow();
        });
    }

    // ---- download ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------
    public DownloadLink issueDownload(TenantContext ctx, String id) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            JobRow j = downloadable(ctx, id);
            if (!CategoryExports.usableSecret(settings.signingSecret()))
                throw new ExportEngineException(Kind.CONFLICT, "DOWNLOAD_SIGNING_UNCONFIGURED", "the download signing secret (EXPORT_HMAC_MASTER_SECRET) is not configured; downloads are refused");
            Instant exp = now().plus(settings.downloadTtl());
            if (exp.isAfter(j.expiresAt())) exp = j.expiresAt();
            exp = exp.truncatedTo(ChronoUnit.SECONDS);
            String ref = CategoryExports.sign(settings.signingSecret(), ctx.tenantId(), id, ctx.actorId(), exp.getEpochSecond());
            audit.record(ctx, null, AUDIT_ACTION, id, "Issued a download reference for category export job " + id + " (expires " + exp + ")");
            return new DownloadLink(ref, exp);
        });
    }

    public Download download(TenantContext ctx, String id, String ref) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            JobRow j = downloadable(ctx, id);   // an unknown or foreign job is 404 before the reference is even looked at
            if (ref == null || ref.isBlank()) throw invalid("ref is required");
            switch (CategoryExports.verify(settings.signingSecret(), ref, ctx.tenantId(), id, ctx.actorId(), now())) {
                case VALID -> { }
                case EXPIRED -> throw new ExportEngineException(Kind.GONE, "REF_EXPIRED", "the download reference has expired; request a new one");
                default -> throw new ExportEngineException(Kind.FORBIDDEN, "REF_INVALID", "invalid download reference");
            }
            String payload = repo.payload(ctx.tenantId(), id).orElseThrow(() -> new ExportEngineException(Kind.GONE, "EXPIRED", "the export has expired"));
            audit.record(ctx, null, AUDIT_ACTION, id, "Downloaded category export job " + id + " (" + j.recordCount() + " de-identified records, " + j.byteSize() + " bytes)");
            return new Download(j.filename(), j.mimeType(), payload);
        });
    }

    private JobRow downloadable(TenantContext ctx, String id) {
        JobRow j = visible(ctx, repo.find(ctx.tenantId(), id));
        if (!j.requestedBy().equals(ctx.actorId())) throw new ExportEngineException(Kind.FORBIDDEN, "NOT_REQUESTER", "only the requester can download an export");
        if (j.status() == Status.EXPIRED || (j.status() == Status.SUCCEEDED && !now().isBefore(j.expiresAt()))) throw new ExportEngineException(Kind.GONE, "EXPIRED", "the export has expired");
        if (j.status() != Status.SUCCEEDED) throw new ExportEngineException(Kind.CONFLICT, "NOT_READY", "the export job is " + j.status().db());
        return j;
    }

    private static boolean canSee(TenantContext ctx, JobRow j) {
        return j.facilityIds().stream().allMatch(ctx::canAccessFacility) && (j.requestedBy().equals(ctx.actorId()) || ctx.roles().stream().anyMatch(CONFIG_ROLES::contains));
    }

    private static JobRow visible(TenantContext ctx, Optional<JobRow> j) {
        if (j.isEmpty() || !canSee(ctx, j.get())) throw new ExportEngineException(Kind.NOT_FOUND, "NOT_FOUND", "export job not found");
        return j.get();
    }

    // ---- worker ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------
    /** One worker pass for a tenant: expire due payloads, then claim and run up to {@code batch} queued jobs. {@code system} is a system context of the tenant. */
    public int runQueued(TenantContext system, int batch) {
        tx.execute(system, () -> repo.expireDue(system.tenantId(), now(), 500));
        List<JobRow> claimed = tx.execute(system, () -> repo.claimQueued(system.tenantId(), Math.max(1, batch), now()));
        for (JobRow j : claimed) process(system.tenantId(), j);
        return claimed.size();
    }

    private void process(String tenantId, JobRow j) {
        // the job runs with the requester's identity as it was at submission (roles snapshot) and only the requested facilities
        TenantContext as = new TenantContext(tenantId, Set.copyOf(j.facilityIds()), j.requestedBy(), Set.copyOf(j.requesterRoles()), false);
        try {
            CategoryDatasets.Producer producer;
            try { producer = producer(j.category(), j.domain(), j.format()); } catch (ExportEngineException e) { fail(as, j, Failure.SOURCE_REFUSED, "the dataset has no source"); return; }
            var salt = tx.execute(as, () -> research.findSalt(tenantId, StudySalts.cleanProtocol(j.irbProtocol()), false));
            if (salt.isEmpty()) { fail(as, j, Failure.STUDY_SALT_MISSING, "no study salt exists for this protocol"); return; }
            CategoryDatasets.Dataset ds;
            try { ds = producer.produce(as, Set.copyOf(j.facilityIds()), salt.get().salt(), j.maxRows()); } catch (ExportEngineException e) { fail(as, j, Failure.SOURCE_REFUSED, "the data source refused the request"); return; }
            if (ds.sourceCount() > j.maxRows() || ds.records().size() > j.maxRows()) { fail(as, j, Failure.ROW_LIMIT_EXCEEDED, "the source has more than " + j.maxRows() + " rows"); return; }
            if (ds.records().isEmpty()) { fail(as, j, Failure.NO_RECORDS, "the requested facilities have no records"); return; }
            KAnonymity.Result k = KAnonymity.enforce(ds.records(), j.kThreshold());
            if (k.records().isEmpty()) { fail(as, j, Failure.K_ANONYMITY_REMOVED_ALL, "k-anonymity would remove every record"); return; }
            if (ExportJobs.residualPhiHits(k.records(), ds.needles()) > 0) { fail(as, j, Failure.PHI_RESIDUAL_DETECTED, "identifiers were found in the payload; nothing was stored"); return; }

            Instant now = now();
            Map<String, Object> aggregates = new LinkedHashMap<>();
            for (String field : ds.aggregateFields()) {
                Map<String, Long> counts = new TreeMap<>();
                for (Map<String, Object> r : k.records()) counts.merge(String.valueOf(r.get(field)), 1L, Long::sum);
                aggregates.put(field, CategoryExports.suppressSmallCells(counts, j.smallCellThreshold()));
            }
            Map<String, Object> privacy = new LinkedHashMap<>();
            privacy.put("kThreshold", j.kThreshold());
            privacy.put("kAnonymitySatisfied", k.report().kAnonymitySatisfied());
            privacy.put("distinctEquivalenceClasses", k.report().distinctEquivalenceClasses());
            privacy.put("smallCellsDetected", k.report().smallCellsDetected());
            privacy.put("recordsRemovedByKAnonymity", k.report().recordsRemoved());
            privacy.put("quasiIdentifiersEvaluated", KAnonymity.QUASI_IDENTIFIERS);
            privacy.put("smallCellThreshold", j.smallCellThreshold());
            privacy.put("aggregates", aggregates);
            privacy.put("residualIdentifierHits", 0);
            privacy.put("studySaltKeyVersion", salt.get().keyVersion());
            String payload;
            if ("fhir".equals(j.format())) {
                payload = JSON.writeValueAsString(ResearchFhirBundle.render(j.id(), now, k.records()));
                if (ExportJobs.residualPhiHits(List.of(Map.of("bundle", payload)), ds.needles()) > 0) { fail(as, j, Failure.PHI_RESIDUAL_DETECTED, "identifiers were found in the payload; nothing was stored"); return; }
            } else if ("csv".equals(j.format())) {
                payload = CategoryExports.csv(ds.csvColumns(), k.records());
            } else {
                Map<String, Object> meta = new LinkedHashMap<>();
                meta.put("jobId", j.id());
                meta.put("exportCategory", j.category());
                meta.put("domain", j.domain());
                meta.put("complianceStandard", "HIPAA_SAFE_HARBOR_18_IDENTIFIERS");
                meta.put("irbProtocol", j.irbProtocol());
                meta.put("intendedUse", j.intendedUse());
                meta.put("recordCount", k.records().size());
                meta.put("generatedAt", now.toString());
                meta.put("privacy", privacy);
                Map<String, Object> doc = new LinkedHashMap<>();
                doc.put("exportMetadata", meta);
                doc.put("records", k.records());
                payload = JSON.writeValueAsString(doc);
            }
            long bytes = payload.getBytes(StandardCharsets.UTF_8).length;
            if (bytes > j.maxBytes()) { fail(as, j, Failure.SIZE_LIMIT_EXCEEDED, "the payload exceeds " + j.maxBytes() + " bytes"); return; }
            String checksum = ExportJobs.sha256Hex(payload);
            var result = new CategoryExportRepository.Result(salt.get().keyVersion(), k.records().size(), ds.sourceCount(), k.report().recordsRemoved(), CategoryExports.filename(j.category(), j.id(), now, j.format()),
                    CategoryExports.mimeType(j.format()), checksum, bytes, JSON.writeValueAsString(privacy), payload, now.plus(settings.retention()));
            tx.execute(as, () -> {
                // a cancelled (or otherwise moved) job keeps its state: the version check discards the result
                if (repo.succeed(tenantId, j.id(), j.version(), result, now))
                    audit.record(as, null, AUDIT_ACTION, j.id(), "Category export job " + j.id() + " succeeded (" + result.recordCount() + " de-identified records)");
                return null;
            });
        } catch (RuntimeException e) {
            fail(as, j, "INTERNAL", "the export job failed");   // the message never carries the exception text (it could quote data)
        }
    }

    private CategoryDatasets.Producer producer(String category, String domain, String format) {
        return "fhir".equals(format) ? datasets.resolveFhir(category, domain) : datasets.resolve(category, domain);
    }

    private void fail(TenantContext as, JobRow j, String code, String message) {
        tx.execute(as, () -> repo.fail(as.tenantId(), j.id(), j.version(), code, message, now()));
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    /** Visible for the controller: the job's privacy report as a JSON tree (or null). */
    public static Object privacyReport(JobRow j) {
        return j.privacyReport() == null ? null : JSON.readTree(j.privacyReport());
    }

}
