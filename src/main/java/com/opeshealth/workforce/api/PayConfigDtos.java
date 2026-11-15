package com.opeshealth.workforce.api;

import com.opeshealth.workforce.application.PayConfigRepository.Row;
import com.opeshealth.workforce.application.PayConfigService;
import com.opeshealth.workforce.domain.PayConfig.*;
import java.util.List;

/** Wire format of the salary configuration endpoints (OpenAPI in openapi/opes-v1.json). Whole XAF; dates yyyy-MM-dd; CSV travels as a string. */
public final class PayConfigDtos {
    private PayConfigDtos() {}

    public record PayConfigView(String id, String employeeId, int version, String effectiveFrom, String gradeCode, Long baseSalaryXaf, long onCallAllowanceXaf, long clinicalRiskAllowanceXaf,
                                long transportHousingAllowanceXaf, long otherAllowancesXaf, long bonusXaf, long fixedDeductionsXaf, long overtimeRatePerHourXaf, String note, String createdAt, String createdBy) {}
    /** The configuration in force (null when none) and the base salary worked out from it: the explicit base, else the grade's scale amount. */
    public record CurrentPayView(PayConfigView config, Long resolvedBaseSalaryXaf, boolean baseFromScale) {}
    public record EmployeePayView(String employeeId, String employeeNumber, String fullName, String asOf, CurrentPayView current, List<PayConfigView> history) {}
    public record EmployeePayItem(String employeeId, String employeeNumber, String fullName, CurrentPayView current) {}
    public record EmployeePayList(String asOf, List<EmployeePayItem> items) {}
    public record PayConfigUpsertView(PayChangeView change, boolean created) {}
    public record PayChangeView(String id, String kind, String subjectKey, java.util.Map<String, Object> proposed, String status, String proposedBy, String proposedAt, String decidedBy, String decidedAt, String decisionNote, String appliedId) {}
    public record PayChangeList(List<PayChangeView> items) {}
    public record ScaleView(String id, String gradeCode, String label, String effectiveFrom, long baseSalaryXaf, int version, String createdAt, String createdBy) {}
    public record ScaleList(String asOf, List<ScaleView> items) {}
    public record ScaleUpsertView(PayChangeView change, boolean created) {}
    public record SettingsView(String periodType, Integer payDayOfMonth, String defaultPaymentMethod, String updatedAt, String updatedBy, long version) {}
    public record RejectView(int row, String reason) {}
    public record ImportView(boolean dryRun, int created, int unchanged, int skipped, int rejected, List<RejectView> rejects, boolean rejectsTruncated) {}
    public record GapView(String employeeId, String employeeNumber, String fullName, String reason) {}
    public record ReadinessView(boolean ready, String asOf, int employees, int configured, int unconfigured, List<GapView> gaps, boolean gapsTruncated, int gradesDefined, boolean periodSettingsConfigured) {}
    public record PaySourceView(String payslipId, String payConfigId, int payConfigVersion, String payConfigEffectiveFrom, String gradeCode, boolean baseFromScale, long statutorySetId,
                                long otherAllowancesXaf, long bonusXaf, long fixedDeductionsXaf, long overtimeRatePerHourXaf, List<String> notApplied, String createdAt, String approvalId) {}

    static PayConfigView view(Config c) {
        var k = c.c();
        return new PayConfigView(c.id(), c.employeeId(), c.versionNo(), c.effectiveFrom().toString(), k.gradeCode(), k.baseSalaryXaf(), k.onCallAllowanceXaf(), k.clinicalRiskAllowanceXaf(), k.transportHousingAllowanceXaf(),
                k.otherAllowancesXaf(), k.bonusXaf(), k.fixedDeductionsXaf(), k.overtimeRatePerHourXaf(), c.note(), c.createdAt().toString(), c.createdBy());
    }

    static CurrentPayView current(Row r) { return new CurrentPayView(r.config() == null ? null : view(r.config()), r.baseXaf(), r.config() != null && r.config().c().baseSalaryXaf() == null && r.baseXaf() != null); }

    static EmployeePayView view(PayConfigService.EmployeePay p) {
        return new EmployeePayView(p.employee().id(), p.employee().employeeNumber(), p.employee().fullName(), p.asOf().toString(), current(p.current()), p.history().stream().map(PayConfigDtos::view).toList());
    }

    static EmployeePayList view(java.time.LocalDate asOf, List<Row> rows) {
        return new EmployeePayList(asOf.toString(), rows.stream().map(r -> new EmployeePayItem(r.employeeId(), r.employeeNumber(), r.fullName(), current(r))).toList());
    }

    static ScaleView view(Scale s) { return new ScaleView(s.id(), s.gradeCode(), s.label(), s.effectiveFrom().toString(), s.baseSalaryXaf(), s.versionNo(), s.createdAt().toString(), s.createdBy()); }

    static SettingsView view(Settings s) { return new SettingsView(s.periodType(), s.payDayOfMonth(), s.defaultPaymentMethod(), s.updatedAt().toString(), s.updatedBy(), s.version()); }

    static ImportView view(PayConfigService.ImportResult r) {
        return new ImportView(r.dryRun(), r.created(), r.unchanged(), r.skipped(), r.rejected(), r.rejects().stream().map(x -> new RejectView(x.row(), x.reason())).toList(), r.rejectsTruncated());
    }

    static ReadinessView view(PayConfigService.Readiness r) {
        return new ReadinessView(r.ready(), r.asOf().toString(), r.employees(), r.configured(), r.unconfigured(), r.gaps().stream().map(g -> new GapView(g.employeeId(), g.employeeNumber(), g.fullName(), g.reason())).toList(),
                r.gapsTruncated(), r.gradesDefined(), r.periodSettingsConfigured());
    }

    static PaySourceView view(PaySource s) {
        List<String> notApplied = new java.util.ArrayList<>();
        if (s.otherAllowancesXaf() > 0) notApplied.add("otherAllowancesXaf");
        if (s.bonusXaf() > 0) notApplied.add("bonusXaf");
        if (s.fixedDeductionsXaf() > 0) notApplied.add("fixedDeductionsXaf");
        if (s.overtimeRatePerHourXaf() > 0) notApplied.add("overtimeRatePerHourXaf");
        return new PaySourceView(s.payslipId(), s.payConfigId(), s.payConfigVersion(), s.payConfigEffectiveFrom().toString(), s.gradeCode(), s.baseFromScale(), s.statutorySetId(), s.otherAllowancesXaf(), s.bonusXaf(),
                s.fixedDeductionsXaf(), s.overtimeRatePerHourXaf(), notApplied, s.createdAt().toString(), s.approvalId());
    }

    public static PayChangeView view(com.opeshealth.workforce.domain.PayConfig.PayChange c) {
        if (c == null) return null;
        return new PayChangeView(c.id(), c.kind(), c.subjectKey(), c.payload(), c.status(), c.maker(), c.madeAt().toString(), c.checker(), c.decidedAt() == null ? null : c.decidedAt().toString(), c.decisionNote(), c.appliedRef());
    }
}
