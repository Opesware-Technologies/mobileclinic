package com.opeshealth.governance.api;

import com.opeshealth.governance.application.FormService;
import com.opeshealth.governance.domain.Forms;
import com.opeshealth.governance.domain.Governance.*;
import java.util.List;
import java.util.Map;

/** Wire format of the governance API (OpenAPI schemas in openapi/opes-v1.json). */
public final class GovernanceDtos {
    private GovernanceDtos() {}

    public record FieldDto(String id, String key, String labelEn, String labelFr, String type, Boolean required, List<String> options, String terminologyBinding, String conditionalOnFieldKey, String conditionalEqualsValue) {}
    public record FormRequest(String formCode, String blueprintSection, int moduleNumber, String titleEn, String titleFr, List<FieldDto> fields, String changelogNote) {}
    public record FormView(String id, String formCode, String blueprintSection, int moduleNumber, String titleEn, String titleFr, int version, String versionLabel, String status, String updatedAt, String changelogNote, List<FieldDto> fields) {}
    public record FormPage(List<FormView> items, String nextCursor) {}
    public record VersionView(int version, String versionLabel, String blueprintSection, int moduleNumber, String titleEn, String titleFr, String updatedAt, String changelogNote, List<FieldDto> fields) {}
    public record VersionList(List<VersionView> items, String nextCursor) {}
    public record SubmissionRequest(String patientId, Map<String, Object> values) {}
    public record SubmissionView(String id, String facilityId, String formId, String formCode, String formTitle, int lockedVersion, String lockedVersionLabel, String patientId, String patientName, String submittedAt, Map<String, Object> values, String verificationHash) {}
    public record SubmissionPage(List<SubmissionView> items, String nextCursor) {}

    public record MappingDto(String system, String code, String display, String equivalence) {}
    public record ConceptRequest(String domain, String primaryCode, String primarySystem, String displayEn, String displayFr, String minsanteCategory, List<MappingDto> mappings) {}
    public record ConceptView(String id, String domain, String primaryCode, String primarySystem, String displayEn, String displayFr, String minsanteCategory, String status, List<MappingDto> mappings) {}
    public record ConceptPage(List<ConceptView> items, String nextCursor) {}

    public record RuleRequest(String ruleCode, String nameEn, String nameFr, int moduleNumber, String triggerEvent, String conditionExpression, String actionType, String actionTarget, Boolean isEnabled) {}
    public record RuleView(String id, String ruleCode, String nameEn, String nameFr, int moduleNumber, String triggerEvent, String conditionExpression, String actionType, String actionTarget, boolean isEnabled, String lastTriggeredAt, long triggerCount, long version) {}
    public record RulePage(List<RuleView> items, String nextCursor) {}

    public record ChangeRequestRequest(String title, String waveOrPhase, List<Integer> modulesAffected, Boolean additiveOnlyVerified, String backupSnapshotId, String featureFlagKey, String pilotTenantId, String rollbackPlan, Boolean submit) {}
    public record TransitionRequest(String status) {}
    public record ChangeRequestView(String id, String crNumber, String title, String waveOrPhase, List<Integer> modulesAffected, boolean additiveOnlyVerified, String backupSnapshotId, String featureFlagKey, String pilotTenantId,
                                    String rollbackPlan, String status, String requestedBy, String approvedBy, String deployedAt, long version) {}
    public record ChangeRequestPage(List<ChangeRequestView> items, String nextCursor) {}

    private static String s(java.time.Instant i) { return i == null ? null : i.toString(); }

    public record TerminologyImportRequest(String codeSystem, String domain, String minsanteCategory, String codeColumn, String displayEnColumn, String displayFrColumn, Boolean displayFrFallsBackToEn, String delimiter, String csv, Boolean dryRun) {}
    public record TerminologyImportReject(int row, String reason) {}
    public record TerminologyImportResult(boolean dryRun, int rowsRead, int created, int skippedExisting, int rejected, List<TerminologyImportReject> rejects, boolean rejectsTruncated) {}

    static FieldDto dto(Forms.Field f) { return new FieldDto(f.id(), f.key(), f.labelEn(), f.labelFr(), f.type().db(), f.required(), f.options(), f.terminologyBinding(), f.conditionalOnFieldKey(), f.conditionalEqualsValue()); }

    public static FormView view(FormService.Detail d) {
        var t = d.template();
        var v = d.current();
        return new FormView(t.id(), t.formCode(), v.blueprintSection(), v.moduleNumber(), v.titleEn(), v.titleFr(), v.version(), v.versionLabel(), t.status().db(), s(v.updatedAt()), v.changelogNote(), v.fields().stream().map(GovernanceDtos::dto).toList());
    }

    public static VersionView view(Forms.Version v) {
        return new VersionView(v.version(), v.versionLabel(), v.blueprintSection(), v.moduleNumber(), v.titleEn(), v.titleFr(), s(v.updatedAt()), v.changelogNote(), v.fields().stream().map(GovernanceDtos::dto).toList());
    }

    public static SubmissionView view(Forms.Submission x) {
        return new SubmissionView(x.id(), x.facilityId(), x.formId(), x.formCode(), x.formTitle(), x.lockedVersion(), x.lockedVersionLabel(), x.patientId(), x.patientName(), s(x.submittedAt()), x.values(), x.verificationHash());
    }

    public static ConceptView view(Concept c) {
        return new ConceptView(c.id(), c.domain().db(), c.primaryCode(), c.primarySystem().db(), c.displayEn(), c.displayFr(), c.minsanteCategory(), c.active() ? "active" : "deprecated",
                c.mappings().stream().map(m -> new MappingDto(m.system().db(), m.code(), m.display(), m.equivalence().db())).toList());
    }

    public static RuleView view(Rule r) {
        return new RuleView(r.id(), r.ruleCode(), r.nameEn(), r.nameFr(), r.moduleNumber(), r.triggerEvent(), r.conditionExpression(), r.actionType(), r.actionTarget(), r.enabled(), s(r.lastTriggeredAt()), r.triggerCount(), r.version());
    }

    public static ChangeRequestView view(ChangeRequest c) {
        return new ChangeRequestView(c.id(), c.crNumber(), c.title(), c.waveOrPhase(), c.modulesAffected(), c.additiveOnlyVerified(), c.backupSnapshotId(), c.featureFlagKey(), c.pilotTenantId(), c.rollbackPlan(), c.status().db(),
                c.requestedByActor(), c.approvedByActor(), s(c.deployedAt()), c.version());
    }
}
