package com.opeshealth.workforce.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.workforce.api.WorkforceDtos.*;
import com.opeshealth.workforce.application.StaffService;
import com.opeshealth.workforce.domain.Staff.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Personnel data: admin-only (placeholder); platform staff are excluded. */
@RestController
@RequestMapping("/api/v1/workforce/staff-employees")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class StaffEmployeesController extends WorkforceApi {
    private final StaffService service;

    public StaffEmployeesController(StaffService service, TenantFeatureFlags flags) {
        super(flags);
        this.service = service;
    }

    private static StaffService.EmployeeInput input(EmployeeRequest in) {
        return new StaffService.EmployeeInput(in.facilityId(), in.fullName(), parse(in.role(), Role::fromDb, "role"), parse(in.systemAppRole(), SystemRole::fromDb, "systemAppRole"), parse(in.department(), Department::fromDb, "department"),
                parse(in.contractType(), Contract::fromDb, "contractType"), in.onmcLicenseNumber(), date(in.licenseExpiryDate(), "licenseExpiryDate"), date(in.hireDate(), "hireDate"), in.phone(), in.email(),
                parse(in.status(), Lifecycle::fromDb, "status"), in.emergencyContact(), in.lastAppraisalScore(), in.annualLeaveDaysRemaining() == null ? 0 : in.annualLeaveDaysRemaining(), in.assignedWard(), in.cnpsMatricule(), in.staffRoleCode());
    }

    @GetMapping
    public EmployeePage list(@RequestParam(required = false) String status, @RequestParam(required = false) String department, @RequestParam(required = false) String q, @RequestParam(required = false) String cursor,
                             @RequestParam(defaultValue = "50") int limit) {
        var page = service.list(gate(), parse(status, Lifecycle::fromDb, "status"), parse(department, Department::fromDb, "department"), q, cursor, bounded(limit));
        return new EmployeePage(page.items().stream().map(WorkforceDtos::view).toList(), page.nextCursor());
    }

    @GetMapping("/{id}")
    public EmployeeView get(@PathVariable String id) { return WorkforceDtos.view(service.get(gate(), id)); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EmployeeView onboard(@RequestBody(required = false) String raw, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate(StaffService.ROLES);
        requireKey(key);
        EmployeeRequest in = read(raw, EmployeeRequest.class);
        return WorkforceDtos.view(service.onboard(ctx, input(in), key));
    }

    @PutMapping("/{id}")
    public EmployeeView update(@PathVariable String id, @RequestBody(required = false) String raw) {
        var ctx = gate(StaffService.ROLES);
        return WorkforceDtos.view(service.update(ctx, id, input(read(raw, EmployeeRequest.class))));
    }

    /** Replaces the TypeScript hard delete: the record is kept and marked offboarded. */
    @PostMapping("/{id}/offboard")
    public EmployeeView offboard(@PathVariable String id) { return WorkforceDtos.view(service.offboard(gate(), id)); }
}
