package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Claims register (module 52), modelled on HL7 FHIR R4 (4.0.1) Claim and ClaimResponse, with export to FHIR JSON. Lifecycle: draft -> active (submitted through a PayerConnector; only the deterministic
 * mock adapter exists) -> cancelled | entered-in-error. Submitted content is frozen (database trigger); responses are insert-only. Roles: create = admin; submit/cancel = admin|cashier; read/export = admin|cashier|saas_admin.
 */
public class ClaimService {
    public static final Set<String> WRITE_ROLES = Set.of("admin", "cashier");
    /** Creating a claim reads the patient (patient_access allows that to admin and clinician only), so creation is admin; submit and close also allow the cashier. */
    public static final Set<String> CREATE_ROLES = Set.of("admin");
    public static final Set<String> READ_ROLES = Set.of("admin", "cashier", "saas_admin", "accountant");
    public static final Set<String> TYPES = Set.of("institutional", "oral", "pharmacy", "professional", "vision");
    public static final Set<String> USES = Set.of("claim", "preauthorization", "predetermination");
    public static final Set<String> PRIORITIES = Set.of("stat", "normal", "deferred");

    public record DiagnosisIn(String code, String system) {}
    public record ItemIn(String code, String system, String display, int quantity, long unitPriceXaf) {}
    public record ClaimIn(String patientId, String invoiceId, String type, String use, String priority, String insurerName, String policyId, List<DiagnosisIn> diagnoses, List<ItemIn> items) {}
    public record Claim(String id, String facilityId, String claimNumber, String patientId, String invoiceId, String status, String type, String use, String priority, String insurerName, String policyId, long totalXaf,
                        String diagnosesJson, String itemsJson, String createdBy, Instant createdAt, long version) {}
    public record ClaimResponse(String id, String claimId, String status, String outcome, String disposition, long paymentXaf, String adjudicationJson, String source, String recordedBy, Instant createdAt) {}

    private AuditRecorder audit = AuditRecorder.NONE;
    private final TenantScopedTransactions tx;
    private final JdbcTemplate jdbc;
    private final PayerConnector payer;
    private final PatientDirectory patients;
    private final IdempotencyKeys idempotency;
    private final JsonMapper json;
    private final Clock clock;

    public ClaimService(TenantScopedTransactions tx, JdbcTemplate jdbc, PayerConnector payer, PatientDirectory patients, IdempotencyKeys idempotency, JsonMapper json, Clock clock) {
        this.tx = tx; this.jdbc = jdbc; this.payer = payer; this.patients = patients; this.idempotency = idempotency; this.json = json; this.clock = clock;
    }

    public ClaimService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a); return this; }

    private static final String CCOLS = "id, facility_id, claim_number, patient_id, invoice_id, fhir_status, claim_type, claim_use, priority, insurer_name, policy_id, total_xaf, diagnoses::text d, items::text i, created_by, created_at, version";
    private static final org.springframework.jdbc.core.RowMapper<Claim> CMAP = (rs, n) -> new Claim(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9),
            rs.getString(10), rs.getString(11), rs.getLong(12), rs.getString(13), rs.getString(14), rs.getString(15), rs.getTimestamp(16).toInstant(), rs.getLong(17));
    private static final org.springframework.jdbc.core.RowMapper<ClaimResponse> RMAP = (rs, n) -> new ClaimResponse(rs.getString("id"), rs.getString("claim_id"), rs.getString("fhir_status"), rs.getString("outcome"), rs.getString("disposition"),
            rs.getLong("payment_xaf"), rs.getString("adj"), rs.getString("source"), rs.getString("recorded_by"), rs.getTimestamp("created_at").toInstant());
    private static final String RCOLS = "id, claim_id, fhir_status, outcome, disposition, payment_xaf, adjudication::text adj, source, recorded_by, created_at";

    public Claim create(TenantContext ctx, ClaimIn in, String key) {
        requireRole(ctx, CREATE_ROLES);
        if (in == null || blank(in.patientId()) || blank(in.insurerName())) throw new RevenueException(Kind.INVALID, "patientId and insurerName are required");
        if (!TYPES.contains(in.type())) throw new RevenueException(Kind.INVALID, "type must be a FHIR R4 claim-type (institutional, oral, pharmacy, professional, vision)");
        String use = in.use() == null ? "claim" : in.use();
        String pr = in.priority() == null ? "normal" : in.priority();
        if (!USES.contains(use)) throw new RevenueException(Kind.INVALID, "use must be claim, preauthorization or predetermination");
        if (!PRIORITIES.contains(pr)) throw new RevenueException(Kind.INVALID, "priority must be stat, normal or deferred");
        if (in.items() == null || in.items().isEmpty() || in.items().size() > 200) throw new RevenueException(Kind.INVALID, "1-200 items are required");
        if (in.diagnoses() == null || in.diagnoses().isEmpty()) throw new RevenueException(Kind.INVALID, "at least one diagnosis is required");
        long total = 0;
        List<Map<String, Object>> items = new ArrayList<>();
        int seq = 1;
        for (ItemIn it : in.items()) {
            if (blank(it.code()) || it.quantity() <= 0 || it.unitPriceXaf() < 0) throw new RevenueException(Kind.INVALID, "each item needs a code, a positive quantity and a non-negative unit price");
            long net = Math.multiplyExact((long) it.quantity(), it.unitPriceXaf());
            total = Math.addExact(total, net);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("sequence", seq++); m.put("code", it.code().trim()); m.put("system", blank(it.system()) ? null : it.system().trim()); m.put("display", it.display()); m.put("quantity", it.quantity()); m.put("unitPriceXaf", it.unitPriceXaf()); m.put("netXaf", net);
            items.add(m);
        }
        List<Map<String, Object>> dx = new ArrayList<>();
        int ds = 1;
        for (DiagnosisIn d : in.diagnoses()) {
            if (blank(d.code())) throw new RevenueException(Kind.INVALID, "each diagnosis needs a code");
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("sequence", ds++); m.put("code", d.code().trim()); m.put("system", blank(d.system()) ? "http://hl7.org/fhir/sid/icd-10" : d.system().trim());
            dx.add(m);
        }
        final long totalXaf = total;
        return tx.execute(ctx, () -> {
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("claim|" + in);
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new RevenueException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    return find(ctx, prior.get().resultId());
                }
            }
            var pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "patient not found"));
            if (!ctx.canAccessFacility(pt.facilityId())) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (!blank(in.invoiceId()) && jdbc.queryForObject("select count(*) from revenue_cycle.invoice where tenant_id = ? and id = ? and patient_id = ?", Integer.class, ctx.tenantId(), in.invoiceId(), in.patientId()) == 0)
                throw new RevenueException(Kind.INVALID, "invoice not found for this patient");
            String id = UUID.randomUUID().toString();
            // serialize number allocation per tenant (released at commit); the count below then sees every committed claim
            jdbc.queryForObject("select pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class, "claim-number|" + ctx.tenantId());
            long n = jdbc.queryForObject("select count(*) + 1 from revenue_cycle.claim where tenant_id = ?", Long.class, ctx.tenantId());
            String number = "CLM-" + String.format("%06d", n);
            jdbc.update("insert into revenue_cycle.claim (tenant_id, id, facility_id, claim_number, patient_id, invoice_id, fhir_status, claim_type, claim_use, priority, insurer_name, policy_id, total_xaf, diagnoses, items, created_by, created_at, version) values (?,?,?,?,?,?,'draft',?,?,?,?,?,?,?::jsonb,?::jsonb,?,?,1)",
                    ctx.tenantId(), id, pt.facilityId(), number, in.patientId(), blank(in.invoiceId()) ? null : in.invoiceId(), in.type(), use, pr, in.insurerName().trim(), blank(in.policyId()) ? null : in.policyId(), totalXaf,
                    json.writeValueAsString(dx), json.writeValueAsString(items), ctx.actorId(), java.sql.Timestamp.from(now()));
            audit.record(ctx, pt.facilityId(), "VERIFY_INSURANCE", id, "Claim " + number + " drafted (" + totalXaf + " XAF)");
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, id);
            return find(ctx, id);
        });
    }

    /** Draft -> active via the payer connector; records the ClaimResponse it returns. */
    public ClaimResponse submit(TenantContext ctx, String id, long ifMatch) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            lockClaim(ctx, id);
            Claim c = find(ctx, id);
            if (c.version() != ifMatch) throw new RevenueException(Kind.VERSION_CONFLICT, "If-Match does not match the current version");
            if (!"draft".equals(c.status())) throw new RevenueException(Kind.VERSION_CONFLICT, "only a draft claim can be submitted (it is " + c.status() + ")");
            List<PayerConnector.Line> lines = new ArrayList<>();
            try {
                for (var n : json.readTree(c.itemsJson())) lines.add(new PayerConnector.Line(n.get("sequence").asInt(), n.get("code").asString(), n.get("netXaf").asLong()));
            } catch (RuntimeException e) { throw new RevenueException(Kind.INVALID, "stored items are unreadable"); }
            var res = payer.adjudicate(new PayerConnector.Request(c.claimNumber(), c.insurerName(), c.totalXaf(), lines));
            if (jdbc.update("update revenue_cycle.claim set fhir_status = 'active', version = version + 1 where tenant_id = ? and id = ? and version = ? and fhir_status = 'draft'", ctx.tenantId(), id, ifMatch) != 1)
                throw new RevenueException(Kind.VERSION_CONFLICT, "If-Match does not match the current version");
            List<Map<String, Object>> adj = new ArrayList<>();
            for (var a : res.lines()) { Map<String, Object> m = new LinkedHashMap<>(); m.put("itemSequence", a.sequence()); m.put("approvedXaf", a.approvedXaf()); m.put("reason", a.reason()); adj.add(m); }
            String rid = UUID.randomUUID().toString();
            jdbc.update("insert into revenue_cycle.claim_response (tenant_id, id, claim_id, fhir_status, outcome, disposition, payment_xaf, adjudication, source, recorded_by, created_at) values (?,?,?,'active',?,?,?,?::jsonb,?,?,?)",
                    ctx.tenantId(), rid, id, res.outcome(), res.disposition(), res.paymentXaf(), json.writeValueAsString(adj), "connector:" + payer.name(), ctx.actorId(), java.sql.Timestamp.from(now()));
            audit.record(ctx, c.facilityId(), "VERIFY_INSURANCE", id, "Claim " + c.claimNumber() + " submitted via " + payer.name() + ": " + res.outcome());
            return jdbc.query("select " + RCOLS + " from revenue_cycle.claim_response where tenant_id = ? and id = ?", RMAP, ctx.tenantId(), rid).get(0);
        });
    }

    public Claim close(TenantContext ctx, String id, long ifMatch, String status) {
        requireRole(ctx, WRITE_ROLES);
        if (!"cancelled".equals(status) && !"entered-in-error".equals(status)) throw new RevenueException(Kind.INVALID, "status must be cancelled or entered-in-error");
        return tx.execute(ctx, () -> {
            lockClaim(ctx, id);
            Claim c = find(ctx, id);
            if (c.version() != ifMatch) throw new RevenueException(Kind.VERSION_CONFLICT, "If-Match does not match the current version");
            if ("cancelled".equals(c.status()) || "entered-in-error".equals(c.status())) throw new RevenueException(Kind.VERSION_CONFLICT, "claim is already closed");
            if (jdbc.update("update revenue_cycle.claim set fhir_status = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?", status, ctx.tenantId(), id, ifMatch) != 1)
                throw new RevenueException(Kind.VERSION_CONFLICT, "If-Match does not match the current version");
            audit.record(ctx, c.facilityId(), "VERIFY_INSURANCE", id, "Claim " + c.claimNumber() + " " + status);
            return find(ctx, id);
        });
    }

    /** Row lock held to commit: concurrent submit/close of one claim queue here and re-read the version afterwards. */
    private void lockClaim(TenantContext ctx, String id) {
        jdbc.query("select 1 from revenue_cycle.claim where tenant_id = ? and id = ? for update", (rs, i) -> 1, ctx.tenantId(), id);
    }

    private Claim find(TenantContext ctx, String id) {
        Claim c = jdbc.query("select " + CCOLS + " from revenue_cycle.claim where tenant_id = ? and id = ?", CMAP, ctx.tenantId(), id).stream().findFirst().orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "claim not found"));
        if (!ctx.canAccessFacility(c.facilityId())) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return c;
    }

    /** Read; a finance-only reader (accountant) gets the claim without diagnoses (FinanceProjection, minimum necessary). */
    public Claim get(TenantContext ctx, String id) { requireRole(ctx, READ_ROLES); return FinanceProjection.project(ctx, tx.execute(ctx, () -> find(ctx, id))); }

    public List<Claim> list(TenantContext ctx, String patientId, int limit) {
        requireRole(ctx, READ_ROLES);
        boolean all = ctx.allowedFacilityIds().contains("*");
        return tx.execute(ctx, () -> jdbc.query("select " + CCOLS + " from revenue_cycle.claim where tenant_id = ? and (?::text is null or patient_id = ?) and (? or facility_id is null or facility_id = any (?)) order by created_at desc, id desc limit ?",
                CMAP, ctx.tenantId(), patientId, patientId, all, ctx.allowedFacilityIds().toArray(new String[0]), Math.max(1, Math.min(limit, 200)))).stream().map(c -> FinanceProjection.project(ctx, c)).toList();
    }

    public List<ClaimResponse> responses(TenantContext ctx, String claimId) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> { find(ctx, claimId); return jdbc.query("select " + RCOLS + " from revenue_cycle.claim_response where tenant_id = ? and claim_id = ? order by created_at, id", RMAP, ctx.tenantId(), claimId); });
    }

    /** FHIR R4 Claim resource (JSON-ready map). */
    public Map<String, Object> fhirClaim(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            Claim c = find(ctx, id);
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("resourceType", "Claim");
            r.put("id", c.id());
            r.put("identifier", List.of(Map.of("system", "urn:opes:claim-number", "value", c.claimNumber())));
            r.put("status", c.status());
            r.put("type", Map.of("coding", List.of(Map.of("system", "http://terminology.hl7.org/CodeSystem/claim-type", "code", c.type()))));
            r.put("use", c.use());
            r.put("patient", Map.of("reference", "Patient/" + c.patientId()));
            r.put("created", c.createdAt().toString());
            r.put("insurer", Map.of("display", c.insurerName()));
            r.put("provider", Map.of("display", "clinic"));
            r.put("priority", Map.of("coding", List.of(Map.of("system", "http://terminology.hl7.org/CodeSystem/processpriority", "code", c.priority()))));
            if (c.policyId() != null) r.put("insurance", List.of(Map.of("sequence", 1, "focal", true, "coverage", Map.of("reference", "Coverage/" + c.policyId()))));
            List<Object> dx = new ArrayList<>();
            List<Object> its = new ArrayList<>();
            for (var d : json.readTree(c.diagnosesJson())) dx.add(Map.of("sequence", d.get("sequence").asInt(), "diagnosisCodeableConcept", Map.of("coding", List.of(Map.of("system", d.get("system").asString(), "code", d.get("code").asString())))));
            for (var i : json.readTree(c.itemsJson())) {
                Map<String, Object> coding = new LinkedHashMap<>();
                if (!i.get("system").isNull()) coding.put("system", i.get("system").asString());
                coding.put("code", i.get("code").asString());
                if (!i.get("display").isNull()) coding.put("display", i.get("display").asString());
                its.add(Map.of("sequence", i.get("sequence").asInt(), "productOrService", Map.of("coding", List.of(coding)), "quantity", Map.of("value", i.get("quantity").asInt()),
                        "unitPrice", Map.of("value", i.get("unitPriceXaf").asLong(), "currency", "XAF"), "net", Map.of("value", i.get("netXaf").asLong(), "currency", "XAF")));
            }
            if (!FinanceProjection.financeOnly(ctx)) r.put("diagnosis", dx);   // minimum necessary: no diagnoses for a finance-only reader
            r.put("item", its);
            r.put("total", Map.of("value", c.totalXaf(), "currency", "XAF"));
            audit.record(ctx, c.facilityId(), "EXPORT_DATA", id, "Exported claim " + c.claimNumber() + " as FHIR R4 Claim");
            return r;
        });
    }

    /** FHIR R4 ClaimResponse resource for the latest response. */
    public Map<String, Object> fhirClaimResponse(TenantContext ctx, String claimId) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            Claim c = find(ctx, claimId);
            var list = jdbc.query("select " + RCOLS + " from revenue_cycle.claim_response where tenant_id = ? and claim_id = ? order by created_at desc, id desc limit 1", RMAP, ctx.tenantId(), claimId);
            if (list.isEmpty()) throw new RevenueException(Kind.NOT_FOUND, "claim has no response yet");
            ClaimResponse cr = list.get(0);
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("resourceType", "ClaimResponse");
            r.put("id", cr.id());
            r.put("status", cr.status());
            r.put("type", Map.of("coding", List.of(Map.of("system", "http://terminology.hl7.org/CodeSystem/claim-type", "code", c.type()))));
            r.put("use", c.use());
            r.put("patient", Map.of("reference", "Patient/" + c.patientId()));
            r.put("created", cr.createdAt().toString());
            r.put("insurer", Map.of("display", c.insurerName()));
            r.put("request", Map.of("reference", "Claim/" + c.id()));
            r.put("outcome", cr.outcome());
            if (cr.disposition() != null) r.put("disposition", cr.disposition());
            List<Object> its = new ArrayList<>();
            for (var a : json.readTree(cr.adjudicationJson())) its.add(Map.of("itemSequence", a.get("itemSequence").asInt(), "adjudication", List.of(Map.of("category", Map.of("coding", List.of(Map.of("system", "http://terminology.hl7.org/CodeSystem/adjudication", "code", "benefit"))), "amount", Map.of("value", a.get("approvedXaf").asLong(), "currency", "XAF")))));
            r.put("item", its);
            r.put("payment", Map.of("amount", Map.of("value", cr.paymentXaf(), "currency", "XAF")));
            audit.record(ctx, c.facilityId(), "EXPORT_DATA", claimId, "Exported claim response as FHIR R4 ClaimResponse");
            return r;
        });
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static void requireRole(TenantContext ctx, Set<String> allowed) { if (ctx.roles().stream().noneMatch(allowed::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted"); }
}
