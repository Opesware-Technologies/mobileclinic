package com.opeshealth.device_interop.application;

import com.opeshealth.device_interop.application.DeviceInteropException.Kind;
import com.opeshealth.device_interop.application.DeviceInteropRepository.Device;
import com.opeshealth.device_interop.application.DeviceInteropRepository.Page;
import com.opeshealth.device_interop.application.DeviceInteropRepository.StoredObservation;
import com.opeshealth.device_interop.domain.InterfaceParseException;
import com.opeshealth.device_interop.domain.VitalObservation;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * Remote patient monitoring: a device registry and a FHIR R4 vital-signs Observation ingest (single Observation or Bundle of type batch/collection).
 * The caller must be an authenticated partner (an active {@code vitals} binding to an active HL7-FHIR-R4 interop partner of module 86, {@link PartnerBindingService});
 * every observation must name a REGISTERED, ACTIVE device assigned to the same patient in the binding's facility; Observation.identifier makes ingest idempotent
 * per device (a resend is reported as {@code duplicate}). Units are validated against the UCUM codes of {@code VitalSigns} only; nothing is converted or interpreted. Storage is bounded:
 * at most {@link #MAX_ENTRIES} observations per request and {@code maxPerPatient} stored per patient (the oldest are removed on insert, reported as {@code pruned}).
 */
public class RemoteMonitoringService {
    public static final int MAX_ENTRIES = 100;
    public static final int MAX_BODY_CHARS = 1_000_000;
    public static final Set<String> DEVICE_WRITE_ROLES = Set.of("admin", "clinician");
    public static final Set<String> INGEST_ROLES = Set.of("admin", "clinician", "fhir_partner");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "fhir_partner");
    public static final Set<String> DEVICE_TYPES = Set.of("blood_pressure_monitor", "pulse_oximeter", "thermometer", "scale", "heart_rate_monitor", "respiratory_monitor", "multi_parameter");

    public record DeviceInput(String patientId, String deviceIdentifier, String deviceType, String manufacturer, String model, String status) {}
    public record Entry(int index, String status, String id, String issue) {}
    public record IngestResult(List<Entry> entries, int created, int duplicates, int rejected, int pruned) {}

    private final TenantScopedTransactions tx;
    private final DeviceInteropRepository repo;
    private final Ports.PatientDirectory patients;
    private final Ports.Events events;
    private final IdempotencyKeys idem;
    private final Clock clock;
    private final int maxPerPatient;
    private final PartnerBindingService bindings;
    private AuditRecorder audit = AuditRecorder.NONE;

    public RemoteMonitoringService(TenantScopedTransactions tx, DeviceInteropRepository repo, Ports.PatientDirectory patients, Ports.Events events, IdempotencyKeys idem, Clock clock, int maxPerPatient,
                                   PartnerBindingService bindings) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idem = idem; this.clock = clock; this.maxPerPatient = Math.max(1, maxPerPatient);
        this.bindings = java.util.Objects.requireNonNull(bindings);
    }

    /** A partner-only caller (fhir_partner without a staff role) reads only within its authenticated binding's facility; staff use their own facility scope. */
    private Set<String> readScope(TenantContext ctx) {
        if (ctx.roles().stream().anyMatch(DEVICE_WRITE_ROLES::contains)) return ctx.allowedFacilityIds();
        return Set.of(bindings.authenticate(ctx, PartnerBindingService.VITALS).binding().facilityId());
    }

    public RemoteMonitoringService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a); return this; }

    private PatientSummary patient(TenantContext ctx, String id) {
        PatientSummary p = patients.find(ctx, id).orElseThrow(() -> new DeviceInteropException(Kind.NOT_FOUND, "patient not found"));
        if (!ctx.canAccessFacility(p.facilityId())) throw new DeviceInteropException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return p;
    }

    // ---- device registry ----
    public Device registerDevice(TenantContext ctx, DeviceInput in, String key) {
        Support.requireRole(ctx, DEVICE_WRITE_ROLES);
        if (in.deviceIdentifier() == null || in.deviceIdentifier().isBlank() || in.deviceIdentifier().length() > 120) throw new DeviceInteropException(Kind.INVALID, "deviceIdentifier is required (at most 120 characters)");
        if (in.deviceType() == null || !DEVICE_TYPES.contains(in.deviceType())) throw new DeviceInteropException(Kind.INVALID, "invalid deviceType");
        if (len(in.manufacturer()) > 120 || len(in.model()) > 120) throw new DeviceInteropException(Kind.INVALID, "manufacturer and model are at most 120 characters");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("rpm-device|" + in);
            String prior = Support.replay(idem, ctx, key, hash);
            if (prior != null) return loadDevice(ctx, prior, false);
            PatientSummary pt = patient(ctx, in.patientId());
            if (repo.findDeviceByIdentifier(ctx.tenantId(), in.deviceIdentifier().trim()).isPresent()) throw new DeviceInteropException(Kind.IDEMPOTENCY_CONFLICT, "a device with this identifier is already registered");
            Instant now = Support.now(clock);
            Device d = new Device(UUID.randomUUID().toString(), pt.facilityId(), pt.id(), in.deviceIdentifier().trim(), in.deviceType(), in.manufacturer(), in.model(), "active", ctx.actorId(), now, ctx.actorId(), now, 1);
            repo.insertDevice(ctx.tenantId(), d);
            audit.record(ctx, d.facilityId(), "UPDATE_PATIENT", d.id(), "Registered monitoring device " + d.id());
            events.publish(ctx, d.facilityId(), d.id(), "rpm_device", "device_interop.rpm_device.registered", "{\"deviceId\":\"" + d.id() + "\",\"patientId\":\"" + d.patientId() + "\"}");
            if (key != null && idem != null) idem.remember(ctx.tenantId(), key, hash, d.id());
            return d;
        });
    }

    public Device updateDevice(TenantContext ctx, String id, long version, String status, String manufacturer, String model) {
        Support.requireRole(ctx, DEVICE_WRITE_ROLES);
        if (status != null && !Set.of("active", "retired").contains(status)) throw new DeviceInteropException(Kind.INVALID, "status must be active or retired");
        if (len(manufacturer) > 120 || len(model) > 120) throw new DeviceInteropException(Kind.INVALID, "manufacturer and model are at most 120 characters");
        return tx.execute(ctx, () -> {
            Device b = loadDevice(ctx, id, true);
            if (b.version() != version) throw new DeviceInteropException(Kind.VERSION_CONFLICT, "version mismatch");
            Device a = new Device(b.id(), b.facilityId(), b.patientId(), b.deviceIdentifier(), b.deviceType(), manufacturer != null ? manufacturer : b.manufacturer(), model != null ? model : b.model(),
                    status != null ? status : b.status(), b.registeredBy(), b.registeredAt(), ctx.actorId(), Support.now(clock), b.version());
            if (!repo.saveDevice(ctx.tenantId(), b, a)) throw new DeviceInteropException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, a.facilityId(), "UPDATE_PATIENT", id, "Updated monitoring device " + id);
            return loadDevice(ctx, id, false);
        });
    }

    public Device getDevice(TenantContext ctx, String id) {
        Support.requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            Device d = loadDevice(ctx, id, false);
            if (!readScope(ctx).stream().anyMatch(f -> f.equals(TenantContext.ALL_FACILITIES) || f.equals(d.facilityId()))) throw new DeviceInteropException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return d;
        });
    }

    public Page<Device> devices(TenantContext ctx, String patientId, String cursor, int limit) {
        Support.requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.devices(ctx.tenantId(), patientId, readScope(ctx), cursor, Support.bounded(limit)));
    }

    private Device loadDevice(TenantContext ctx, String id, boolean forUpdate) {
        Device d = repo.findDevice(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new DeviceInteropException(Kind.NOT_FOUND, "device not found"));
        if (!ctx.canAccessFacility(d.facilityId())) throw new DeviceInteropException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return d;
    }

    // ---- observation ingest ----
    public IngestResult ingest(TenantContext ctx, JsonNode body, String key) {
        Support.requireRole(ctx, INGEST_ROLES);
        List<JsonNode> items = new ArrayList<>();
        String rt = body != null && body.isObject() && body.get("resourceType") != null ? body.get("resourceType").asString() : null;
        if ("Observation".equals(rt)) items.add(body);
        else if ("Bundle".equals(rt)) {
            String t = body.get("type") == null ? null : body.get("type").asString();
            if (!"batch".equals(t) && !"collection".equals(t)) throw new DeviceInteropException(Kind.INVALID, "Bundle.type must be batch or collection");
            JsonNode es = body.get("entry");
            if (es == null || !es.isArray() || es.isEmpty()) throw new DeviceInteropException(Kind.INVALID, "Bundle.entry is required");
            if (es.size() > MAX_ENTRIES) throw new DeviceInteropException(Kind.INVALID, "at most " + MAX_ENTRIES + " entries per request");
            for (JsonNode e : es) items.add(e.get("resource"));
        } else throw new DeviceInteropException(Kind.INVALID, "body must be a FHIR R4 Observation or Bundle");
        boolean single = "Observation".equals(rt);
        return tx.execute(ctx, () -> {
            PartnerBindingService.Caller caller = bindings.authenticate(ctx, PartnerBindingService.VITALS);
            String bindingFacility = caller.binding().facilityId();
            String hash = IdempotencyKeys.sha256("rpm-ingest|" + caller.binding().id() + "|" + body);
            String prior = Support.replay(idem, ctx, key, hash);
            if (prior != null) return new IngestResult(List.of(), 0, items.size(), 0, 0);   // the original run already stored them; a replay creates nothing
            List<Entry> out = new ArrayList<>();
            Set<String> touched = new LinkedHashSet<>();
            int created = 0, dup = 0, rej = 0;
            Instant now = Support.now(clock);
            for (int i = 0; i < items.size(); i++) {
                VitalObservation v;
                try { v = Fhir.readObservation(items.get(i)); }
                catch (InterfaceParseException e) {
                    if (single) throw new DeviceInteropException(Kind.INVALID, e.getMessage());
                    out.add(new Entry(i, "rejected", null, e.getMessage())); rej++; continue;
                }
                Device d = repo.findDevice(ctx.tenantId(), v.deviceId(), false).orElse(null);
                String issue = d == null ? "device is not registered" : !"active".equals(d.status()) ? "device is retired" : !d.patientId().equals(v.patientId()) ? "device is assigned to another patient"
                        : !ctx.canAccessFacility(d.facilityId()) || !bindingFacility.equals(d.facilityId()) ? "facility not allowed" : null;
                if (issue != null) {
                    if (single) throw new DeviceInteropException(d == null ? Kind.NOT_FOUND : Kind.INVALID, issue);
                    out.add(new Entry(i, "rejected", null, issue)); rej++; continue;
                }
                StoredObservation s = new StoredObservation(UUID.randomUUID().toString(), v.patientId(), v.deviceId(), v.sourceSystem(), v.sourceValue(), v.status(), v.loinc(), v.value(), v.value2(), v.unit(), v.effectiveAt(), now);
                if (repo.insertObservation(ctx.tenantId(), s, ctx.actorId(), caller.binding().id())) { created++; touched.add(v.patientId()); out.add(new Entry(i, "created", s.id(), null)); }
                else { dup++; out.add(new Entry(i, "duplicate", null, null)); }
            }
            int pruned = 0;
            for (String p : touched) pruned += repo.pruneObservations(ctx.tenantId(), p, maxPerPatient);
            if (created > 0) {
                audit.record(ctx, bindingFacility, "IMPORT_DATA", null, "Ingested " + created + " monitoring observations from partner " + caller.partner().id());
                events.publish(ctx, bindingFacility, UUID.randomUUID().toString(), "rpm_observation", "device_interop.rpm_observation.ingested", "{\"created\":" + created + ",\"patients\":" + touched.size() + "}");
            }
            if (key != null && idem != null) idem.remember(ctx.tenantId(), key, hash, UUID.randomUUID().toString());
            return new IngestResult(out, created, dup, rej, pruned);
        });
    }

    /** Patient-scoped retrieval: only this patient's observations, only if the caller may access the patient's facility. */
    public Page<StoredObservation> observations(TenantContext ctx, String patientId, String loinc, Instant from, Instant to, String cursor, int limit) {
        Support.requireRole(ctx, READ_ROLES);
        if (loinc != null && !com.opeshealth.device_interop.domain.VitalSigns.isObservationCode(loinc)) throw new DeviceInteropException(Kind.INVALID, "unsupported LOINC code");
        return tx.execute(ctx, () -> {
            // scope: the patient must have a registered device in a facility the caller may access (no patient-directory read: fhir_partner has no patient_access role)
            if (repo.devices(ctx.tenantId(), patientId, readScope(ctx), null, 1).items().isEmpty()) throw new DeviceInteropException(Kind.NOT_FOUND, "no monitoring data for this patient");
            return repo.observations(ctx.tenantId(), patientId, loinc, from, to, cursor, Support.bounded(limit)); });
    }

    private static int len(String s) { return s == null ? 0 : s.length(); }
}
