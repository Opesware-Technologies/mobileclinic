package com.opeshealth.hospital_operations.application;

import com.opeshealth.hospital_operations.domain.Operations.*;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the service's tenant-scoped transaction (RLS binds the tenant). Saves are optimistic (version) and bump it; false = mismatch. */
public interface OperationsRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    boolean resourceNameExists(String tenantId, String facilityId, String name);
    void insertResource(String tenantId, Resource r);
    Optional<Resource> findResource(String tenantId, String id, boolean forUpdate);
    boolean saveResource(String tenantId, Resource before, Resource after);
    Page<Resource> resources(String tenantId, Category category, ResourceStatus status, Set<String> facilityScope, String cursor, int limit);

    void insertBooking(String tenantId, Booking b);
    Optional<Booking> findBooking(String tenantId, String id, boolean forUpdate);
    boolean saveBooking(String tenantId, Booking before, Booking after);
    /** Non-cancelled bookings of the resource that share time with [start, end). */
    List<Booking> overlapping(String tenantId, String resourceId, Instant start, Instant end);
    Page<Booking> bookings(String tenantId, String resourceId, String patientId, BookingStatus status, Instant from, Instant to, Set<String> facilityScope, String cursor, int limit);
}
