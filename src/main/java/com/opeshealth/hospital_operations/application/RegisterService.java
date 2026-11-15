package com.opeshealth.hospital_operations.application;

import com.opeshealth.hospital_operations.application.OperationsException.Kind;
import com.opeshealth.hospital_operations.application.RegisterRepository.Page;
import com.opeshealth.hospital_operations.application.RegisterRepository.SummaryRow;
import com.opeshealth.hospital_operations.domain.Registers;
import com.opeshealth.hospital_operations.domain.Registers.CatalogueItem;
import com.opeshealth.hospital_operations.domain.Registers.FieldDef;
import com.opeshealth.hospital_operations.domain.Registers.RegisterRecord;
import com.opeshealth.hospital_operations.domain.Registers.RegisterValidationException;
import com.opeshealth.hospital_operations.domain.Registers.StatusEvent;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Operational registers of blueprint modules 64, 65, 66, 67, 68, 69, 72, 73 (D600). Roles are placeholders (CLINICAL_REVIEW_TODO): manage the record-type
 * catalogue = admin; create, edit and move records = admin|clinician; read and reports = admin|clinician|saas_admin.
 * Events carry ids and state names only, never form content (it can name people). Audit: the governance tenant-chain vocabulary is fixed (TypeScript AuditAction, DB CHECK) and has no
 * register action, so catalogue changes use UPDATE_SYSTEM_CONFIG and record changes are audited by the append-only status history (actor, time) and the outbox events (D601).
 */
public class RegisterService {
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> WRITE_ROLES = Set.of("admin", "clinician");
    public static final Set<String> MANAGE_ROLES = Set.of("admin");
    /** Module whose records a visitor exit may be checked against (blueprint 68: mortuary release verification at exit). */
    static final String RELEASE_MODULE = "mortuary";
    static final Set<String> RELEASE_VERIFIED = Set.of("release_verified", "handed_over");

    public record ItemInput(String code, String name, Boolean active, List<String> flow, List<FieldDef> fields, BigDecimal minValue, BigDecimal maxValue, Boolean requiresReleaseCheck) {}
    public record RecordInput(String facilityId, String kind, String title, String subjectRef, Instant occurredAt, BigDecimal quantity, String unit, Map<String, Object> payload, String linkedRecordId) {}
    public record RecordEdit(String title, String subjectRef, Instant occurredAt, BigDecimal quantity, String unit, Map<String, Object> payload, Long expectedVersion) {}
    public record TimedRecord(RegisterRecord record, List<StatusEvent> history) {}

    private AuditRecorder audit = AuditRecorder.NONE;
    private final TenantScopedTransactions tx;
    private final RegisterRepository repo;
    private final OperationsEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public RegisterService(TenantScopedTransactions tx, RegisterRepository repo, OperationsEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public RegisterService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    // ---- role gates (called by the controllers BEFORE the body is used) ------------------------------------------------------
    public void requireRead(TenantContext ctx) { requireRole(ctx, READ_ROLES); }
    public void requireWrite(TenantContext ctx) { requireRole(ctx, WRITE_ROLES); }
    public void requireManage(TenantContext ctx) { requireRole(ctx, MANAGE_ROLES); }

    // ---- catalogue --------------------------------------------------------------------------------------------------------
    public CatalogueItem createItem(TenantContext ctx, String module, ItemInput in, String key) {
        requireManage(ctx);
        Registers.moduleOf(module);
        return tx.execute(ctx, () -> {
            String material = "item|" + module + "|" + in;
            String replay = replay(ctx, key, material);
            if (replay != null) return repo.findItem(ctx.tenantId(), module, replay, false).orElseThrow();
            Instant now = now();
            CatalogueItem item = valid(() -> new CatalogueItem(UUID.randomUUID().toString(), module, in.code(), in.name() == null ? null : in.name().trim(), in.active() == null || in.active(), in.flow(), in.fields(),
                    in.minValue(), in.maxValue(), Boolean.TRUE.equals(in.requiresReleaseCheck()), ctx.actorId(), now, now, 1));
            checkReleaseFlag(item);
            if (repo.findItemByCode(ctx.tenantId(), module, item.code(), false).isPresent()) throw new OperationsException(Kind.CONFLICT, "a record type with this code already exists");
            repo.insertItem(ctx.tenantId(), item);
            events.publish(ctx, null, item.id(), "register_record_type", module + ".catalogue_item.saved", "{\"itemId\":\"" + item.id() + "\",\"code\":\"" + item.code() + "\"}");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", item.id(), "Created " + module + " record type " + item.code());
            remember(ctx, key, material, item.id());
            return item;
        });
    }

    /** Edits a record type. The code never changes; the flow cannot change once records of the type exist (their states would no longer fit). */
    public CatalogueItem updateItem(TenantContext ctx, String module, String id, ItemInput in, long expectedVersion) {
        requireManage(ctx);
        Registers.moduleOf(module);
        return tx.execute(ctx, () -> {
            CatalogueItem before = repo.findItem(ctx.tenantId(), module, id, true).orElseThrow(() -> new OperationsException(Kind.NOT_FOUND, "record type not found"));
            if (before.version() != expectedVersion) throw new OperationsException(Kind.VERSION_CONFLICT, "record type changed concurrently");
            if (in.code() != null && !in.code().equals(before.code())) throw new OperationsException(Kind.INVALID, "the code of a record type cannot change");
            CatalogueItem after = valid(() -> new CatalogueItem(id, module, before.code(), in.name() == null ? before.name() : in.name().trim(), in.active() == null ? before.active() : in.active(),
                    in.flow() == null ? before.flow() : in.flow(), in.fields() == null ? before.fields() : in.fields(), in.minValue(), in.maxValue(),
                    in.requiresReleaseCheck() == null ? before.requiresReleaseCheck() : in.requiresReleaseCheck(), before.createdByActor(), before.createdAt(), now(), before.version()));
            checkReleaseFlag(after);
            if (!after.flow().equals(before.flow()) && repo.recordsExistOfKind(ctx.tenantId(), module, before.code())) throw new OperationsException(Kind.INVALID, "the flow cannot change once records of this type exist");
            if (!repo.saveItem(ctx.tenantId(), before, after)) throw new OperationsException(Kind.VERSION_CONFLICT, "record type changed concurrently");
            events.publish(ctx, null, id, "register_record_type", module + ".catalogue_item.saved", "{\"itemId\":\"" + id + "\",\"code\":\"" + before.code() + "\"}");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", id, "Updated " + module + " record type " + before.code());
            return repo.findItem(ctx.tenantId(), module, id, false).orElseThrow();
        });
    }

    public Page<CatalogueItem> items(TenantContext ctx, String module, Boolean active, String cursor, int limit) {
        requireRead(ctx);
        Registers.moduleOf(module);
        return tx.execute(ctx, () -> repo.items(ctx.tenantId(), module, active, cursor, bounded(limit)));
    }

    // ---- records ----------------------------------------------------------------------------------------------------------
    public RegisterRecord createRecord(TenantContext ctx, String module, RecordInput in, String key) {
        requireWrite(ctx);
        Registers.moduleOf(module);
        requireFacility(ctx, in.facilityId());
        return tx.execute(ctx, () -> {
            String material = "record|" + module + "|" + in;
            String replay = replay(ctx, key, material);
            if (replay != null) { var replayed = repo.findRecord(ctx.tenantId(), module, replay, false).orElseThrow(); requireFacility(ctx, replayed.facilityId()); return replayed; }   // D521: replay re-checks facility access
            if (in.kind() == null) throw new OperationsException(Kind.INVALID, "kind is required");
            CatalogueItem item = repo.findItemByCode(ctx.tenantId(), module, in.kind(), false).orElseThrow(() -> new OperationsException(Kind.INVALID, "unknown record type '" + in.kind() + "' (create it in the catalogue first)"));
            if (!item.active()) throw new OperationsException(Kind.INVALID, "record type '" + item.code() + "' is not active");
            Instant now = now();
            String linked = blank(in.linkedRecordId());
            if (linked != null) checkLink(ctx, module, linked);
            if (item.requiresReleaseCheck() && linked == null) throw new OperationsException(Kind.INVALID, "this record type requires linkedRecordId (the mortuary record)");
            RegisterRecord r = valid(() -> {
                Registers.validatePayload(item, in.payload());
                return new RegisterRecord(UUID.randomUUID().toString(), in.facilityId(), module, item.code(), item.initialStatus(), in.title() == null ? null : in.title().trim(), blank(in.subjectRef()),
                        in.occurredAt() == null ? now : in.occurredAt(), in.quantity(), blank(in.unit()), in.payload(), Registers.outOfRange(item, in.quantity()), linked, ctx.actorId(), now, now, 1);
            });
            repo.insertRecord(ctx.tenantId(), r);
            repo.insertEvent(ctx.tenantId(), module, new StatusEvent(UUID.randomUUID().toString(), r.id(), null, r.status(), now, ctx.actorId(), null));
            events.publish(ctx, r.facilityId(), r.id(), "register_record", module + ".record.created", "{\"recordId\":\"" + r.id() + "\",\"kind\":\"" + r.kind() + "\",\"status\":\"" + r.status() + "\"}");
            if (r.flagged()) events.publish(ctx, r.facilityId(), r.id(), "register_record", module + ".record.out_of_range", "{\"recordId\":\"" + r.id() + "\",\"kind\":\"" + r.kind() + "\"}");
            remember(ctx, key, material, r.id());
            return r;
        });
    }

    /** Replaces the editable content of a record. A record that reached the last state of its flow is closed (a placeholder governance choice, see CLINICAL_REVIEW_TODO). */
    public RegisterRecord updateRecord(TenantContext ctx, String module, String id, RecordEdit in) {
        requireWrite(ctx);
        Registers.moduleOf(module);
        return tx.execute(ctx, () -> {
            RegisterRecord before = load(ctx, module, id, true);
            if (in.expectedVersion() == null || before.version() != in.expectedVersion()) throw new OperationsException(Kind.VERSION_CONFLICT, "record changed concurrently (send the current version)");
            CatalogueItem item = repo.findItemByCode(ctx.tenantId(), module, before.kind(), false).orElseThrow();
            if (item.flow().size() > 1 && before.status().equals(item.finalStatus())) throw new OperationsException(Kind.INVALID, "the record is closed (last state of its flow reached)");
            Instant now = now();
            RegisterRecord after = valid(() -> {
                Registers.validatePayload(item, in.payload());
                return new RegisterRecord(id, before.facilityId(), module, before.kind(), before.status(), in.title() == null ? null : in.title().trim(), blank(in.subjectRef()), in.occurredAt() == null ? before.occurredAt() : in.occurredAt(),
                        in.quantity(), blank(in.unit()), in.payload(), Registers.outOfRange(item, in.quantity()), before.linkedRecordId(), before.createdByActor(), before.createdAt(), now, before.version());
            });
            if (!repo.saveRecord(ctx.tenantId(), before, after)) throw new OperationsException(Kind.VERSION_CONFLICT, "record changed concurrently");
            events.publish(ctx, before.facilityId(), id, "register_record", module + ".record.updated", "{\"recordId\":\"" + id + "\"}");
            if (after.flagged() && !before.flagged()) events.publish(ctx, before.facilityId(), id, "register_record", module + ".record.out_of_range", "{\"recordId\":\"" + id + "\",\"kind\":\"" + before.kind() + "\"}");
            return repo.findRecord(ctx.tenantId(), module, id, false).orElseThrow();
        });
    }

    /** Moves a record along its flow. Idempotent by nature: repeating the same move is refused (the record is no longer in the from-state), nothing is applied twice. */
    public RegisterRecord transition(TenantContext ctx, String module, String id, String to, String note) {
        requireWrite(ctx);
        Registers.moduleOf(module);
        return tx.execute(ctx, () -> {
            RegisterRecord before = load(ctx, module, id, true);
            CatalogueItem item = repo.findItemByCode(ctx.tenantId(), module, before.kind(), false).orElseThrow();
            valid(() -> { Registers.checkTransition(Registers.moduleOf(module), item, before.status(), to); return null; });
            if (note != null && note.length() > 500) throw new OperationsException(Kind.INVALID, "note too long (max 500)");
            if (item.requiresReleaseCheck() && "exited".equals(to)) {
                String ref = before.linkedRecordId();
                boolean ok = ref != null && repo.findRecord(ctx.tenantId(), RELEASE_MODULE, ref, false).map(m -> RELEASE_VERIFIED.contains(m.status())).orElse(false);
                if (!ok) throw new OperationsException(Kind.INVALID, "the linked mortuary release is not verified");
            }
            Instant now = now();
            RegisterRecord after = new RegisterRecord(id, before.facilityId(), module, before.kind(), to, before.title(), before.subjectRef(), before.occurredAt(), before.quantity(), before.unit(), before.payload(), before.flagged(),
                    before.linkedRecordId(), before.createdByActor(), before.createdAt(), now, before.version());
            if (!repo.saveRecord(ctx.tenantId(), before, after)) throw new OperationsException(Kind.VERSION_CONFLICT, "record changed concurrently");
            repo.insertEvent(ctx.tenantId(), module, new StatusEvent(UUID.randomUUID().toString(), id, before.status(), to, now, ctx.actorId(), blank(note)));
            events.publish(ctx, before.facilityId(), id, "register_record", module + ".record.status_changed", "{\"recordId\":\"" + id + "\",\"from\":\"" + before.status() + "\",\"to\":\"" + to + "\"}");
            return repo.findRecord(ctx.tenantId(), module, id, false).orElseThrow();
        });
    }

    public RegisterRecord get(TenantContext ctx, String module, String id) {
        requireRead(ctx);
        Registers.moduleOf(module);
        return tx.execute(ctx, () -> load(ctx, module, id, false));
    }

    public List<StatusEvent> history(TenantContext ctx, String module, String id) {
        requireRead(ctx);
        Registers.moduleOf(module);
        return tx.execute(ctx, () -> {
            load(ctx, module, id, false);
            return repo.history(ctx.tenantId(), id);
        });
    }

    public Page<RegisterRecord> list(TenantContext ctx, String module, String kind, String status, Boolean flagged, Instant from, Instant to, String subjectRef, String cursor, int limit) {
        requireRead(ctx);
        Registers.moduleOf(module);
        if (status != null && !Registers.moduleOf(module).stateNames().contains(status)) throw new OperationsException(Kind.INVALID, "invalid status");
        return tx.execute(ctx, () -> repo.records(ctx.tenantId(), module, kind, status, flagged, from, to, subjectRef, ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    // ---- reports (plain counts and lists, no formulas) --------------------------------------------------------------------
    /** Counts per record type and state, with the sum of the recorded quantities per unit (a plain sum of what staff entered) and the number flagged out of range. */
    public List<SummaryRow> summary(TenantContext ctx, String module, Instant from, Instant to) {
        requireRead(ctx);
        Registers.moduleOf(module);
        return tx.execute(ctx, () -> repo.summary(ctx.tenantId(), module, from, to, ctx.allowedFacilityIds()));
    }

    /** The records of the period with the time of each state they passed through (call-to-handover, request-to-delivery times are read off these). */
    public Page<TimedRecord> statusTimes(TenantContext ctx, String module, Instant from, Instant to, String cursor, int limit) {
        requireRead(ctx);
        Registers.moduleOf(module);
        return tx.execute(ctx, () -> {
            Page<RegisterRecord> page = repo.records(ctx.tenantId(), module, null, null, null, from, to, null, ctx.allowedFacilityIds(), cursor, bounded(limit));
            Map<String, List<StatusEvent>> hist = repo.historyOf(ctx.tenantId(), page.items().stream().map(RegisterRecord::id).toList());
            return new Page<>(page.items().stream().map(r -> new TimedRecord(r, hist.getOrDefault(r.id(), List.of()))).toList(), page.nextCursor());
        });
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------------
    private RegisterRecord load(TenantContext ctx, String module, String id, boolean forUpdate) {
        RegisterRecord r = repo.findRecord(ctx.tenantId(), module, id, forUpdate).orElseThrow(() -> new OperationsException(Kind.NOT_FOUND, "record not found"));
        requireFacility(ctx, r.facilityId());
        return r;
    }

    private void checkLink(TenantContext ctx, String module, String linked) {
        if (!"visitor_security".equals(module)) throw new OperationsException(Kind.INVALID, "linkedRecordId is not used by this module");
        if (repo.findRecord(ctx.tenantId(), RELEASE_MODULE, linked, false).isEmpty()) throw new OperationsException(Kind.NOT_FOUND, "linked mortuary record not found");
    }

    private static void checkReleaseFlag(CatalogueItem item) {
        if (item.requiresReleaseCheck() && !item.module().equals("visitor_security")) throw new OperationsException(Kind.INVALID, "requiresReleaseCheck is only used by the visitor_security module");
    }

    private String replay(TenantContext ctx, String key, String material) {
        if (key == null || idempotency == null) return null;
        var prior = idempotency.find(ctx.tenantId(), key);
        if (prior.isEmpty()) return null;
        if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new OperationsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
        return prior.get().resultId();
    }

    private void remember(TenantContext ctx, String key, String material, String resultId) {
        if (key != null && idempotency != null) idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), resultId);
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (RegisterValidationException e) {
            throw new OperationsException(Kind.INVALID, e.getMessage());
        }
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (facilityId != null && !ctx.canAccessFacility(facilityId)) throw new OperationsException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new OperationsException(Kind.FORBIDDEN, "role not permitted");
    }
}
