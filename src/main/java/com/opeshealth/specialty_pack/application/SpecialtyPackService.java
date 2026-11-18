package com.opeshealth.specialty_pack.application;

import com.opeshealth.specialty_pack.domain.SpecialtyPack.*;
import com.opeshealth.specialty_pack.domain.SpecialtyRules;
import com.opeshealth.specialty_pack.domain.CapChecklist;
import com.opeshealth.specialty_pack.domain.SpecialtyRules.RuleDef;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Standards-based typed depth for modules 13, 15, 25, 26, 27, 30, 31 (D5500). Role is checked before the body; the tenant by RLS; the facility on every call and on every idempotent replay; creation is idempotent
 * (Idempotency-Key), review and configuration are guarded by If-Match; every write is audited with ids and codes only (never inputs). Score, band and flags are computed server side from a published rule and the
 * clinic's configured parameters ({@link SpecialtyRules}); a client value for them is never accepted. The parameters used are stored with the assessment so a later change never rewrites history.
 */
public class SpecialtyPackService {
    /** Placeholder roles (docs/CLINICAL_REVIEW_TODO.md): to be confirmed by the clinic owner. Same as the register modules they extend. */
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> WRITE_ROLES = Set.of("admin", "clinician");
    public static final Set<String> REVIEW_ROLES = Set.of("admin", "clinician");
    public static final Set<String> CONFIG_ROLES = Set.of("admin");

    public record AssessmentInput(String facilityId, String ruleCode, String subjectRef, Map<String, Object> inputs) {}

    private final TenantScopedTransactions tx;
    private final SpecialtyPackRepository repo;
    private final SpecialtyPackEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public SpecialtyPackService(TenantScopedTransactions tx, SpecialtyPackRepository repo, SpecialtyPackEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public SpecialtyPackService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public void authorizeRead(TenantContext ctx) { requireRole(ctx, READ_ROLES); }
    public void authorizeWrite(TenantContext ctx) { requireRole(ctx, WRITE_ROLES); }
    public void authorizeReview(TenantContext ctx) { requireRole(ctx, REVIEW_ROLES); }
    public void authorizeConfig(TenantContext ctx) { requireRole(ctx, CONFIG_ROLES); }

    /** The published rules of a module with their standard and edition, and the clinic's current parameters (the owner's verification and configuration list). */
    public record Standards(List<Rule> rules, List<RuleConfig> configs, List<Checklist> checklists) {}

    public Standards standards(TenantContext ctx, String module) {
        requireRole(ctx, READ_ROLES);
        List<Rule> rules = SpecialtyRules.forModule(module).stream().map(RuleDef::rule).toList();
        return tx.execute(ctx, () -> new Standards(rules, repo.configs(ctx.tenantId(), module), "anatomic_pathology".equals(module) ? repo.checklists(ctx.tenantId()) : List.of()));
    }

    /** Sets the clinic parameters of one rule. If-Match is the current version (0 when none exists yet). */
    public RuleConfig configure(TenantContext ctx, String module, String ruleCode, Long ifMatch, Map<String, String> params) {
        requireRole(ctx, CONFIG_ROLES);
        if (ifMatch == null) throw invalid("If-Match header is required (0 when the rule has no configuration yet)");
        RuleDef def = ruleOf(module, ruleCode);
        if (params == null || params.isEmpty()) throw invalid("params are required");
        Map<String, String> clean = new LinkedHashMap<>();
        for (var e : params.entrySet()) {
            String k = e.getKey(), v = e.getValue();
            if (!def.rule().params().contains(k)) throw invalid("unknown parameter: " + k);
            if (v == null || v.isBlank() || v.length() > 60) throw invalid(k + " must be 1 to 60 characters");
            if (!def.textParams().contains(k)) {
                try { new BigDecimal(v.trim()); } catch (NumberFormatException ex) { throw invalid(k + " must be a number"); }
            }
            clean.put(k, v.trim());
        }
        return tx.execute(ctx, () -> {
            var cur = repo.findConfig(ctx.tenantId(), module, ruleCode);
            long have = cur.map(RuleConfig::version).orElse(0L);
            if (have != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + have);
            Map<String, String> merged = new LinkedHashMap<>(cur.map(RuleConfig::params).orElse(Map.of()));
            merged.putAll(clean);
            RuleConfig next = new RuleConfig(module, ruleCode, merged, ctx.actorId(), now(), have + 1);
            if (!repo.saveConfig(ctx.tenantId(), next, have)) throw new Failure(Kind.VERSION_CONFLICT, "configuration changed concurrently");
            audit.record(ctx, null, "GENERATE_DOCUMENT", module + "/" + ruleCode, "Specialty rule parameters set for " + ruleCode + " (" + clean.size() + " value(s), version " + next.version() + ")");
            return next;
        });
    }

    /** Imports (or replaces, If-Match = current version, 0 when new) a CAP checklist definition. The definition is validated structurally ({@link CapChecklist}); an earlier version stays referenced by the reports that used it. */
    public Checklist importChecklist(TenantContext ctx, String code, Long ifMatch, Map<String, Object> definition) {
        requireRole(ctx, CONFIG_ROLES);
        if (ifMatch == null) throw invalid("If-Match header is required (0 when the checklist is new)");
        if (code == null || !code.matches("^[a-z][a-z0-9_]{0,79}$")) throw invalid("checklist code must be lower-case letters, digits and underscores (max 80)");
        CapChecklist.Parsed parsed;
        try { parsed = CapChecklist.validate(definition); } catch (IllegalArgumentException ex) { throw invalid(ex.getMessage()); }
        return tx.execute(ctx, () -> {
            long have = repo.findChecklist(ctx.tenantId(), code).map(Checklist::version).orElse(0L);
            if (have != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + have);
            Checklist next = new Checklist(code, parsed.protocol(), parsed.version(), definition, ctx.actorId(), now(), have + 1);
            if (!repo.saveChecklist(ctx.tenantId(), next, have)) throw new Failure(Kind.VERSION_CONFLICT, "checklist changed concurrently");
            audit.record(ctx, null, "GENERATE_DOCUMENT", "checklist/" + code, "Checklist definition imported " + code + " (" + parsed.questionCount() + " question(s), version " + next.version() + ")");
            return next;
        });
    }

    public Assessment record(TenantContext ctx, String module, AssessmentInput in, String idempotencyKey) {
        requireRole(ctx, WRITE_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw invalid("Idempotency-Key header is required");
        if (in == null) throw invalid("body is required");
        String facility = text(in.facilityId(), 64, "facilityId");
        String code = text(in.ruleCode(), 80, "ruleCode");
        RuleDef def = ruleOf(module, code);
        String subject = in.subjectRef() == null || in.subjectRef().isBlank() ? null : text(in.subjectRef(), 200, "subjectRef");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("specialty_pack|" + module + "|" + canonical(in));
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Assessment replayed = repo.find(ctx.tenantId(), module, prior.get().resultId(), false).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                requireFacility(ctx, replayed.facilityId());                                       // facility re-check on replay
                return replayed;
            }
            requireFacility(ctx, facility);
            Map<String, String> cfg = repo.findConfig(ctx.tenantId(), module, code).map(RuleConfig::params).orElse(Map.of());
            Map<String, Object> definition = null;
            Map<String, String> used = new LinkedHashMap<>(cfg);
            if (def.checklist()) {
                String chkCode = in.inputs() != null && in.inputs().get("checklistCode") instanceof String c ? c : null;
                if (chkCode == null) throw invalid("checklistCode is required");
                Checklist chk = repo.findChecklist(ctx.tenantId(), chkCode).orElseThrow(() -> new Failure(Kind.STATE_CONFLICT, "checklist not imported by the clinic: " + chkCode));
                definition = chk.definition();
                used.put("checklistCode", chk.code());
                used.put("checklistVersion", chk.protocolVersion());
            }
            Evaluation e;
            try { e = def.evaluate(in.inputs(), new SpecialtyRules.Params(cfg, definition)); }
            catch (IllegalArgumentException ex) { throw invalid(ex.getMessage()); }
            catch (NotConfigured ex) { throw new Failure(Kind.STATE_CONFLICT, ex.getMessage()); }
            Instant now = now();
            Assessment a = new Assessment(UUID.randomUUID().toString(), facility, module, code, subject, in.inputs(), used, e.score(), e.band(), e.flags(), e.details(), e.edition() != null ? e.edition() : def.rule().edition(), Status.RECORDED,
                    ctx.actorId(), now, null, null, null, now, 1);
            repo.insert(ctx.tenantId(), a);
            audit.record(ctx, facility, "GENERATE_DOCUMENT", a.id(), "Specialty assessment " + a.id() + " (" + module + "/" + code + ", band " + a.band() + ", " + a.flags().size() + " flag(s))");
            publish(ctx, a, "recorded");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, a.id());
            return a;
        });
    }

    public Assessment get(TenantContext ctx, String module, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> load(ctx, module, id, false));
    }

    public SpecialtyPackRepository.Page list(TenantContext ctx, String module, String ruleCode, Status status, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.page(ctx.tenantId(), module, ruleCode, status, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    /** recorded -> reviewed, once. A flagged assessment needs a review note. */
    public Assessment review(TenantContext ctx, String module, String id, Long ifMatch, String note) {
        requireRole(ctx, REVIEW_ROLES);
        if (ifMatch == null) throw invalid("If-Match header is required");
        String n = note == null || note.isBlank() ? null : text(note, 2000, "note");
        return tx.execute(ctx, () -> {
            Assessment cur = load(ctx, module, id, true);
            if (cur.version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.version());
            if (cur.status() != Status.RECORDED) throw new Failure(Kind.STATE_CONFLICT, "the assessment was already reviewed");
            if (!cur.flags().isEmpty() && n == null) throw invalid("a review note is required for a flagged assessment");
            Assessment next = cur.reviewed(ctx.actorId(), now(), n);
            if (!repo.markReviewed(ctx.tenantId(), next, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "assessment changed concurrently");
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "Specialty assessment " + id + " reviewed");
            publish(ctx, next, "reviewed");
            return next;
        });
    }

    // ---- helpers ------------------------------------------------------------------------------------------------------------------
    private static RuleDef ruleOf(String module, String code) {
        RuleDef def = SpecialtyRules.ALL.get(code);
        if (def == null || !def.rule().module().equals(module)) throw invalid("unknown rule " + code + " for module " + module);
        return def;
    }

    private Assessment load(TenantContext ctx, String module, String id, boolean forUpdate) {
        Assessment a = repo.find(ctx.tenantId(), module, id, forUpdate).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "assessment not found"));
        requireFacility(ctx, a.facilityId());
        return a;
    }

    private void publish(TenantContext ctx, Assessment a, String what) {
        events.publish(ctx, a.facilityId(), a.id(), a.module() + ".assessment." + what,
                "{\"assessmentId\":\"" + a.id() + "\",\"module\":\"" + a.module() + "\",\"rule\":\"" + a.ruleCode() + "\",\"band\":\"" + a.band() + "\",\"flags\":" + a.flags().size() + ",\"event\":\"" + what + "\"}");
    }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static String text(String v, int max, String what) {
        if (v == null || v.isBlank()) throw invalid(what + " is required");
        if (v.length() > max) throw invalid(what + " too long (max " + max + ")");
        return v;
    }

    /** The request in a canonical form for the idempotency hash: object keys sorted at every depth and numbers by value, so the same JSON sent with another key order (a retry) hashes the same. */
    static String canonical(AssessmentInput in) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("facilityId", in.facilityId()); m.put("ruleCode", in.ruleCode()); m.put("subjectRef", in.subjectRef()); m.put("inputs", in.inputs());
        StringBuilder sb = new StringBuilder();
        canonical(m, sb);
        return sb.toString();
    }

    private static void canonical(Object o, StringBuilder sb) {
        if (o instanceof Map<?, ?> map) {
            java.util.TreeMap<String, Object> sorted = new java.util.TreeMap<>();
            for (var e : map.entrySet()) sorted.put(String.valueOf(e.getKey()), e.getValue());
            sb.append('{');
            boolean first = true;
            for (var e : sorted.entrySet()) {
                if (!first) sb.append(',');
                first = false;
                quote(e.getKey(), sb);
                sb.append(':');
                canonical(e.getValue(), sb);
            }
            sb.append('}');
        } else if (o instanceof Iterable<?> l) {                                                    // list order is part of the request
            sb.append('[');
            boolean first = true;
            for (Object x : l) { if (!first) sb.append(','); first = false; canonical(x, sb); }
            sb.append(']');
        } else if (o instanceof Number n) {
            String s;
            try { BigDecimal b = new BigDecimal(n.toString()); s = b.signum() == 0 ? "0" : b.stripTrailingZeros().toPlainString(); } catch (NumberFormatException ex) { s = n.toString(); }
            sb.append(s);
        } else if (o instanceof String s) quote(s, sb);
        else sb.append(o);                                                                          // true, false, null
    }

    private static void quote(String s, StringBuilder sb) {
        sb.append('"').append(s.replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static Failure invalid(String m) { return new Failure(Kind.INVALID, m); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }
}
