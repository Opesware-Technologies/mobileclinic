package com.opeshealth.hospital_operations.api;

import com.opeshealth.hospital_operations.api.OperationsDtos.*;
import com.opeshealth.hospital_operations.application.OperationsService;
import com.opeshealth.hospital_operations.domain.Operations.BookingStatus;
import com.opeshealth.platform.application.TenantFeatureFlags;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/hospital-operations/bookings")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class BookingsController extends OperationsApi {
    private final OperationsService service;

    public BookingsController(OperationsService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    /** Ordered by start time. from/to select bookings that overlap the window. */
    @GetMapping
    public BookingPage list(@RequestParam(required = false) String resourceId, @RequestParam(required = false) String patientId, @RequestParam(required = false) String status, @RequestParam(required = false) String from,
                            @RequestParam(required = false) String to, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.bookings(gate(), resourceId, patientId, parse(status, BookingStatus::fromDb, "status"), instant(from, "from"), instant(to, "to"), cursor, bounded(limit));
        return new BookingPage(page.items().stream().map(OperationsDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public BookingView get(@PathVariable String id) { return OperationsDtos.view(service.getBooking(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BookingView book(@RequestBody BookingRequest in, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        requireKey(key);
        return OperationsDtos.view(service.book(ctx, new OperationsService.BookingInput(in.resourceId(), in.purpose(), in.patientId(), instant(in.startTime(), "startTime"), instant(in.endTime(), "endTime")), key));
    }

    @PostMapping("/{id}/cancel")
    public BookingView cancel(@PathVariable String id, @RequestBody CancelRequest in) { return OperationsDtos.view(service.cancel(gate(), id, in.reason())); }
}
