package com.opeshealth.device_interop.api;

import com.opeshealth.device_interop.application.DeviceInteropRepository.Device;
import com.opeshealth.device_interop.application.Fhir;
import com.opeshealth.device_interop.application.RemoteMonitoringService;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

/** Remote patient monitoring: device registry, FHIR R4 vital-signs Observation ingest, patient-scoped retrieval as a FHIR searchset Bundle. */
@RestController
@RequestMapping("/api/v1/device-interop/remote-monitoring")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class RemoteMonitoringController extends DeviceInteropApi {
    public record DeviceView(String id, String facilityId, String patientId, String deviceIdentifier, String deviceType, String manufacturer, String model, String status, String registeredAt, String updatedAt, long version) {}
    public record DevicePage(List<DeviceView> items, String nextCursor) {}
    public record EntryView(int index, String status, String id, String issue) {}
    public record IngestView(List<EntryView> entries, int created, int duplicates, int rejected, int pruned) {}

    private final RemoteMonitoringService service;

    public RemoteMonitoringController(RemoteMonitoringService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    static DeviceView view(Device d) {
        return new DeviceView(d.id(), d.facilityId(), d.patientId(), d.deviceIdentifier(), d.deviceType(), d.manufacturer(), d.model(), d.status(), d.registeredAt().toString(), d.updatedAt().toString(), d.version());
    }

    @PostMapping("/devices")
    @ResponseStatus(HttpStatus.CREATED)
    public DeviceView register(@RequestBody(required = false) String body, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = role(gate(), RemoteMonitoringService.DEVICE_WRITE_ROLES);
        requireKey(key);
        JsonNode b = object(body);
        return view(service.registerDevice(ctx, new RemoteMonitoringService.DeviceInput(str(b, "patientId"), str(b, "deviceIdentifier"), str(b, "deviceType"), str(b, "manufacturer"), str(b, "model"), null), key));
    }

    @PutMapping("/devices/{id}")
    public DeviceView update(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String body) {
        var ctx = role(gate(), RemoteMonitoringService.DEVICE_WRITE_ROLES);
        long v = version(ifMatch);
        JsonNode b = object(body);
        return view(service.updateDevice(ctx, id, v, str(b, "status"), str(b, "manufacturer"), str(b, "model")));
    }

    @GetMapping("/devices")
    public DevicePage devices(@RequestParam(required = false) String patientId, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.devices(role(gate(), RemoteMonitoringService.READ_ROLES), patientId, cursor, bounded(limit));
        return new DevicePage(p.items().stream().map(RemoteMonitoringController::view).toList(), p.nextCursor());
    }

    @GetMapping("/devices/{id}")
    public DeviceView device(@PathVariable String id) { return view(service.getDevice(role(gate(), RemoteMonitoringService.READ_ROLES), id)); }

    /** Body: a FHIR R4 Observation (vital-signs profile) or a Bundle of type batch/collection (at most 100 entries). */
    @PostMapping("/observations")
    public IngestView ingest(@RequestBody(required = false) String body, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = role(gate(), RemoteMonitoringService.INGEST_ROLES);
        requireKey(key);
        if (body != null && body.length() > RemoteMonitoringService.MAX_BODY_CHARS) throw new com.opeshealth.device_interop.application.DeviceInteropException(com.opeshealth.device_interop.application.DeviceInteropException.Kind.INVALID, "request body is too large");
        var r = service.ingest(ctx, object(body), key);
        return new IngestView(r.entries().stream().map(e -> new EntryView(e.index(), e.status(), e.id(), e.issue())).toList(), r.created(), r.duplicates(), r.rejected(), r.pruned());
    }

    /** Patient-scoped retrieval: FHIR searchset Bundle of this patient's observations, newest first. */
    @GetMapping("/patients/{patientId}/observations")
    public JsonNode observations(@PathVariable String patientId, @RequestParam(required = false) String code, @RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                 @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.observations(role(gate(), RemoteMonitoringService.READ_ROLES), patientId, code, instant(from, "from"), instant(to, "to"), cursor, bounded(limit));
        return Fhir.searchset(p.items(), p.nextCursor());
    }
}
