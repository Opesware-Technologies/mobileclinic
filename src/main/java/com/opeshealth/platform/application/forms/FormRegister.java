package com.opeshealth.platform.application.forms;

import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Shared-kernel types of the generic form register (Pass 11a, D500): a typed record per blueprint form instance for modules whose
 * blueprint section lists form NAMES but no fields. Common columns are typed; the form body is a jsonb {@code answers} object checked
 * for shape only. Stages exist only where blueprint Part 13 states the workflow, copied verbatim; no clinical rule lives here.
 */
public final class FormRegister {
    private FormRegister() {}

    /**
     * What one module's register is.
     *
     * @param table            qualified table, e.g. {@code diagnostics.pathology_record}
     * @param aggregateType    outbox aggregate type
     * @param eventPrefix      outbox event type prefix, e.g. {@code diagnostics.pathology_record}
     * @param formTypes        allowed form types (the blueprint form list, as snake_case keys)
     * @param patientOptional  form types that are logs not tied to one patient (facility given instead)
     * @param stages           workflow stages in blueprint order (empty = no status machine)
     * @param signStage        stage whose entry records the verified signer and time (null = none)
     * @param withdrawable     whether a signed record can be withdrawn (consent only)
     * @param signatoryRoles   who may be named as signatories on the sign stage (empty = none)
     */
    public record Spec(String module, String table, String aggregateType, String eventPrefix, Set<String> formTypes, Set<String> patientOptional,
                       List<String> stages, String signStage, boolean withdrawable, Set<String> signatoryRoles,
                       Set<String> readRoles, Set<String> writeRoles, Set<String> signRoles) {
        public Spec {
            formTypes = Set.copyOf(formTypes);
            patientOptional = Set.copyOf(patientOptional);
            stages = List.copyOf(stages);
            signatoryRoles = Set.copyOf(signatoryRoles);
            if (signStage != null && !stages.contains(signStage)) throw new IllegalArgumentException("signStage must be one of the stages");
        }
    }

    public record Signatory(String role, String name) {}

    public record FormRecord(String id, String facilityId, String patientId, String formType, String formVersion, String stage, String answersJson, String notes,
                         List<Signatory> signatories, String signedByActor, Instant signedAt, String withdrawnByActor, Instant withdrawnAt,
                         String createdByActor, Instant createdAt, Instant updatedAt, long version) {}

    public record CreateInput(String patientId, String facilityId, String formType, String formVersion, Map<String, Object> answers, String notes) {}

    public record UpdateInput(Map<String, Object> answers, String notes) {}

    public record Page(List<FormRecord> items, String nextCursor) {}

    public record Filter(String patientId, String formType, String stage) {}

    public record Count(String formType, String stage, long count) {}

    /** Persistence + outbox port; every method runs inside the caller's tenant transaction. */
    public interface Store {
        void insert(Spec spec, String tenantId, FormRecord r);
        Optional<FormRecord> find(Spec spec, String tenantId, String id);
        /** Compare-and-set on version; false when the stored version differs. */
        boolean update(Spec spec, String tenantId, FormRecord r, long expectedVersion);
        Page page(Spec spec, String tenantId, Filter f, Set<String> facilityScope, String cursor, int limit);
        List<Count> counts(Spec spec, String tenantId, Set<String> facilityScope);
        void publish(TenantContext ctx, String facilityId, String aggregateType, String aggregateId, String eventType, String payloadJson);
    }

    /** Resolves a patient through the calling module's PatientDirectory port; returns the patient's facility (empty = not found). */
    @FunctionalInterface
    public interface Patients {
        Optional<PatientRef> find(TenantContext ctx, String patientId);
    }

    public record PatientRef(String id, String facilityId) {}

    public static final class Failure extends RuntimeException {
        public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, IDEMPOTENCY_CONFLICT, VERSION_CONFLICT, STATE_CONFLICT,
            /** Well-formed but not allowed by a business rule (422). */ UNPROCESSABLE }
        private final Kind kind;
        public Failure(Kind kind, String message) { super(message); this.kind = kind; }
        public Kind kind() { return kind; }
    }
}
