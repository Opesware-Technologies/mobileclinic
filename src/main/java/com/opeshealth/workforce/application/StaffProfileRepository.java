package com.opeshealth.workforce.application;

import com.opeshealth.workforce.domain.StaffProfile.Profile;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** Persistence port for staff profiles, photos, staff ID prefixes and assignment history. Every call runs inside the caller's tenant transaction (forced RLS). */
public interface StaffProfileRepository {
    /** The HR-record columns a profile shows. */
    record Person(String employeeId, String facilityId, String staffId, String staffRoleCode, String fullName, String title, String department, String status, String licenseNumber, LocalDate licenseExpiresOn, long version) {}
    record Photo(String contentType, byte[] bytes, String sha256, Instant uploadedAt) {}
    record Prefix(String roleCode, String prefix, boolean custom) {}
    record Assignment(String staffId, String fromDepartment, String toDepartment, String fromRoleCode, String toRoleCode, Instant changedAt, String changedBy) {}

    Optional<Person> person(String t, String employeeId, boolean forUpdate);
    Optional<String> employeeIdOfSubject(String t, String subject);
    Optional<Profile> profile(String t, String employeeId, boolean forUpdate);
    /** Insert (expectedVersion 0) or compare-and-set update; false when the version moved. */
    boolean saveProfile(String t, Profile p, long expectedVersion, String actor, Instant at);
    /** Admin columns on the HR record; trigger records department/role changes; staff ID never written. */
    boolean saveHrFields(String t, String employeeId, long expectedVersion, String department, String licenseNumber, LocalDate licenseExpiresOn, String staffRoleCode);
    void savePhoto(String t, String employeeId, Photo p, String actor);
    Optional<Photo> photo(String t, String employeeId);
    List<Person> people(String t, String q, java.util.Set<String> facilityScope, int limit);
    List<Assignment> history(String t, String employeeId);
    List<Prefix> customPrefixes(String t);
    void savePrefix(String t, String roleCode, String prefix, String actor, Instant at);
    Optional<Integer> reminderDays(String t);
    void saveReminderDays(String t, int days, String actor, Instant at);
    Optional<String> specialtyOf(String t, String employeeId);
}
