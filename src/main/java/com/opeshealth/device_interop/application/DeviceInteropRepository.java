package com.opeshealth.device_interop.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the service's tenant-scoped transaction (RLS binds the tenant; tenant_id is also always in the predicate). */
public interface DeviceInteropRepository {
    record Page<T>(List<T> items, String nextCursor) {}

    // lab interface
    record LabMessage(String id, String standard, String controlId, String sender, int orderCount, int preliminaryCount, int parkedCount, String receivedBy, Instant receivedAt, String partnerBindingId, long partnerId) {}
    record OrderResult(String id, String messageId, String facilityId, String accession, String accessionSource, String patientRefsJson, String resultsJson, String state, String parkReason,
                       String labOrderId, String resolvedBy, Instant resolvedAt, String rejectReason, Instant receivedAt, long version, String releasedBy, Instant releasedAt) {}

    /** Idempotency per message id: the message this partner already sent with this control id (MSH-10 / ASTM H.3), with its stored SHA-256. */
    Optional<java.util.Map.Entry<LabMessage, String>> findMessageByControlId(String tenantId, long partnerId, String controlId);
    Optional<LabMessage> findMessage(String tenantId, String id);
    void insertMessage(String tenantId, LabMessage m, String sha256);
    void insertOrderResult(String tenantId, OrderResult r);
    Optional<OrderResult> findOrderResult(String tenantId, String id, boolean forUpdate);
    List<OrderResult> orderResultsOfMessage(String tenantId, String messageId);
    /** Persists state/park reason/order/resolution/release and bumps the version; false = version mismatch. */
    boolean saveOrderResult(String tenantId, OrderResult before, OrderResult after);
    Page<OrderResult> orderResults(String tenantId, String state, Set<String> facilityScope, String cursor, int limit);
    Page<LabMessage> messages(String tenantId, String cursor, int limit);

    // imaging
    record ImagingRef(String id, String facilityId, String patientId, String radiologyStudyId, String studyInstanceUid, String accessionNumber, String modalities, Instant startedAt,
                      String description, Integer numberOfSeries, Integer numberOfInstances, String dicomWebBaseUrl, String status, String recordedBy, Instant recordedAt, String updatedBy,
                      Instant updatedAt, long version) {}

    void insertImaging(String tenantId, ImagingRef r);
    Optional<ImagingRef> findImaging(String tenantId, String id, boolean forUpdate);
    Optional<ImagingRef> findImagingByUid(String tenantId, String uid);
    boolean saveImaging(String tenantId, ImagingRef before, ImagingRef after);
    Page<ImagingRef> imaging(String tenantId, String patientId, String status, Set<String> facilityScope, String cursor, int limit);
    /** The patient of a radiology study of this tenant (diagnostics schema), for linking a reference to an order. */
    Optional<String> radiologyStudyPatient(String tenantId, String radiologyStudyId);

    // remote monitoring
    record Device(String id, String facilityId, String patientId, String deviceIdentifier, String deviceType, String manufacturer, String model, String status, String registeredBy,
                  Instant registeredAt, String updatedBy, Instant updatedAt, long version) {}
    record StoredObservation(String id, String patientId, String deviceId, String sourceSystem, String sourceValue, String status, String loinc, BigDecimal value, BigDecimal value2,
                             String unit, Instant effectiveAt, Instant receivedAt) {}

    void insertDevice(String tenantId, Device d);
    Optional<Device> findDevice(String tenantId, String id, boolean forUpdate);
    Optional<Device> findDeviceByIdentifier(String tenantId, String identifier);
    boolean saveDevice(String tenantId, Device before, Device after);
    Page<Device> devices(String tenantId, String patientId, Set<String> facilityScope, String cursor, int limit);
    /** Inserts unless (device, source identifier) already exists; true = inserted, false = duplicate. */
    boolean insertObservation(String tenantId, StoredObservation o, String receivedBy, String partnerBindingId);
    /** Bounded storage: deletes this patient's oldest observations beyond {@code keep}; returns how many. */
    int pruneObservations(String tenantId, String patientId, int keep);
    Page<StoredObservation> observations(String tenantId, String patientId, String loinc, Instant from, Instant to, String cursor, int limit);

    // partner bindings (authentication of devices / middleware against module 86 interop partners)
    record Binding(String id, long partnerId, String channel, String actorId, String facilityId, boolean active, String createdBy, Instant createdAt, String updatedBy, Instant updatedAt, long version) {}

    void insertBinding(String tenantId, Binding b);
    Optional<Binding> findBinding(String tenantId, String id, boolean forUpdate);
    Optional<Binding> findActiveBinding(String tenantId, String channel, String actorId);
    List<Binding> activeBindings(String tenantId, String channel);
    boolean saveBinding(String tenantId, Binding before, Binding after);
    Page<Binding> bindings(String tenantId, String channel, String cursor, int limit);
}
