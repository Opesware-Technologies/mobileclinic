package com.opeshealth.research_ctms.application;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.application.ResearchRepository.ExportJobsStatusFilter;
import com.opeshealth.research_ctms.application.ResearchRepository.Page;
import com.opeshealth.research_ctms.domain.DeidEngine;
import com.opeshealth.research_ctms.domain.DeidEngine.SourcePatient;
import com.opeshealth.research_ctms.domain.DeidPipelines.Pipeline;
import com.opeshealth.research_ctms.domain.DeidPipelines.PipelineValidationException;
import com.opeshealth.research_ctms.domain.DeidPipelines.StandardRules;
import com.opeshealth.research_ctms.domain.ExportJobs;
import com.opeshealth.research_ctms.domain.ExportJobs.Artefact;
import com.opeshealth.research_ctms.domain.ExportJobs.ExportJobException;
import com.opeshealth.research_ctms.domain.ExportJobs.Failure;
import com.opeshealth.research_ctms.domain.ExportJobs.Job;
import com.opeshealth.research_ctms.domain.ExportJobs.Request;
import com.opeshealth.research_ctms.domain.KAnonymity;
import com.opeshealth.research_ctms.domain.ResearchExportPolicy;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.Category;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.Entry;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.Format;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.Operation;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.ScrubbingValidationException;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.Validation;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/**
 * De-identified research export JOBS (D135-D139): runs the de-identification of the patient cohort with a configured pipeline, enforces consent and k-anonymity, attests the record count and records the payload
 * artefact with its checksum, all in ONE tenant-scoped transaction together with the scrubbing-log entry. It NEVER transmits, downloads or releases anything: the only way out of this class is the artefact record, and
 * the release step is {@link ExportJobs.ReleasePort} (disabled, owner decision).
 *
 * <p>Gates, in order: role (RESEARCH_DEID_EXPORT, {@link ResearchExportPolicy}); facility scope; more than one facility needs a research role and only facilities whose licensing {@code consent_status} is {@code active}
 * feed the export (the rest are recorded as excluded); the pipeline must be live and keep every Safe Harbor standard rule on; k-anonymity (k &gt;= 5, stated explicitly); a residual identifier scan. A failed gate after the
 * request is accepted leaves a {@code failed} job with a code and stores no payload.
 */
public class ExportService {
    public static final int MAX_COHORT = 50_000;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Port to the patient source (adapter over the patient_access public API). Returns only patients of the given facilities. */
    public interface ExportSource {
        List<SourcePatient> patients(TenantContext ctx, Set<String> facilityIds, int maxRows);
    }

    private final TenantScopedTransactions tx;
    private final ResearchRepository repo;
    private final ResearchEvents events;
    private final IdempotencyKeys idempotency;
    private final ExportSource source;
    private final Clock clock;

    public ExportService(TenantScopedTransactions tx, ResearchRepository repo, ResearchEvents events, IdempotencyKeys idempotency, ExportSource source, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.source = source; this.clock = clock;
    }

    public record JobResult(Job job, Artefact artefact) {}

    public JobResult create(TenantContext ctx, Request req, String key) {
        requireRole(ctx);
        for (String f : req.facilityIds()) if (!ctx.canAccessFacility(f)) throw new ResearchException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        boolean cross = req.facilityIds().size() > 1;
        if (cross && !ResearchExportPolicy.mayExportCrossFacility(ctx.roles())) throw new ResearchException(Kind.FORBIDDEN, "a cross-facility export needs a research role");
        return tx.execute(ctx, () -> {
            String material = "export|" + req.pipelineId() + "|" + req.irbProtocol() + "|" + req.intendedUse() + "|" + req.kAnonymityThreshold() + "|" + new TreeSet<>(req.facilityIds());
            String replay = replay(ctx, key, material);
            if (replay != null) { JobResult replayed = load(ctx, replay); if (!visible(ctx, replayed.job())) throw new ResearchException(Kind.NOT_FOUND, "export job not found"); return replayed; }   // D521: mirrors get

            Pipeline pipeline = repo.findPipeline(ctx.tenantId(), req.pipelineId(), false).orElseThrow(() -> new ResearchException(Kind.NOT_FOUND, "pipeline not found"));
            if (pipeline.retired()) throw new ResearchException(Kind.INVALID, "a retired pipeline cannot be used");
            requireSafeHarborRules(pipeline.standardRules());

            Instant now = now();
            Job queued = Job.queued(UUID.randomUUID().toString(), req, pipeline.version(), cross, ctx.actorId(), now);
            repo.insertExportJob(ctx.tenantId(), queued);

            // consent gate: only facilities with an active (signed) agreement may feed a cross-facility export
            List<String> included;
            List<String> excluded;
            if (cross) {
                Map<String, String> consent = repo.consentByFacility(ctx.tenantId(), req.facilityIds());
                included = ResearchExportPolicy.eligibleFacilities(consent).stream().filter(req.facilityIds()::contains).toList();
                excluded = new TreeSet<>(req.facilityIds()).stream().filter(f -> !included.contains(f)).toList();
            } else {
                included = new ArrayList<>(req.facilityIds());
                excluded = List.of();
            }
            Job running = queued.start(included, excluded, now);
            save(ctx, queued, running);
            if (included.isEmpty()) return fail(ctx, running, Failure.NO_ELIGIBLE_FACILITY, "no requested facility has an active licensing agreement", key, material);

            List<SourcePatient> patients = source.patients(ctx, new TreeSet<>(included), MAX_COHORT).stream().filter(p -> included.contains(p.facilityId())).toList();
            if (patients.isEmpty()) return fail(ctx, running, Failure.NO_RECORDS, "the included facilities have no patients to export", key, material);

            DeidEngine.Cohort cohort;
            try {
                cohort = DeidEngine.cohort(patients, pipeline);
            } catch (DeidEngine.RuleBudgetExceededException e) {
                return fail(ctx, running, Failure.RULE_BUDGET_EXCEEDED, e.getMessage(), key, material);
            }
            KAnonymity.Result k = KAnonymity.enforce(cohort.records(), req.kAnonymityThreshold());
            if (k.records().isEmpty()) return fail(ctx, running, Failure.K_ANONYMITY_REMOVED_ALL, "k-anonymity would remove every record", key, material);

            long residual = ExportJobs.residualPhiHits(k.records(), DeidEngine.identifierNeedles(patients));
            if (residual > 0) return fail(ctx, running, Failure.PHI_RESIDUAL_DETECTED, "identifiers were found in the payload; nothing was stored", key, material);

            // record-count attestation: the count is derived from the records in the payload, per facility, never supplied by a caller
            Map<String, Long> byFacility = new TreeMap<>();
            for (int idx : k.keptIndexes()) byFacility.merge(patients.get(idx).facilityId(), 1L, Long::sum);
            long count = k.records().size();

            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("datasetType", "PATIENT_COHORT_SAFE_HARBOR");
            meta.put("domain", "patients_cohort");
            meta.put("format", "json");
            meta.put("complianceStandard", "HIPAA_SAFE_HARBOR_18_IDENTIFIERS");
            meta.put("pipelineId", pipeline.id());
            meta.put("pipelineName", pipeline.name());
            meta.put("pipelineVersion", pipeline.version());
            meta.put("irbProtocol", req.irbProtocol());
            meta.put("intendedUse", req.intendedUse());
            meta.put("kAnonymity", kReport(k.report()));
            meta.put("recordCount", count);
            meta.put("generatedAt", now.toString());
            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put("exportMetadata", meta);
            doc.put("records", k.records());
            String payload = JSON.writeValueAsString(doc);
            String checksum = ExportJobs.sha256Hex(payload);

            // the scrubbing-log entry is written before the artefact that references it, in the same transaction
            String day = now.atZone(ZoneOffset.UTC).toLocalDate().toString().replace("-", "");
            long seq = repo.nextSequence(ctx.tenantId(), "scrub", day, 101);
            Entry entry;
            try {
                entry = new Entry(Entry.logId(now, seq), now, Operation.BATCH_PIPELINE_DOWNLOAD, Category.BATCH_CUSTOM_PIPELINE, "Configurable pipeline: patient cohort (Safe Harbor)", Format.JSON, count, cohort.totalStandard() + cohort.totalCustom(),
                        "HIPAA Safe Harbor Title 45 CFR 164.514(b)(2)", rules(pipeline, req, k.report()), Validation.VERIFIED, "SHA256:" + checksum.substring(0, 15), true, ctx.actorId());
            } catch (ScrubbingValidationException e) {
                throw new ResearchException(Kind.INVALID, e.getMessage());
            }
            repo.insertScrubbing(ctx.tenantId(), entry);
            events.publish(ctx, null, entry.logId(), "scrubbing_log", "research_ctms.scrubbing_log.recorded", "{\"logId\":\"" + entry.logId() + "\"}");

            String filename = "opes-clinical-medicine-research-patients-cohort-" + (included.size() == 1 ? included.get(0).replaceAll("[^A-Za-z0-9_-]", "-") : "multi-facility") + "-" + day.substring(0, 4) + "-" + day.substring(4, 6) + "-" + day.substring(6) + ".json";
            Artefact artefact = new Artefact(running.id(), filename, "application/json;charset=utf-8", count, patients.size(), k.report().recordsRemoved(), byFacility, checksum, payload.getBytes(java.nio.charset.StandardCharsets.UTF_8).length,
                    true, 0, ExportJobs.certificateId(checksum), "COMPLIANT_ZERO_PHI", entry.logId(), now);
            Job done = running.complete(now);
            save(ctx, running, done);
            repo.insertArtefact(ctx.tenantId(), artefact, payload);
            events.publish(ctx, null, done.id(), "export_job", "research_ctms.export_job.completed", "{\"jobId\":\"" + done.id() + "\",\"recordCount\":" + count + "}");
            remember(ctx, key, material, done.id());
            return load(ctx, done.id());
        });
    }

    public JobResult get(TenantContext ctx, String id) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            JobResult r = load(ctx, id);
            if (!visible(ctx, r.job())) throw new ResearchException(Kind.NOT_FOUND, "export job not found");
            return r;
        });
    }

    public Page<Job> list(TenantContext ctx, ExportJobsStatusFilter status, String cursor, int limit) {
        requireRole(ctx);
        return tx.execute(ctx, () -> {
            Page<Job> page = repo.exportJobs(ctx.tenantId(), status, cursor, Math.max(1, Math.min(limit, 200)));
            return new Page<>(page.items().stream().filter(j -> visible(ctx, j)).toList(), page.nextCursor());
        });
    }

    // ---- helpers ---------------------------------------------------------------------------------------------------------------
    private JobResult fail(TenantContext ctx, Job running, String code, String message, String key, String material) {
        Job failed = running.fail(code, message, now());
        save(ctx, running, failed);
        events.publish(ctx, null, failed.id(), "export_job", "research_ctms.export_job.failed", "{\"jobId\":\"" + failed.id() + "\",\"errorCode\":\"" + code + "\"}");
        remember(ctx, key, material, failed.id());
        return load(ctx, failed.id());
    }

    private void save(TenantContext ctx, Job before, Job after) {
        if (!repo.saveExportJob(ctx.tenantId(), before, after)) throw new ResearchException(Kind.VERSION_CONFLICT, "export job changed concurrently");
    }

    private JobResult load(TenantContext ctx, String id) {
        Job j = repo.findExportJob(ctx.tenantId(), id, false).orElseThrow(() -> new ResearchException(Kind.NOT_FOUND, "export job not found"));
        return new JobResult(j, repo.findArtefact(ctx.tenantId(), id).orElse(null));
    }

    private static boolean visible(TenantContext ctx, Job j) {
        return j.request().facilityIds().stream().allMatch(ctx::canAccessFacility);
    }

    private static void requireSafeHarborRules(StandardRules r) {
        if (!(r.scrubNames() && r.scrubPhones() && r.scrubEmails() && r.scrubDates() && r.scrubNationalIds() && r.scrubLocations() && r.clampOver89())) {
            throw new ResearchException(Kind.INVALID, "a Safe Harbor export needs every standard rule enabled (names, phones, e-mails, dates, national ids, locations and the over-89 clamp)");
        }
    }

    private static Map<String, Object> kReport(KAnonymity.Report r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kThreshold", r.kThreshold());
        m.put("totalRecordsEvaluated", r.totalRecordsEvaluated());
        m.put("distinctEquivalenceClasses", r.distinctEquivalenceClasses());
        m.put("smallCellsDetected", r.smallCellsDetected());
        m.put("smallCellsSuppressed", r.smallCellsSuppressed());
        m.put("recordsRemoved", r.recordsRemoved());
        m.put("kAnonymitySatisfied", r.kAnonymitySatisfied());
        m.put("quasiIdentifiersEvaluated", KAnonymity.QUASI_IDENTIFIERS);
        return m;
    }

    private static List<String> rules(Pipeline p, Request req, KAnonymity.Report k) {
        List<String> r = new ArrayList<>();
        r.add("Pipeline: " + p.name() + " (v" + p.version() + ")");
        r.add("Age strategy: " + p.age().db());
        r.add("Temporal strategy: " + p.temporal().db());
        r.add("Geo strategy: " + p.geo().db());
        r.add("Pseudonym prefix: " + p.pseudonymPrefix());
        r.add("Custom rules enabled: " + p.customRules().stream().filter(c -> c.enabled()).count());
        r.add("k-anonymity k=" + req.kAnonymityThreshold() + "; records removed: " + k.recordsRemoved());
        r.add("IRB protocol: " + req.irbProtocol());
        return r;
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

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    /** AUTHZ-2: lets the controller refuse a role before the request body is validated. */
    public void authorize(TenantContext ctx) { requireRole(ctx); }

    private static void requireRole(TenantContext ctx) {
        if (ResearchExportPolicy.decideDeidentified(ctx.roles()) != ResearchExportPolicy.Decision.ALLOW) throw new ResearchException(Kind.FORBIDDEN, "role not permitted");
    }

    /** Domain validation of a request becomes a 400. */
    public static Request request(String pipelineId, String irbProtocol, String intendedUse, Integer k, Set<String> facilityIds) {
        try {
            if (k == null) throw new ExportJobException("kAnonymityThreshold is required; there is no default");
            return new Request(pipelineId, irbProtocol, intendedUse, k, facilityIds);
        } catch (ExportJobException | PipelineValidationException e) {
            throw new ResearchException(Kind.INVALID, e.getMessage());
        }
    }
}
