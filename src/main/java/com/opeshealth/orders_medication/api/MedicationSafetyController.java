package com.opeshealth.orders_medication.api;

import com.opeshealth.orders_medication.application.MedicationSafetyService;
import com.opeshealth.orders_medication.application.MedicationSafetyService.DatasetMeta;
import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.StockException.Kind;
import com.opeshealth.orders_medication.domain.safety.MedicationSafetyEngine;
import com.opeshealth.orders_medication.domain.safety.SafetyDataset;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Medication safety: dataset import (admin or pharmacist) and the check engine (allergy, interaction, duplicate therapy, maximum daily dose, renal adjustment).
 * Order: flag {@code api.orders_medication} (404 when off), role, gate {@code medication_safety} (403 FEATURE_NOT_ENABLED, default OFF), then the body. No pharmacology ships with the product.
 * Every answer says clinician review required.
 */
@RestController
@RequestMapping("/api/v1/orders-medication/medication-safety")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class MedicationSafetyController {
    public record CodeRef(String system, String code) {}
    public record LineIn(CodeRef drug, Double dailyDose, String unit) {}
    public record CheckRequest(List<LineIn> proposed, List<LineIn> current, List<CodeRef> allergies, Double egfr, String ageGroup) {}
    public record DatasetView(String id, int version, String source, String sourceVersion, String licence, int entryCount, boolean active, String importedBy, String importedAt, String contentSha256, boolean replay) {}
    public record DatasetList(List<DatasetView> items) {}
    public record CheckView(DatasetView dataset, List<MedicationSafetyEngine.Finding> findings, List<String> notChecked, String review) {}

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final MedicationSafetyService service;
    private final TenantFeatureFlags flags;

    public MedicationSafetyController(MedicationSafetyService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, StockController.FLAG)) throw new StockException(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    @PostMapping("/datasets")
    @ResponseStatus(HttpStatus.CREATED)
    public DatasetView importDataset(@RequestBody(required = false) String body, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        var ctx = gate();
        JsonNode root;
        try { root = JSON.readTree(body == null ? "" : body); } catch (RuntimeException e) { root = null; }
        var r = service.importDataset(ctx, root, key);
        return view(r.dataset(), r.replay());
    }

    @GetMapping("/datasets")
    public DatasetList list(@RequestParam(defaultValue = "20") int limit) { return new DatasetList(service.list(gate(), limit).stream().map(d -> view(d, false)).toList()); }

    @GetMapping("/datasets/active")
    public DatasetView active() { return service.active(gate()).map(d -> view(d, false)).orElseThrow(() -> new StockException(Kind.NOT_FOUND, "no medication safety dataset has been imported")); }

    @PostMapping("/checks")
    public CheckView check(@RequestBody CheckRequest in) {
        var ctx = gate();
        service.authorizeCheck(ctx);
        var errors = new ArrayList<String>();
        var proposed = lines(in.proposed(), "proposed", errors);
        var current = lines(in.current(), "current", errors);
        var allergies = new ArrayList<SafetyDataset.Code>();
        int i = 0;
        if (in.allergies() != null) for (CodeRef a : in.allergies()) { var c = code(a, "allergies[" + i++ + "]", errors); if (c != null) allergies.add(c); }
        if (in.proposed() == null || in.proposed().isEmpty()) errors.add("proposed must list at least one drug");
        if (in.egfr() != null && (in.egfr() < 0 || in.egfr() > 250)) errors.add("egfr must be 0-250");
        if (in.ageGroup() != null && !SafetyDataset.POPULATIONS.contains(in.ageGroup())) errors.add("ageGroup must be adult or paediatric");
        if (!errors.isEmpty()) throw new StockException(Kind.INVALID, String.join("; ", errors.subList(0, Math.min(10, errors.size()))));
        var out = service.check(ctx, new MedicationSafetyEngine.Request(proposed, current, allergies, in.egfr(), in.ageGroup()));
        return new CheckView(view(out.dataset(), false), out.result().findings(), out.result().notChecked(), out.result().review());
    }

    private static List<MedicationSafetyEngine.Line> lines(List<LineIn> in, String at, List<String> errors) {
        var out = new ArrayList<MedicationSafetyEngine.Line>();
        if (in == null) return out;
        int i = 0;
        for (LineIn l : in) {
            var c = code(l == null ? null : l.drug(), at + "[" + i++ + "].drug", errors);
            if (l != null && l.dailyDose() != null && (!(l.dailyDose() >= 0) || Double.isInfinite(l.dailyDose()))) errors.add(at + " dailyDose must be zero or more");
            if (c != null) out.add(new MedicationSafetyEngine.Line(c, l.dailyDose(), l.unit()));
        }
        return out;
    }

    private static SafetyDataset.Code code(CodeRef r, String at, List<String> errors) {
        if (r == null) { errors.add(at + " is required"); return null; }
        var node = JSON.createObjectNode().put("system", r.system()).put("code", r.code());
        return SafetyDataset.code(node, at, errors);
    }

    private static DatasetView view(DatasetMeta d, boolean replay) {
        return new DatasetView(d.id(), d.version(), d.source(), d.sourceVersion(), d.licence(), d.entryCount(), d.active(), d.importedBy(), d.importedAt().toString(), d.contentSha256(), replay);
    }
}
