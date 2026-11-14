package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.domain.Operations.*;
import java.util.List;

/** Wire format of the hospital_operations API (OpenAPI schemas in openapi/opes-v1.json). */
public final class OperationsDtos {
    private OperationsDtos() {}

    public record ResourceRequest(String facilityId, String name, String category, String description, String status, String location) {}
    public record ResourceUpdate(String description, String status, String location) {}
    public record ResourceView(String id, String facilityId, String name, String category, String description, String status, String location, long version) {}
    public record ResourcePage(List<ResourceView> items, String nextCursor) {}

    public record BookingRequest(String resourceId, String purpose, String patientId, String startTime, String endTime) {}
    public record CancelRequest(String reason) {}
    public record BookingView(String id, String facilityId, String resourceId, String purpose, String patientId, String startTime, String endTime, String bookedBy, String status, String cancelReason, long version) {}
    public record BookingPage(List<BookingView> items, String nextCursor) {}

    public static ResourceView view(Resource r) { return new ResourceView(r.id(), r.facilityId(), r.name(), r.category().db(), r.description(), r.status().db(), r.location(), r.version()); }

    public static BookingView view(Booking b) {
        return new BookingView(b.id(), b.facilityId(), b.resourceId(), b.purpose(), b.patientId(), b.startTime().toString(), b.endTime().toString(), b.bookedByActor(), b.status().db(), b.cancelReason(), b.version());
    }
}
