package com.opeshealth.workforce.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;

/**
 * Staff records and payslips. Ports createStaffEmployee/updateStaffEmployee/deleteStaffEmployee and generateEmployeePayslip (offlineSqlEngine.ts:3934-3975, 6035-6088, wave1Engine.ts:181-222);
 * the statutory arithmetic is {@link CameroonPayroll} (golden-vector parity). Differences are listed in D43.
 */
public final class Staff {
    private Staff() {}

    public static class StaffValidationException extends RuntimeException {
        public StaffValidationException(String m) { super(m); }
    }

    /** The same person tried to act as both maker and checker (409 SEPARATION_OF_DUTIES). */
    public static class SeparationOfDutiesException extends StaffValidationException {
        public SeparationOfDutiesException(String m) { super(m); }
    }

    private static void req(String v, String what) { if (v == null || v.isBlank()) throw new StaffValidationException(what + " is required"); }

    public enum Role { MEDICAL_DIRECTOR("Medical Director"), SENIOR_CLINICIAN("Senior Clinician"), TRIAGE_NURSE("Triage Nurse"), HEAD_PHARMACIST("Head Pharmacist"), LAB_SCIENTIST("Lab Scientist"),
        BILLING_CASHIER("Billing & Cashier"), WARD_MATRON("Ward Matron"), COMMUNITY_AGENT("Community Agent");
        private final String label;
        Role(String l) { label = l; }
        public String db() { return label; }
        public static Role fromDb(String s) { for (Role r : values()) if (r.label.equals(s)) return r; throw new IllegalArgumentException("unknown role"); }
    }

    public enum Department { CLINICAL_OPD("Clinical OPD"), INPATIENT_IPD("Inpatient IPD"), PHARMACY("Pharmacy"), LABORATORY("Laboratory"), REVENUE_ADMIN("Revenue & Administration"), OUTREACH_VAN("Outreach Van");
        private final String label;
        Department(String l) { label = l; }
        public String db() { return label; }
        public static Department fromDb(String s) { for (Department r : values()) if (r.label.equals(s)) return r; throw new IllegalArgumentException("unknown department"); }
        /** As {@link #fromDb} but reports a validation error. */
        public static Department fromDbChecked(String s) { try { return fromDb(s); } catch (IllegalArgumentException e) { throw new StaffValidationException("unknown department"); } }
    }

    public enum Contract { PERMANENT_CDI("Permanent (CDI)"), FIXED_TERM_CDD("Fixed-Term (CDD)"), MINISTRY_CIVIL_SERVANT("Ministry Civil Servant"), COMMUNITY_VOLUNTEER("Community Volunteer");
        private final String label;
        Contract(String l) { label = l; }
        public String db() { return label; }
        public static Contract fromDb(String s) { for (Contract r : values()) if (r.label.equals(s)) return r; throw new IllegalArgumentException("unknown contract type"); }
    }

    public enum SystemRole { CLINICIAN, ADMIN;
        public String db() { return name().toLowerCase(); }
        public static SystemRole fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public enum Lifecycle { ONBOARDING, ACTIVE, LEAVE, APPRAISAL, OFFBOARDED;
        public String db() { return name().toLowerCase(); }
        public static Lifecycle fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record Employee(String id, String facilityId, String employeeNumber, String fullName, Role role, SystemRole systemRole, Department department, Contract contract, String onmcLicenseNumber,
                           LocalDate licenseExpiryDate, LocalDate hireDate, String phone, String email, Lifecycle status, String emergencyContact, Integer lastAppraisalScore, int annualLeaveDaysRemaining,
                           String assignedWard, String cnpsMatricule, String createdByActor, Instant createdAt, long version, String staffId, String staffRoleCode) {
        /** Before issuance (the database assigns the staff ID on insert) or where the staff ID is not needed. */
        public Employee(String id, String facilityId, String employeeNumber, String fullName, Role role, SystemRole systemRole, Department department, Contract contract, String onmcLicenseNumber,
                        LocalDate licenseExpiryDate, LocalDate hireDate, String phone, String email, Lifecycle status, String emergencyContact, Integer lastAppraisalScore, int annualLeaveDaysRemaining,
                        String assignedWard, String cnpsMatricule, String createdByActor, Instant createdAt, long version) {
            this(id, facilityId, employeeNumber, fullName, role, systemRole, department, contract, onmcLicenseNumber, licenseExpiryDate, hireDate, phone, email, status, emergencyContact, lastAppraisalScore,
                    annualLeaveDaysRemaining, assignedWard, cnpsMatricule, createdByActor, createdAt, version, null, null);
        }

        public Employee withStaffRoleCode(String code) {
            if (code != null && !code.matches("^[a-z][a-z0-9_]{1,38}$")) throw new StaffValidationException("invalid staff role code");
            return new Employee(id, facilityId, employeeNumber, fullName, role, systemRole, department, contract, onmcLicenseNumber, licenseExpiryDate, hireDate, phone, email, status, emergencyContact,
                    lastAppraisalScore, annualLeaveDaysRemaining, assignedWard, cnpsMatricule, createdByActor, createdAt, version, staffId, code);
        }

        public Employee {
            req(fullName, "full name"); req(phone, "phone"); req(email, "email"); req(onmcLicenseNumber, "licence number");
            if (role == null || systemRole == null || department == null || contract == null) throw new StaffValidationException("role, system role, department and contract type are required");
            if (hireDate == null) throw new StaffValidationException("hire date is required");
            if (!email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) throw new StaffValidationException("invalid email");
            if (lastAppraisalScore != null && (lastAppraisalScore < 0 || lastAppraisalScore > 100)) throw new StaffValidationException("appraisal score must be between 0 and 100");
            if (annualLeaveDaysRemaining < 0) throw new StaffValidationException("leave days cannot be negative");
            if (status == null) status = Lifecycle.ONBOARDING;
        }

        /** An offboarded record is archived: nothing changes any more (TypeScript hard-deleted the row). */
        public Employee withChanges(Employee updated) {
            if (status == Lifecycle.OFFBOARDED) throw new StaffValidationException("an offboarded record cannot be changed");
            return new Employee(id, facilityId, employeeNumber, updated.fullName(), updated.role(), updated.systemRole(), updated.department(), updated.contract(), updated.onmcLicenseNumber(), updated.licenseExpiryDate(),
                    updated.hireDate(), updated.phone(), updated.email(), updated.status(), updated.emergencyContact(), updated.lastAppraisalScore(), updated.annualLeaveDaysRemaining(), updated.assignedWard(),
                    updated.cnpsMatricule(), createdByActor, createdAt, version, staffId, updated.staffRoleCode() != null ? updated.staffRoleCode() : staffRoleCode);
        }

        public Employee offboarded() {
            if (status == Lifecycle.OFFBOARDED) throw new StaffValidationException("already offboarded");
            return new Employee(id, facilityId, employeeNumber, fullName, role, systemRole, department, contract, onmcLicenseNumber, licenseExpiryDate, hireDate, phone, email, Lifecycle.OFFBOARDED, emergencyContact,
                    lastAppraisalScore, annualLeaveDaysRemaining, assignedWard, cnpsMatricule, createdByActor, createdAt, version, staffId, staffRoleCode);
        }
    }

    public enum PayslipStatus { DRAFT, SUBMITTED, APPROVED, PAID;
        public String db() { return name().toLowerCase(); }
        public static PayslipStatus fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record Payslip(String id, String payslipNumber, String employeeId, String employeeNumber, String employeeName, String role, String department, String contractType, String cnpsMatricule, String periodMonth,
                          long baseSalaryXaf, long onCallAllowanceXaf, long clinicalRiskAllowanceXaf, long transportHousingAllowanceXaf, CameroonPayroll.Result calc, String paymentMethod, boolean dipeDeclared,
                          PayslipStatus status, String generatedByActor, String approvedByActor, Instant paidAt, Instant generatedAt, long version, Workflow workflow, Extras extras) {

        /** Payroll-run membership (null = off-cycle) and the totals of the active adjustment lines (earnings are in gross; deductions come off net after statutory deductions). */
        public record Extras(String runId, long adjustmentEarningsXaf, long adjustmentDeductionsXaf) {
            public static final Extras NONE = new Extras(null, 0, 0);
        }

        public Payslip(String id, String payslipNumber, String employeeId, String employeeNumber, String employeeName, String role, String department, String contractType, String cnpsMatricule, String periodMonth,
                       long baseSalaryXaf, long onCallAllowanceXaf, long clinicalRiskAllowanceXaf, long transportHousingAllowanceXaf, CameroonPayroll.Result calc, String paymentMethod, boolean dipeDeclared,
                       PayslipStatus status, String generatedByActor, String approvedByActor, Instant paidAt, Instant generatedAt, long version, Workflow workflow) {
            this(id, payslipNumber, employeeId, employeeNumber, employeeName, role, department, contractType, cnpsMatricule, periodMonth, baseSalaryXaf, onCallAllowanceXaf, clinicalRiskAllowanceXaf, transportHousingAllowanceXaf,
                    calc, paymentMethod, dipeDeclared, status, generatedByActor, approvedByActor, paidAt, generatedAt, version, workflow, Extras.NONE);
        }

        public Payslip {
            if (extras == null) extras = Extras.NONE;
            if (workflow == null) workflow = Workflow.NONE;
        }

        /** True when the payslip belongs to a payroll run (it then moves only with its run). */
        public boolean inRun() { return extras.runId() != null; }

        /**
         * Recomputes a DRAFT payslip with its adjustment totals: earning adjustments are added to gross and the statutory rule runs on that gross (the base, allowances and rule are
         * unchanged); deduction adjustments come off the statutory net. Statutory treatment per adjustment type: verification required. Refused when net would go below zero.
         */
        public Payslip withAdjustments(CameroonPayroll.Params params, long earningsXaf, long deductionsXaf) {
            if (status != PayslipStatus.DRAFT) throw new StaffValidationException("adjustments change only while the payslip is draft");
            if (earningsXaf < 0 || deductionsXaf < 0) throw new StaffValidationException("adjustment totals cannot be negative");
            CameroonPayroll.Result r = CameroonPayroll.calculate(params, baseSalaryXaf + earningsXaf, onCallAllowanceXaf, clinicalRiskAllowanceXaf, transportHousingAllowanceXaf);
            double net = r.netPayableXaf() - deductionsXaf;
            if (net < 0) throw new StaffValidationException("the deduction adjustments exceed the net pay");
            CameroonPayroll.Result adjusted = new CameroonPayroll.Result(r.grossSalaryXaf(), r.cnpsPvidEmployeeXaf(), r.irppTaxXaf(), r.cacSurtaxXaf(), r.creditFoncierEmployeeXaf(), r.ravTaxXaf(), r.tdlTaxXaf(),
                    r.totalEmployeeDeductionsXaf(), r.cnpsFamilyAllowanceEmployerXaf(), r.cnpsPvidEmployerXaf(), r.cnpsWorkInjuryEmployerXaf(), r.totalEmployerCnpsXaf(), net);
            return new Payslip(id, payslipNumber, employeeId, employeeNumber, employeeName, role, department, contractType, cnpsMatricule, periodMonth, baseSalaryXaf, onCallAllowanceXaf, clinicalRiskAllowanceXaf,
                    transportHousingAllowanceXaf, adjusted, paymentMethod, dipeDeclared, status, generatedByActor, approvedByActor, paidAt, generatedAt, version, workflow, new Extras(extras.runId(), earningsXaf, deductionsXaf));
        }

        /** Who moved the payslip through the maker-checker workflow and when (nulls for steps not taken, and for slips approved/paid before the workflow existed). */
        public record Workflow(String submittedByActor, Instant submittedAt, Instant approvedAt, String paidByActor, String rejectionReason, String rejectedByActor, Instant rejectedAt) {
            public static final Workflow NONE = new Workflow(null, null, null, null, null, null, null);
        }

        public Payslip(String id, String payslipNumber, String employeeId, String employeeNumber, String employeeName, String role, String department, String contractType, String cnpsMatricule, String periodMonth,
                       long baseSalaryXaf, long onCallAllowanceXaf, long clinicalRiskAllowanceXaf, long transportHousingAllowanceXaf, CameroonPayroll.Result calc, String paymentMethod, boolean dipeDeclared,
                       PayslipStatus status, String generatedByActor, String approvedByActor, Instant paidAt, Instant generatedAt, long version) {
            this(id, payslipNumber, employeeId, employeeNumber, employeeName, role, department, contractType, cnpsMatricule, periodMonth, baseSalaryXaf, onCallAllowanceXaf, clinicalRiskAllowanceXaf, transportHousingAllowanceXaf,
                    calc, paymentMethod, dipeDeclared, status, generatedByActor, approvedByActor, paidAt, generatedAt, version, Workflow.NONE, Extras.NONE);
        }

        /** The preparer (maker) is the person who generated the payslip. */
        public String preparedByActor() { return generatedByActor; }

        /** Computes a DRAFT payslip with the ported statutory rule; allowances and base are whole XAF and cannot be negative. */
        public static Payslip draft(CameroonPayroll.Params params, String id, String number, Employee e, String periodMonth, long base, long onCall, long risk, long transport, String paymentMethod, String actor, Instant now) {
            if (e.status() == Lifecycle.OFFBOARDED) throw new StaffValidationException("an offboarded employee cannot be paid");
            try {
                YearMonth.parse(periodMonth);
            } catch (DateTimeParseException | NullPointerException ex) {
                throw new StaffValidationException("periodMonth must be yyyy-MM");
            }
            if (base < 0 || onCall < 0 || risk < 0 || transport < 0) throw new StaffValidationException("salary and allowances cannot be negative");
            req(paymentMethod, "payment method");
            CameroonPayroll.Result r = CameroonPayroll.calculate(params, base, onCall, risk, transport);
            return new Payslip(id, number, e.id(), e.employeeNumber(), e.fullName(), e.role().db(), e.department().db(), e.contract().db(), e.cnpsMatricule(), periodMonth, base, onCall, risk, transport, r, paymentMethod.trim(),
                    false, PayslipStatus.DRAFT, actor, null, null, now, 1);
        }

        /** draft -> submitted (the preparer, or another payroll preparer, hands it to finance for approval). */
        public Payslip submitted(String actor, Instant now) {
            if (status != PayslipStatus.DRAFT) throw new StaffValidationException("only a draft can be submitted for approval");
            return with(PayslipStatus.SUBMITTED, null, null, dipeDeclared, new Workflow(actor, now, null, null, workflow.rejectionReason(), workflow.rejectedByActor(), workflow.rejectedAt()));
        }

        /** submitted -> approved, by someone other than the preparer (maker-checker). */
        public Payslip approved(String actor, Instant now) {
            if (status != PayslipStatus.SUBMITTED) throw new StaffValidationException("only a submitted payslip can be approved");
            if (actor.equals(generatedByActor)) throw new SeparationOfDutiesException("a payslip cannot be approved by the person who prepared it");
            return with(PayslipStatus.APPROVED, actor, null, dipeDeclared, new Workflow(workflow.submittedByActor(), workflow.submittedAt(), now, null, workflow.rejectionReason(), workflow.rejectedByActor(), workflow.rejectedAt()));
        }

        /** submitted -> draft with a reason, by someone other than the preparer; the preparer corrects and resubmits. */
        public Payslip rejected(String actor, String reason, Instant now) {
            if (status != PayslipStatus.SUBMITTED) throw new StaffValidationException("only a submitted payslip can be rejected");
            if (actor.equals(generatedByActor)) throw new SeparationOfDutiesException("a payslip cannot be rejected by the person who prepared it");
            if (reason == null || reason.isBlank()) throw new StaffValidationException("a rejection reason is required");
            if (reason.trim().length() > 500) throw new StaffValidationException("the rejection reason is at most 500 characters");
            return with(PayslipStatus.DRAFT, null, null, dipeDeclared, new Workflow(null, null, null, null, reason.trim(), actor, now));
        }

        /** approved -> paid (payment release), by someone other than the preparer. */
        public Payslip paid(String actor, Instant now) {
            if (status != PayslipStatus.APPROVED) throw new StaffValidationException("only an approved payslip can be marked paid");
            if (actor.equals(generatedByActor)) throw new SeparationOfDutiesException("a payslip cannot be paid out by the person who prepared it");
            return with(PayslipStatus.PAID, approvedByActor, now, dipeDeclared, new Workflow(workflow.submittedByActor(), workflow.submittedAt(), workflow.approvedAt(), actor, workflow.rejectionReason(), workflow.rejectedByActor(), workflow.rejectedAt()));
        }

        /** Records the CNPS DIPE declaration (only once the slip is approved or paid). */
        public Payslip withDipeDeclared() {
            if (status != PayslipStatus.APPROVED && status != PayslipStatus.PAID) throw new StaffValidationException("only an approved or paid payslip can be declared");
            if (dipeDeclared) throw new StaffValidationException("already declared");
            return with(status, approvedByActor, paidAt, true, workflow);
        }

        private Payslip with(PayslipStatus s, String approver, Instant paid, boolean dipe, Workflow wf) {
            return new Payslip(id, payslipNumber, employeeId, employeeNumber, employeeName, role, department, contractType, cnpsMatricule, periodMonth, baseSalaryXaf, onCallAllowanceXaf, clinicalRiskAllowanceXaf,
                    transportHousingAllowanceXaf, calc, paymentMethod, dipe, s, generatedByActor, approver, paid, generatedAt, version, wf, extras);
        }
    }
}
