package com.opeshealth.workforce.application;

import java.util.Optional;

/**
 * Read-only, minimum-necessary staff directory for OTHER modules (e.g. the patient portal): a display name and job title only, never contact, licence, pay or
 * HR fields. Must be called inside the caller's tenant transaction (RLS). The id may be an employee id or the login subject linked to the employee.
 */
public class StaffDirectory {
    public record StaffDisplay(String displayName, String title) {}

    /** Read port. */
    public interface Reads { Optional<StaffDisplay> find(String tenantId, String employeeIdOrSubject); }

    private final Reads reads;

    public StaffDirectory(Reads reads) { this.reads = reads; }

    public Optional<StaffDisplay> displayJoined(String tenantId, String employeeIdOrSubject) {
        if (employeeIdOrSubject == null || employeeIdOrSubject.isBlank()) return Optional.empty();
        return reads.find(tenantId, employeeIdOrSubject);
    }
}
