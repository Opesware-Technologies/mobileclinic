package com.opeshealth.device_interop.api;

import com.opeshealth.device_interop.application.DeviceInteropRepository.ImagingRef;
import com.opeshealth.device_interop.application.ImagingRegistryService;
import com.opeshealth.device_interop.domain.DicomWeb;
import com.opeshealth.platform.application.TenantFeatureFlags;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

/** Imaging study references (DICOM PS3.18 DICOMweb) and FHIR R4 ImagingStudy export. No image bytes. */
@RestController
@RequestMapping("/api/v1/device-interop/imaging/study-references")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ImagingController extends DeviceInteropApi {
    public record StudyRefView(String id, String facilityId, String patientId, String radiologyStudyId, String studyInstanceUid, String accessionNumber, List<String> modalities, String startedAt, String description,
                               Integer numberOfSeries, Integer numberOfInstances, String dicomWebBaseUrl, String status, String recordedAt, String updatedAt, long version) {}
    public record StudyRefPage(List<StudyRefView> items, String nextCursor) {}
    public record DicomWebLinks(String studyInstanceUid, String qidoSearchStudy, String qidoSearchSeries, String wadoRetrieveStudy, String wadoRetrieveMetadata) {}

    private final ImagingRegistryService service;

    public ImagingController(ImagingRegistryService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    static StudyRefView view(ImagingRef r) {
        return new StudyRefView(r.id(), r.facilityId(), r.patientId(), r.radiologyStudyId(), r.studyInstanceUid(), r.accessionNumber(), DicomWeb.splitModalities(r.modalities()), r.startedAt() == null ? null : r.startedAt().toString(),
                r.description(), r.numberOfSeries(), r.numberOfInstances(), r.dicomWebBaseUrl(), r.status(), r.recordedAt().toString(), r.updatedAt().toString(), r.version());
    }

    private static ImagingRegistryService.Input input(JsonNode b) {
        List<String> mods = null;
        JsonNode m = b.get("modalities");
        if (m != null && !m.isNull()) {
            if (!m.isArray()) throw new com.opeshealth.device_interop.application.DeviceInteropException(com.opeshealth.device_interop.application.DeviceInteropException.Kind.INVALID, "modalities must be an array");
            mods = new ArrayList<>();
            for (JsonNode x : m) { if (!x.isString()) throw new com.opeshealth.device_interop.application.DeviceInteropException(com.opeshealth.device_interop.application.DeviceInteropException.Kind.INVALID, "modalities must be strings"); mods.add(x.asString()); }
        }
        return new ImagingRegistryService.Input(str(b, "patientId"), str(b, "radiologyStudyId"), str(b, "studyInstanceUid"), str(b, "accessionNumber"), mods, instant(str(b, "startedAt"), "startedAt"), str(b, "description"),
                integer(b, "numberOfSeries"), integer(b, "numberOfInstances"), str(b, "dicomWebBaseUrl"), str(b, "status"));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public StudyRefView create(@RequestBody(required = false) String body, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = role(gate(), ImagingRegistryService.WRITE_ROLES);
        requireKey(key);
        return view(service.create(ctx, input(object(body)), key));
    }

    @PutMapping("/{id}")
    public StudyRefView update(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifMatch, @RequestBody(required = false) String body) {
        var ctx = role(gate(), ImagingRegistryService.WRITE_ROLES);
        long v = version(ifMatch);
        return view(service.update(ctx, id, v, input(object(body))));
    }

    @GetMapping
    public StudyRefPage list(@RequestParam(required = false) String patientId, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        var p = service.list(role(gate(), ImagingRegistryService.READ_ROLES), patientId, status, cursor, bounded(limit));
        return new StudyRefPage(p.items().stream().map(ImagingController::view).toList(), p.nextCursor());
    }

    @GetMapping("/{id}")
    public StudyRefView get(@PathVariable String id) { return view(service.get(role(gate(), ImagingRegistryService.READ_ROLES), id)); }

    /** FHIR R4 ImagingStudy. */
    @GetMapping("/{id}/fhir")
    public JsonNode fhir(@PathVariable String id) { return service.fhir(role(gate(), ImagingRegistryService.READ_ROLES), id); }

    /** DICOMweb (PS3.18) QIDO-RS and WADO-RS URLs for this study: the viewer fetches from the PACS directly. */
    @GetMapping("/{id}/dicomweb")
    public DicomWebLinks links(@PathVariable String id) {
        ImagingRef r = service.get(role(gate(), ImagingRegistryService.READ_ROLES), id);
        String b = r.dicomWebBaseUrl(), u = r.studyInstanceUid();
        return new DicomWebLinks(u, DicomWeb.qidoStudy(b, u), DicomWeb.qidoSeries(b, u), DicomWeb.wadoStudy(b, u), DicomWeb.wadoMetadata(b, u));
    }
}
