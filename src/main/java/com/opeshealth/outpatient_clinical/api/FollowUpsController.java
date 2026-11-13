package com.opeshealth.outpatient_clinical.api;

import com.opeshealth.outpatient_clinical.api.OutpatientDtos.*;
import com.opeshealth.outpatient_clinical.application.FollowUpService;
import com.opeshealth.outpatient_clinical.application.OutpatientException;
import com.opeshealth.outpatient_clinical.application.OutpatientException.Kind;
import com.opeshealth.outpatient_clinical.domain.FollowUp;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.time.LocalDate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/outpatient-clinical/follow-ups")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class FollowUpsController extends OutpatientApi {
    private final FollowUpService service;

    public FollowUpsController(FollowUpService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    private static FollowUp.Status status(String s) {
        try {
            return s == null ? null : FollowUp.Status.fromDb(s);
        } catch (IllegalArgumentException e) {
            throw new OutpatientException(Kind.INVALID, "invalid status");
        }
    }

    @GetMapping
    public FollowUpPage list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var page = service.list(gate(), status(status), cursor, bounded(limit));
        return new FollowUpPage(page.items().stream().map(OutpatientDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public FollowUpView get(@PathVariable String id) { return OutpatientDtos.view(service.get(gate(), id)); }

    /** Any status can follow any other (as in the TypeScript app); every update stamps last contact. */
    @PostMapping("/{id}/status")
    public FollowUpView updateStatus(@PathVariable String id, @RequestBody StatusRequest in) {
        return OutpatientDtos.view(service.updateStatus(gate(), id, status(in.status()), in.note()));
    }

    @PostMapping("/bulk")
    public BulkResult bulk(@RequestBody BulkRequest in) {
        var ctx = gate();
        LocalDate due;
        try {
            due = in.dueDate() == null ? null : LocalDate.parse(in.dueDate());
        } catch (java.time.format.DateTimeParseException e) {
            throw new OutpatientException(Kind.INVALID, "invalid dueDate");
        }
        var created = service.bulkAssign(ctx, new FollowUpService.BulkRequest(in.patientIds(), due, in.reason(), in.assignedStaff(), in.groupName(), in.note()));
        return new BulkResult(created.stream().map(OutpatientDtos::view).toList());
    }
}
