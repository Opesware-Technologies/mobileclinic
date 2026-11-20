package com.opeshealth.workforce.api;

import com.opeshealth.workforce.domain.Staff.*;
import java.util.List;

/** Wire format of the workforce API (OpenAPI schemas in openapi/opes-v1.json). Amounts are whole XAF integers. */
public final class WorkforceDtos {
    private WorkforceDtos() {}

    public record EmployeeRequest(String facilityId, String fullName, String role, String systemAppRole, String department, String contractType, String onmcLicenseNumber, String licenseExpiryDate, String hireDate,
                                  String phone, String email, String status, String emergencyContact, Integer lastAppraisalScore, Integer annualLeaveDaysRemaining, String assignedWard, String cnpsMatricule, String staffRoleCode) {}
    public record EmployeeView(String id, String facilityId, String employeeNumber, String fullName, String role, String systemAppRole, String department, String contractType, String onmcLicenseNumber, String licenseExpiryDate,
                               String hireDate, String phone, String email, String status, String emergencyContact, Integer lastAppraisalScore, int annualLeaveDaysRemaining, String assignedWard, String cnpsMatricule, long version, String staffId, String staffRoleCode) {}
    public record EmployeePage(List<EmployeeView> items, String nextCursor) {}

    /** WHO and WHICH month only (D834): the salary figures come from the employee's pay configuration; any figure sent here is ignored. */
    public record PayslipRequest(String employeeId, String periodMonth, String paymentMethod) {}
    public record PayslipView(String id, String payslipNumber, String employeeId, String employeeNumber, String employeeName, String role, String department, String contractType, String cnpsMatricule, String periodMonth,
                              long baseSalaryXaf, long onCallAllowanceXaf, long clinicalRiskAllowanceXaf, long transportHousingAllowanceXaf, long grossSalaryXaf, long cnpsPvidEmployeeXaf, long irppTaxXaf, long cacSurtaxXaf,
                              long creditFoncierEmployeeXaf, long ravTaxXaf, long tdlTaxXaf, long totalEmployeeDeductionsXaf, long cnpsFamilyAllowanceEmployerXaf, long cnpsPvidEmployerXaf, long cnpsWorkInjuryEmployerXaf,
                              long totalEmployerCnpsXaf, long netPayableXaf, String paymentMethod, boolean dipeDeclared, String status, String approvedBy, String paidAt, String generatedAt, long version,
                              String preparedBy, String submittedBy, String submittedAt, String approvedAt, String paidBy, String rejectionReason, String rejectedBy, String rejectedAt, boolean redacted,
                              String payrollRunId, long adjustmentEarningsXaf, long adjustmentDeductionsXaf) {}
    public record PayslipRejectionRequest(String reason) {}
    public record PayslipPage(List<PayslipView> items, String nextCursor) {}

    private static String s(java.time.Instant i) { return i == null ? null : i.toString(); }
    private static String s(java.time.LocalDate d) { return d == null ? null : d.toString(); }

    public static EmployeeView view(Employee e) {
        return new EmployeeView(e.id(), e.facilityId(), e.employeeNumber(), e.fullName(), e.role().db(), e.systemRole().db(), e.department().db(), e.contract().db(), e.onmcLicenseNumber(), s(e.licenseExpiryDate()), s(e.hireDate()),
                e.phone(), e.email(), e.status().db(), e.emergencyContact(), e.lastAppraisalScore(), e.annualLeaveDaysRemaining(), e.assignedWard(), e.cnpsMatricule(), e.version(), e.staffId(), e.staffRoleCode());
    }

    public static PayslipView view(Payslip p) { return view(p, true); }

    /**
     * Role-based projection (HIPAA/GDPR "minimum necessary"): a finance reader who is not HR or admin sees the amounts it must approve and post, the employee number and name it
     * needs to recognise the line, but NOT the personal identifiers (the CNPS social-security number). Payslips carry no bank account or contact fields.
     */
    public static PayslipView view(Payslip p, boolean withIdentifiers) {
        var c = p.calc();
        var w = p.workflow();
        return new PayslipView(p.id(), p.payslipNumber(), p.employeeId(), p.employeeNumber(), p.employeeName(), p.role(), p.department(), p.contractType(), withIdentifiers ? p.cnpsMatricule() : null, p.periodMonth(), p.baseSalaryXaf(), p.onCallAllowanceXaf(),
                p.clinicalRiskAllowanceXaf(), p.transportHousingAllowanceXaf(), (long) c.grossSalaryXaf(), (long) c.cnpsPvidEmployeeXaf(), (long) c.irppTaxXaf(), (long) c.cacSurtaxXaf(), (long) c.creditFoncierEmployeeXaf(), (long) c.ravTaxXaf(),
                (long) c.tdlTaxXaf(), (long) c.totalEmployeeDeductionsXaf(), (long) c.cnpsFamilyAllowanceEmployerXaf(), (long) c.cnpsPvidEmployerXaf(), (long) c.cnpsWorkInjuryEmployerXaf(), (long) c.totalEmployerCnpsXaf(),
                (long) c.netPayableXaf(), p.paymentMethod(), p.dipeDeclared(), p.status().db(), p.approvedByActor(), s(p.paidAt()), s(p.generatedAt()), p.version(),
                p.generatedByActor(), w.submittedByActor(), s(w.submittedAt()), s(w.approvedAt()), w.paidByActor(), w.rejectionReason(), w.rejectedByActor(), s(w.rejectedAt()), !withIdentifiers,
                p.extras().runId(), p.extras().adjustmentEarningsXaf(), p.extras().adjustmentDeductionsXaf());
    }

    // ---- payroll runs and adjustments (V60420) ----
    public record PayrollRunRequest(String periodMonth, String facilityId) {}
    public record PayrollRunTotals(int headcount, long grossXaf, long employeeDeductionsXaf, long employerContributionsXaf, long netXaf) {}
    /** totalsFrozen = true once submitted: the totals are those the approver approves; while draft they are recomputed on every read. */
    public record PayrollRunView(String id, String runNumber, String facilityId, String periodMonth, String status, PayrollRunTotals totals, boolean totalsFrozen, String preparedBy, String preparedAt,
                                 String submittedBy, String submittedAt, String approvedBy, String approvedAt, String paidBy, String paidAt, String rejectionReason, String rejectedBy, String rejectedAt, long version) {}
    public record PayrollRunPage(List<PayrollRunView> items, String nextCursor) {}
    public record PayrollRunRejectionRequest(String reason) {}
    public record AdjustmentRequest(String kind, String type, Long amountXaf, String reason, String relatedPayslipId) {}
    public record AdjustmentRemovalRequest(String reason) {}
    public record AdjustmentView(String id, String payslipId, String kind, String type, long amountXaf, String reason, String relatedPayslipId, String createdBy, String createdAt, boolean active,
                                 String removedBy, String removedAt, String removalReason) {}
    public record AdjustmentList(List<AdjustmentView> items) {}

    public static PayrollRunView view(com.opeshealth.workforce.application.PayrollRunService.RunWithTotals x) {
        var r = x.run();
        var t = x.totals();
        return new PayrollRunView(r.id(), r.runNumber(), r.facilityId(), r.periodMonth(), r.status().db(), new PayrollRunTotals(t.headcount(), t.grossXaf(), t.employeeDeductionsXaf(), t.employerContributionsXaf(), t.netXaf()),
                r.frozenTotals() != null, r.preparedByActor(), s(r.preparedAt()), r.submittedByActor(), s(r.submittedAt()), r.approvedByActor(), s(r.approvedAt()), r.paidByActor(), s(r.paidAt()), r.rejectionReason(),
                r.rejectedByActor(), s(r.rejectedAt()), r.version());
    }

    public static AdjustmentView view(com.opeshealth.workforce.domain.PayrollRuns.Adjustment a) {
        return new AdjustmentView(a.id(), a.payslipId(), a.kind().db(), a.type().db(), a.amountXaf(), a.reason(), a.relatedPayslipId(), a.createdByActor(), s(a.createdAt()), a.active(), a.removedByActor(),
                s(a.removedAt()), a.removalReason());
    }

    public record ShiftRequest(String facilityId, String userId, String userName, String startTime, String endTime, String role, String assignedArea) {}
    public record ShiftView(String id, String facilityId, String userId, String userName, String startTime, String endTime, String role, String assignedArea, String status, long version) {}
    public record ShiftPage(List<ShiftView> items, String nextCursor) {}

    public static ShiftView view(com.opeshealth.workforce.domain.Shifts.Shift s) {
        return new ShiftView(s.id(), s.facilityId(), s.userId(), s.userName(), s.startTime().toString(), s.endTime().toString(), s.role(), s.assignedArea(), s.status().db(), s.version());
    }
}
