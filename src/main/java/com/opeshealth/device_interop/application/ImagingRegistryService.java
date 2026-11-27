package com.opeshealth.device_interop.application;

import com.opeshealth.device_interop.application.DeviceInteropException.Kind;
import com.opeshealth.device_interop.application.DeviceInteropRepository.ImagingRef;
import com.opeshealth.device_interop.application.DeviceInteropRepository.Page;
import com.opeshealth.device_interop.domain.DicomWeb;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.node.ObjectNode;

/**
 * Imaging study REFERENCE registry (DICOM PS3.18 DICOMweb QIDO-RS / WADO-RS addressing) with FHIR R4 ImagingStudy export. Pixel data is never stored or proxied:
 * a reference is the Study Instance UID plus the https DICOMweb service root where an authorised viewer retrieves it. The service root's host must be one of the
 * tenant's allowed DICOMweb hosts (partners bound to the {@code dicomweb} channel, {@link PartnerBindingService}); with none configured nothing is accepted.
 * The platform makes NO outbound call to any DICOMweb host. Audit uses the existing catalogue actions CREATE_LAB_ORDER / UPDATE_LAB_ORDER (imaging orders are lab
 * orders in that catalogue); messages carry record ids only, never UIDs, URLs or patient data.
 */
public class ImagingRegistryService {
    public static final Set<String> WRITE_ROLES = Set.of("admin", "clinician");
    /** feat/rbac-tightening: imaging study references are imaging results; no admin (an admin reads one patient's studies only through break-glass). */
    public static final Set<String> READ_ROLES = Set.of("clinician", "radiographer", "saas_admin");
    private com.opeshealth.platform.application.access.ClinicalAccessPolicy access = com.opeshealth.platform.application.access.ClinicalAccessPolicy.ROUTINE_ONLY;
    public ImagingRegistryService withClinicalAccess(com.opeshealth.platform.application.access.ClinicalAccessPolicy p) { this.access = java.util.Objects.requireNonNull(p, "access"); return this; }
    public static final Set<String> STATUSES = Set.of("registered", "available", "cancelled", "entered-in-error");

    public record Input(String patientId, String radiologyStudyId, String studyInstanceUid, String accessionNumber, List<String> modalities, Instant startedAt, String description,
                        Integer numberOfSeries, Integer numberOfInstances, String dicomWebBaseUrl, String status) {}

    private final TenantScopedTransactions tx;
    private final DeviceInteropRepository repo;
    private final Ports.PatientDirectory patients;
    private final Ports.Events events;
    private final IdempotencyKeys idem;
    private final Clock clock;
    private final PartnerBindingService bindings;
    private AuditRecorder audit = AuditRecorder.NONE;

    public ImagingRegistryService(TenantScopedTransactions tx, DeviceInteropRepository repo, Ports.PatientDirectory patients, Ports.Events events, IdempotencyKeys idem, Clock clock, PartnerBindingService bindings) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idem = idem; this.clock = clock; this.bindings = java.util.Objects.requireNonNull(bindings);
    }

    private void requireAllowedHost(TenantContext ctx, String base) {
        String host = PartnerBindingService.httpsHost(base);
        if (host == null || !bindings.allowedDicomWebHosts(ctx.tenantId()).contains(host))
            throw new DeviceInteropException(Kind.INVALID, "dicomWebBaseUrl host is not an allowed DICOMweb host for this tenant (bind an interop partner to the dicomweb channel)");
    }

    public ImagingRegistryService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a); return this; }

    private static void validate(Input in) {
        if (!DicomWeb.isUid(in.studyInstanceUid())) throw new DeviceInteropException(Kind.INVALID, "studyInstanceUid must be a DICOM UID (PS3.5 section 9.1: digits and dots, at most 64 characters, no leading zeros)");
        if (in.modalities() == null || in.modalities().isEmpty() || in.modalities().size() > 8 || !in.modalities().stream().allMatch(DicomWeb::isModality))
            throw new DeviceInteropException(Kind.INVALID, "modalities must be 1 to 8 DICOM code strings (PS3.5 VR CS, for example CT, MR, US)");
        if (in.status() != null && !STATUSES.contains(in.status())) throw new DeviceInteropException(Kind.INVALID, "status must be registered, available, cancelled or entered-in-error");
        if (in.description() != null && in.description().length() > 500) throw new DeviceInteropException(Kind.INVALID, "description is at most 500 characters");
        if (in.accessionNumber() != null && in.accessionNumber().length() > 120) throw new DeviceInteropException(Kind.INVALID, "accessionNumber is at most 120 characters");
        if (in.numberOfSeries() != null && (in.numberOfSeries() < 0 || in.numberOfSeries() > 100000) || in.numberOfInstances() != null && (in.numberOfInstances() < 0 || in.numberOfInstances() > 10_000_000))
            throw new DeviceInteropException(Kind.INVALID, "series/instance counts out of range");
    }

    private static String base(String b) { try { return DicomWeb.normaliseBase(b); } catch (IllegalArgumentException e) { throw new DeviceInteropException(Kind.INVALID, e.getMessage()); } }

    public ImagingRef create(TenantContext ctx, Input in, String key) {
        Support.requireRole(ctx, WRITE_ROLES);
        validate(in);
        String url = base(in.dicomWebBaseUrl());
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("imaging-ref|" + in);
            String prior = Support.replay(idem, ctx, key, hash);
            if (prior != null) return load(ctx, prior, false);
            requireAllowedHost(ctx, url);
            PatientSummary pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new DeviceInteropException(Kind.NOT_FOUND, "patient not found"));
            if (!ctx.canAccessFacility(pt.facilityId())) throw new DeviceInteropException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (in.radiologyStudyId() != null) {
                String owner = repo.radiologyStudyPatient(ctx.tenantId(), in.radiologyStudyId()).orElseThrow(() -> new DeviceInteropException(Kind.INVALID, "radiologyStudyId not found"));
                if (!owner.equals(pt.id())) throw new DeviceInteropException(Kind.INVALID, "radiologyStudyId belongs to another patient");
            }
            if (repo.findImagingByUid(ctx.tenantId(), in.studyInstanceUid()).isPresent()) throw new DeviceInteropException(Kind.IDEMPOTENCY_CONFLICT, "a reference for this Study Instance UID already exists");
            Instant now = Support.now(clock);
            ImagingRef r = new ImagingRef(UUID.randomUUID().toString(), pt.facilityId(), pt.id(), in.radiologyStudyId(), in.studyInstanceUid(), in.accessionNumber(), String.join(",", in.modalities()),
                    in.startedAt(), in.description(), in.numberOfSeries(), in.numberOfInstances(), url, in.status() == null ? "registered" : in.status(), ctx.actorId(), now, ctx.actorId(), now, 1);
            repo.insertImaging(ctx.tenantId(), r);
            events.publish(ctx, r.facilityId(), r.id(), "imaging_study_ref", "device_interop.imaging_study.registered", "{\"imagingStudyRefId\":\"" + r.id() + "\",\"patientId\":\"" + r.patientId() + "\"}");
            audit.record(ctx, r.facilityId(), "CREATE_LAB_ORDER", r.id(), "Registered imaging study reference " + r.id());
            if (key != null && idem != null) idem.remember(ctx.tenantId(), key, hash, r.id());
            return r;
        });
    }

    public ImagingRef update(TenantContext ctx, String id, long version, Input in) {
        Support.requireRole(ctx, WRITE_ROLES);
        String url = in.dicomWebBaseUrl() == null ? null : base(in.dicomWebBaseUrl());
        return tx.execute(ctx, () -> {
            ImagingRef b = load(ctx, id, true);
            if (b.version() != version) throw new DeviceInteropException(Kind.VERSION_CONFLICT, "version mismatch");
            if (url != null) requireAllowedHost(ctx, url);
            if (in.studyInstanceUid() != null && !in.studyInstanceUid().equals(b.studyInstanceUid())) throw new DeviceInteropException(Kind.INVALID, "studyInstanceUid cannot change");
            List<String> mods = in.modalities() == null ? DicomWeb.splitModalities(b.modalities()) : in.modalities();
            Input merged = new Input(b.patientId(), b.radiologyStudyId(), b.studyInstanceUid(), in.accessionNumber() != null ? in.accessionNumber() : b.accessionNumber(), mods, in.startedAt() != null ? in.startedAt() : b.startedAt(),
                    in.description() != null ? in.description() : b.description(), in.numberOfSeries() != null ? in.numberOfSeries() : b.numberOfSeries(), in.numberOfInstances() != null ? in.numberOfInstances() : b.numberOfInstances(),
                    url != null ? url : b.dicomWebBaseUrl(), in.status() != null ? in.status() : b.status());
            validate(merged);
            ImagingRef a = new ImagingRef(b.id(), b.facilityId(), b.patientId(), b.radiologyStudyId(), b.studyInstanceUid(), merged.accessionNumber(), String.join(",", mods), merged.startedAt(), merged.description(),
                    merged.numberOfSeries(), merged.numberOfInstances(), merged.dicomWebBaseUrl(), merged.status(), b.recordedBy(), b.recordedAt(), ctx.actorId(), Support.now(clock), b.version());
            if (!repo.saveImaging(ctx.tenantId(), b, a)) throw new DeviceInteropException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, a.facilityId(), "UPDATE_LAB_ORDER", id, "Updated imaging study reference " + id);
            return load(ctx, id, false);
        });
    }

    public ImagingRef get(TenantContext ctx, String id) {
        var a = access.gate(ctx, READ_ROLES, () -> new DeviceInteropException(DeviceInteropException.Kind.FORBIDDEN, "role not permitted"));
        return tx.execute(ctx, () -> { ImagingRef r = load(ctx, id, false); access.check(ctx, a, r.patientId(), r.facilityId(), "imaging_study_ref", r.id()); return r; });
    }

    public Page<ImagingRef> list(TenantContext ctx, String patientId, String status, String cursor, int limit) {
        if (patientId == null || patientId.isBlank()) access.routineOnly(ctx, READ_ROLES, () -> new DeviceInteropException(DeviceInteropException.Kind.FORBIDDEN, "role not permitted"));
        else {
            var a = access.gate(ctx, READ_ROLES, () -> new DeviceInteropException(DeviceInteropException.Kind.FORBIDDEN, "role not permitted"));
            if (a != com.opeshealth.platform.application.access.ClinicalAccessPolicy.Access.ROUTINE) {
                var pt = patients.find(ctx, patientId).orElseThrow(() -> new DeviceInteropException(Kind.NOT_FOUND, "patient not found"));
                if (!ctx.canAccessFacility(pt.facilityId())) throw new DeviceInteropException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                access.check(ctx, a, patientId, pt.facilityId(), "imaging_study_ref_list", patientId);
            }
        }
        if (status != null && !STATUSES.contains(status)) throw new DeviceInteropException(Kind.INVALID, "invalid status");
        return tx.execute(ctx, () -> repo.imaging(ctx.tenantId(), patientId, status, ctx.allowedFacilityIds(), cursor, Support.bounded(limit)));
    }

    public ObjectNode fhir(TenantContext ctx, String id) { return Fhir.imagingStudy(get(ctx, id)); }

    private ImagingRef load(TenantContext ctx, String id, boolean forUpdate) {
        ImagingRef r = repo.findImaging(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new DeviceInteropException(Kind.NOT_FOUND, "imaging study reference not found"));
        if (!ctx.canAccessFacility(r.facilityId())) throw new DeviceInteropException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return r;
    }
}
