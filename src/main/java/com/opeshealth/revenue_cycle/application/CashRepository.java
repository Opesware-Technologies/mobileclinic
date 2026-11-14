package com.opeshealth.revenue_cycle.application;

import com.opeshealth.revenue_cycle.domain.Cash.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port for conventions, letters of guarantee and cashier shifts; runs inside the service's tenant-scoped transaction. Saves are optimistic (version) and bump it; false = mismatch. */
public interface CashRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    /** Atomically returns the current value and increments it; initialises at {@code start}. Scope '' = tenant-wide. */
    long nextSequence(String tenantId, String scope, String name, int year, long start);

    /** Raises the counter so the next generated number is at least {@code nextValue} (never lowers it); used by the migration so new numbers cannot collide with imported ones. */
    void ensureSequenceAtLeast(String tenantId, String scope, String name, int year, long nextValue);
    boolean conventionCodeTaken(String tenantId, String code);
    boolean pecNumberTaken(String tenantId, String number);
    boolean shiftCodeTaken(String tenantId, String code);
    /** Migration only: inserts an already closed shift with its tallies (the normal path opens a shift and closes it through {@link #saveShift}). */
    void insertClosedShift(String tenantId, Shift s);
    java.util.List<Long> consumptionsOf(String tenantId, String pecId);

    void insertConvention(String tenantId, Convention c);
    Optional<Convention> findConvention(String tenantId, String id);
    Page<Convention> conventions(String tenantId, ConventionStatus status, String cursor, int limit);

    void insertLetter(String tenantId, Letter l);
    Optional<Letter> findLetter(String tenantId, String id, boolean forUpdate);
    boolean saveLetter(String tenantId, Letter before, Letter after);
    void insertConsumption(String tenantId, String pecId, String facilityId, long amountXaf, String reference, String actor, java.time.Instant at);
    Page<Letter> letters(String tenantId, String patientId, LetterStatus status, Set<String> facilityScope, String cursor, int limit);

    void insertShift(String tenantId, Shift s);
    Optional<Shift> findShift(String tenantId, String id, boolean forUpdate);
    Optional<Shift> findOpenShiftOf(String tenantId, String cashierActor, boolean forUpdate);
    boolean saveShift(String tenantId, Shift before, Shift after);
    Page<Shift> shifts(String tenantId, ShiftStatus status, Set<String> facilityScope, String cursor, int limit);
}
