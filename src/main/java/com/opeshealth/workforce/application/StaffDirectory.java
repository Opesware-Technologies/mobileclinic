package com.opeshealth.workforce.application;

import java.util.Optional;

/**
 * Read-only, minimum-necessary staff directory for OTHER modules (e.g. the patient portal): a display name and job title only, never contact, licence, pay or
 * HR fields. Must be called inside the caller's tenant transaction (RLS). The id may be an employee id or the login subject linked to the employee.
 */
public class StaffDirectory {
    public record StaffDisplay(String displayName, String title) {}

    /** Read port. */
    public interface Reads {
        Optional<StaffDisplay> find(String tenantId, String employeeIdOrSubject);
        /** Messaging directory: ACTIVE staff with a login, filtered by text (name / staff number), department and title, within the facility scope. */
        default java.util.List<Messageable> searchMessageable(String tenantId, String text, String department, String title, java.util.Set<String> facilityScope, boolean allFacilities, int limit) { return java.util.List.of(); }
        /** One messageable staff member by login subject (ACTIVE, with a login, within the facility scope); empty for patients, unknown or out-of-scope ids. */
        default Optional<Messageable> findMessageable(String tenantId, String subjectId, java.util.Set<String> facilityScope, boolean allFacilities) { return Optional.empty(); }
        /** As {@link #findMessageable}, and the staff record's role code (staff_role_code) must be one of {@code roleCodes}. Fails closed by default. */
        default Optional<Messageable> findMessageableInRoles(String tenantId, String subjectId, java.util.Set<String> facilityScope, boolean allFacilities, java.util.Set<String> roleCodes) { return Optional.empty(); }
    }

    /** Minimum necessary for secure messaging: login subject, name, title, department, staff number, facility. Never contact, licence, pay or HR fields. */
    public record Messageable(String subjectId, String displayName, String title, String department, String staffNumber, String facilityId) {}

    private final Reads reads;

    public StaffDirectory(Reads reads) { this.reads = reads; }

    public Optional<StaffDisplay> displayJoined(String tenantId, String employeeIdOrSubject) {
        if (employeeIdOrSubject == null || employeeIdOrSubject.isBlank()) return Optional.empty();
        return reads.find(tenantId, employeeIdOrSubject);
    }

    /** Staff a user may message (facility-scoped; must run inside the caller's tenant transaction). */
    public java.util.List<Messageable> messageable(String tenantId, String text, String department, String title, java.util.Set<String> facilityScope, boolean allFacilities, int limit) {
        return reads.searchMessageable(tenantId, text, department, title, facilityScope, allFacilities, Math.max(1, Math.min(limit, 50)));
    }

    /** Whether {@code subjectId} is a staff member the caller may message (same rules as {@link #messageable}); must run inside the caller's tenant transaction. */
    public Optional<Messageable> messageableSubject(String tenantId, String subjectId, java.util.Set<String> facilityScope, boolean allFacilities) {
        if (subjectId == null || subjectId.isBlank()) return Optional.empty();
        return reads.findMessageable(tenantId, subjectId, facilityScope, allFacilities);
    }

    /**
     * Whether {@code subjectId} is messageable staff (same rules as {@link #messageableSubject}) whose staff role code is one of {@code roleCodes}; empty role set
     * = nobody. For handing clinical work to someone: being messageable is not enough (cashiers and HR staff are messageable). Must run inside the caller's
     * tenant transaction.
     */
    public Optional<Messageable> messageableSubjectInRoles(String tenantId, String subjectId, java.util.Set<String> facilityScope, boolean allFacilities, java.util.Set<String> roleCodes) {
        if (subjectId == null || subjectId.isBlank() || roleCodes == null || roleCodes.isEmpty()) return Optional.empty();
        return reads.findMessageableInRoles(tenantId, subjectId, facilityScope, allFacilities, roleCodes);
    }
}
