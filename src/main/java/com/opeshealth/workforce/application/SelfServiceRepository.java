package com.opeshealth.workforce.application;

import com.opeshealth.workforce.application.WorkforceRepository.Page;
import com.opeshealth.workforce.domain.SelfService.*;
import com.opeshealth.workforce.domain.Shifts.Shift;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Persistence port of staff self-service on the roster. Every call runs inside the caller's tenant transaction (forced RLS); the tenant is in every predicate. */
public interface SelfServiceRepository {
    enum When { UPCOMING, PAST, RANGE }

    /** The roster ids that mean "me": the login subject itself plus the employee linked to it (workforce.employee_login_link). */
    Set<String> selfIds(String tenantId, String actorId);
    /** The login subject behind a roster user id (the linked subject when the id is an employee), for notifications. */
    String subjectFor(String tenantId, String userId);

    Optional<Config> config(String tenantId);
    boolean saveConfig(String tenantId, Config c, long expectedVersion);

    Page<Shift> myShifts(String tenantId, Set<String> ids, When when, Instant now, Instant from, Instant to, String cursor, int limit);
    /** Display names of the other people on a shift overlapping this one in the same facility and area (cancelled and reassigned shifts excluded). */
    List<String> colleagues(String tenantId, Shift s);
    /** Non-cancelled shifts of these ids overlapping [from, to), with their attendance, for hour totals. */
    List<Shift> shiftsOverlapping(String tenantId, Set<String> ids, Instant from, Instant to);

    Optional<Attendance> attendance(String tenantId, String shiftId);
    List<Attendance> attendances(String tenantId, List<String> shiftIds);
    void insertAttendance(String tenantId, Attendance a);
    boolean clockOut(String tenantId, String shiftId, Instant deviceAt, Instant serverAt, long expectedVersion);

    record Colleague(String userId, String name, List<Shift> shifts) {}
    /** Same-role colleagues (other roster users) and their upcoming scheduled shifts near [from, to). */
    List<Colleague> sameRoleColleagues(String tenantId, Set<String> excludeIds, String role, String facilityId, Instant from, Instant to);
    Optional<String> nameOfRosterUserWithRole(String tenantId, String userId, String role);
    /** The latest roster display name of these ids (for HR lists); empty when the person has no shift. */
    Optional<String> rosterName(String tenantId, Set<String> ids);
    /** Facility of the person's most recent roster shift (empty when none or organisation-wide). */
    Optional<String> rosterFacility(String tenantId, Set<String> ids);

    void insertSwap(String tenantId, SwapRequest r);
    Optional<SwapRequest> findSwap(String tenantId, String id, boolean forUpdate);
    boolean saveSwap(String tenantId, SwapRequest before, SwapRequest after);
    /** box: mine (requested by these ids), incoming (targeting these ids), all (approvers). */
    Page<SwapRequest> swaps(String tenantId, String box, Set<String> ids, String status, Set<String> facilityScope, String cursor, int limit);

    void insertTimeOff(String tenantId, TimeOff t);
    Optional<TimeOff> findTimeOff(String tenantId, String id, boolean forUpdate);
    boolean saveTimeOff(String tenantId, TimeOff before, TimeOff after);
    /** {@code facilityScope} null = no facility filter (own list); otherwise organisation-wide rows plus the listed facilities ('*' = all). */
    Page<TimeOff> timeOff(String tenantId, String actorOrNull, String status, Set<String> facilityScope, String cursor, int limit);

    void insertUnavailability(String tenantId, Unavailability u);
    Optional<Unavailability> findUnavailability(String tenantId, String id, boolean forUpdate);
    boolean withdrawUnavailability(String tenantId, String id, Instant at, long expectedVersion);
    boolean activeUnavailabilityExists(String tenantId, String actorId, LocalDate day);
    List<Unavailability> unavailability(String tenantId, String actorOrNull, Set<String> facilityScope, LocalDate from, LocalDate to);
}
