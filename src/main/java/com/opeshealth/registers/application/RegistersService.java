package com.opeshealth.registers.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.registers.application.RegistersException.Kind;
import com.opeshealth.registers.application.RegistersRepository.Page;
import com.opeshealth.registers.domain.RegisterModules;
import com.opeshealth.registers.domain.Registers;
import com.opeshealth.registers.domain.Registers.*;
import static com.opeshealth.registers.domain.Registers.text;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Generic service behind every configurable register module. Roles are placeholders (D650, CLINICAL_REVIEW_TODO): write = admin|clinician, read = admin|clinician|saas_admin,
 * catalogue write = admin. The role is checked BEFORE the body is looked at.
 */
public class RegistersService {
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> WRITE_ROLES = Set.of("admin", "clinician");
    public static final Set<String> CATALOGUE_WRITE_ROLES = Set.of("admin");
    static final int MAX_DATA_ENTRIES = 200;
    /** The tenant audit vocabulary is a closed, TypeScript-derived list (DB CHECK): no new action is invented here, the nearest existing ones are reused and the details name module/form/record (D650). */
    static final String AUDIT_RECORD = "SUBMIT_VERSIONED_FORM";
    static final String AUDIT_CATALOGUE = "ADD_TERMINOLOGY_CONCEPT";

    public record RecordInput(String formKey, String facilityId, String title, String subjectRef, Map<String, Object> data) {}
    public record RecordChange(String title, Map<String, Object> data, String status, long expectedVersion) {}
    public record CatalogueInput(String catalogueKey, String code, String labelEn, String labelFr) {}

    private final TenantScopedTransactions tx;
    private final RegistersRepository repo;
    private final RegistersEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public RegistersService(TenantScopedTransactions tx, RegistersRepository repo, RegistersEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public RegistersService withAudit(AuditRecorder audit) { this.audit = audit; return this; }

    public RegisterRecord create(TenantContext ctx, String module, RecordInput in, String key) {
        requireRole(ctx, WRITE_ROLES);
        RegisterModule m = RegisterModules.require(module);
        requireFacility(ctx, in.facilityId());
        return tx.execute(ctx, () -> {
            String material = module + "|record|" + in;
            var replay = replay(ctx, key, material);
            if (replay != null) { var replayed = repo.find(ctx.tenantId(), module, replay, false).orElseThrow(); if (!ctx.canAccessFacility(replayed.facilityId())) throw new RegistersException(Kind.NOT_FOUND, "record not found"); return replayed; }   // D521: replay re-checks facility access
            Form form = m.form(in.formKey() == null ? "" : in.formKey()).orElseThrow(() -> new RegistersException(Kind.INVALID, "unknown form; allowed: " + m.forms().stream().map(Form::key).toList()));
            Instant now = now();
            RegisterRecord r = valid(() -> new RegisterRecord(UUID.randomUUID().toString(), module, form.key(), blank(in.facilityId()), text(in.title(), "title", 200, true), text(in.subjectRef(), "subjectRef", 120, false),
                    checkData(in.data()), form.initialStatus(), ctx.actorId(), now, now, 1));
            repo.insert(ctx.tenantId(), r);
            events.publish(ctx, r.facilityId(), r.id(), "register_record", module + ".record.created", "{\"recordId\":\"" + r.id() + "\",\"formKey\":\"" + r.formKey() + "\"}");
            audit.record(ctx, r.facilityId(), AUDIT_RECORD, r.id(), module + " " + r.formKey() + " record " + r.id());
            remember(ctx, key, material, r.id());
            return r;
        });
    }

    public RegisterRecord update(TenantContext ctx, String module, String id, RecordChange in) {
        requireRole(ctx, WRITE_ROLES);
        RegisterModule m = RegisterModules.require(module);
        return tx.execute(ctx, () -> {
            RegisterRecord before = repo.find(ctx.tenantId(), module, id, true).orElseThrow(() -> new RegistersException(Kind.NOT_FOUND, "record not found"));
            requireFacility(ctx, before.facilityId());
            if (before.version() != in.expectedVersion()) throw new RegistersException(Kind.VERSION_CONFLICT, "record changed; reload and retry");
            Form form = m.form(before.formKey()).orElseThrow();
            String status = before.status();
            if (in.status() != null && !in.status().equals(before.status())) {
                String next = form.next(before.status()).orElseThrow(() -> new RegistersException(Kind.INVALID, "this form has no further status after " + before.status()));
                if (!next.equals(in.status())) throw new RegistersException(Kind.INVALID, "status must move to " + next + " (states cannot be skipped or reversed)");
                status = next;
            }
            String st = status;
            RegisterRecord after = valid(() -> new RegisterRecord(id, module, before.formKey(), before.facilityId(), in.title() == null ? before.title() : text(in.title(), "title", 200, true), before.subjectRef(),
                    in.data() == null ? before.data() : checkData(in.data()), st, before.createdBy(), before.createdAt(), now(), before.version() + 1));
            if (!repo.save(ctx.tenantId(), before, after)) throw new RegistersException(Kind.VERSION_CONFLICT, "record changed concurrently");
            boolean moved = !st.equals(before.status());
            events.publish(ctx, after.facilityId(), id, "register_record", module + (moved ? ".record.status_changed" : ".record.updated"),
                    "{\"recordId\":\"" + id + "\",\"status\":\"" + st + "\"}");
            audit.record(ctx, after.facilityId(), AUDIT_RECORD, id, module + " record " + id + " -> " + st);
            return after;
        });
    }

    public RegisterRecord get(TenantContext ctx, String module, String id) {
        requireRole(ctx, READ_ROLES);
        RegisterModules.require(module);
        return tx.execute(ctx, () -> {
            RegisterRecord r = repo.find(ctx.tenantId(), module, id, false).orElseThrow(() -> new RegistersException(Kind.NOT_FOUND, "record not found"));
            if (!ctx.canAccessFacility(r.facilityId())) throw new RegistersException(Kind.NOT_FOUND, "record not found");
            return r;
        });
    }

    public Page<RegisterRecord> list(TenantContext ctx, String module, String formKey, String status, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        RegisterModules.require(module);
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(), module, blank(formKey), blank(status), ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    /** Counts per form and status (no formulas). */
    public List<Count> counts(TenantContext ctx, String module) {
        requireRole(ctx, READ_ROLES);
        RegisterModules.require(module);
        return tx.execute(ctx, () -> repo.counts(ctx.tenantId(), module, ctx.allowedFacilityIds()));
    }

    public CatalogueEntry addCatalogue(TenantContext ctx, String module, CatalogueInput in, String key) {
        requireRole(ctx, CATALOGUE_WRITE_ROLES);
        RegisterModules.require(module);
        return tx.execute(ctx, () -> {
            String material = module + "|catalogue|" + in;
            var replay = replay(ctx, key, material);
            if (replay != null) return repo.findCatalogue(ctx.tenantId(), module, replay).orElseThrow();
            CatalogueEntry e = valid(() -> new CatalogueEntry(UUID.randomUUID().toString(), module, text(in.catalogueKey(), "catalogueKey", 60, true), text(in.code(), "code", 60, true),
                    text(in.labelEn(), "labelEn", 200, true), text(in.labelFr(), "labelFr", 200, false), true, ctx.actorId(), now()));
            if (repo.catalogueExists(ctx.tenantId(), module, e.catalogueKey(), e.code())) throw new RegistersException(Kind.INVALID, "this code already exists in the catalogue");
            repo.insertCatalogue(ctx.tenantId(), e);
            events.publish(ctx, null, e.id(), "register_catalogue_entry", module + ".catalogue_entry.created", "{\"entryId\":\"" + e.id() + "\"}");
            audit.record(ctx, null, AUDIT_CATALOGUE, e.id(), module + " catalogue " + e.catalogueKey());
            remember(ctx, key, material, e.id());
            return e;
        });
    }

    public Page<CatalogueEntry> catalogue(TenantContext ctx, String module, String catalogueKey, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        RegisterModules.require(module);
        return tx.execute(ctx, () -> repo.catalogue(ctx.tenantId(), module, blank(catalogueKey), cursor, bounded(limit)));
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------------
    static Map<String, Object> checkData(Map<String, Object> data) {
        if (data == null) return Map.of();
        if (data.size() > MAX_DATA_ENTRIES) throw new Registers.ValidationException("data has too many entries");
        for (String k : data.keySet()) if (k == null || k.isBlank() || k.length() > 100) throw new Registers.ValidationException("data keys must be 1-100 characters");
        return new LinkedHashMap<>(data);
    }

    private String replay(TenantContext ctx, String key, String material) {
        if (key == null || idempotency == null) return null;
        var prior = idempotency.find(ctx.tenantId(), key);
        if (prior.isEmpty()) return null;
        if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new RegistersException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
        return prior.get().resultId();
    }

    private void remember(TenantContext ctx, String key, String material, String resultId) {
        if (key != null && idempotency != null) idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), resultId);
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try { return s.get(); } catch (Registers.ValidationException e) { throw new RegistersException(Kind.INVALID, e.getMessage()); }
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (facilityId != null && !facilityId.isBlank() && !ctx.canAccessFacility(facilityId)) throw new RegistersException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new RegistersException(Kind.FORBIDDEN, "role not permitted");
    }
}
