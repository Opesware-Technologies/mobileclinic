package com.opeshealth.research_ctms.application;

import static org.junit.jupiter.api.Assertions.*;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.research_ctms.application.InteropPartnerRepository.Partner;
import java.time.Instant;
import java.util.*;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class InteropPartnerServiceTest {
    final Map<Long, Partner> rows = new HashMap<>();
    final Map<String, IdempotencyKeys.Prior> keys = new HashMap<>();
    final List<String> audit = new ArrayList<>();
    final InteropPartnerRepository repo = new InteropPartnerRepository() {
        public Partner insert(String t, String n, String pr, String u, boolean act, String a) { var p = new Partner(rows.size() + 1, n, pr, u, act, 1, a, Instant.now(), Instant.now()); rows.put(p.id(), p); return p; }
        public List<Partner> list(String t, long after, int limit) { return rows.values().stream().filter(p -> p.id() > after).limit(limit).toList(); }
        public Optional<Partner> find(String t, long id) { return Optional.ofNullable(rows.get(id)); }
        public Optional<Partner> update(String t, long id, int v, String n, String pr, String u, boolean a) {
            var p = rows.get(id);
            if (p.version() != v) return Optional.empty();
            var q = new Partner(id, n, pr == null ? p.protocol() : pr, u, a, v + 1, p.createdBy(), p.createdAt(), Instant.now());
            rows.put(id, q);
            return Optional.of(q);
        }
    };
    final TenantScopedTransactions tx = new TenantScopedTransactions() { public <T> T execute(TenantContext c, Supplier<T> w) { return w.get(); } };
    final IdempotencyKeys idem = new IdempotencyKeys() {
        public Optional<Prior> find(String t, String k) { return Optional.ofNullable(keys.get(t + k)); }
        public void remember(String t, String k, String h, String r) { keys.put(t + k, new Prior(h, r)); }
    };
    final InteropPartnerService svc = new InteropPartnerService(tx, repo, (c, f, a, at, et, p) -> audit.add(et), idem);
    final TenantContext admin = new TenantContext("t1", Set.of(), "u1", Set.of("admin"), true);
    final TenantContext nurse = new TenantContext("t1", Set.of(), "u2", Set.of("triage_nurse"), true);

    @Test void roleCheckComesBeforeBodyValidation() {
        var e = assertThrows(ResearchException.class, () -> svc.create(nurse, null, null, null, null, null));
        assertEquals(ResearchException.Kind.FORBIDDEN, e.kind());
        assertTrue(rows.isEmpty());
    }
    @Test void createIsIdempotentAndAudited() {
        var a = svc.create(admin, "MPI", "HL7-FHIR-R4", "https://x.example", null, "k1");
        var b = svc.create(admin, "MPI", "HL7-FHIR-R4", "https://x.example", null, "k1");
        assertEquals(a.id(), b.id());
        assertEquals(1, rows.size());
        assertEquals(List.of("research_ctms.interop_partner.created"), audit);
        assertEquals(ResearchException.Kind.IDEMPOTENCY_CONFLICT, assertThrows(ResearchException.class, () -> svc.create(admin, "Other", "HL7-FHIR-R4", "https://x.example", null, "k1")).kind());
    }
    @Test void rejectsNonHttpsAndMissingKey() {
        assertEquals(ResearchException.Kind.INVALID, assertThrows(ResearchException.class, () -> svc.create(admin, "A", "HL7-FHIR-R4", "http://x", null, "k")).kind());
        assertEquals(ResearchException.Kind.INVALID, assertThrows(ResearchException.class, () -> svc.create(admin, "A", "HL7-FHIR-R4", "https://x", null, null)).kind());
    }
    @Test void ifMatchMismatchConflicts() {
        var a = svc.create(admin, "MPI", "HL7-FHIR-R4", "https://x.example", null, "k");
        assertEquals(2, svc.update(admin, a.id(), 1, "MPI", null, "https://y.example", true).version());
        assertEquals(ResearchException.Kind.VERSION_CONFLICT, assertThrows(ResearchException.class, () -> svc.update(admin, a.id(), 1, "MPI", null, "https://z.example", true)).kind());
    }
    @Test void createHonoursActiveAndHashesIt() {
        assertFalse(svc.create(admin, "Off", "HL7-FHIR-R4", "https://o.example", false, "ka").active());
        assertTrue(svc.create(admin, "Default", "HL7-FHIR-R4", "https://d.example", null, "kb").active());
        assertEquals(ResearchException.Kind.IDEMPOTENCY_CONFLICT, assertThrows(ResearchException.class, () -> svc.create(admin, "Off", "HL7-FHIR-R4", "https://o.example", true, "ka")).kind());
    }
    @Test void updatePersistsProtocolAndValidatesIt() {
        var a = svc.create(admin, "MPI", "HL7-FHIR-R4", "https://x.example", null, "k");
        assertEquals("DHIS2-REST", svc.update(admin, a.id(), 1, "MPI", "DHIS2-REST", "https://x.example", true).protocol());
        assertEquals("DHIS2-REST", svc.update(admin, a.id(), 2, "MPI", null, "https://x.example", true).protocol());
        assertEquals(ResearchException.Kind.INVALID, assertThrows(ResearchException.class, () -> svc.update(admin, a.id(), 3, "MPI", "BOGUS", "https://x.example", true)).kind());
        assertEquals(3, rows.get(a.id()).version());
    }
    @Test void dryRunStoresNothing() {
        assertFalse(svc.dryRun(admin, Map.of("resourceType", "Patient")).valid());
        assertTrue(rows.isEmpty());
    }
}
