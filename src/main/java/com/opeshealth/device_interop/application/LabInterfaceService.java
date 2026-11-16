package com.opeshealth.device_interop.application;

import com.opeshealth.device_interop.application.DeviceInteropException.Kind;
import com.opeshealth.device_interop.application.DeviceInteropRepository.LabMessage;
import com.opeshealth.device_interop.application.DeviceInteropRepository.OrderResult;
import com.opeshealth.device_interop.application.DeviceInteropRepository.Page;
import com.opeshealth.device_interop.application.Ports.LabOrderGateway;
import com.opeshealth.device_interop.domain.AstmE1394Parser;
import com.opeshealth.device_interop.domain.Hl7v2OruParser;
import com.opeshealth.device_interop.domain.InterfaceParseException;
import com.opeshealth.device_interop.domain.ParsedLabMessage;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Lab analyser interface. Parses an HL7 v2.5.1 ORU^R01 or ASTM E1394 / LIS2-A2 message and maps each order group onto an open lab order by ACCESSION NUMBER.
 * CLINICAL-RISK rule: results are applied to an order only when every result of the group is FINAL (HL7 table 0085 / ASTM R.9 "F"), the value type is supported,
 * exactly one accessible open order carries the accession, and any patient identifier in the message matches that order's patient (id or clinic number).
 * Everything else is PARKED with a reason for review; nothing is guessed. Roles: admin and lab_technician write, plus clinician read.
 */
public class LabInterfaceService {
    public static final Set<String> WRITE_ROLES = Set.of("admin", "lab_technician");
    public static final Set<String> READ_ROLES = Set.of("admin", "lab_technician", "clinician");
    public static final int MAX_MESSAGE_CHARS = 262_144;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record Outcome(LabMessage message, List<OrderResult> orders, boolean replayed) {}

    private final TenantScopedTransactions tx;
    private final DeviceInteropRepository repo;
    private final LabOrderGateway labs;
    private final Ports.Events events;
    private final IdempotencyKeys idem;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public LabInterfaceService(TenantScopedTransactions tx, DeviceInteropRepository repo, LabOrderGateway labs, Ports.Events events, IdempotencyKeys idem, Clock clock) {
        this.tx = tx; this.repo = repo; this.labs = labs; this.events = events; this.idem = idem; this.clock = clock;
    }

    public LabInterfaceService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a); return this; }

    public Outcome ingest(TenantContext ctx, String format, String message, String key) {
        Support.requireRole(ctx, WRITE_ROLES);
        if (format == null || !(ParsedLabMessage.HL7V2.equals(format) || ParsedLabMessage.ASTM.equals(format))) throw new DeviceInteropException(Kind.INVALID, "format must be hl7v2 or astm");
        if (message == null || message.isBlank()) throw new DeviceInteropException(Kind.INVALID, "message is required");
        if (message.length() > MAX_MESSAGE_CHARS) throw new DeviceInteropException(Kind.INVALID, "message is larger than " + MAX_MESSAGE_CHARS + " characters");
        ParsedLabMessage parsed;
        try { parsed = ParsedLabMessage.HL7V2.equals(format) ? Hl7v2OruParser.parse(message) : AstmE1394Parser.parse(message); }
        catch (InterfaceParseException e) { throw new DeviceInteropException(Kind.INVALID, e.getMessage()); }
        String sha = IdempotencyKeys.sha256(format + "|" + message);
        return tx.execute(ctx, () -> {
            String prior = Support.replay(idem, ctx, key, sha);
            var existing = prior != null ? repo.findMessage(ctx.tenantId(), prior) : repo.findMessageBySha(ctx.tenantId(), sha);
            if (existing.isPresent()) return new Outcome(existing.get(), repo.orderResultsOfMessage(ctx.tenantId(), existing.get().id()), true);   // an analyser retransmission is a no-op
            String mid = UUID.randomUUID().toString();
            var now = Support.now(clock);
            List<OrderResult> rows = new ArrayList<>();
            int applied = 0, parked = 0;
            for (ParsedLabMessage.Order o : parsed.orders()) {
                Decision d = decide(ctx, o, o.accession());
                String facility = d.ref == null ? null : d.ref.facilityId();
                if (d.park == null) {
                    labs.recordResults(ctx, d.ref.id(), o.results(), "analyser " + (parsed.sender() == null ? "" : parsed.sender()));
                    applied++;
                } else parked++;
                OrderResult r = new OrderResult(UUID.randomUUID().toString(), mid, facility, o.accession(), o.accessionSource(), patientRefs(o.patientIds()), resultsJson(o.results()),
                        d.park == null ? "applied" : "parked", d.park, d.park == null ? d.ref.id() : null, null, null, null, now, 1);
                repo.insertOrderResult(ctx.tenantId(), r);
                rows.add(r);
            }
            LabMessage m = new LabMessage(mid, parsed.standard(), parsed.controlId(), parsed.sender(), parsed.orders().size(), applied, parked, ctx.actorId(), now);
            repo.insertMessage(ctx.tenantId(), m, sha);
            // the rows reference the message by id only (no FK): insert order: message after rows is fine within one transaction
            events.publish(ctx, null, mid, "lab_interface_message", "device_interop.lab_message.ingested", "{\"messageId\":\"" + mid + "\",\"standard\":\"" + parsed.standard() + "\",\"applied\":" + applied + ",\"parked\":" + parked + "}");
            audit.record(ctx, null, "UPDATE_LAB_ORDER", mid, "Analyser message " + mid + " ingested: " + applied + " applied, " + parked + " parked");
            if (key != null && idem != null) idem.remember(ctx.tenantId(), key, sha, mid);
            return new Outcome(m, rows, false);
        });
    }

    private record Decision(String park, Ports.LabOrderGateway.OrderRef ref) {}

    private Decision decide(TenantContext ctx, ParsedLabMessage.Order o, String accession) {
        if (accession == null || accession.isBlank()) return new Decision("NO_ACCESSION", null);
        for (var r : o.results()) {
            if (!r.isFinal()) return new Decision("NOT_FINAL", null);
            if (!Hl7v2OruParser.supportedValueType(r.valueType()) || r.value() == null || r.value().isBlank()) return new Decision("UNSUPPORTED_VALUE", null);
        }
        var all = labs.findByAccession(ctx.tenantId(), accession);
        if (all.isEmpty()) return new Decision("NO_MATCHING_ORDER", null);
        var ok = all.stream().filter(x -> ctx.canAccessFacility(x.facilityId())).toList();
        if (ok.isEmpty()) return new Decision("FACILITY_NOT_ALLOWED", null);
        if (ok.size() > 1) return new Decision("AMBIGUOUS_ORDER", null);
        var ref = ok.get(0);
        if (!"pending".equals(ref.status()) && !"in_progress".equals(ref.status())) return new Decision("ORDER_CLOSED", ref);
        if (!o.patientIds().isEmpty() && o.patientIds().stream().noneMatch(p -> p.equals(ref.patientId()) || p.equals(ref.clinicNumber()))) return new Decision("PATIENT_MISMATCH", ref);
        return new Decision(null, ref);
    }

    public Page<OrderResult> orderResults(TenantContext ctx, String state, String cursor, int limit) {
        Support.requireRole(ctx, READ_ROLES);
        if (state != null && !Set.of("applied", "parked", "resolved", "rejected").contains(state)) throw new DeviceInteropException(Kind.INVALID, "invalid state");
        return tx.execute(ctx, () -> repo.orderResults(ctx.tenantId(), state, cursor, Support.bounded(limit)));
    }

    public OrderResult getOrderResult(TenantContext ctx, String id) {
        Support.requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.findOrderResult(ctx.tenantId(), id, false).orElseThrow(() -> new DeviceInteropException(Kind.NOT_FOUND, "interface result not found")));
    }

    public Page<LabMessage> messages(TenantContext ctx, String cursor, int limit) {
        Support.requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.messages(ctx.tenantId(), cursor, Support.bounded(limit)));
    }

    /** Parked -> resolved: the reviewer supplies the right accession number; the SAME safety rules re-run (final, open order, patient match). */
    public OrderResult assign(TenantContext ctx, String id, long version, String accession) {
        Support.requireRole(ctx, WRITE_ROLES);
        if (accession == null || accession.isBlank() || accession.length() > 120) throw new DeviceInteropException(Kind.INVALID, "accessionNumber is required");
        return tx.execute(ctx, () -> {
            OrderResult b = repo.findOrderResult(ctx.tenantId(), id, true).orElseThrow(() -> new DeviceInteropException(Kind.NOT_FOUND, "interface result not found"));
            if (b.version() != version) throw new DeviceInteropException(Kind.VERSION_CONFLICT, "version mismatch");
            if (!"parked".equals(b.state())) throw new DeviceInteropException(Kind.INVALID, "only a parked result can be assigned");
            ParsedLabMessage.Order o = new ParsedLabMessage.Order(accession.trim(), "review", patientIds(b.patientRefsJson()), results(b.resultsJson()));
            Decision d = decide(ctx, o, accession.trim());
            if (d.park != null) throw new DeviceInteropException(Kind.INVALID, "cannot apply: " + d.park);
            labs.recordResults(ctx, d.ref.id(), o.results(), "analyser result resolved by " + ctx.actorId());
            var now = Support.now(clock);
            OrderResult a = new OrderResult(b.id(), b.messageId(), d.ref.facilityId(), accession.trim(), b.accessionSource(), b.patientRefsJson(), b.resultsJson(), "resolved", null, d.ref.id(), ctx.actorId(), now, null, b.receivedAt(), b.version());
            if (!repo.saveOrderResult(ctx.tenantId(), b, a)) throw new DeviceInteropException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, a.facilityId(), "UPDATE_LAB_ORDER", id, "Parked analyser result " + id + " assigned to lab order " + d.ref.id());
            events.publish(ctx, a.facilityId(), id, "lab_interface_order_result", "device_interop.lab_result.resolved", "{\"resultId\":\"" + id + "\",\"labOrderId\":\"" + d.ref.id() + "\"}");
            return repo.findOrderResult(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public OrderResult reject(TenantContext ctx, String id, long version, String reason) {
        Support.requireRole(ctx, WRITE_ROLES);
        if (reason == null || reason.isBlank() || reason.length() > 500) throw new DeviceInteropException(Kind.INVALID, "reason is required (at most 500 characters)");
        return tx.execute(ctx, () -> {
            OrderResult b = repo.findOrderResult(ctx.tenantId(), id, true).orElseThrow(() -> new DeviceInteropException(Kind.NOT_FOUND, "interface result not found"));
            if (b.version() != version) throw new DeviceInteropException(Kind.VERSION_CONFLICT, "version mismatch");
            if (!"parked".equals(b.state())) throw new DeviceInteropException(Kind.INVALID, "only a parked result can be rejected");
            OrderResult a = new OrderResult(b.id(), b.messageId(), b.facilityId(), b.accession(), b.accessionSource(), b.patientRefsJson(), b.resultsJson(), "rejected", null, null, ctx.actorId(), Support.now(clock), reason.trim(), b.receivedAt(), b.version());
            if (!repo.saveOrderResult(ctx.tenantId(), b, a)) throw new DeviceInteropException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, null, "UPDATE_LAB_ORDER", id, "Parked analyser result " + id + " rejected");
            return repo.findOrderResult(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    // ---- JSON of the parsed results (stored; the raw message is not) ----
    static String patientRefs(List<String> ids) { ArrayNode a = JSON.createArrayNode(); ids.forEach(a::add); return a.toString(); }

    static List<String> patientIds(String json) { List<String> l = new ArrayList<>(); for (JsonNode n : JSON.readTree(json)) l.add(n.asString()); return l; }

    static String resultsJson(List<ParsedLabMessage.Result> rs) {
        ArrayNode a = JSON.createArrayNode();
        for (var r : rs) {
            ObjectNode o = a.addObject();
            o.put("code", r.code()); o.put("codingSystem", r.codingSystem()); o.put("name", r.name()); o.put("valueType", r.valueType()); o.put("value", r.value()); o.put("unit", r.unit());
            o.put("referenceRange", r.referenceRange()); o.put("abnormalFlag", r.abnormalFlag()); o.put("status", r.status()); o.put("observedAt", r.observedAt() == null ? null : r.observedAt().toString());
        }
        return a.toString();
    }

    static List<ParsedLabMessage.Result> results(String json) {
        List<ParsedLabMessage.Result> l = new ArrayList<>();
        for (JsonNode n : JSON.readTree(json)) l.add(new ParsedLabMessage.Result(s(n, "code"), s(n, "codingSystem"), s(n, "name"), s(n, "valueType"), s(n, "value"), s(n, "unit"), s(n, "referenceRange"), s(n, "abnormalFlag"), s(n, "status"),
                s(n, "observedAt") == null ? null : java.time.Instant.parse(s(n, "observedAt"))));
        return l;
    }

    private static String s(JsonNode n, String f) { JsonNode v = n.get(f); return v == null || v.isNull() ? null : v.asString(); }
}
