package com.opeshealth.outpatient_clinical.api.flow;

import static com.opeshealth.outpatient_clinical.api.flow.FlowGate.*;

import com.opeshealth.outpatient_clinical.application.flow.*;
import com.opeshealth.outpatient_clinical.domain.flow.FlowSetting.Key;
import com.opeshealth.outpatient_clinical.domain.flow.FlowSetting.Scope;
import com.opeshealth.outpatient_clinical.domain.flow.Referral;
import com.opeshealth.outpatient_clinical.domain.flow.SchedulingCatalogue.ExternalPhysician;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Module 7 Referral & Care Coordination (D1310-D1314). Flag api.outpatient_clinical (default OFF => 404); role check before the body. */
@RestController
@RequestMapping("/api/v1/outpatient-clinical/referrals")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ReferralsController {
    public record CreateBody(String patientId, String externalPhysicianId, String destinationFacilityName, String careLevel, String reasonText, Boolean transportRequired, String transportDetails) {}
    public record TransitionBody(String action, String note) {}
    public record CounterBody(String summary) {}
    public record SettingBody(String value, String decisionReference) {}

    private final ReferralService service;
    private final FlowSettingsService settings;
    private final TenantFeatureFlags flags;

    public ReferralsController(ReferralService service, FlowSettingsService settings, TenantFeatureFlags flags) { this.service = service; this.settings = settings; this.flags = flags; }

    @GetMapping("/settings") public List<FlowSettingsService.Item> settings() { return settings.list(gate(flags), Scope.REFERRAL, java.util.Set.of("admin", "clinician")); }

    @PutMapping("/settings/{key}")
    public FlowSettingsService.Item putSetting(@PathVariable String key, @RequestBody(required = false) SettingBody b, @RequestHeader("If-Match") long ifMatch) {
        return settings.put(gate(flags), Scope.REFERRAL, parse(key, Key::fromDb, "setting key"), b == null ? null : b.value(), b == null ? null : b.decisionReference(), ifMatch);
    }

    @GetMapping("/physicians")
    public ReferralRepository.Page<ExternalPhysician> physicians(@RequestParam(required = false) String q, @RequestParam(defaultValue = "false") boolean activeOnly, @RequestParam(required = false) String cursor,
                                                                 @RequestParam(defaultValue = "50") int limit) { return service.physicians(gate(flags), q, activeOnly, cursor, limit); }

    @GetMapping("/physicians/{id}") public ExternalPhysician physician(@PathVariable String id) { return service.getPhysician(gate(flags), id); }

    @PostMapping("/physicians") @ResponseStatus(HttpStatus.CREATED)
    public ExternalPhysician createPhysician(@RequestBody(required = false) ReferralService.PhysicianInput b, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return service.createPhysician(gate(flags), b, key);
    }

    @PutMapping("/physicians/{id}")
    public ExternalPhysician updatePhysician(@PathVariable String id, @RequestBody(required = false) ReferralService.PhysicianInput b, @RequestHeader("If-Match") long ifMatch) {
        return service.updatePhysician(gate(flags), id, b, ifMatch);
    }

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public Referral create(@RequestBody(required = false) CreateBody b, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        TenantContext ctx = gate(flags); service.authorizeClinical(ctx);
        return service.create(ctx, b == null ? null : new ReferralService.CreateInput(b.patientId(), b.externalPhysicianId(), b.destinationFacilityName(), parse(b.careLevel(), Referral.CareLevel::fromDb, "careLevel"),
                b.reasonText(), b.transportRequired(), b.transportDetails()), key);
    }

    @GetMapping
    public ReferralRepository.Page<Referral> list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        return service.list(gate(flags), new ReferralRepository.Filter(patientId, parse(status, Referral.Status::fromDb, "status")), cursor, limit);
    }

    @GetMapping("/worklist") public List<ReferralService.OpenRow> worklist(@RequestParam(defaultValue = "100") int limit) { return service.worklist(gate(flags), limit); }

    @GetMapping("/{id}") public Referral get(@PathVariable String id) { return service.get(gate(flags), id); }

    @PostMapping("/{id}/transitions")
    public Referral transition(@PathVariable String id, @RequestBody(required = false) TransitionBody b, @RequestHeader("If-Match") long ifMatch) {
        TenantContext ctx = gate(flags); service.authorizeClinical(ctx);
        return service.transition(ctx, id, b == null ? null : parse(b.action(), Referral.Action::fromDb, "action"), b == null ? null : b.note(), ifMatch);
    }

    @PostMapping("/{id}/counter-referral")
    public Referral counter(@PathVariable String id, @RequestBody(required = false) CounterBody b, @RequestHeader("If-Match") long ifMatch) {
        TenantContext ctx = gate(flags); service.authorizeClinical(ctx);
        return service.counterReferral(ctx, id, b == null ? null : b.summary(), ifMatch);
    }
}
