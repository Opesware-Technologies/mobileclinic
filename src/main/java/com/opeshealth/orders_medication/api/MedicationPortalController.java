package com.opeshealth.orders_medication.api;

import com.opeshealth.orders_medication.application.MedicationPortalService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;


/** Patient portal reads (role patient only; the role is checked before anything else). Only ACTIVE prescriptions (ordered, pharmacist_verified, partially_dispensed); cancelled, rejected, fully dispensed and imported history are not listed. Flag api.orders_medication (default OFF => 404). */
@RestController
@RequestMapping("/api/v1/orders-medication/portal/patients/{patientId}")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MedicationPortalController {
    private final MedicationPortalService service;
    private final TenantFeatureFlags flags;

    public MedicationPortalController(MedicationPortalService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext portalGate() { TenantContext ctx = gate(); service.authorize(ctx); return ctx; }
    private TenantContext gate() {
        TenantContext ctx = com.opeshealth.platform.application.TenantContextHolder.require();
        if (!flags.isEnabled(ctx, StockController.FLAG)) throw new com.opeshealth.orders_medication.application.StockException(com.opeshealth.orders_medication.application.StockException.Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }
    @GetMapping("/prescriptions")
    public MedicationPortalService.Page<MedicationPortalService.Prescription> activePrescriptions(@PathVariable String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.activePrescriptions(portalGate(), patientId, cursor, limit);
    }

}
