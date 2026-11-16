package com.opeshealth.research_ctms.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.research_ctms.application.PharmacyExportRepository.JobRow;
import com.opeshealth.research_ctms.application.PharmacyExportRepository.Salt;
import com.opeshealth.research_ctms.application.ResearchException.Kind;
import com.opeshealth.research_ctms.domain.ExportJobs;
import com.opeshealth.research_ctms.domain.ExportJobs.Failure;
import com.opeshealth.research_ctms.domain.KAnonymity;
import com.opeshealth.research_ctms.domain.PharmacyExports;
import com.opeshealth.research_ctms.domain.PharmacyExports.Category;
import com.opeshealth.research_ctms.domain.PharmacyExports.Source;
import com.opeshealth.research_ctms.domain.ResearchExportPolicy;
import com.opeshealth.research_ctms.domain.ScrubbingLogs;
import com.opeshealth.research_ctms.domain.ScrubbingLogs.Entry;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pharmacy research exports over FHIR-ingested dispensations (D1651-D1655): privacy audit, category dataset jobs (drug betterment, epidemiological surveillance) and the aggregate preview. Everything reuses the module
 * 81 gates: role RESEARCH_DEID_EXPORT ({@link ResearchExportPolicy}) before anything is read, facility access, cross-facility = research role + ACTIVE licensing consent, the study-protocol salt (read from
 * {@code study_protocol_salts}; never derived or defaulted here, D460), k-anonymity with k &gt;= 5 stated explicitly ({@link KAnonymity}), the residual identifier scan and the scrubbing-log ledger. Like
 * the patient-cohort jobs it NEVER returns, downloads or releases the payload (D139, {@code ResearchNoTransmissionTest}): the API shows the artefact record only. Every operation writes the tenant audit trail.
 */
public class PharmacyExportService {
    /** Tenant audit-trail action. The TypeScript wrote CLINICAL_ACCESS to the platform master log; that action exists only on the platform chain, which a tenant actor cannot write (D1657). */
    static final String AUDIT_ACTION = "EXPORT_DATA";
    public static final int MAX_SOURCE = 50_000;
    public static final int MAX_FACILITIES = 100;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record Request(String category, String protocolId, String intendedUse, int kAnonymityThreshold, Set<String> facilityIds) {}

    public record AuditReport(String auditId, Instant generatedAt, String auditorActor, String exportCategory, String categoryLabel, String outputFormat, List<String> facilityIds, String irbProtocol, long recordsAuditedCount,
                              long totalPiiFieldsRemovedCount, String sha256AuditDigest, String categorySummaryNote, String zeroPhiAttestation, List<PharmacyExports.Field> piiFieldsRemoved) {}

    public record Preview(long recordCount, int kThreshold, Map<String, Long> byDrugCategory, Map<String, Long> byAgeBand, Map<String, Long> byGender) {}

    private final TenantScopedTransactions tx;
    private final PharmacyExportRepository repo;
    private final ResearchRepository research;
    private final ResearchEvents events;
    private final IdempotencyKeys idempotency;
    private final AuditRecorder audit;
    private final Clock clock;

    public PharmacyExportService(TenantScopedTransactions tx, PharmacyExportRepository repo, ResearchRepository research, ResearchEvents events, IdempotencyKeys idempotency, AuditRecorder audit, Clock clock) {
        this.tx = tx; this.repo = repo; this.research = research; this.events = events; this.idempotency = idempotency; this.audit = audit; this.clock = clock;
    }

    public static void requireRole(TenantContext ctx) {
        if (ResearchExportPolicy.decideDeidentified(ctx.roles()) != ResearchExportPolicy.Decision.ALLOW) throw new ResearchException(Kind.FORBIDDEN, "role not permitted");
    }

    public static Request request(String category, String protocolId, String intendedUse, Integer k, Set<String> facilityIds) {
        if (category == null || category.isBlank()) throw new ResearchException(Kind.INVALID, "exportCategory is required");
        if (!PharmacyExports.AUDIT_CATEGORIES.contains(category)) throw new ResearchException(Kind.INVALID, "unknown exportCategory");
        if (protocolId == null || protocolId.isBlank() || protocolId.length() > 120) throw new ResearchException(Kind.INVALID, "irbProtocol is required (max 120 characters); there is no default protocol");
        if (intendedUse == null || intendedUse.isBlank() || intendedUse.length() > 300) throw new ResearchException(Kind.INVALID, "intendedUse is required (max 300 characters)");
        if (k == null) throw new ResearchException(Kind.INVALID, "kAnonymityThreshold is required; there is no default");
        if (k < KAnonymity.MIN_K) throw new ResearchException(Kind.INVALID, "kAnonymityThreshold must be at least " + KAnonymity.MIN_K);
        checkFacilities(facilityIds);
        return new Request(category, protocolId.trim(), intendedUse.trim(), k, facilityIds);
    }

    private static void checkFacilities(Set<String> facilityIds) {
        if (facilityIds == null || facilityIds.isEmpty()) throw new ResearchException(Kind.INVALID, "facilityIds is required (at least one facility)");
        if (facilityIds.size() > MAX_FACILITIES) throw new ResearchException(Kind.INVALID, "at most " + MAX_FACILITIES + " facilities");
        for (String f : facilityIds) if (f == null || f.isBlank() || f.length() > 64) throw new ResearchException(Kind.INVALID, "invalid facility id");
    }

    private void gateFacilities(TenantContext ctx, Set<String> facilityIds) {
        for (String f : facilityIds) if (!ctx.canAccessFacility(f)) throw new ResearchException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        if (facilityIds.size() > 1 && !ResearchExportPolicy.mayExportCrossFacility(ctx.roles())) throw new ResearchException(Kind.FORBIDDEN, "a cross-facility export needs a research role");
    }

    // ---- privacy audit ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------
    public AuditReport privacyAudit(TenantContext ctx, String category, String outputFormat, Set<String> facilityIds, String irbProtocol) {
        requireRole(ctx);
        if (category == null || !PharmacyExports.AUDIT_CATEGORIES.contains(category)) throw new ResearchException(Kind.INVALID, "unknown exportCategory");
        checkFacilities(facilityIds);
        if (irbProtocol == null || irbProtocol.isBlank() || irbProtocol.length() > 120) throw new ResearchException(Kind.INVALID, "irbProtocol is required (max 120 characters)");
        String format = outputFormat == null || outputFormat.isBlank() ? "json" : outputFormat;
        if (!Set.of("csv", "json", "jsonl", "sql", "fhir_json").contains(format)) throw new ResearchException(Kind.INVALID, "unknown outputFormat");
        gateFacilities(ctx, facilityIds);
        return tx.execute(ctx, () -> {
            Instant now = now();
            List<Source> src = repo.dispensations(ctx.tenantId(), new TreeSet<>(facilityIds), MAX_SOURCE);
            LocalDate asOf = now.atZone(ZoneOffset.UTC).toLocalDate();
            Set<String> patients = new LinkedHashSet<>();
            Set<String> geriatric = new LinkedHashSet<>();
            for (Source s : src) {
                patients.add(s.patientRef());
                if ("90+".equals(PharmacyExports.ageBand(s.dateOfBirth(), asOf))) geriatric.add(s.patientRef());
            }
            // there is no encounter source in Java yet: encounters count as 0 and the report says so in the note
            var a = PharmacyExports.audit(category, new PharmacyExports.Counts(patients.size(), 0, src.size(), geriatric.size()));
            String auditId = "AUDIT-PRIV-" + UUID.randomUUID();
            List<String> facilities = new ArrayList<>(new TreeSet<>(facilityIds));
            String digest = ExportJobs.sha256Hex(auditId + "|" + category + "|" + format + "|" + a.totalPiiFieldsRemovedCount() + "|" + a.recordsAuditedCount());
            audit.record(ctx, null, AUDIT_ACTION, auditId, "Category privacy audit " + auditId + " (" + category + ", " + a.recordsAuditedCount() + " records, " + facilities.size() + " facilities)");
            events.publish(ctx, null, auditId, "privacy_audit", "research_ctms.privacy_audit.generated", "{\"auditId\":\"" + auditId + "\"}");
            return new AuditReport(auditId, now, ctx.actorId(), category, label(category), format, facilities, irbProtocol.trim(), a.recordsAuditedCount(), a.totalPiiFieldsRemovedCount(), "SHA256:" + digest,
                    a.categorySummaryNote() + " (Encounters have no Java source yet and count as 0.)", "NOT_ATTESTED_BY_REPORT: zero-PHI is attested only by an export job's residual identifier scan", a.piiFieldsRemoved());
        });
    }

    static String label(String category) {
        return switch (category) {
            case "clinical_medicine_research" -> "Medical Research & Clinical Studies";
            case "ai_machine_learning_training" -> "AI / Machine Learning Model Training";
            case "drug_betterment_pharmacology" -> "Drug Betterment / Efficacy Analysis";
            case "epidemiological_surveillance" -> "Epidemiological Surveillance";
            default -> "Health Economics & Supply Chain";
        };
    }

    // ---- preview (aggregate only; no row-level data leaves) ------------------------------------------------------------------------------------------------------------------------------
    public Preview preview(TenantContext ctx, Set<String> facilityIds, String drugCategory) {
        requireRole(ctx);
        checkFacilities(facilityIds);
        gateFacilities(ctx, facilityIds);
        return tx.execute(ctx, () -> {
            LocalDate asOf = now().atZone(ZoneOffset.UTC).toLocalDate();
            List<Source> src = repo.dispensations(ctx.tenantId(), new TreeSet<>(facilityIds), MAX_SOURCE).stream().filter(s -> drugCategory == null || drugCategory.equals("all") || drugCategory.equals(s.drugCategory())).toList();
            Map<String, Long> cat = new TreeMap<>(), age = new TreeMap<>(), sex = new TreeMap<>();
            for (Source s : src) {
                cat.merge(s.drugCategory(), 1L, Long::sum);
                age.merge(PharmacyExports.ageBand(s.dateOfBirth(), asOf), 1L, Long::sum);
                sex.merge(s.gender(), 1L, Long::sum);
            }
            audit.record(ctx, null, AUDIT_ACTION, null, "Pharmacy export preview (aggregate) over " + facilityIds.size() + " facilities, " + src.size() + " dispensations");
            return new Preview(src.size(), KAnonymity.MIN_K, suppress(cat), suppress(age), suppress(sex));
        });
    }

    /** A cell below the minimum k is reported as -1 (suppressed), never as a small number. */
    private static Map<String, Long> suppress(Map<String, Long> m) {
        Map<String, Long> out = new LinkedHashMap<>();
        m.forEach((k, v) -> out.put(k, v < KAnonymity.MIN_K ? -1L : v));
        return out;
    }

    // ---- category dataset job --------------------------------------------------------------------------------------------------------------------------------------------------------------------
    public JobRow create(TenantContext ctx, Request req, String key) {
        requireRole(ctx);
        if (key == null || key.isBlank()) throw new ResearchException(Kind.INVALID, "Idempotency-Key header is required");
        Category category;
        try {
            category = Category.fromDb(req.category());
        } catch (IllegalArgumentException e) {
            throw new ResearchException(Kind.INVALID, "category '" + req.category() + "' cannot be generated: AI-training and clinical-research datasets need encounters and vitals, which have no Java source yet");
        }
        gateFacilities(ctx, req.facilityIds());
        final Category cat = category;
        return tx.execute(ctx, () -> {
            String material = "pharmacy-export|" + req.category() + "|" + req.protocolId() + "|" + req.intendedUse() + "|" + req.kAnonymityThreshold() + "|" + new TreeSet<>(req.facilityIds());
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new ResearchException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return visible(ctx, repo.findJob(ctx.tenantId(), prior.get().resultId()).orElseThrow(() -> new ResearchException(Kind.NOT_FOUND, "export job not found")));
            }
            Salt salt = repo.studySalt(ctx.tenantId(), req.protocolId()).orElseThrow(() -> new ResearchException(Kind.INVALID, "no study-protocol salt exists for this protocol: create it first (study-salt rotation)"));
            Instant now = now();
            String id = "PHX-JOB-" + UUID.randomUUID();
            boolean cross = req.facilityIds().size() > 1;
            List<String> included;
            List<String> excluded;
            if (cross) {
                Map<String, String> consent = research.consentByFacility(ctx.tenantId(), req.facilityIds());
                included = ResearchExportPolicy.eligibleFacilities(consent).stream().filter(req.facilityIds()::contains).toList();
                excluded = new TreeSet<>(req.facilityIds()).stream().filter(f -> !included.contains(f)).toList();
            } else {
                included = new ArrayList<>(req.facilityIds());
                excluded = List.of();
            }
            List<String> requested = new ArrayList<>(new TreeSet<>(req.facilityIds()));
            if (included.isEmpty()) return finish(ctx, key, material, failed(id, req, salt, requested, included, excluded, ctx.actorId(), now, Failure.NO_ELIGIBLE_FACILITY, "no requested facility has an active licensing agreement", 0));
            List<Source> src = repo.dispensations(ctx.tenantId(), new TreeSet<>(included), MAX_SOURCE + 1);
            if (src.size() > MAX_SOURCE) throw new ResearchException(Kind.INVALID, "the facilities hold more than " + MAX_SOURCE + " dispensations: narrow the scope (never truncated)");
            if (src.isEmpty()) return finish(ctx, key, material, failed(id, req, salt, requested, included, excluded, ctx.actorId(), now, Failure.NO_RECORDS, "the included facilities have no dispensations to export", 0));

            LocalDate asOf = now.atZone(ZoneOffset.UTC).toLocalDate();
            List<Map<String, Object>> records;
            long removed = 0;
            Map<String, Object> kMeta = new LinkedHashMap<>();
            if (cat == Category.DRUG_BETTERMENT_PHARMACOLOGY) {
                List<Map<String, Object>> raw = new ArrayList<>();
                for (Source s : src) raw.add(PharmacyExports.drugBettermentRecord(PharmacyExports.deidentify(s, salt.salt(), asOf)));
                KAnonymity.Result k = KAnonymity.enforce(raw, req.kAnonymityThreshold());
                records = k.records();
                removed = k.report().recordsRemoved();
                kMeta.put("kThreshold", k.report().kThreshold()); kMeta.put("smallCellsDetected", k.report().smallCellsDetected()); kMeta.put("recordsRemoved", k.report().recordsRemoved()); kMeta.put("kAnonymitySatisfied", k.report().kAnonymitySatisfied());
            } else {
                var epi = PharmacyExports.epidemiology(src, req.kAnonymityThreshold());
                records = epi.rows();
                removed = epi.suppressedCells();
                kMeta.put("kThreshold", req.kAnonymityThreshold()); kMeta.put("cellsSuppressed", epi.suppressedCells()); kMeta.put("unclassifiedDispensations", epi.unclassifiedDispensations());
            }
            if (records.isEmpty()) return finish(ctx, key, material, failed(id, req, salt, requested, included, excluded, ctx.actorId(), now, Failure.K_ANONYMITY_REMOVED_ALL, "k-anonymity would remove every record", src.size()));

            Set<String> needles = new LinkedHashSet<>();
            for (Source s : src) if (s.patientRef().trim().length() >= 3) needles.add(s.patientRef().trim());
            if (ExportJobs.residualPhiHits(records, needles) > 0) return finish(ctx, key, material, failed(id, req, salt, requested, included, excluded, ctx.actorId(), now, Failure.PHI_RESIDUAL_DETECTED, "identifiers were found in the payload; nothing was stored", src.size()));

            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("datasetType", cat == Category.DRUG_BETTERMENT_PHARMACOLOGY ? "WHO_ATC_SUBSTANCE_PROFILES" : "SYNDROMIC_DISPENSATION_COUNTS");
            meta.put("exportCategory", cat.db());
            meta.put("format", "json");
            meta.put("complianceStandard", "HIPAA_SAFE_HARBOR_18_IDENTIFIERS");
            meta.put("irbProtocol", req.protocolId());
            meta.put("studySaltKeyVersion", salt.keyVersion());
            meta.put("intendedUse", req.intendedUse());
            meta.put("kAnonymity", kMeta);
            meta.put("recordCount", records.size());
            meta.put("generatedAt", now.toString());
            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put("exportMetadata", meta);
            doc.put("records", records);
            String payload = JSON.writeValueAsString(doc);
            String checksum = ExportJobs.sha256Hex(payload);

            String day = now.atZone(ZoneOffset.UTC).toLocalDate().toString().replace("-", "");
            long seq = research.nextSequence(ctx.tenantId(), "scrub", day, 101);
            Entry entry;
            try {
                entry = new Entry(Entry.logId(now, seq), now, ScrubbingLogs.Operation.PHARMACY_DATASET_DOWNLOAD, cat.logCategory(), label(cat.db()), ScrubbingLogs.Format.JSON, records.size(), src.size() * 2L,
                        "HIPAA Safe Harbor Title 45 CFR 164.514(b)(2)", List.of("Study protocol salt key v" + salt.keyVersion(), "k-anonymity k=" + req.kAnonymityThreshold() + "; removed: " + removed, "IRB protocol: " + req.protocolId(), "Source: FHIR-ingested dispensations"),
                        ScrubbingLogs.Validation.NOT_APPLICABLE, "SHA256:" + checksum.substring(0, 15), true, ctx.actorId());
            } catch (ScrubbingLogs.ScrubbingValidationException e) {
                throw new ResearchException(Kind.INVALID, e.getMessage());
            }
            research.insertScrubbing(ctx.tenantId(), entry);
            events.publish(ctx, null, entry.logId(), "scrubbing_log", "research_ctms.scrubbing_log.recorded", "{\"logId\":\"" + entry.logId() + "\"}");
            JobRow done = new JobRow(id, cat.db(), req.protocolId(), salt.keyVersion(), req.intendedUse(), req.kAnonymityThreshold(), requested, included, excluded, ctx.actorId(), now, "completed", null, null, records.size(), src.size(), removed,
                    checksum, (long) payload.getBytes(java.nio.charset.StandardCharsets.UTF_8).length, true, ExportJobs.certificateId(checksum), entry.logId());
            repo.insertJob(ctx.tenantId(), done, payload);
            audit.record(ctx, null, AUDIT_ACTION, id, "Pharmacy " + cat.db() + " export job " + id + " completed: " + records.size() + " records, scrubbing log " + entry.logId());
            events.publish(ctx, null, id, "pharmacy_export_job", "research_ctms.pharmacy_export_job.completed", "{\"jobId\":\"" + id + "\",\"recordCount\":" + records.size() + "}");
            return finish(ctx, key, material, done, null);
        });
    }

    private JobRow finish(TenantContext ctx, String key, String material, JobRow job) { return finish(ctx, key, material, job, null); }

    private JobRow finish(TenantContext ctx, String key, String material, JobRow job, String payload) {
        if (!"completed".equals(job.status())) {
            repo.insertJob(ctx.tenantId(), job, null);
            audit.record(ctx, null, AUDIT_ACTION, job.id(), "Pharmacy " + job.category() + " export job " + job.id() + " failed: " + job.errorCode());
            events.publish(ctx, null, job.id(), "pharmacy_export_job", "research_ctms.pharmacy_export_job.failed", "{\"jobId\":\"" + job.id() + "\",\"errorCode\":\"" + job.errorCode() + "\"}");
        }
        idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), job.id());
        return job;
    }

    private static JobRow failed(String id, Request req, Salt salt, List<String> requested, List<String> included, List<String> excluded, String actor, Instant now, String code, String message, long sourceCount) {
        return new JobRow(id, req.category(), req.protocolId(), salt.keyVersion(), req.intendedUse(), req.kAnonymityThreshold(), requested, included, excluded, actor, now, "failed", code, message, 0, sourceCount, 0, null, null, false, null, null);
    }

    public JobRow get(TenantContext ctx, String id) {
        requireRole(ctx);
        return tx.execute(ctx, () -> visible(ctx, repo.findJob(ctx.tenantId(), id).orElseThrow(() -> new ResearchException(Kind.NOT_FOUND, "export job not found"))));
    }

    public List<JobRow> list(TenantContext ctx, String cursor, int limit) {
        requireRole(ctx);
        return tx.execute(ctx, () -> repo.jobs(ctx.tenantId(), cursor, Math.max(1, Math.min(limit, 200))).stream().filter(j -> j.requestedFacilityIds().stream().allMatch(ctx::canAccessFacility)).toList());
    }

    private static JobRow visible(TenantContext ctx, JobRow j) {
        if (!j.requestedFacilityIds().stream().allMatch(ctx::canAccessFacility)) throw new ResearchException(Kind.NOT_FOUND, "export job not found");
        return j;
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
}
