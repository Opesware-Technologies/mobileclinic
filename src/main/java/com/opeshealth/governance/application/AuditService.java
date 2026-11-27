package com.opeshealth.governance.application;

import com.opeshealth.governance.application.AuditRepository.Head;
import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.application.GovernanceRepository.Page;
import com.opeshealth.governance.domain.AuditEntries;
import com.opeshealth.governance.domain.AuditEntries.*;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Appends to and reads the tamper-evident audit trail. Reads: tenant chain = admin; platform chain = saas_admin only (TypeScript showed the global audit only
 * in the SaaS console). Appends need no role (every actor's action is logged) but are always attributed to the authenticated actor.
 */
public class AuditService implements AuditTrail {
    public static final Set<String> READ_ROLES = Set.of("admin");
    public static final Set<String> PLATFORM_READ_ROLES = Set.of("saas_admin");
    /** Activity views (entity / actor history), disclosure reports, exports: admin and the read-only auditor role. */
    public static final Set<String> ACTIVITY_ROLES = Set.of("admin", "auditor");
    private static final java.util.regex.Pattern TOKEN = java.util.regex.Pattern.compile("^[A-Za-z0-9_.:@/+#-]{0,120}$");
    private static final tools.jackson.databind.json.JsonMapper JSON = tools.jackson.databind.json.JsonMapper.builder().build();
    private static final int VERIFY_BATCH = 500;

    private final TenantScopedTransactions tx;
    private final AuditRepository repo;
    private final Clock clock;

    public AuditService(TenantScopedTransactions tx, AuditRepository repo, Clock clock) {
        this.tx = tx; this.repo = repo; this.clock = clock;
    }

    // ---- append (port) ----------------------------------------------------------------------------------------------------
    @Override
    public Entry record(TenantContext ctx, String facilityId, String action, String entityId, String details, Status status) {
        if (facilityId != null && !ctx.canAccessFacility(facilityId)) throw new GovernanceException(Kind.FACILITY_FORBIDDEN, "facility not permitted");
        return append(ctx, Chain.TENANT, facilityId, null, action, entityId, details, status == null ? Status.SUCCESS : status);
    }

    @Override
    public Entry record(TenantContext ctx, String facilityId, String action, String entityId, String details, Status status, Extra extra) {
        if (facilityId != null && !ctx.canAccessFacility(facilityId)) throw new GovernanceException(Kind.FACILITY_FORBIDDEN, "facility not permitted");
        Extra x = normalise(extra);
        String roles = ctx.roles().stream().sorted().collect(Collectors.joining(","));
        return chainAppendV2(ctx, facilityId, ctx.actorId(), roles.length() > 200 ? roles.substring(0, 200) : roles, action, entityId, details, status == null ? Status.SUCCESS : status, x);
    }

    /** Validates and canonicalises the structured fields: JSON objects whose values are short tokens (ids, codes), numbers, booleans, null or arrays of those. */
    static Extra normalise(Extra e) {
        if (e == null) return Extra.NONE;
        String purpose = e.purpose() == null || e.purpose().isBlank() ? null : e.purpose().strip();
        return valid(() -> new Extra(changeJson(e.beforeJson(), "before"), changeJson(e.afterJson(), "after"), purpose, blank(e.deviceId()), blank(e.appVersion()),
                e.clientTime() == null ? null : e.clientTime().truncatedTo(ChronoUnit.MICROS)));
    }

    static String changeJson(String raw, String what) {
        if (raw == null || raw.isBlank()) return null;
        tools.jackson.databind.JsonNode n;
        try { n = JSON.readTree(raw); } catch (RuntimeException ex) { throw new GovernanceException(Kind.INVALID, what + " must be a JSON object"); }
        if (n == null || !n.isObject()) throw new GovernanceException(Kind.INVALID, what + " must be a JSON object");
        if (n.size() > 40) throw new GovernanceException(Kind.INVALID, what + " has too many fields");
        for (String k : n.propertyNames()) {
            if (!k.matches("[A-Za-z][A-Za-z0-9_]{0,59}")) throw new GovernanceException(Kind.INVALID, what + " field names must be identifiers");
            tools.jackson.databind.JsonNode v = n.get(k);
            if (v.isArray()) { if (v.size() > 50) throw new GovernanceException(Kind.INVALID, what + "." + k + " is too long"); for (var i : v) scalar(i, what + "." + k); }
            else scalar(v, what + "." + k);
        }
        String out = JSON.writeValueAsString(n);   // compact canonical text: exactly what is stored and hashed
        if (out.length() > 4000) throw new GovernanceException(Kind.INVALID, what + " is limited to 4000 characters");
        return out;
    }

    private static void scalar(tools.jackson.databind.JsonNode v, String what) {
        if (v.isNull() || v.isBoolean() || v.isNumber()) return;
        if (v.isString() && TOKEN.matcher(v.asString()).matches()) return;
        throw new GovernanceException(Kind.INVALID, what + " must be an id or code (no free text)");
    }

    private Entry chainAppendV2(TenantContext ctx, String facilityId, String actorId, String actorRoles, String action, String entityId, String details, Status status, Extra x) {
        return tx.execute(ctx, () -> {
            Head head = repo.lockHead(ctx.tenantId(), Chain.TENANT);
            long seq = head.lastSeq() + 1;
            Instant at = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Entry e = valid(() -> AuditEntries.sealV2(UUID.randomUUID().toString(), Chain.TENANT, seq, at, blank(facilityId), null, actorId, actorRoles, action, blank(entityId),
                    details == null ? null : details.trim(), status, null, head.lastHash(), x));
            repo.append(ctx.tenantId(), e, new Head(seq, e.entryHash()));
            return e;
        });
    }

    // ---- activity (entity / actor history) ----------------------------------------------------------------------------------
    public void requireActivityRole(TenantContext ctx) { requireRole(ctx, ACTIVITY_ROLES); }

    /** Tenant-chain entries for one entity or one actor, newest first, within the caller's facilities. */
    public Page<Entry> activity(TenantContext ctx, String actorId, String entityId, Set<String> actions, Instant from, Instant to, Long beforeSeq, int limit) {
        requireRole(ctx, ACTIVITY_ROLES);
        Set<String> scope = ctx.allowedFacilityIds().contains(TenantContext.ALL_FACILITIES) ? null : ctx.allowedFacilityIds();
        return tx.execute(ctx, () -> repo.activity(ctx.tenantId(), actorId, entityId, actions, from, to, scope, beforeSeq, Math.max(1, Math.min(limit, 1000))));
    }

    /** Tenant-chain entries naming a patient (for the patient's own access log); no role check: the caller (portal) has checked the patient link. */
    public java.util.List<Entry> entriesForPatientPortal(TenantContext ctx, String patientId, Long beforeSeq, int limit) {
        return tx.execute(ctx, () -> repo.activity(ctx.tenantId(), null, patientId, null, null, null, null, beforeSeq, Math.max(1, Math.min(limit, 100))).items());
    }

    // ---- daily signed chain-head anchor ------------------------------------------------------------------------------------
    /** Signs the current head of {@code chain} with HMAC-SHA256 and stores it for {@code day} (no-op when that day already has an anchor). */
    public AuditRepository.Anchor anchor(TenantContext ctx, Chain chain, java.time.LocalDate day, byte[] key, String keyId) {
        return tx.execute(ctx, () -> {
            Head head = repo.lockHead(ctx.tenantId(), chain);
            String mac = anchorMac(key, ctx.tenantId(), chain, day, head);
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            repo.anchor(ctx.tenantId(), chain, day, head, mac, keyId, now);
            return repo.anchors(ctx.tenantId(), chain, 1).stream().findFirst().orElse(new AuditRepository.Anchor(day, head.lastSeq(), head.lastHash(), mac, keyId, now));
        });
    }

    public static String anchorMac(byte[] key, String tenantId, Chain chain, java.time.LocalDate day, Head head) {
        try {
            javax.crypto.Mac m = javax.crypto.Mac.getInstance("HmacSHA256");
            m.init(new javax.crypto.spec.SecretKeySpec(key, "HmacSHA256"));
            String msg = "opes-audit-anchor-v1|" + tenantId + "|" + chain.db() + "|" + day + "|" + head.lastSeq() + "|" + head.lastHash();
            return java.util.HexFormat.of().formatHex(m.doFinal(msg.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public Entry recordPlatform(TenantContext ctx, String action, String facilityId, String facilityName, String details) {
        requireRole(ctx, PLATFORM_READ_ROLES);
        return append(ctx, Chain.PLATFORM, facilityId, facilityName, action, null, details, Status.SUCCESS);
    }

    @Override
    public Entry recordPlatformRefused(TenantContext ctx, String action, String facilityId, String facilityName, String details) {
        requireRole(ctx, PLATFORM_READ_ROLES);
        return append(ctx, Chain.PLATFORM, facilityId, facilityName, action, null, details, Status.FAILURE);
    }

    private Entry append(TenantContext ctx, Chain chain, String facilityId, String facilityName, String action, String entityId, String details, Status status) {
        String roles = ctx.roles().stream().sorted().collect(Collectors.joining(","));
        return chainAppend(ctx, chain, null, facilityId, facilityName, ctx.actorId(), roles.length() > 200 ? roles.substring(0, 200) : roles, action, entityId, details, status, null, null, null);
    }

    /**
     * Legacy import (D212) only; package-private so no other module can attribute an entry to anyone but its authenticated actor. Appends through the SAME
     * locked-head chain path as live entries: the server assigns id, sequence, previous hash and entry hash; only the historical time, the legacy actor
     * ({@code legacy:<id>} plus display name), the legacy ip address and the legacy id are taken from the export. Must run inside the importer's transaction.
     */
    Entry appendLegacy(TenantContext ctx, Chain chain, Instant occurredAt, String facilityId, String facilityName, String actorId, String actorRoles, String action, String entityId,
                       String details, Status status, String ipAddress, String legacyId, String legacyActorName) {
        if (occurredAt == null || legacyId == null || legacyId.isBlank()) throw new GovernanceException(Kind.INVALID, "legacy entries need a time and a legacy id");
        if (actorId == null || !actorId.startsWith("legacy:")) throw new GovernanceException(Kind.INVALID, "a legacy actor must be prefixed legacy:");
        return chainAppend(ctx, chain, occurredAt.truncatedTo(ChronoUnit.MICROS), facilityId, facilityName, actorId, actorRoles, action, entityId, details, status, ipAddress, legacyId, legacyActorName);
    }

    /** The one chain-append path: lock head, seal with the head's hash, insert, advance head. {@code occurredAt == null} = now. */
    private Entry chainAppend(TenantContext ctx, Chain chain, Instant occurredAt, String facilityId, String facilityName, String actorId, String actorRoles, String action, String entityId,
                              String details, Status status, String ipAddress, String legacyId, String legacyActorName) {
        return tx.execute(ctx, () -> {
            Head head = repo.lockHead(ctx.tenantId(), chain);
            long seq = head.lastSeq() + 1;
            Instant at = occurredAt != null ? occurredAt : Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Entry e = valid(() -> AuditEntries.seal(UUID.randomUUID().toString(), chain, seq, at, blank(facilityId), blank(facilityName),
                    actorId, actorRoles, action, blank(entityId), details == null ? null : details.trim(), status, blank(ipAddress), head.lastHash(), legacyId, legacyActorName));
            repo.append(ctx.tenantId(), e, new Head(seq, e.entryHash()));
            return e;
        });
    }

    // ---- read --------------------------------------------------------------------------------------------------------------
    public Page<Entry> list(TenantContext ctx, Chain chain, String action, Status status, String actorId, String entityId, String cursor, int limit) {
        requireRole(ctx, chain == Chain.TENANT ? READ_ROLES : PLATFORM_READ_ROLES);
        Set<String> scope = chain == Chain.PLATFORM || ctx.allowedFacilityIds().contains(TenantContext.ALL_FACILITIES) ? null : ctx.allowedFacilityIds();
        return tx.execute(ctx, () -> repo.page(ctx.tenantId(), chain, action, status, actorId, entityId, scope, cursor, Math.max(1, Math.min(limit, 200))));
    }

    public Entry get(TenantContext ctx, Chain chain, String id) {
        requireRole(ctx, chain == Chain.TENANT ? READ_ROLES : PLATFORM_READ_ROLES);
        try { UUID.fromString(id); } catch (IllegalArgumentException ex) { throw new GovernanceException(Kind.NOT_FOUND, "audit entry not found"); }
        return tx.execute(ctx, () -> {
            Entry e = repo.find(ctx.tenantId(), id, chain).orElseThrow(() -> new GovernanceException(Kind.NOT_FOUND, "audit entry not found"));
            if (chain == Chain.TENANT && !ctx.canAccessFacility(e.facilityId())) throw new GovernanceException(Kind.NOT_FOUND, "audit entry not found");
            return e;
        });
    }

    /** Recomputes the whole chain: every link, every hash, sequence continuity and the head. Needs the whole tenant (all facilities). */
    public Verification verify(TenantContext ctx, Chain chain) {
        requireRole(ctx, chain == Chain.TENANT ? READ_ROLES : PLATFORM_READ_ROLES);
        if (chain == Chain.TENANT && !ctx.allowedFacilityIds().contains(TenantContext.ALL_FACILITIES)) throw new GovernanceException(Kind.FACILITY_FORBIDDEN, "verification needs access to every facility");
        return tx.execute(ctx, () -> {
            repo.lockHead(ctx.tenantId(), chain); // same lock appenders take: consistent view of chain and head
            String prev = AuditEntries.GENESIS_HASH;
            long expectedSeq = 1, count = 0;
            while (true) {
                var batch = repo.scan(ctx.tenantId(), chain, expectedSeq - 1, VERIFY_BATCH);
                if (batch.isEmpty()) break;
                for (Entry e : batch) {
                    if (e.seq() != expectedSeq) return new Verification(false, count, expectedSeq, "sequence gap or reorder");
                    if (!e.prevHash().equals(prev)) return new Verification(false, count, e.seq(), "previous-hash link broken");
                    if (!e.entryHash().equals(e.expectedHash())) return new Verification(false, count, e.seq(), "entry content does not match its hash");
                    prev = e.entryHash();
                    expectedSeq++;
                    count++;
                }
            }
            Head head = repo.head(ctx.tenantId(), chain).orElse(new Head(0, AuditEntries.GENESIS_HASH));
            if (head.lastSeq() != count || !head.lastHash().equals(prev)) return new Verification(false, count, count + 1, "chain head does not match the last entry (entries removed or head altered)");
            return new Verification(true, count, null, null);
        });
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (AuditValidationException e) {
            throw new GovernanceException(Kind.INVALID, e.getMessage());
        }
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new GovernanceException(Kind.FORBIDDEN, "role not permitted");
    }
}
