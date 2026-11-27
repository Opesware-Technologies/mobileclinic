package com.opeshealth.modules_c.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.modules_c.application.ModulesCException.Kind;
import com.opeshealth.modules_c.application.ModulesCRepository.Page;
import com.opeshealth.modules_c.domain.ModulesCCatalogue;
import com.opeshealth.modules_c.domain.ModulesC;
import com.opeshealth.modules_c.domain.ModulesC.*;
import static com.opeshealth.modules_c.domain.ModulesC.text;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Generic service behind every configurable register module. Roles are placeholders (D550, CLINICAL_REVIEW_TODO): write = admin|clinician, read = admin|clinician|saas_admin,
 * catalogue write = admin. The role is checked BEFORE the body is looked at.
 */
public class ModulesCService {
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> WRITE_ROLES = Set.of("admin", "clinician");
    public static final Set<String> CATALOGUE_WRITE_ROLES = Set.of("admin");
    /** Nurse audit: the triage nurse keeps the vaccine fridge temperature log (module 43). On these module forms only, a nurse lists, reads and creates records
     *  (GET /records, GET /records/{id}, POST /records); every other form of the module, PATCH and the catalogue stay admin|clinician. */
    public static final String NURSE_ROLE = "triage_nurse";
    public static final Map<String, String> NURSE_FORMS = Map.of("immunisation_cold_chain", "fridge_temperature_log");
    static final String NURSE_FORM_REFUSAL = "role not permitted for this form";
    /** Marker for "every form of the module" in {@link #LIMITED_READ_FORMS} / {@link #LIMITED_WRITE_FORMS}. */
    public static final String ALL_FORMS = "*";
    /** Pharmacy audit (X1, section 4): the pharmacist keeps the pharmacy fridge log on the cold-chain register (the same single form as the nurse) and works the procurement register:
     *  reads every procurement form and raises purchase requests (the {@code requisition} form). PATCH, the counts report and the catalogue stay admin|clinician. */
    public static final String PHARMACIST_ROLE = "pharmacist";
    /** Roles outside READ_ROLES that may list/read records of some forms of a module (role -> module -> forms; {@link #ALL_FORMS} = the whole module). */
    public static final Map<String, Map<String, Set<String>>> LIMITED_READ_FORMS = Map.of(
            NURSE_ROLE, Map.of("immunisation_cold_chain", Set.of("fridge_temperature_log")),
            PHARMACIST_ROLE, Map.of("immunisation_cold_chain", Set.of("fridge_temperature_log"), "inventory_procurement", Set.of(ALL_FORMS)));
    /** Roles outside WRITE_ROLES that may create records of some forms of a module (role -> module -> forms). */
    public static final Map<String, Map<String, Set<String>>> LIMITED_WRITE_FORMS = Map.of(
            NURSE_ROLE, Map.of("immunisation_cold_chain", Set.of("fridge_temperature_log")),
            PHARMACIST_ROLE, Map.of("immunisation_cold_chain", Set.of("fridge_temperature_log"), "inventory_procurement", Set.of("requisition")));
    static final int MAX_DATA_ENTRIES = 200;
    /** The tenant audit vocabulary is a closed, TypeScript-derived list (DB CHECK): no new action is invented here, the nearest existing ones are reused and the details name module/form/record (D550). */
    static final String AUDIT_RECORD = "SUBMIT_VERSIONED_FORM";
    static final String AUDIT_CATALOGUE = "ADD_TERMINOLOGY_CONCEPT";

    public record RecordInput(String formKey, String facilityId, String title, String subjectRef, Map<String, Object> data) {}
    public record RecordChange(String title, Map<String, Object> data, String status, long expectedVersion) {}
    public record CatalogueInput(String catalogueKey, String code, String labelEn, String labelFr) {}

    private final TenantScopedTransactions tx;
    private final ModulesCRepository repo;
    private final ModulesCEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public ModulesCService(TenantScopedTransactions tx, ModulesCRepository repo, ModulesCEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public ModulesCService withAudit(AuditRecorder audit) { this.audit = audit; return this; }

    public ModuleRecord create(TenantContext ctx, String module, RecordInput in, String key) {
        Set<String> limited = limitedForms(ctx, module, WRITE_ROLES, LIMITED_WRITE_FORMS);
        ModuleC m = ModulesCCatalogue.require(module);
        if (limited != null && m.form(in.formKey() == null ? "" : in.formKey()).isPresent() && !limited.contains(in.formKey())) throw new ModulesCException(Kind.FORBIDDEN, NURSE_FORM_REFUSAL);
        requireFacility(ctx, in.facilityId());
        return tx.execute(ctx, () -> {
            String material = module + "|record|" + in;
            var replay = replay(ctx, key, material);
            if (replay != null) { var replayed = repo.find(ctx.tenantId(), module, replay, false).orElseThrow(); if (!ctx.canAccessFacility(replayed.facilityId())) throw new ModulesCException(Kind.NOT_FOUND, "record not found"); return replayed; }   // D521: replay re-checks facility access
            Form form = m.form(in.formKey() == null ? "" : in.formKey()).orElseThrow(() -> new ModulesCException(Kind.INVALID, "unknown form; allowed: " + m.forms().stream().map(Form::key).toList()));
            Instant now = now();
            ModuleRecord r = valid(() -> new ModuleRecord(UUID.randomUUID().toString(), module, form.key(), blank(in.facilityId()), text(in.title(), "title", 200, true), text(in.subjectRef(), "subjectRef", 120, false),
                    checkData(in.data()), form.initialStatus(), ctx.actorId(), now, now, 1));
            repo.insert(ctx.tenantId(), r);
            events.publish(ctx, r.facilityId(), r.id(), "modc_record", module + ".record.created", "{\"recordId\":\"" + r.id() + "\",\"formKey\":\"" + r.formKey() + "\"}");
            audit.record(ctx, r.facilityId(), AUDIT_RECORD, r.id(), module + " " + r.formKey() + " record " + r.id());
            remember(ctx, key, material, r.id());
            return r;
        });
    }

    public ModuleRecord update(TenantContext ctx, String module, String id, RecordChange in) {
        requireRole(ctx, WRITE_ROLES);
        ModuleC m = ModulesCCatalogue.require(module);
        return tx.execute(ctx, () -> {
            ModuleRecord before = repo.find(ctx.tenantId(), module, id, true).orElseThrow(() -> new ModulesCException(Kind.NOT_FOUND, "record not found"));
            requireFacility(ctx, before.facilityId());
            if (before.version() != in.expectedVersion()) throw new ModulesCException(Kind.VERSION_CONFLICT, "record changed; reload and retry");
            Form form = m.form(before.formKey()).orElseThrow();
            String status = before.status();
            if (in.status() != null && !in.status().equals(before.status())) {
                String next = form.next(before.status()).orElseThrow(() -> new ModulesCException(Kind.INVALID, "this form has no further status after " + before.status()));
                if (!next.equals(in.status())) throw new ModulesCException(Kind.INVALID, "status must move to " + next + " (states cannot be skipped or reversed)");
                status = next;
            }
            String st = status;
            ModuleRecord after = valid(() -> new ModuleRecord(id, module, before.formKey(), before.facilityId(), in.title() == null ? before.title() : text(in.title(), "title", 200, true), before.subjectRef(),
                    in.data() == null ? before.data() : checkData(in.data()), st, before.createdBy(), before.createdAt(), now(), before.version() + 1));
            if (!repo.save(ctx.tenantId(), before, after)) throw new ModulesCException(Kind.VERSION_CONFLICT, "record changed concurrently");
            boolean moved = !st.equals(before.status());
            events.publish(ctx, after.facilityId(), id, "modc_record", module + (moved ? ".record.status_changed" : ".record.updated"),
                    "{\"recordId\":\"" + id + "\",\"status\":\"" + st + "\"}");
            audit.record(ctx, after.facilityId(), AUDIT_RECORD, id, module + " record " + id + " -> " + st);
            return after;
        });
    }

    public ModuleRecord get(TenantContext ctx, String module, String id) {
        Set<String> limited = limitedForms(ctx, module, READ_ROLES, LIMITED_READ_FORMS);
        ModulesCCatalogue.require(module);
        return tx.execute(ctx, () -> {
            ModuleRecord r = repo.find(ctx.tenantId(), module, id, false).orElseThrow(() -> new ModulesCException(Kind.NOT_FOUND, "record not found"));
            if (!ctx.canAccessFacility(r.facilityId()) || (limited != null && !limited.contains(r.formKey()))) throw new ModulesCException(Kind.NOT_FOUND, "record not found");
            return r;
        });
    }

    public Page<ModuleRecord> list(TenantContext ctx, String module, String formKey, String status, String cursor, int limit) {
        Set<String> limited = limitedForms(ctx, module, READ_ROLES, LIMITED_READ_FORMS);
        ModulesCCatalogue.require(module);
        if (limited != null && blank(formKey) != null && !limited.contains(blank(formKey))) throw new ModulesCException(Kind.FORBIDDEN, NURSE_FORM_REFUSAL);
        if (limited != null && blank(formKey) == null && limited.size() != 1) throw new ModulesCException(Kind.INVALID, "formKey is required; allowed: " + new java.util.TreeSet<>(limited));
        String form = blank(formKey) != null ? blank(formKey) : limited != null ? limited.iterator().next() : null;
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(), module, form, blank(status), ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    /** Counts per form and status (no formulas). */
    public List<Count> counts(TenantContext ctx, String module) {
        requireRole(ctx, READ_ROLES);
        ModulesCCatalogue.require(module);
        return tx.execute(ctx, () -> repo.counts(ctx.tenantId(), module, ctx.allowedFacilityIds()));
    }

    public CatalogueEntry addCatalogue(TenantContext ctx, String module, CatalogueInput in, String key) {
        requireRole(ctx, CATALOGUE_WRITE_ROLES);
        ModulesCCatalogue.require(module);
        return tx.execute(ctx, () -> {
            String material = module + "|catalogue|" + in;
            var replay = replay(ctx, key, material);
            if (replay != null) return repo.findCatalogue(ctx.tenantId(), module, replay).orElseThrow();
            CatalogueEntry e = valid(() -> new CatalogueEntry(UUID.randomUUID().toString(), module, text(in.catalogueKey(), "catalogueKey", 60, true), text(in.code(), "code", 60, true),
                    text(in.labelEn(), "labelEn", 200, true), text(in.labelFr(), "labelFr", 200, false), true, ctx.actorId(), now()));
            if (repo.catalogueExists(ctx.tenantId(), module, e.catalogueKey(), e.code())) throw new ModulesCException(Kind.INVALID, "this code already exists in the catalogue");
            repo.insertCatalogue(ctx.tenantId(), e);
            events.publish(ctx, null, e.id(), "modc_catalogue_entry", module + ".catalogue_entry.created", "{\"entryId\":\"" + e.id() + "\"}");
            audit.record(ctx, null, AUDIT_CATALOGUE, e.id(), module + " catalogue " + e.catalogueKey());
            remember(ctx, key, material, e.id());
            return e;
        });
    }

    public Page<CatalogueEntry> catalogue(TenantContext ctx, String module, String catalogueKey, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        ModulesCCatalogue.require(module);
        return tx.execute(ctx, () -> repo.catalogue(ctx.tenantId(), module, blank(catalogueKey), cursor, bounded(limit)));
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------------
    static Map<String, Object> checkData(Map<String, Object> data) {
        if (data == null) return Map.of();
        if (data.size() > MAX_DATA_ENTRIES) throw new ModulesC.ValidationException("data has too many entries");
        for (String k : data.keySet()) if (k == null || k.isBlank() || k.length() > 100) throw new ModulesC.ValidationException("data keys must be 1-100 characters");
        return new LinkedHashMap<>(data);
    }

    private String replay(TenantContext ctx, String key, String material) {
        if (key == null || idempotency == null) return null;
        var prior = idempotency.find(ctx.tenantId(), key);
        if (prior.isEmpty()) return null;
        if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new ModulesCException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
        return prior.get().resultId();
    }

    private void remember(TenantContext ctx, String key, String material, String resultId) {
        if (key != null && idempotency != null) idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), resultId);
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try { return s.get(); } catch (ModulesC.ValidationException e) { throw new ModulesCException(Kind.INVALID, e.getMessage()); }
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (facilityId != null && !facilityId.isBlank() && !ctx.canAccessFacility(facilityId)) throw new ModulesCException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    /**
     * The role check of a record route: null when the caller holds one of {@code allowed} or a limited grant covering every form of the module; otherwise the forms the caller's roles are
     * limited to (nurse and pharmacy audits: the union over the caller's roles); FORBIDDEN when no role has any grant on this module.
     */
    private static Set<String> limitedForms(TenantContext ctx, String module, Set<String> allowed, Map<String, Map<String, Set<String>>> table) {
        if (ctx.roles().stream().anyMatch(allowed::contains)) return null;
        Set<String> forms = new java.util.HashSet<>();
        for (String role : ctx.roles()) forms.addAll(table.getOrDefault(role, Map.of()).getOrDefault(module, Set.of()));
        if (forms.isEmpty()) throw new ModulesCException(Kind.FORBIDDEN, "role not permitted");
        if (forms.contains(ALL_FORMS)) return null;
        return Set.copyOf(forms);
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new ModulesCException(Kind.FORBIDDEN, "role not permitted");
    }
}
