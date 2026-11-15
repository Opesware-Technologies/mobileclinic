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
                           String assignedWard, String cnpsMatricule, String createdByActor, Instant createdAt, long version) {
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
                    updated.cnpsMatricule(), createdByActor, createdAt, version);
        }

        public Employee offboarded() {
            if (status == Lifecycle.OFFBOARDED) throw new StaffValidationException("already offboarded");
            return new Employee(id, facilityId, employeeNumber, fullName, role, systemRole, department, contract, onmcLicenseNumber, licenseExpiryDate, hireDate, phone, email, Lifecycle.OFFBOARDED, emergencyContact,
                    lastAppraisalScore, annualLeaveDaysRemaining, assignedWard, cnpsMatricule, createdByActor, createdAt, version);
        }
    }

    public enum PayslipStatus { DRAFT, APPROVED, PAID;
        public String db() { return name().toLowerCase(); }
        public static PayslipStatus fromDb(String s) { return valueOf(s.toUpperCase()); }
    }

    public record Payslip(String id, String payslipNumber, String employeeId, String employeeNumber, String employeeName, String role, String department, String contractType, String cnpsMatricule, String periodMonth,
                          long baseSalaryXaf, long onCallAllowanceXaf, long clinicalRiskAllowanceXaf, long transportHousingAllowanceXaf, CameroonPayroll.Result calc, String paymentMethod, boolean dipeDeclared,
                          PayslipStatus status, String generatedByActor, String approvedByActor, Instant paidAt, Instant generatedAt, long version) {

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

        /** draft -> approved, by someone other than the person who generated it. */
        public Payslip approved(String actor) {
            if (status != PayslipStatus.DRAFT) throw new StaffValidationException("only a draft can be approved");
            if (actor.equals(generatedByActor)) throw new StaffValidationException("a payslip cannot be approved by the person who generated it");
            return copy(PayslipStatus.APPROVED, actor, null, dipeDeclared);
        }

        /** approved -> paid. */
        public Payslip paid(Instant now) {
            if (status != PayslipStatus.APPROVED) throw new StaffValidationException("only an approved payslip can be marked paid");
            return copy(PayslipStatus.PAID, approvedByActor, now, dipeDeclared);
        }

        /** Records the CNPS DIPE declaration (only once the slip is approved or paid). */
        public Payslip withDipeDeclared() {
            if (status == PayslipStatus.DRAFT) throw new StaffValidationException("a draft cannot be declared");
            if (dipeDeclared) throw new StaffValidationException("already declared");
            return copy(status, approvedByActor, paidAt, true);
        }

        private Payslip copy(PayslipStatus s, String approver, Instant paid, boolean dipe) {
            return new Payslip(id, payslipNumber, employeeId, employeeNumber, employeeName, role, department, contractType, cnpsMatricule, periodMonth, baseSalaryXaf, onCallAllowanceXaf, clinicalRiskAllowanceXaf,
                    transportHousingAllowanceXaf, calc, paymentMethod, dipe, s, generatedByActor, approver, paid, generatedAt, version);
        }
    }
}
