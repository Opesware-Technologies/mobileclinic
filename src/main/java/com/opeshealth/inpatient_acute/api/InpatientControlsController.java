package com.opeshealth.inpatient_acute.api;

import static com.opeshealth.inpatient_acute.api.W3Body.*;

import com.opeshealth.inpatient_acute.api.InpatientDtos.AdmissionView;
import com.opeshealth.inpatient_acute.application.InpatientControlsService;
import com.opeshealth.inpatient_acute.application.W3InpatientRepository.*;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

/**
 * Inpatient bed controls (D1062-D1068; flag api.inpatient_acute, gate inpatient_bed_controls default OFF => 403 FEATURE_NOT_ENABLED): signed census, atomic transfers, reservations that expire,
 * structured signed discharge. Role first, then the gate, then the body (raw text); Idempotency-Key on creates, If-Match on changes of an existing record.
 */
@RestController
@RequestMapping("/api/v1/inpatient-acute")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class InpatientControlsController extends InpatientApi {
    public record WardCountView(String wardId, String name, int capacity, int beds, int occupied) {}
    public record CensusView(String facilityId, boolean signed, boolean current, String reference, String signedBy, String signedAt, List<WardCountView> wards, List<String> problems) {}
    public record TransferView(String id, String fromWardId, String fromBedId, String toWardId, String toBedId, String reason, String transferredBy, String transferredAt) {}
    public record TransferList(List<TransferView> items) {}
    public record ReservationView(String id, String facilityId, String bedId, String patientId, String reason, String reservedBy, String reservedAt, String expiresAt, String status, String closedAt, long version) {}
    public record ReservationList(List<ReservationView> items) {}
    public record ExpiredView(int expired) {}
    public record DischargeSummaryView(String admissionId, String diagnosis, String course, String medicationReconciliation, String procedures, String condition, String followUp, String referrals, String alerts, String signedBy, String signedAt) {}

    private final InpatientControlsService service;

    public InpatientControlsController(InpatientControlsService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    private static String s(java.time.Instant i) { return i == null ? null : i.toString(); }

    public record PolicyView(String facilityId, int maxActivePerPatient) {}

    @GetMapping("/admission-policy")
    public PolicyView policy(@RequestParam String facilityId) { return new PolicyView(facilityId, service.admissionPolicy(gate(), facilityId)); }

    @PutMapping("/admission-policy")
    public PolicyView putPolicy(@RequestParam String facilityId, @RequestBody(required = false) String raw) {
        var ctx = gate();
        service.requireWriter(ctx, java.util.Set.of("admin"));
        return new PolicyView(facilityId, service.setAdmissionPolicy(ctx, facilityId, integer(body(raw), "maxActivePerPatient")));
    }

    @GetMapping("/census")
    public CensusView census(@RequestParam String facilityId) { return view(service.census(gate(), facilityId)); }

    @PostMapping("/census-signoffs")
    @ResponseStatus(HttpStatus.CREATED)
    public CensusView sign(@RequestBody(required = false) String raw, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireWriter(ctx, InpatientControlsService.CENSUS_ROLES);
        JsonNode b = body(raw);
        return view(service.signCensus(ctx, text(b, "facilityId"), text(b, "reference"), key));
    }

    @PostMapping("/admissions/{id}/transfer")
    public AdmissionView transfer(@PathVariable String id, @RequestBody(required = false) String raw, @RequestHeader(value = "If-Match", required = false) String ifMatch,
                                  @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireWriter(ctx, InpatientControlsService.BED_ROLES);
        JsonNode b = body(raw);
        return InpatientDtos.view(service.transfer(ctx, id, text(b, "toBedId"), text(b, "reason"), W3Body.ifMatch(ifMatch), key));
    }

    @GetMapping("/admissions/{id}/transfers")
    public TransferList transfers(@PathVariable String id) {
        return new TransferList(service.transfers(gate(), id).stream().map(t -> new TransferView(t.id(), t.fromWardId(), t.fromBedId(), t.toWardId(), t.toBedId(), t.reason(), t.by(), s(t.at()))).toList());
    }

    @PostMapping("/admissions/{id}/structured-discharge")
    public AdmissionView discharge(@PathVariable String id, @RequestBody(required = false) String raw, @RequestHeader(value = "If-Match", required = false) String ifMatch,
                                   @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireWriter(ctx, InpatientControlsService.ADMIT_ROLES);
        JsonNode b = body(raw);
        return InpatientDtos.view(service.discharge(ctx, id, new InpatientControlsService.DischargeInput(text(b, "diagnosis"), text(b, "course"), text(b, "medicationReconciliation"), text(b, "procedures"),
                text(b, "condition"), text(b, "followUp"), text(b, "referrals"), text(b, "alerts"), bool(b, "signed")), W3Body.ifMatch(ifMatch), key));
    }

    @GetMapping("/admissions/{id}/discharge-summary")
    public DischargeSummaryView dischargeSummary(@PathVariable String id) {
        var d = service.dischargeSummary(gate(), id);
        return new DischargeSummaryView(d.admissionId(), d.diagnosis(), d.course(), d.medicationReconciliation(), d.procedures(), d.condition(), d.followUp(), d.referrals(), d.alerts(), d.signedBy(), s(d.signedAt()));
    }

    @GetMapping("/bed-reservations")
    public ReservationList reservations(@RequestParam(defaultValue = "true") boolean activeOnly) { return new ReservationList(service.reservations(gate(), activeOnly).stream().map(InpatientControlsController::view).toList()); }

    @PostMapping("/bed-reservations")
    @ResponseStatus(HttpStatus.CREATED)
    public ReservationView reserve(@RequestBody(required = false) String raw, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        service.requireWriter(ctx, InpatientControlsService.BED_ROLES);
        JsonNode b = body(raw);
        return view(service.reserve(ctx, text(b, "bedId"), text(b, "patientId"), instant(b, "expiresAt"), text(b, "reason"), key));
    }

    @PostMapping("/bed-reservations/{id}/cancel")
    public ReservationView cancel(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        var ctx = gate();
        service.requireWriter(ctx, InpatientControlsService.BED_ROLES);
        return view(service.cancelReservation(ctx, id, W3Body.ifMatch(ifMatch)));
    }

    /** Expires every lapsed reservation (each audited); also done lazily whenever a bed is touched. */
    @PostMapping("/bed-reservations/expire")
    public ExpiredView expire() { return new ExpiredView(service.expireLapsed(gate())); }

    private static CensusView view(InpatientControlsService.CensusStatus c) {
        return new CensusView(c.facilityId(), c.signed(), c.current(), c.reference(), c.signedBy(), s(c.signedAt()), c.wards().stream().map(w -> new WardCountView(w.wardId(), w.name(), w.capacity(), w.beds(), w.occupied())).toList(), c.problems());
    }

    private static ReservationView view(Reservation r) {
        return new ReservationView(r.id(), r.facilityId(), r.bedId(), r.patientId(), r.reason(), r.reservedBy(), s(r.reservedAt()), s(r.expiresAt()), r.status(), s(r.closedAt()), r.version());
    }
}
