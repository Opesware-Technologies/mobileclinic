package com.opeshealth.governance.application;

import com.opeshealth.governance.application.GovernanceException.Kind;
import com.opeshealth.governance.domain.AuditEntries.Entry;
import com.opeshealth.governance.domain.AuditEntries.Extra;
import com.opeshealth.governance.domain.AuditEntries.Status;
import com.opeshealth.platform.application.SensitiveReadAudit;
import com.opeshealth.platform.domain.TenantContext;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Activity history (feat/audit-trail): one timeline per entity or per actor that merges the hash-chained audit trail with the sensitive-read log, newest first,
 * cursor-paginated (the cursor carries one position per source). Roles: admin and auditor; facility scope as the caller's. CSV export is audited EXPORT_DATA.
 */
public class AuditActivityService {
    public static final Pattern TYPE = Pattern.compile("^[a-z][a-z0-9_]{1,39}$");
    public static final int CSV_MAX = 1000;

    public enum Source { ALL, AUDIT, READ }

    public record Query(Instant from, Instant to, Set<String> actions, Source source) {}

    /** One merged row. {@code source} audit: sequence/action/status/details/structured fields set; read: recordKind/recordId/access set, action READ_RECORD. */
    public record Item(String source, String id, Instant at, String action, String actorId, String actorRoles, String facilityId, String entityId, String patientId,
                       String recordKind, String access, String status, String details, Long sequence, String beforeJson, String afterJson, String purpose, String deviceId,
                       String appVersion, Instant clientTime) {}

    public record Page(List<Item> items, String nextCursor) {}

    private final AuditService audit;
    private final SensitiveReadAudit reads;

    public AuditActivityService(AuditService audit, SensitiveReadAudit reads) { this.audit = audit; this.reads = reads; }

    public void authorize(TenantContext ctx) { audit.requireActivityRole(ctx); }

    public Page entity(TenantContext ctx, String type, String id, Query q, String cursor, int limit) {
        authorize(ctx);
        if (type == null || !TYPE.matcher(type).matches()) throw new GovernanceException(Kind.NOT_FOUND, "unknown entity type");
        requireId(id, "entity id");
        boolean patient = "patient".equals(type);
        return merge(ctx, q, cursor, limit, null, id, patient ? id : null, patient ? null : id);
    }

    public Page actor(TenantContext ctx, String actorId, Query q, String cursor, int limit) {
        authorize(ctx);
        requireId(actorId, "actor id");
        return merge(ctx, q, cursor, limit, actorId, null, null, null);
    }

    /** Audits an export of {@code rows} activity rows (call after building the CSV, before returning it). */
    public void auditExport(TenantContext ctx, String kind, String subject, int rows) {
        audit.record(ctx, null, "EXPORT_DATA", subject, "Exported " + rows + " " + kind + " rows as CSV",
                Status.SUCCESS, new Extra(null, "{\"kind\":\"" + kind + "\",\"format\":\"csv\",\"rows\":" + rows + "}", null, null, null, null));
    }

    private Page merge(TenantContext ctx, Query q, String cursor, int limit, String actorId, String entityId, String readPatientId, String readRecordId) {
        int n = Math.max(1, Math.min(limit, CSV_MAX));
        String[] cur = decode(cursor);
        boolean wantAudit = q.source() != Source.READ && !"x".equals(cur[0]);
        boolean wantRead = q.source() != Source.AUDIT && !"x".equals(cur[1]) && (q.actions() == null || q.actions().isEmpty() || q.actions().contains("READ_RECORD"));
        Set<String> auditActions = q.actions() == null ? null : new LinkedHashSet<>(q.actions());
        if (auditActions != null) { auditActions.remove("READ_RECORD"); if (auditActions.isEmpty() && !q.actions().isEmpty()) wantAudit = false; }
        List<Item> a = new ArrayList<>(), r = new ArrayList<>();
        String aNext = null, rNext = null;
        if (wantAudit) {
            Long before = "*".equals(cur[0]) ? null : parseSeq(cur[0]);
            var p = audit.activity(ctx, actorId, entityId, auditActions, q.from(), q.to(), before, n);
            for (Entry e : p.items()) a.add(item(e));
            aNext = p.nextCursor();
        }
        if (wantRead) {
            Set<String> scope = ctx.allowedFacilityIds().contains(TenantContext.ALL_FACILITIES) ? null : ctx.allowedFacilityIds();
            try {
                var p = reads.readsFor(ctx, readPatientId, actorId, readRecordId, q.from(), q.to(), scope, "*".equals(cur[1]) ? null : cur[1], n);
                for (var e : p.items()) r.add(new Item("read", e.id(), e.viewedAt(), "READ_RECORD", e.actorId(), e.actorRoles(), e.facilityId(), e.recordId(), e.patientId(), e.recordKind(), e.access(),
                        null, null, null, null, null, null, null, null, null));
                rNext = p.nextCursor();
            } catch (SensitiveReadAudit.AuditException ex) {
                throw new GovernanceException(ex.kind() == SensitiveReadAudit.AuditException.Kind.FORBIDDEN ? Kind.FORBIDDEN : Kind.INVALID, ex.getMessage());
            }
        }
        List<Item> all = new ArrayList<>(a);
        all.addAll(r);
        all.sort(Comparator.comparing(Item::at).reversed().thenComparing(Item::source).thenComparing(Item::id, Comparator.reverseOrder()));
        List<Item> page = all.size() > n ? all.subList(0, n) : all;
        String na = position(page, a, "audit", wantAudit ? cur[0] : "x", aNext, i -> Long.toString(i.sequence()));
        String nr = position(page, r, "read", wantRead ? cur[1] : "x", rNext, i -> i.at() + "|" + i.id());
        String next = "x".equals(na) && "x".equals(nr) ? null : Base64.getUrlEncoder().withoutPadding().encodeToString((na + "\n" + nr).getBytes(StandardCharsets.UTF_8));
        return new Page(List.copyOf(page), next);
    }

    /** Next position of one source: its last consumed row; exhausted ("x") when everything fetched was consumed and the source had no more. */
    private static String position(List<Item> page, List<Item> fetched, String source, String prev, String sourceNext, java.util.function.Function<Item, String> pos) {
        if ("x".equals(prev)) return "x";
        Item last = null;
        int used = 0;
        for (Item i : page) if (i.source().equals(source)) { last = i; used++; }
        if (used == fetched.size() && sourceNext == null) return "x";
        return last == null ? prev : pos.apply(last);
    }

    private static Item item(Entry e) {
        Extra x = e.extra();
        return new Item("audit", e.id(), e.occurredAt(), e.action(), e.actorId(), e.actorRoles(), e.facilityId(), e.entityId(), null, null, null, e.status().db(), e.details(), e.seq(),
                x.beforeJson(), x.afterJson(), x.purpose(), x.deviceId(), x.appVersion(), x.clientTime());
    }

    private static String[] decode(String cursor) {
        if (cursor == null || cursor.isBlank()) return new String[] {"*", "*"};
        try {
            String s = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String[] p = s.split("\n", -1);
            if (p.length != 2 || p[0].isEmpty() || p[1].isEmpty() || p[0].length() > 300 || p[1].length() > 300) throw new IllegalArgumentException();
            return p;
        } catch (IllegalArgumentException e) {
            throw new GovernanceException(Kind.INVALID, "invalid cursor");
        }
    }

    private static Long parseSeq(String s) {
        try { return Long.parseLong(s); } catch (NumberFormatException e) { throw new GovernanceException(Kind.INVALID, "invalid cursor"); }
    }

    private static void requireId(String id, String what) {
        if (id == null || id.isBlank() || id.length() > 200) throw new GovernanceException(Kind.INVALID, "invalid " + what);
    }

    // ---- CSV ---------------------------------------------------------------------------------------------------------------
    public static String csv(List<Item> items) {
        StringBuilder b = new StringBuilder("source,id,at,action,actorId,actorRoles,facilityId,entityId,patientId,recordKind,access,status,sequence,purpose,deviceId,appVersion,clientTime,before,after,details\n");
        for (Item i : items) {
            Object[] row = {i.source(), i.id(), i.at(), i.action(), i.actorId(), i.actorRoles(), i.facilityId(), i.entityId(), i.patientId(), i.recordKind(), i.access(), i.status(), i.sequence(),
                    i.purpose(), i.deviceId(), i.appVersion(), i.clientTime(), i.beforeJson(), i.afterJson(), i.details()};
            for (int k = 0; k < row.length; k++) { if (k > 0) b.append(','); b.append(cell(row[k])); }
            b.append('\n');
        }
        return b.toString();
    }

    /** RFC 4180 quoting plus formula-injection guard (a leading = + - @ tab or CR is prefixed with an apostrophe). */
    public static String cell(Object o) {
        if (o == null) return "";
        String s = o.toString();
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r") || s.startsWith("'")) s = "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }
}
