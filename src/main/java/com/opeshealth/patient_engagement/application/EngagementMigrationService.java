package com.opeshealth.patient_engagement.application;

import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.patient_engagement.domain.Engagement.*;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.opeshealth.platform.application.migration.Reconciliation.len;
import static com.opeshealth.platform.application.migration.Reconciliation.n;
import static com.opeshealth.platform.application.migration.Reconciliation.nz;
import static com.opeshealth.platform.application.migration.Reconciliation.required;
import static com.opeshealth.platform.application.migration.Reconciliation.validId;

/**
 * Imports legacy notification templates and the SMS log ({@code state.notificationTemplates}, {@code state.smsLogs}). Admin only; idempotent (existing ids
 * skipped); reconciled through {@link Reconciliation}. Chat messages are not imported (ephemeral staff chat).
 *
 * <p>STATUS HONESTY (D41): the legacy engine logged every dispatch as "delivered" although nothing was ever sent, so a legacy "delivered" or "sent" is not
 * evidence of delivery. EVERY imported log row is stored as {@code queued} (never "delivered"), except a legacy "failed" which stays "failed"; the schema has no
 * "imported" status, so the marker is the creator {@code legacy-import}. RISK: a future messaging gateway that sends {@code queued} rows MUST exclude rows created
 * by {@code legacy-import}, or old reminders would be sent to patients (docs/CLINICAL_REVIEW_TODO.md). The legacy log has no channel, template or facility: the
 * channel is {@code sms} (it is an SMS log), no template code is recorded, and the facility is the request facility; the patient must exist in that facility.
 */
public class EngagementMigrationService {
    public static final String MODULE = "patient_engagement";
    public static final String LEGACY_ACTOR = "legacy-import";

    public record LegacyTemplate(String id, String templateCode, String category, String nameEn, String nameFr, List<String> channels, String subjectEn, String subjectFr, String bodyEn, String bodyFr,
                                 List<String> variables, Boolean isVerifiedBilingual, Boolean isActive) {}
    public record LegacySms(String id, String patientId, String phone, String message, String type, String status, String timestamp) {}
    public record LegacyExport(List<LegacyTemplate> notificationTemplates, List<LegacySms> smsLogs) {}

    private final TenantScopedTransactions tx;
    private final EngagementRepository repo;
    private final PatientDirectory patients;
    private final EngagementEvents events;
    private final MigrationRuns runs;
    private final Clock clock;

    public EngagementMigrationService(TenantScopedTransactions tx, EngagementRepository repo, PatientDirectory patients, EngagementEvents events, MigrationRuns runs, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.runs = runs; this.clock = clock;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new EngagementException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new EngagementException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new EngagementException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacyTemplate> tpls = nz(export == null ? null : export.notificationTemplates());
        List<LegacySms> sms = nz(export == null ? null : export.smsLogs());
        try {
            Reconciliation.checkSizes(tpls, sms);
        } catch (IllegalArgumentException e) {
            throw new EngagementException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);

            EntityRun te = new EntityRun("notificationTemplates", tpls.size());
            Set<String> codes = new HashSet<>(), acceptedIds = new HashSet<>();
            for (LegacyTemplate lt : tpls) {
                String id = lt == null ? null : lt.id();
                try {
                    Template t = toTemplate(lt, now);
                    Optional<Template> existing = acceptedIds.contains(t.id()) ? Optional.of(t) : repo.findTemplate(ctx.tenantId(), t.id());
                    if (existing.isPresent()) {
                        acceptedIds.add(t.id());
                        te.skip(identity(t), identity(existing.get()));
                        continue;
                    }
                    if (!codes.add(t.code()) || repo.templateCodeExists(ctx.tenantId(), t.code())) { te.reject(id, "a template with this code already exists"); continue; }
                    acceptedIds.add(t.id());
                    if (dryRun) { te.imported(line(t), line(t)); continue; }
                    repo.insertTemplate(ctx.tenantId(), t);
                    te.imported(line(t), line(repo.findTemplate(ctx.tenantId(), t.id()).orElseThrow()));
                } catch (RuntimeException e) {
                    te.reject(id, e.getMessage());
                }
            }

            EntityRun se = new EntityRun("smsLogs", sms.size());
            Set<String> acceptedLogs = new HashSet<>();
            Map<String, PatientSummary> cache = new HashMap<>();
            for (LegacySms ls : sms) {
                String id = ls == null ? null : ls.id();
                try {
                    SmsLog l = toLog(ctx, facilityId, ls, cache, now);
                    Optional<SmsLog> existing = acceptedLogs.contains(l.id()) ? Optional.of(l) : repo.findLog(ctx.tenantId(), l.id());
                    if (existing.isPresent()) {
                        acceptedLogs.add(l.id());
                        se.skip(identity(l), identity(existing.get()));
                        continue;
                    }
                    acceptedLogs.add(l.id());
                    if (dryRun) { se.imported(line(l), line(l)); continue; }
                    repo.insertLog(ctx.tenantId(), l);
                    se.imported(line(l), line(repo.findLog(ctx.tenantId(), l.id()).orElseThrow()));
                } catch (RuntimeException e) {
                    se.reject(id, e.getMessage());
                }
            }
            var all = List.of(te.finish(), se.finish());
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all));
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "migration_run", "patient_engagement.migration.completed",
                        "{\"runId\":\"" + runId + "\",\"templates\":" + all.get(0).imported() + ",\"smsLogs\":" + all.get(1).imported() + "}");
            }
            return report;
        });
    }

    private Template toTemplate(LegacyTemplate lt, Instant now) {
        if (lt == null) throw new IllegalArgumentException("empty record");
        validId(lt.id());
        required(lt.templateCode(), "templateCode"); len(lt.templateCode(), 80, "templateCode"); required(lt.category(), "category");
        len(lt.nameEn(), 200, "nameEn"); len(lt.nameFr(), 200, "nameFr"); len(lt.subjectEn(), 300, "subjectEn"); len(lt.subjectFr(), 300, "subjectFr");
        if (lt.isActive() == null) throw new IllegalArgumentException("isActive is required");
        List<Channel> channels = new ArrayList<>();
        for (String c : nz(lt.channels())) channels.add(Channel.fromDb(c));
        try {
            return new Template(lt.id(), lt.templateCode().trim(), Category.fromDb(lt.category()), lt.nameEn(), lt.nameFr(), channels, lt.subjectEn(), lt.subjectFr(), lt.bodyEn(), lt.bodyFr(), lt.variables(),
                    Boolean.TRUE.equals(lt.isVerifiedBilingual()), lt.isActive(), LEGACY_ACTOR, now, 1);
        } catch (EngagementValidationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    private SmsLog toLog(TenantContext ctx, String facility, LegacySms ls, Map<String, PatientSummary> cache, Instant now) {
        if (ls == null) throw new IllegalArgumentException("empty record");
        validId(ls.id());
        required(ls.patientId(), "patientId"); required(ls.phone(), "phone"); required(ls.message(), "message"); required(ls.type(), "type"); required(ls.status(), "status");
        len(ls.phone(), 60, "phone");
        PatientSummary pt = cache.get(ls.patientId());
        if (pt == null) {
            pt = patients.find(ctx, ls.patientId()).orElseThrow(() -> new IllegalArgumentException("unknown patient " + ls.patientId()));
            cache.put(ls.patientId(), pt);
        }
        if (!facility.equals(pt.facilityId())) throw new IllegalArgumentException("patient " + ls.patientId() + " is registered in another facility");
        LogType type = LogType.fromDb(ls.type());
        String legacyStatus = ls.status();
        if (!Set.of("sent", "delivered", "failed", "queued").contains(legacyStatus)) throw new IllegalArgumentException("invalid status");
        LogStatus status = legacyStatus.equals("failed") ? LogStatus.FAILED : LogStatus.QUEUED;   // never 'delivered': see class comment
        Instant at = ls.timestamp() == null || ls.timestamp().isBlank() ? now : instantOf(ls.timestamp());
        return new SmsLog(ls.id(), pt.facilityId(), pt.id(), ls.phone().trim(), ls.message(), type, Channel.SMS, null, status, LEGACY_ACTOR, at);
    }

    private static Instant instantOf(String s) {
        try {
            return s.length() == 10 ? LocalDate.parse(s).atStartOfDay().toInstant(ZoneOffset.UTC) : Instant.parse(s).truncatedTo(ChronoUnit.MICROS);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid timestamp");
        }
    }

    static String line(Template t) {
        return String.join("|", "TPL", t.id(), t.code(), t.category().db(), t.nameEn(), t.nameFr(), t.channels().stream().map(Channel::db).toList().toString(), t.subjectEn(), t.subjectFr(), t.bodyEn(), t.bodyFr(),
                t.variables().toString(), String.valueOf(t.verifiedBilingual()), String.valueOf(t.active()));
    }

    /** Skipped templates compare identity only: activation and text can be revised after the import. */
    static String identity(Template t) { return String.join("|", "TPL-ID", t.id(), t.code()); }

    static String line(SmsLog l) {
        return String.join("|", "SMS", l.id(), n(l.facilityId()), l.patientId(), l.phone(), l.message(), l.type().db(), l.channel().db(), n(l.templateCode()), l.status().db(), l.createdByActor(), String.valueOf(l.createdAt().toEpochMilli()));
    }

    static String identity(SmsLog l) { return String.join("|", "SMS-ID", l.id(), l.patientId()); }
}
