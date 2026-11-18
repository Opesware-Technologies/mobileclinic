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
 * CLINICAL-RISK rules:
 * <ul>
 *   <li>The caller must be an authenticated partner: an active {@code lab_results} binding to an active module 86 interop partner ({@link PartnerBindingService}).</li>
 *   <li>Idempotent per message id: (partner, MSH-10 / ASTM H.3 control id) is unique; the same id with the same content is a replay, with other content a 409.</li>
 *   <li>A group is matched only when every result is FINAL (HL7 table 0085 / ASTM R.9 "F"), the value type is supported, exactly one open order in the
 *       binding's facility carries the accession, and any patient identifier in the message matches that order's patient. Everything else is PARKED.</li>
 *   <li>Nothing reaches the lab order on ingest: a matched group lands as {@code preliminary}. A human RELEASES it (not the ingesting account), which re-runs the
 *       checks and writes the results through {@code diagnostics.LabService.recordResults}, main's verification path (the releasing actor is the verifier).
 *       Seam for #255 (lab release controls): {@link Ports.LabOrderGateway#recordResults} is the single place to switch to #255's release API.</li>
 * </ul>
 * Reference ranges, units and flags are stored exactly as the analyser sent them; nothing is computed or defaulted here.
 */
public class LabInterfaceService {
    public static final Set<String> WRITE_ROLES = Set.of("admin", "lab_technician");
    /** Release = verification by a person; the same roles as main's lab bench (diagnostics LAB_BENCH_ROLES minus clinician, who orders). */
    public static final Set<String> RELEASE_ROLES = Set.of("admin", "lab_technician");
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
    private final PartnerBindingService bindings;
    private AuditRecorder audit = AuditRecorder.NONE;

    public LabInterfaceService(TenantScopedTransactions tx, DeviceInteropRepository repo, LabOrderGateway labs, Ports.Events events, IdempotencyKeys idem, Clock clock, PartnerBindingService bindings) {
        this.tx = tx; this.repo = repo; this.labs = labs; this.events = events; this.idem = idem; this.clock = clock; this.bindings = java.util.Objects.requireNonNull(bindings);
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
        if (parsed.controlId() == null || parsed.controlId().isBlank() || parsed.controlId().length() > 120) throw new DeviceInteropException(Kind.INVALID, "the message control id (HL7 MSH-10 / ASTM H.3) is required (at most 120 characters)");
        String sha = IdempotencyKeys.sha256(format + "|" + message);
        return tx.execute(ctx, () -> {
            PartnerBindingService.Caller caller = bindings.authenticate(ctx, PartnerBindingService.LAB);
            String prior = Support.replay(idem, ctx, key, sha);
            var byId = repo.findMessageByControlId(ctx.tenantId(), caller.partner().id(), parsed.controlId().trim());
            if (byId.isPresent() && !byId.get().getValue().equals(sha)) throw new DeviceInteropException(Kind.IDEMPOTENCY_CONFLICT, "this partner already sent a different message with this control id");
            var existing = byId.map(java.util.Map.Entry::getKey).or(() -> prior == null ? java.util.Optional.empty() : repo.findMessage(ctx.tenantId(), prior));
            if (existing.isPresent()) return new Outcome(existing.get(), repo.orderResultsOfMessage(ctx.tenantId(), existing.get().id()), true);   // an analyser retransmission is a no-op
            String mid = UUID.randomUUID().toString();
            var now = Support.now(clock);
            List<OrderResult> rows = new ArrayList<>();
            int prelim = 0, parked = 0;
            String bindingFacility = caller.binding().facilityId();
            for (ParsedLabMessage.Order o : parsed.orders()) {
                Decision d = decide(ctx, o, o.accession(), bindingFacility);
                String facility = d.ref == null ? bindingFacility : d.ref.facilityId();
                if (d.park == null) prelim++; else parked++;
                OrderResult r = new OrderResult(UUID.randomUUID().toString(), mid, facility, o.accession(), o.accessionSource(), patientRefs(o.patientIds()), resultsJson(o.results()),
                        d.park == null ? "preliminary" : "parked", d.park, d.park == null ? d.ref.id() : null, null, null, null, now, 1, null, null);
                repo.insertOrderResult(ctx.tenantId(), r);
                rows.add(r);
            }
            LabMessage m = new LabMessage(mid, parsed.standard(), parsed.controlId().trim(), parsed.sender(), parsed.orders().size(), prelim, parked, ctx.actorId(), now, caller.binding().id(), caller.partner().id());
            repo.insertMessage(ctx.tenantId(), m, sha);
            // the rows reference the message by id only (no FK): insert order: message after rows is fine within one transaction
            events.publish(ctx, bindingFacility, mid, "lab_interface_message", "device_interop.lab_message.ingested", "{\"messageId\":\"" + mid + "\",\"standard\":\"" + parsed.standard() + "\",\"preliminary\":" + prelim + ",\"parked\":" + parked + "}");
            audit.record(ctx, bindingFacility, "IMPORT_DATA", mid, "Analyser message " + mid + " received from partner " + caller.partner().id() + ": " + prelim + " preliminary, " + parked + " parked");
            if (key != null && idem != null) idem.remember(ctx.tenantId(), key, sha, mid);
            return new Outcome(m, rows, false);
        });
    }

    private record Decision(String park, Ports.LabOrderGateway.OrderRef ref) {}

    /** {@code facility}: when not null, the order must be in this facility (the ingesting partner's binding). */
    private Decision decide(TenantContext ctx, ParsedLabMessage.Order o, String accession, String facility) {
        if (accession == null || accession.isBlank()) return new Decision("NO_ACCESSION", null);
        for (var r : o.results()) {
            if (!r.isFinal()) return new Decision("NOT_FINAL", null);
            if (!Hl7v2OruParser.supportedValueType(r.valueType()) || r.value() == null || r.value().isBlank()) return new Decision("UNSUPPORTED_VALUE", null);
        }
        var all = labs.findByAccession(ctx.tenantId(), accession);
        if (all.isEmpty()) return new Decision("NO_MATCHING_ORDER", null);
        var ok = all.stream().filter(x -> ctx.canAccessFacility(x.facilityId()) && (facility == null || facility.equals(x.facilityId()))).toList();
        if (ok.isEmpty()) return new Decision("FACILITY_NOT_ALLOWED", null);
        if (ok.size() > 1) return new Decision("AMBIGUOUS_ORDER", null);
        var ref = ok.get(0);
        if (!"pending".equals(ref.status()) && !"in_progress".equals(ref.status())) return new Decision("ORDER_CLOSED", ref);
        if (!o.patientIds().isEmpty() && o.patientIds().stream().noneMatch(p -> p.equals(ref.patientId()) || p.equals(ref.clinicNumber()))) return new Decision("PATIENT_MISMATCH", ref);
        return new Decision(null, ref);
    }

    public Page<OrderResult> orderResults(TenantContext ctx, String state, String cursor, int limit) {
        Support.requireRole(ctx, READ_ROLES);
        if (state != null && !Set.of("preliminary", "parked", "released", "rejected").contains(state)) throw new DeviceInteropException(Kind.INVALID, "invalid state");
        return tx.execute(ctx, () -> repo.orderResults(ctx.tenantId(), state, ctx.allowedFacilityIds(), cursor, Support.bounded(limit)));
    }

    public OrderResult getOrderResult(TenantContext ctx, String id) {
        Support.requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            OrderResult r = repo.findOrderResult(ctx.tenantId(), id, false).orElseThrow(() -> new DeviceInteropException(Kind.NOT_FOUND, "interface result not found"));
            if (r.facilityId() != null && !ctx.canAccessFacility(r.facilityId())) throw new DeviceInteropException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            return r;
        });
    }

    public Page<LabMessage> messages(TenantContext ctx, String cursor, int limit) {
        Support.requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.messages(ctx.tenantId(), cursor, Support.bounded(limit)));
    }

    /** Parked -> preliminary: the reviewer supplies the right accession number; the SAME safety rules re-run (final, open order, patient match). Release is a separate step. */
    public OrderResult assign(TenantContext ctx, String id, long version, String accession) {
        Support.requireRole(ctx, WRITE_ROLES);
        if (accession == null || accession.isBlank() || accession.length() > 120) throw new DeviceInteropException(Kind.INVALID, "accessionNumber is required");
        return tx.execute(ctx, () -> {
            OrderResult b = repo.findOrderResult(ctx.tenantId(), id, true).orElseThrow(() -> new DeviceInteropException(Kind.NOT_FOUND, "interface result not found"));
            if (b.version() != version) throw new DeviceInteropException(Kind.VERSION_CONFLICT, "version mismatch");
            if (!"parked".equals(b.state())) throw new DeviceInteropException(Kind.INVALID, "only a parked result can be assigned");
            ParsedLabMessage.Order o = new ParsedLabMessage.Order(accession.trim(), "review", patientIds(b.patientRefsJson()), results(b.resultsJson()));
            if (b.facilityId() != null && !ctx.canAccessFacility(b.facilityId())) throw new DeviceInteropException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            Decision d = decide(ctx, o, accession.trim(), b.facilityId());
            if (d.park != null) throw new DeviceInteropException(Kind.INVALID, "cannot match: " + d.park);
            var now = Support.now(clock);
            OrderResult a = new OrderResult(b.id(), b.messageId(), d.ref.facilityId(), accession.trim(), b.accessionSource(), b.patientRefsJson(), b.resultsJson(), "preliminary", null, d.ref.id(), ctx.actorId(), now, null, b.receivedAt(), b.version(), null, null);
            if (!repo.saveOrderResult(ctx.tenantId(), b, a)) throw new DeviceInteropException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, a.facilityId(), "UPDATE_LAB_ORDER", id, "Parked analyser result " + id + " matched to lab order " + d.ref.id() + " (preliminary, not released)");
            events.publish(ctx, a.facilityId(), id, "lab_interface_order_result", "device_interop.lab_result.matched", "{\"resultId\":\"" + id + "\",\"labOrderId\":\"" + d.ref.id() + "\"}");
            return repo.findOrderResult(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    /**
     * Preliminary -> released: a person verifies the analyser results and they are written to the lab order through main's lab rules
     * ({@code diagnostics.LabService.recordResults}: role, open order, facility; the releasing actor becomes the verifier). The account that ingested the
     * message may not release it. The match is re-checked (order still open, same facility, patient still matches).
     */
    public OrderResult release(TenantContext ctx, String id, long version) {
        Support.requireRole(ctx, RELEASE_ROLES);
        return tx.execute(ctx, () -> {
            OrderResult b = repo.findOrderResult(ctx.tenantId(), id, true).orElseThrow(() -> new DeviceInteropException(Kind.NOT_FOUND, "interface result not found"));
            if (b.facilityId() != null && !ctx.canAccessFacility(b.facilityId())) throw new DeviceInteropException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (b.version() != version) throw new DeviceInteropException(Kind.VERSION_CONFLICT, "version mismatch");
            if (!"preliminary".equals(b.state())) throw new DeviceInteropException(Kind.INVALID, "only a preliminary result can be released");
            LabMessage m = repo.findMessage(ctx.tenantId(), b.messageId()).orElseThrow();
            if (ctx.actorId().equals(m.receivedBy())) throw new DeviceInteropException(Kind.FORBIDDEN, "the account that sent the message cannot release its results");
            ParsedLabMessage.Order o = new ParsedLabMessage.Order(b.accession(), b.accessionSource(), patientIds(b.patientRefsJson()), results(b.resultsJson()));
            Decision d = decide(ctx, o, b.accession(), b.facilityId());
            if (d.park != null || !d.ref.id().equals(b.labOrderId())) throw new DeviceInteropException(Kind.INVALID, "cannot release: " + (d.park != null ? d.park : "the accession now matches another order"));
            labs.recordResults(ctx, d.ref.id(), o.results(), "analyser " + (m.sender() == null ? "" : m.sender()) + " (released by " + ctx.actorId() + ")");
            OrderResult a = new OrderResult(b.id(), b.messageId(), b.facilityId(), b.accession(), b.accessionSource(), b.patientRefsJson(), b.resultsJson(), "released", null, b.labOrderId(), b.resolvedBy(), b.resolvedAt(), null,
                    b.receivedAt(), b.version(), ctx.actorId(), Support.now(clock));
            if (!repo.saveOrderResult(ctx.tenantId(), b, a)) throw new DeviceInteropException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, a.facilityId(), "UPDATE_LAB_ORDER", id, "Analyser result " + id + " released to lab order " + b.labOrderId());
            events.publish(ctx, a.facilityId(), id, "lab_interface_order_result", "device_interop.lab_result.released", "{\"resultId\":\"" + id + "\",\"labOrderId\":\"" + b.labOrderId() + "\"}");
            return repo.findOrderResult(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    public OrderResult reject(TenantContext ctx, String id, long version, String reason) {
        Support.requireRole(ctx, WRITE_ROLES);
        if (reason == null || reason.isBlank() || reason.length() > 500) throw new DeviceInteropException(Kind.INVALID, "reason is required (at most 500 characters)");
        return tx.execute(ctx, () -> {
            OrderResult b = repo.findOrderResult(ctx.tenantId(), id, true).orElseThrow(() -> new DeviceInteropException(Kind.NOT_FOUND, "interface result not found"));
            if (b.version() != version) throw new DeviceInteropException(Kind.VERSION_CONFLICT, "version mismatch");
            if (b.facilityId() != null && !ctx.canAccessFacility(b.facilityId())) throw new DeviceInteropException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            if (!"parked".equals(b.state()) && !"preliminary".equals(b.state())) throw new DeviceInteropException(Kind.INVALID, "only a parked or preliminary result can be rejected");
            OrderResult a = new OrderResult(b.id(), b.messageId(), b.facilityId(), b.accession(), b.accessionSource(), b.patientRefsJson(), b.resultsJson(), "rejected", null, null, ctx.actorId(), Support.now(clock), reason.trim(), b.receivedAt(), b.version(), null, null);
            if (!repo.saveOrderResult(ctx.tenantId(), b, a)) throw new DeviceInteropException(Kind.VERSION_CONFLICT, "version mismatch");
            audit.record(ctx, b.facilityId(), "UPDATE_LAB_ORDER", id, "Analyser result " + id + " rejected");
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
