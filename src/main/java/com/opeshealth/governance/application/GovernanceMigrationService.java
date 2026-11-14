package com.opeshealth.governance.application;

import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.domain.Forms;
import com.opeshealth.governance.domain.Forms.FormValidationException;
import com.opeshealth.governance.domain.Governance.*;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.opeshealth.platform.application.migration.Reconciliation.blank;
import static com.opeshealth.platform.application.migration.Reconciliation.len;
import static com.opeshealth.platform.application.migration.Reconciliation.n;
import static com.opeshealth.platform.application.migration.Reconciliation.nz;
import static com.opeshealth.platform.application.migration.Reconciliation.required;
import static com.opeshealth.platform.application.migration.Reconciliation.validId;

/**
 * Imports legacy governance data: terminology concepts, versioned form templates, workflow rules and change requests ({@code state.terminologyConcepts},
 * {@code state.formTemplates}, {@code state.workflowRules}, {@code state.changeRequests}). Admin only; tenant-wide (no facility); idempotent (existing ids skipped);
 * reconciled through {@link Reconciliation}. Form submissions are NOT imported here (they are patient records sealed with a server-computed hash).
 *
 * <p>Forms: each legacy record is ONE version of a form; records sharing an {@code id} are the versions of that form (all versions the export carries are imported,
 * under their legacy version numbers, because a submission is locked to a version number; a gap in the numbers is accepted, the head is the highest). The head
 * takes the status of the highest version. A group is imported or rejected as a whole (every record of a rejected group is reported with the reason). Versions are
 * immutable, so they are written exactly as exported.
 *
 * <p>Change requests: the legacy engine stamped a deployment time at creation and accepted any status, so an "approved_deployed" or "rolled_back" request proves nothing
 * about real approval. Every request is imported as DRAFT (or PENDING_APPROVAL when it was pending); approver and deployment fields are never fabricated; a request
 * whose legacy status was downgraded is listed in the report warnings. The requester is stored as {@code legacy:<requestedBy>}.
 */
public class GovernanceMigrationService {
    public static final String MODULE = "governance";
    public static final String LEGACY_ACTOR = "legacy-import";
    private static final Pattern CR = Pattern.compile("^CR-(\\d{4})-WAVE-(\\d+)$");

    public record LegacyMapping(String system, String code, String display, String equivalence) {}
    public record LegacyConcept(String id, String domain, String primaryCode, String primarySystem, String displayEn, String displayFr, String minsanteCategory, String status, List<LegacyMapping> mappings) {}
    public record LegacyField(String id, String key, String labelEn, String labelFr, String type, Boolean required, List<String> options, String terminologyBinding, String conditionalOnFieldKey, String conditionalEqualsValue) {}
    public record LegacyForm(String id, String formCode, String blueprintSection, Double moduleNumber, String titleEn, String titleFr, Double version, String versionLabel, String status, String updatedAt, String updatedBy,
                             String changelogNote, List<LegacyField> fields) {}
    public record LegacyRule(String id, String ruleCode, String nameEn, String nameFr, Double moduleNumber, String triggerEvent, String conditionExpression, String actionType, String actionTarget,
                             Boolean isEnabled, String lastTriggeredAt, Double triggerCount) {}
    public record LegacyChange(String id, String crNumber, String title, String waveOrPhase, List<Double> modulesAffected, Boolean additiveOnlyVerified, String backupSnapshotId, String featureFlagKey,
                               String pilotTenantId, String rollbackPlan, String status, String requestedBy, String approvedBy, String deployedAt) {}
    public record LegacyExport(List<LegacyConcept> terminologyConcepts, List<LegacyForm> formTemplates, List<LegacyRule> workflowRules, List<LegacyChange> changeRequests) {}

    private final TenantScopedTransactions tx;
    private final GovernanceRepository repo;
    private final GovernanceEvents events;
    private final MigrationRuns runs;
    private final Clock clock;

    public GovernanceMigrationService(TenantScopedTransactions tx, GovernanceRepository repo, GovernanceEvents events, MigrationRuns runs, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.runs = runs; this.clock = clock;
    }

    public Reconciliation.Report run(TenantContext ctx, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new GovernanceException(Kind.FORBIDDEN, "role not permitted");
        List<LegacyConcept> concepts = nz(export == null ? null : export.terminologyConcepts());
        List<LegacyForm> forms = nz(export == null ? null : export.formTemplates());
        List<LegacyRule> rules = nz(export == null ? null : export.workflowRules());
        List<LegacyChange> changes = nz(export == null ? null : export.changeRequests());
        try {
            Reconciliation.checkSizes(concepts, forms, rules, changes);
        } catch (IllegalArgumentException e) {
            throw new GovernanceException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            List<String> warnings = new ArrayList<>();

            // ---- terminology
            EntityRun ce = new EntityRun("terminologyConcepts", concepts.size());
            Set<String> acceptedIds = new HashSet<>(), codes = new HashSet<>();
            for (LegacyConcept lc : concepts) {
                String id = lc == null ? null : lc.id();
                try {
                    Concept c = toConcept(lc, now);
                    Optional<Concept> existing = acceptedIds.contains(c.id()) ? Optional.of(c) : repo.findConcept(ctx.tenantId(), c.id());
                    if (existing.isPresent()) {
                        acceptedIds.add(c.id());
                        ce.skip(identity(c), identity(existing.get()));
                        continue;
                    }
                    String codeKey = c.primarySystem().db() + "|" + c.primaryCode();
                    if (!codes.add(codeKey) || repo.conceptExists(ctx.tenantId(), c.primarySystem(), c.primaryCode())) { ce.reject(id, "this code already exists in the system"); continue; }
                    acceptedIds.add(c.id());
                    if (dryRun) { ce.imported(line(c), line(c)); continue; }
                    repo.insertConcept(ctx.tenantId(), c);
                    ce.imported(line(c), line(repo.findConcept(ctx.tenantId(), c.id()).orElseThrow()));
                } catch (RuntimeException e) {
                    ce.reject(id, e.getMessage());
                }
            }

            // ---- forms (grouped by form id)
            EntityRun fe = new EntityRun("formTemplates", forms.size());
            Map<String, List<LegacyForm>> groups = new LinkedHashMap<>();
            List<LegacyForm> unusable = new ArrayList<>();
            for (LegacyForm lf : forms) {
                if (lf == null || lf.id() == null || lf.id().isBlank()) unusable.add(lf); else groups.computeIfAbsent(lf.id(), k -> new ArrayList<>()).add(lf);
            }
            for (LegacyForm lf : unusable) fe.reject(null, lf == null ? "empty record" : "id is required");
            Set<String> formCodes = new HashSet<>();
            for (var g : groups.entrySet()) {
                String formId = g.getKey();
                List<LegacyForm> recs = g.getValue();
                try {
                    validId(formId);
                    importFormGroup(ctx, formId, recs, now, dryRun, fe, formCodes);
                } catch (RuntimeException e) {
                    for (LegacyForm r : recs) fe.reject(formId + "@v" + (r == null || r.version() == null ? "?" : String.valueOf(r.version().longValue())), e.getMessage());
                }
            }

            // ---- workflow rules
            EntityRun re = new EntityRun("workflowRules", rules.size());
            Set<String> ruleCodes = new HashSet<>();
            acceptedIds = new HashSet<>();
            for (LegacyRule lr : rules) {
                String id = lr == null ? null : lr.id();
                try {
                    Rule r = toRule(lr, now);
                    Optional<Rule> existing = acceptedIds.contains(r.id()) ? Optional.of(r) : repo.findRule(ctx.tenantId(), r.id(), false);
                    if (existing.isPresent()) {
                        acceptedIds.add(r.id());
                        re.skip(identity(r), identity(existing.get()));
                        continue;
                    }
                    if (!ruleCodes.add(r.ruleCode()) || repo.ruleCodeExists(ctx.tenantId(), r.ruleCode())) { re.reject(id, "a rule with this code already exists"); continue; }
                    acceptedIds.add(r.id());
                    if (dryRun) { re.imported(line(r), line(r)); continue; }
                    repo.insertRule(ctx.tenantId(), r);
                    re.imported(line(r), line(repo.findRule(ctx.tenantId(), r.id(), false).orElseThrow()));
                } catch (RuntimeException e) {
                    re.reject(id, e.getMessage());
                }
            }

            // ---- change requests
            EntityRun he = new EntityRun("changeRequests", changes.size());
            Set<String> crNumbers = new HashSet<>();
            Map<String, long[]> maxNumber = new HashMap<>();
            acceptedIds = new HashSet<>();
            for (LegacyChange lc : changes) {
                String id = lc == null ? null : lc.id();
                try {
                    ChangeRequest c = toChange(lc, now, warnings);
                    Optional<ChangeRequest> existing = acceptedIds.contains(c.id()) ? Optional.of(c) : repo.findChange(ctx.tenantId(), c.id(), false);
                    if (existing.isPresent()) {
                        acceptedIds.add(c.id());
                        he.skip(identity(c), identity(existing.get()));
                        continue;
                    }
                    if (!crNumbers.add(c.crNumber()) || repo.changeNumberTaken(ctx.tenantId(), c.crNumber())) { he.reject(id, "change request number already used: " + c.crNumber()); continue; }
                    acceptedIds.add(c.id());
                    Matcher m = CR.matcher(c.crNumber());
                    if (m.matches()) {
                        long[] cell = maxNumber.computeIfAbsent(m.group(1), k -> new long[] {0});
                        cell[0] = Math.max(cell[0], Long.parseLong(m.group(2)));
                    }
                    if (dryRun) { he.imported(line(c), line(c)); continue; }
                    repo.insertChange(ctx.tenantId(), c);
                    he.imported(line(c), line(repo.findChange(ctx.tenantId(), c.id(), false).orElseThrow()));
                } catch (RuntimeException e) {
                    he.reject(id, e.getMessage());
                }
            }
            if (!dryRun) {
                for (var e : maxNumber.entrySet()) repo.ensureSequenceAtLeast(ctx.tenantId(), "change-request", Integer.parseInt(e.getKey()), e.getValue()[0] + 1);
            }
            var all = List.of(ce.finish(), fe.finish(), re.finish(), he.finish());
            var report = new Reconciliation.Report(runId, MODULE, dryRun, null, all, Reconciliation.reconciled(all), warnings.size() > 200 ? warnings.subList(0, 200) : warnings);
            runs.save(ctx.tenantId(), runId, MODULE, null, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, null, runId, "migration_run", "governance.migration.completed",
                        "{\"runId\":\"" + runId + "\",\"concepts\":" + all.get(0).imported() + ",\"forms\":" + all.get(1).imported() + ",\"rules\":" + all.get(2).imported() + ",\"changeRequests\":" + all.get(3).imported() + "}");
            }
            return report;
        });
    }

    private void importFormGroup(TenantContext ctx, String formId, List<LegacyForm> recs, Instant now, boolean dryRun, EntityRun fe, Set<String> formCodes) {
        String code = null;
        Map<Integer, Forms.Version> versions = new java.util.TreeMap<>();
        Forms.Status headStatus = null;
        int headVersion = 0;
        Instant createdAt = null;
        for (LegacyForm lf : recs) {
            if (lf == null) throw new IllegalArgumentException("empty record");
            required(lf.formCode(), "formCode"); len(lf.formCode(), 80, "formCode"); required(lf.status(), "status"); required(lf.blueprintSection(), "blueprintSection"); len(lf.blueprintSection(), 120, "blueprintSection");
            if (code != null && !code.equals(lf.formCode().trim())) throw new IllegalArgumentException("records of one form id carry different form codes");
            code = lf.formCode().trim();
            int v = (int) whole(lf.version(), "version");
            if (v < 1) throw new IllegalArgumentException("version must be at least 1");
            if (versions.containsKey(v)) throw new IllegalArgumentException("version " + v + " appears twice");
            Instant at = blank(lf.updatedAt()) == null ? now : instant(lf.updatedAt(), "updatedAt");
            List<Forms.Field> fields = new ArrayList<>();
            for (LegacyField f : nz(lf.fields())) {
                if (f == null) throw new IllegalArgumentException("empty field");
                fields.add(new Forms.Field(f.id(), f.key(), f.labelEn(), f.labelFr(), f.type() == null ? null : Forms.FieldType.fromDb(f.type()), Boolean.TRUE.equals(f.required()), f.options(), blank(f.terminologyBinding()),
                        blank(f.conditionalOnFieldKey()), blank(f.conditionalEqualsValue())));
            }
            Forms.Version ver;
            try {
                ver = new Forms.Version(v, blank(lf.versionLabel()) == null ? Forms.Version.label(v) : lf.versionLabel(), lf.blueprintSection(), (int) whole(lf.moduleNumber(), "moduleNumber"), lf.titleEn(), lf.titleFr(), fields,
                        lf.changelogNote() == null ? "" : lf.changelogNote(), LEGACY_ACTOR + ":" + n(blank(lf.updatedBy())), at);
            } catch (FormValidationException e) {
                throw new IllegalArgumentException(e.getMessage());
            }
            versions.put(v, ver);
            if (v > headVersion) { headVersion = v; headStatus = Forms.Status.fromDb(lf.status()); }
            if (createdAt == null || at.isBefore(createdAt)) createdAt = at;
        }
        Forms.Template t = new Forms.Template(formId, code, headVersion, headStatus, LEGACY_ACTOR, createdAt, 1);
        Optional<Forms.Template> existing = repo.findForm(ctx.tenantId(), formId, false);
        if (existing.isPresent()) {
            for (Forms.Version v : versions.values()) fe.skip(identity(t, v), identity(existing.get(), v));
            return;
        }
        if (!formCodes.add(code) || repo.formCodeExists(ctx.tenantId(), code)) throw new IllegalArgumentException("a form with this code already exists");
        if (!dryRun) {
            repo.insertForm(ctx.tenantId(), t);
            for (Forms.Version v : versions.values()) repo.insertFormVersion(ctx.tenantId(), formId, v);
        }
        for (Forms.Version v : versions.values()) {
            String source = line(t, v);
            fe.imported(source, dryRun ? source : line(repo.findForm(ctx.tenantId(), formId, false).orElseThrow(), repo.findFormVersion(ctx.tenantId(), formId, v.version()).orElseThrow()));
        }
    }

    private Concept toConcept(LegacyConcept lc, Instant now) {
        if (lc == null) throw new IllegalArgumentException("empty record");
        validId(lc.id());
        required(lc.domain(), "domain"); required(lc.primarySystem(), "primarySystem"); required(lc.status(), "status");
        len(lc.primaryCode(), 80, "primaryCode"); len(lc.displayEn(), 400, "displayEn"); len(lc.displayFr(), 400, "displayFr"); len(lc.minsanteCategory(), 200, "minsanteCategory");
        if (!lc.status().equals("active") && !lc.status().equals("deprecated")) throw new IllegalArgumentException("invalid status");
        List<Mapping> maps = new ArrayList<>();
        for (LegacyMapping m : nz(lc.mappings())) {
            if (m == null) throw new IllegalArgumentException("empty mapping");
            maps.add(new Mapping(m.system() == null ? null : CodeSystem.fromDb(m.system()), m.code(), m.display(), m.equivalence() == null ? null : Equivalence.fromDb(m.equivalence())));
        }
        try {
            return new Concept(lc.id(), Domain.fromDb(lc.domain()), lc.primaryCode() == null ? null : lc.primaryCode().trim(), CodeSystem.fromDb(lc.primarySystem()), lc.displayEn(), lc.displayFr(), lc.minsanteCategory(),
                    lc.status().equals("active"), maps, LEGACY_ACTOR, now, 1);
        } catch (GovernanceValidationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    private Rule toRule(LegacyRule lr, Instant now) {
        if (lr == null) throw new IllegalArgumentException("empty record");
        validId(lr.id());
        len(lr.ruleCode(), 80, "ruleCode"); len(lr.nameEn(), 400, "nameEn"); len(lr.nameFr(), 400, "nameFr"); len(lr.triggerEvent(), 80, "triggerEvent"); len(lr.actionType(), 80, "actionType"); len(lr.actionTarget(), 300, "actionTarget");
        if (lr.isEnabled() == null) throw new IllegalArgumentException("isEnabled is required");
        long count = lr.triggerCount() == null ? 0 : whole(lr.triggerCount(), "triggerCount");
        try {
            return new Rule(lr.id(), lr.ruleCode() == null ? null : lr.ruleCode().trim(), lr.nameEn(), lr.nameFr(), (int) whole(lr.moduleNumber(), "moduleNumber"), lr.triggerEvent(), lr.conditionExpression(), lr.actionType(),
                    lr.actionTarget(), lr.isEnabled(), blank(lr.lastTriggeredAt()) == null ? null : instant(lr.lastTriggeredAt(), "lastTriggeredAt"), count, LEGACY_ACTOR, now, 1);
        } catch (GovernanceValidationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    private ChangeRequest toChange(LegacyChange lc, Instant now, List<String> warnings) {
        if (lc == null) throw new IllegalArgumentException("empty record");
        validId(lc.id());
        required(lc.crNumber(), "crNumber"); len(lc.crNumber(), 40, "crNumber"); len(lc.title(), 400, "title"); len(lc.waveOrPhase(), 120, "waveOrPhase"); required(lc.status(), "status");
        len(lc.backupSnapshotId(), 200, "backupSnapshotId"); len(lc.featureFlagKey(), 200, "featureFlagKey"); len(lc.pilotTenantId(), 64, "pilotTenantId");
        CrStatus legacy = CrStatus.fromDb(lc.status());
        CrStatus safe = legacy == CrStatus.PENDING_APPROVAL ? CrStatus.PENDING_APPROVAL : CrStatus.DRAFT;
        if (safe != legacy) warnings.add("change request " + lc.id() + ": legacy status " + legacy.db() + " imported as draft (no real approval or deployment is on record)");
        List<Integer> modules = new ArrayList<>();
        for (Double d : nz(lc.modulesAffected())) modules.add((int) whole(d, "modulesAffected"));
        try {
            return new ChangeRequest(lc.id(), lc.crNumber().trim(), lc.title(), lc.waveOrPhase(), modules, Boolean.TRUE.equals(lc.additiveOnlyVerified()), blank(lc.backupSnapshotId()), blank(lc.featureFlagKey()),
                    blank(lc.pilotTenantId()), lc.rollbackPlan(), safe, "legacy:" + n(blank(lc.requestedBy())), null, null, now, 1);
        } catch (GovernanceValidationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    private static long whole(Double d, String field) {
        if (d == null) throw new IllegalArgumentException(field + " is required");
        if (d.isNaN() || d.isInfinite() || d != Math.rint(d)) throw new IllegalArgumentException(field + " must be a whole number");
        if (d < 0) throw new IllegalArgumentException(field + " cannot be negative");
        if (d > 9.0e15) throw new IllegalArgumentException(field + " is too large");
        return d.longValue();
    }

    private static Instant instant(String s, String field) {
        try {
            return s.length() == 10 ? LocalDate.parse(s).atStartOfDay().toInstant(ZoneOffset.UTC) : Instant.parse(s).truncatedTo(ChronoUnit.MICROS);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid " + field);
        }
    }

    // ---- canonical lines ----------------------------------------------------------------------------------------------------
    static String line(Concept c) {
        return String.join("|", "TERM", c.id(), c.domain().db(), c.primaryCode(), c.primarySystem().db(), c.displayEn(), c.displayFr(), c.minsanteCategory(), String.valueOf(c.active()),
                c.mappings().stream().map(m -> m.system().db() + "~" + m.code() + "~" + n(m.display()) + "~" + m.equivalence().db()).toList().toString());
    }

    static String identity(Concept c) { return String.join("|", "TERM-ID", c.id(), c.primarySystem().db(), c.primaryCode()); }

    static String line(Forms.Template t, Forms.Version v) {
        StringBuilder f = new StringBuilder();
        v.fields().forEach(x -> f.append(String.join("~", n(x.id()), x.key(), x.labelEn(), x.labelFr(), x.type().db(), String.valueOf(x.required()), String.valueOf(x.options()), n(x.terminologyBinding()),
                n(x.conditionalOnFieldKey()), n(x.conditionalEqualsValue()))).append(';'));
        return String.join("|", "FORM", t.id(), t.formCode(), String.valueOf(v.version()), v.versionLabel(), v.blueprintSection(), String.valueOf(v.moduleNumber()), v.titleEn(), v.titleFr(), v.changelogNote(),
                v.updatedByActor(), String.valueOf(v.updatedAt().toEpochMilli()), f.toString(), String.valueOf(t.currentVersion()), t.status().db());
    }

    /** Skipped forms compare identity only (head version and status move through the API after the import). */
    static String identity(Forms.Template t, Forms.Version v) { return String.join("|", "FORM-ID", t.id(), t.formCode(), String.valueOf(v.version())); }

    static String line(Rule r) {
        return String.join("|", "RULE", r.id(), r.ruleCode(), r.nameEn(), r.nameFr(), String.valueOf(r.moduleNumber()), r.triggerEvent(), r.conditionExpression(), r.actionType(), r.actionTarget(), String.valueOf(r.enabled()),
                r.lastTriggeredAt() == null ? "" : String.valueOf(r.lastTriggeredAt().toEpochMilli()), String.valueOf(r.triggerCount()));
    }

    /** Skipped rules compare identity only: enablement and counters move after the import. */
    static String identity(Rule r) { return String.join("|", "RULE-ID", r.id(), r.ruleCode()); }

    static String line(ChangeRequest c) {
        return String.join("|", "CR", c.id(), c.crNumber(), c.title(), c.waveOrPhase(), c.modulesAffected().toString(), String.valueOf(c.additiveOnlyVerified()), n(c.backupSnapshotId()), n(c.featureFlagKey()), n(c.pilotTenantId()),
                c.rollbackPlan(), c.status().db(), c.requestedByActor());
    }

    static String identity(ChangeRequest c) { return String.join("|", "CR-ID", c.id(), c.crNumber()); }
}
