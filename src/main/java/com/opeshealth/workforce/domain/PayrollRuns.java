package com.opeshealth.workforce.domain;

import com.opeshealth.workforce.domain.Staff.PayslipStatus;
import com.opeshealth.workforce.domain.Staff.SeparationOfDutiesException;
import com.opeshealth.workforce.domain.Staff.StaffValidationException;
import java.time.Instant;

/**
 * Payroll runs (pay runs as in SAP/Workday/ADP) and draft adjustment lines. A run groups the payslips of one period for one facility (null = tenant-wide). Lifecycle
 * draft -> submitted -> approved -> paid, and submitted -> draft on rejection with a reason. The preparer and the submitter never approve or pay (maker-checker).
 */
public final class PayrollRuns {
    private PayrollRuns() {}

    /** Run totals: headcount and the sums of gross, employee deductions (statutory plus deduction adjustments), employer contributions and net. */
    public record Totals(int headcount, long grossXaf, long employeeDeductionsXaf, long employerContributionsXaf, long netXaf) {
        public static final Totals ZERO = new Totals(0, 0, 0, 0, 0);
    }

    public record Run(String id, String runNumber, String facilityId, String periodMonth, PayslipStatus status, String preparedByActor, Instant preparedAt, String submittedByActor, Instant submittedAt,
                      String approvedByActor, Instant approvedAt, String paidByActor, Instant paidAt, String rejectionReason, String rejectedByActor, Instant rejectedAt, Totals frozenTotals, long version) {

        public static Run draft(String id, String number, String facilityId, String periodMonth, String actor, Instant now) {
            if (periodMonth == null || !periodMonth.matches("^[0-9]{4}-(0[1-9]|1[0-2])$")) throw new StaffValidationException("periodMonth must be yyyy-MM");
            return new Run(id, number, facilityId, periodMonth, PayslipStatus.DRAFT, actor, now, null, null, null, null, null, null, null, null, null, null, 1);
        }

        private boolean isMaker(String actor) { return actor.equals(preparedByActor) || actor.equals(submittedByActor); }

        /** draft -> submitted; the totals shown to the approver are frozen here. */
        public Run submitted(String actor, Instant now, Totals totals) {
            if (status != PayslipStatus.DRAFT) throw new StaffValidationException("only a draft run can be submitted");
            if (totals == null || totals.headcount() == 0) throw new StaffValidationException("a payroll run needs at least one payslip");
            return new Run(id, runNumber, facilityId, periodMonth, PayslipStatus.SUBMITTED, preparedByActor, preparedAt, actor, now, null, null, null, null, rejectionReason, rejectedByActor, rejectedAt, totals, version);
        }

        public Run approved(String actor, Instant now) {
            if (status != PayslipStatus.SUBMITTED) throw new StaffValidationException("only a submitted run can be approved");
            if (isMaker(actor)) throw new SeparationOfDutiesException("a payroll run cannot be approved by the person who prepared or submitted it");
            return new Run(id, runNumber, facilityId, periodMonth, PayslipStatus.APPROVED, preparedByActor, preparedAt, submittedByActor, submittedAt, actor, now, null, null, rejectionReason, rejectedByActor, rejectedAt, frozenTotals, version);
        }

        public Run rejected(String actor, String reason, Instant now) {
            if (status != PayslipStatus.SUBMITTED) throw new StaffValidationException("only a submitted run can be rejected");
            if (isMaker(actor)) throw new SeparationOfDutiesException("a payroll run cannot be rejected by the person who prepared or submitted it");
            if (reason == null || reason.isBlank()) throw new StaffValidationException("a rejection reason is required");
            if (reason.trim().length() > 500) throw new StaffValidationException("the rejection reason is at most 500 characters");
            return new Run(id, runNumber, facilityId, periodMonth, PayslipStatus.DRAFT, preparedByActor, preparedAt, null, null, null, null, null, null, reason.trim(), actor, now, null, version);
        }

        public Run paid(String actor, Instant now) {
            if (status != PayslipStatus.APPROVED) throw new StaffValidationException("only an approved run can be paid");
            if (isMaker(actor)) throw new SeparationOfDutiesException("a payroll run cannot be paid out by the person who prepared or submitted it");
            return new Run(id, runNumber, facilityId, periodMonth, PayslipStatus.PAID, preparedByActor, preparedAt, submittedByActor, submittedAt, approvedByActor, approvedAt, actor, now, rejectionReason, rejectedByActor, rejectedAt, frozenTotals, version);
        }
    }

    public enum AdjustmentKind { EARNING, DEDUCTION;
        public String db() { return name().toLowerCase(); }
        public static AdjustmentKind fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    /** Enumerated adjustment types. bonus/overtime/allowance are earnings; advance_recovery/loan_repayment are deductions; correction, reversal and other may be either. */
    public enum AdjustmentType { BONUS, OVERTIME, ALLOWANCE, ADVANCE_RECOVERY, LOAN_REPAYMENT, CORRECTION, REVERSAL, OTHER;
        public String db() { return name().toLowerCase(); }
        public static AdjustmentType fromDb(String s) { return valueOf(s.toUpperCase()); }
        public boolean allows(AdjustmentKind k) {
            return switch (this) {
                case BONUS, OVERTIME, ALLOWANCE -> k == AdjustmentKind.EARNING;
                case ADVANCE_RECOVERY, LOAN_REPAYMENT -> k == AdjustmentKind.DEDUCTION;
                default -> true;
            };
        }
    }

    public record Adjustment(String id, String payslipId, AdjustmentKind kind, AdjustmentType type, long amountXaf, String reason, String relatedPayslipId, String createdByActor, Instant createdAt,
                             String removedByActor, Instant removedAt, String removalReason) {
        public Adjustment {
            if (kind == null || type == null) throw new StaffValidationException("kind and type are required");
            if (!type.allows(kind)) throw new StaffValidationException("a " + type.db() + " adjustment cannot be a " + kind.db());
            if (amountXaf <= 0) throw new StaffValidationException("amountXaf must be a positive whole number");
            if (reason == null || reason.isBlank()) throw new StaffValidationException("a reason is required");
            if (reason.trim().length() > 500) throw new StaffValidationException("the reason is at most 500 characters");
            if (type == AdjustmentType.REVERSAL && (relatedPayslipId == null || relatedPayslipId.isBlank())) throw new StaffValidationException("a reversal names the paid payslip it corrects (relatedPayslipId)");
            reason = reason.trim();
        }

        public boolean active() { return removedByActor == null; }
    }
}
