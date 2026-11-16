package com.opeshealth.governance.application;

import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Module 90 terminology catalogue (D1630-D1639): code systems, concepts (tenant-supplied; nothing licensed is shipped), tenant-first case-insensitive prefix search
 * (bounded), and versioned concept maps whose elements are maker-checker proposals (the database approval guard refuses self-approval and edits to decided rows).
 * Roles are placeholders (D37): read admin|clinician|saas_admin, write and decide admin. The role is checked before the body.
 */
public class TerminologyCatalogService {
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> WRITE_ROLES = Set.of("admin");
    public static final int MAX_SEARCH = 50;

    public record CodeSystem(String id, String name, String uri, String version, String status, Instant createdAt, String createdBy, long rowVersion) {}
    public record Concept(String codeSystemId, String code, String display) {}
    public record ConceptMap(String id, String name, int mapVersion, String sourceSystemId, String targetSystemId, Instant createdAt, String createdBy) {}
    public record Element(String id, String conceptMapId, String sourceCode, String targetCode, String status, String maker, Instant madeAt, String checker, Instant decidedAt, String decisionNote) {}

    /** Storage port; runs inside the tenant-scoped transaction. */
    public interface Store {
        void insertSystem(String t, CodeSystem s);
        java.util.Optional<CodeSystem> findSystem(String t, String id);
        List<CodeSystem> listSystems(String t, int limit);
        boolean setStatus(String t, String id, String status, long expectedRowVersion);
        boolean insertConcept(String t, Concept c, Instant at, String by);
        List<Concept> search(String t, String systemId, String prefixLc, int limit);
        void insertMap(String t, ConceptMap m);
        java.util.Optional<ConceptMap> findMap(String t, String id);
        List<ConceptMap> listMaps(String t, int limit);
        int nextMapVersion(String t, String name);
        void insertElement(String t, Element e);
        java.util.Optional<Element> findElement(String t, String id);
        List<Element> listElements(String t, String mapId, int limit);
        void decide(String t, String id, String status, String checker, Instant at, String note);
        boolean conceptExists(String t, String systemId, String code);
    }

    private final TenantScopedTransactions tx;
    private final Store store;
    private final IdempotencyKeys idem;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public TerminologyCatalogService(TenantScopedTransactions tx, Store store, IdempotencyKeys idem, Clock clock) { this.tx = tx; this.store = store; this.idem = idem; this.clock = clock; }

    public TerminologyCatalogService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a); return this; }

    public CodeSystem createSystem(TenantContext ctx, String name, String uri, String version, String key) {
        role(ctx, WRITE_ROLES);
        String n = req(name, "name", 200), u = req(uri, "uri", 300), v = req(version, "version", 60);
        return once(ctx, key, material("code_system", n, u, v), id -> store.findSystem(ctx.tenantId(), id).orElseThrow(), () -> {
            var s = new CodeSystem("cs-" + UUID.randomUUID(), n, u, v, "draft", now(), ctx.actorId(), 1);
            store.insertSystem(ctx.tenantId(), s);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", s.id(), "Code system " + n + " " + v + " registered");
            return s;
        }, CodeSystem::id);
    }

    public List<CodeSystem> systems(TenantContext ctx, int limit) {
        role(ctx, READ_ROLES);
        return tx.execute(ctx, () -> store.listSystems(ctx.tenantId(), bound(limit)));
    }

    /** Status change guarded by If-Match (the row version); draft -> active -> retired only. */
    public CodeSystem setSystemStatus(TenantContext ctx, String id, String status, Long ifMatch) {
        role(ctx, WRITE_ROLES);
        if (ifMatch == null) throw new GovernanceException(Kind.INVALID, "If-Match header is required");
        if (status == null || !Set.of("active", "retired").contains(status)) throw new GovernanceException(Kind.INVALID, "status must be active or retired");
        return tx.execute(ctx, () -> {
            var cur = store.findSystem(ctx.tenantId(), id).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "code system not found"));
            if (cur.rowVersion() != ifMatch) throw new GovernanceException(Kind.VERSION_CONFLICT, "code system was changed (version " + cur.rowVersion() + ")");
            boolean ok = status.equals("active") ? cur.status().equals("draft") : cur.status().equals("active");
            if (!ok) throw new GovernanceException(Kind.VERSION_CONFLICT, "transition " + cur.status() + " -> " + status + " is not allowed");
            if (!store.setStatus(ctx.tenantId(), id, status, ifMatch)) throw new GovernanceException(Kind.VERSION_CONFLICT, "code system was changed concurrently");
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", id, "Code system " + id + " " + cur.status() + " -> " + status);
            return store.findSystem(ctx.tenantId(), id).orElseThrow();
        });
    }

    public Concept addConcept(TenantContext ctx, String systemId, String code, String display) {
        role(ctx, WRITE_ROLES);
        String c = req(code, "code", 120), d = req(display, "display", 500);
        return tx.execute(ctx, () -> {
            var s = store.findSystem(ctx.tenantId(), systemId).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "code system not found"));
            if (s.status().equals("retired")) throw new GovernanceException(Kind.VERSION_CONFLICT, "code system is retired");
            var concept = new Concept(systemId, c, d);
            if (!store.insertConcept(ctx.tenantId(), concept, now(), ctx.actorId())) throw new GovernanceException(Kind.VERSION_CONFLICT, "concept already exists");
            audit.record(ctx, null, "ADD_TERMINOLOGY_CONCEPT", systemId + "|" + c, "Concept " + c + " added to " + systemId);
            return concept;
        });
    }

    /** Case-insensitive prefix match on code or display; the result is always bounded (1..50). */
    public List<Concept> search(TenantContext ctx, String systemId, String q, int limit) {
        role(ctx, READ_ROLES);
        if (q == null || q.isBlank()) throw new GovernanceException(Kind.INVALID, "q is required");
        String p = q.strip().toLowerCase(Locale.ROOT);
        if (p.length() > 120) throw new GovernanceException(Kind.INVALID, "q is too long");
        int l = Math.max(1, Math.min(limit, MAX_SEARCH));
        return tx.execute(ctx, () -> store.search(ctx.tenantId(), systemId, p, l));
    }

    public ConceptMap createMap(TenantContext ctx, String name, String sourceSystemId, String targetSystemId, String key) {
        role(ctx, WRITE_ROLES);
        String n = req(name, "name", 200), s = req(sourceSystemId, "sourceSystemId", 120), t = req(targetSystemId, "targetSystemId", 120);
        return once(ctx, key, material("concept_map", n, s, t), id -> store.findMap(ctx.tenantId(), id).orElseThrow(), () -> {
            if (store.findSystem(ctx.tenantId(), s).isEmpty() || store.findSystem(ctx.tenantId(), t).isEmpty()) throw new GovernanceException(Kind.NOT_FOUND, "code system not found");
            var m = new ConceptMap("cm-" + UUID.randomUUID(), n, store.nextMapVersion(ctx.tenantId(), n), s, t, now(), ctx.actorId());
            store.insertMap(ctx.tenantId(), m);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", m.id(), "Concept map " + n + " v" + m.mapVersion() + " created");
            return m;
        }, ConceptMap::id);
    }

    public List<ConceptMap> maps(TenantContext ctx, int limit) {
        role(ctx, READ_ROLES);
        return tx.execute(ctx, () -> store.listMaps(ctx.tenantId(), bound(limit)));
    }

    /** Maker side: proposes source -> target; both concepts must exist in the map's systems. */
    public Element propose(TenantContext ctx, String mapId, String sourceCode, String targetCode, String key) {
        role(ctx, WRITE_ROLES);
        String s = req(sourceCode, "sourceCode", 120), t = req(targetCode, "targetCode", 120);
        return once(ctx, key, material("concept_map_element", mapId, s, t), id -> store.findElement(ctx.tenantId(), id).orElseThrow(), () -> {
            var m = store.findMap(ctx.tenantId(), mapId).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "concept map not found"));
            if (!store.conceptExists(ctx.tenantId(), m.sourceSystemId(), s)) throw new GovernanceException(Kind.INVALID, "source concept not found in the source system");
            if (!store.conceptExists(ctx.tenantId(), m.targetSystemId(), t)) throw new GovernanceException(Kind.INVALID, "target concept not found in the target system");
            var e = new Element("cme-" + UUID.randomUUID(), mapId, s, t, "draft", ctx.actorId(), now(), null, null, null);
            store.insertElement(ctx.tenantId(), e);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", e.id(), "Mapping " + s + " -> " + t + " proposed in " + mapId);
            return e;
        }, Element::id);
    }

    public List<Element> elements(TenantContext ctx, String mapId, int limit) {
        role(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            store.findMap(ctx.tenantId(), mapId).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "concept map not found"));   // unknown or other tenant's id: 404, never an empty 200
            return store.listElements(ctx.tenantId(), mapId, bound(limit));
        });
    }

    /** Checker side: a different person approves or rejects (rejection needs a reason); the database enforces both rules too. */
    public Element decide(TenantContext ctx, String mapId, String elementId, boolean approve, String note) {
        role(ctx, WRITE_ROLES);
        String n = note == null || note.isBlank() ? null : note.strip();
        if (n != null && n.length() > 500) throw new GovernanceException(Kind.INVALID, "note is too long");
        if (!approve && n == null) throw new GovernanceException(Kind.INVALID, "a rejection needs a reason");
        return tx.execute(ctx, () -> {
            var e = store.findElement(ctx.tenantId(), elementId).filter(x -> x.conceptMapId().equals(mapId)).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "mapping not found"));
            if (!e.status().equals("draft")) throw new GovernanceException(Kind.VERSION_CONFLICT, "mapping is already decided");
            if (e.maker().equals(ctx.actorId())) throw new GovernanceException(Kind.FORBIDDEN, "the person who proposed a mapping cannot decide it");
            store.decide(ctx.tenantId(), elementId, approve ? "approved" : "rejected", ctx.actorId(), now(), n);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", elementId, "Mapping " + elementId + (approve ? " approved" : " rejected"));
            return store.findElement(ctx.tenantId(), elementId).orElseThrow();
        });
    }

    private <T> T once(TenantContext ctx, String key, String payload, java.util.function.Function<String, T> load, java.util.function.Supplier<T> create, java.util.function.Function<T, String> idOf) {
        if (key == null || key.isBlank()) throw new GovernanceException(Kind.INVALID, "Idempotency-Key header is required");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256(payload), scoped = "terminology:" + key;
            if (idem != null) {
                var prior = idem.find(ctx.tenantId(), scoped);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new GovernanceException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    return load.apply(prior.get().resultId());
                }
            }
            T out = create.get();
            if (idem != null) idem.remember(ctx.tenantId(), scoped, hash, idOf.apply(out));
            return out;
        });
    }

    /** Unambiguous idempotency material: every part is length-prefixed, so field boundaries cannot be shifted ("A|B","C" vs "A","B|C"). */
    public static String material(String... parts) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) b.append(p == null ? -1 : p.length()).append(':').append(p == null ? "" : p).append(';');
        return b.toString();
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static int bound(int l) { return Math.max(1, Math.min(l, 200)); }

    private static String req(String v, String f, int max) {
        if (v == null || v.isBlank()) throw new GovernanceException(Kind.INVALID, f + " is required");
        String t = v.strip();
        if (t.length() > max) throw new GovernanceException(Kind.INVALID, f + " is too long");
        return t;
    }

    private static void role(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new GovernanceException(Kind.FORBIDDEN, "role not permitted");
    }
}
