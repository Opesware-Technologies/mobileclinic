package com.opeshealth.workforce.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.workforce.api.PayConfigDtos.*;
import com.opeshealth.workforce.application.PayConfigService;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.domain.PayConfig;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Clinic salary configuration (D830-D839; flag api.workforce, default OFF => 404): grades and scales, each employee's pay components (versioned, insert-only), pay-period settings, the readiness
 * check, and CSV export/import (dry run then apply). Writes: admin and hr_payroll. THE ROLE IS CHECKED BEFORE THE BODY IS EVEN PARSED: bodies arrive as raw text and are read only after the gate,
 * so a wrong role gets 403 whatever it sends. An employee reads only their own record at {@code /pay-configurations/me}.
 */
@RestController
@RequestMapping("/api/v1/workforce")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PayConfigController extends WorkforceApi {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final PayConfigService service;

    public PayConfigController(PayConfigService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    // ---- scales ---------------------------------------------------------------------------------------------------------------
    /** The scale in force on asOf (default today) for every grade; history=true lists every version instead. */
    @GetMapping("/pay-scales")
    public ScaleList scales(@RequestParam(required = false) String asOf, @RequestParam(defaultValue = "false") boolean history) {
        var ctx = gate();
        service.requireRead(ctx);
        LocalDate on = date(asOf, "asOf");
        var items = service.scales(ctx, on, history).stream().map(PayConfigDtos::view).toList();
        return new ScaleList(on == null ? LocalDate.now(java.time.ZoneOffset.UTC).toString() : on.toString(), items);
    }

    /** Proposes a new scale version as a DRAFT (maker-checker, D1090); 202 when a proposal was created, 200 with change=null when it equals the approved scale or a waiting proposal. */
    @PutMapping("/pay-scales/{gradeCode}")
    public ResponseEntity<ScaleUpsertView> putScale(@PathVariable String gradeCode, @RequestBody(required = false) String raw) {
        var ctx = gate();
        service.requireWrite(ctx);
        JsonNode b = body(raw);
        Long base = amount(b, "baseSalaryXaf");
        if (base == null) throw new WorkforceException(Kind.INVALID, "baseSalaryXaf is required");
        var r = service.upsertScale(ctx, gradeCode, new PayConfigService.ScaleInput(text(b, "label"), requiredDate(b, "effectiveFrom"), base, integer(b, "expectedVersion")));
        return ResponseEntity.status(r.created() ? HttpStatus.ACCEPTED : HttpStatus.OK).body(new ScaleUpsertView(PayConfigDtos.view(r.value()), r.created()));
    }

    // ---- settings -------------------------------------------------------------------------------------------------------------
    @GetMapping("/pay-period-settings")
    public SettingsView settings() {
        var ctx = gate();
        service.requireRead(ctx);
        return service.settings(ctx).map(PayConfigDtos::view).orElse(new SettingsView("monthly", null, null, null, null, 0));
    }

    @PutMapping("/pay-period-settings")
    public SettingsView putSettings(@RequestBody(required = false) String raw) {
        var ctx = gate();
        service.requireWrite(ctx);
        JsonNode b = body(raw);
        Long day = integer(b, "payDayOfMonth");
        return PayConfigDtos.view(service.saveSettings(ctx, new PayConfigService.SettingsInput(day == null ? null : (int) Math.max(-1, Math.min(day, 1000)), text(b, "defaultPaymentMethod"), integer(b, "expectedVersion"))));
    }

    // ---- readiness, CSV -------------------------------------------------------------------------------------------------------------
    /** Active employees with no usable pay configuration on asOf (default today), and what else is not set up. */
    @GetMapping("/pay-configurations/readiness")
    public ReadinessView readiness(@RequestParam(required = false) String asOf) {
        var ctx = gate();
        service.requireRead(ctx);
        return PayConfigDtos.view(service.readiness(ctx, date(asOf, "asOf")));
    }

    /** One row per active employee in the import format (blank cells where unconfigured). */
    @GetMapping(value = "/pay-configurations/export", produces = "text/csv")
    public ResponseEntity<String> export(@RequestParam(required = false) String asOf) {
        var ctx = gate();
        service.requireRead(ctx);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv;charset=UTF-8")).header("Content-Disposition", "attachment; filename=\"pay-configuration.csv\"").body(service.exportCsv(ctx, date(asOf, "asOf")));
    }

    /** Dry run (dryRun=true) or apply: all or nothing, idempotent, audited per change. */
    @PostMapping("/pay-configurations/import")
    public ImportView importCsv(@RequestBody(required = false) String raw) {
        var ctx = gate();
        service.requireWrite(ctx);
        JsonNode b = body(raw);
        return PayConfigDtos.view(service.importCsv(ctx, text(b, "csv"), b.path("dryRun").asBoolean(false)));
    }

    // ---- per employee ---------------------------------------------------------------------------------------------------------------
    /** The configuration in force on asOf (default today) for every active employee; {@code current.config} is null where none is configured. */
    @GetMapping("/pay-configurations")
    public EmployeePayList list(@RequestParam(required = false) String asOf) {
        var ctx = gate();
        service.requireRead(ctx);
        LocalDate on = date(asOf, "asOf");
        return PayConfigDtos.view(on == null ? LocalDate.now(java.time.ZoneOffset.UTC) : on, service.list(ctx, on));
    }

    /** The caller's OWN pay record (the employee linked to their login); 404 when none is linked. */
    @GetMapping("/pay-configurations/me")
    public EmployeePayView me(@RequestParam(required = false) String asOf) {
        var ctx = gate();
        service.requireSelf(ctx);
        return PayConfigDtos.view(service.me(ctx, date(asOf, "asOf")));
    }

    @GetMapping("/pay-configurations/employees/{employeeId}")
    public EmployeePayView get(@PathVariable String employeeId, @RequestParam(required = false) String asOf) {
        var ctx = gate();
        service.requireRead(ctx);
        return PayConfigDtos.view(service.get(ctx, employeeId, date(asOf, "asOf")));
    }

    /** Proposes a new version as a DRAFT (maker-checker, D1090); nothing reaches a payslip until a different person approves it. The same values again change nothing (created=false). expectedVersion, when sent, must be the current latest version number (0 when none). */
    @PutMapping("/pay-configurations/employees/{employeeId}")
    public ResponseEntity<PayConfigUpsertView> put(@PathVariable String employeeId, @RequestBody(required = false) String raw) {
        var ctx = gate();
        service.requireWrite(ctx);
        JsonNode b = body(raw);
        PayConfig.Components c;
        try {
            c = new PayConfig.Components(text(b, "gradeCode"), amount(b, "baseSalaryXaf"), zero(b, "onCallAllowanceXaf"), zero(b, "clinicalRiskAllowanceXaf"), zero(b, "transportHousingAllowanceXaf"), zero(b, "otherAllowancesXaf"),
                    zero(b, "bonusXaf"), zero(b, "fixedDeductionsXaf"), zero(b, "overtimeRatePerHourXaf"));
        } catch (PayConfig.PayValidationException e) {
            throw new WorkforceException(Kind.INVALID, e.getMessage());
        }
        var r = service.upsert(ctx, employeeId, new PayConfigService.ConfigInput(requiredDate(b, "effectiveFrom"), c, text(b, "note"), integer(b, "expectedVersion")));
        return ResponseEntity.status(r.created() ? HttpStatus.ACCEPTED : HttpStatus.OK).body(new PayConfigUpsertView(PayConfigDtos.view(r.value()), r.created()));
    }

    /** Declares which login subject is this employee, so they can read their own record at /pay-configurations/me. */
    @PutMapping("/pay-configurations/employees/{employeeId}/login-link")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void link(@PathVariable String employeeId, @RequestBody(required = false) String raw) {
        var ctx = gate();
        service.requireWrite(ctx);
        service.link(ctx, employeeId, text(body(raw), "subjectId"));
    }

    // ---- maker-checker (D1090) ------------------------------------------------------------------------------------------------
    @GetMapping("/pay-changes")
    public PayChangeList changes(@RequestParam(required = false) String status, @RequestParam(defaultValue = "50") int limit) {
        var ctx = gate();
        service.requireRead(ctx);
        if (status != null && !java.util.Set.of("draft", "approved", "rejected").contains(status)) throw new WorkforceException(Kind.INVALID, "invalid status");
        return new PayChangeList(service.changes(ctx, status, limit).stream().map(PayConfigDtos::view).toList());
    }

    @GetMapping("/pay-changes/{id}")
    public PayChangeView change(@PathVariable String id) {
        var ctx = gate();
        service.requireRead(ctx);
        return PayConfigDtos.view(service.getChange(ctx, id));
    }

    /** A DIFFERENT person than the proposer (409 SEPARATION_OF_DUTIES otherwise). Applies the proposal as a new insert-only version carrying the approval id. */
    @PostMapping("/pay-changes/{id}/approve")
    public PayChangeView approve(@PathVariable String id, @RequestBody(required = false) String raw) {
        var ctx = gate();
        service.requireWrite(ctx);
        return PayConfigDtos.view(service.approve(ctx, id, raw == null || raw.isBlank() ? null : text(body(raw), "note")));
    }

    @PostMapping("/pay-changes/{id}/reject")
    public PayChangeView reject(@PathVariable String id, @RequestBody(required = false) String raw) {
        var ctx = gate();
        service.requireWrite(ctx);
        return PayConfigDtos.view(service.reject(ctx, id, text(body(raw), "note")));
    }

    // ---- body helpers (the body is read only AFTER the role gate) -----------------------------------------------------------------------------
    private static JsonNode body(String raw) {
        if (raw == null || raw.isBlank()) throw new WorkforceException(Kind.INVALID, "a JSON body is required");
        try {
            JsonNode n = JSON.readTree(raw);
            if (n == null || !n.isObject()) throw new WorkforceException(Kind.INVALID, "the body must be a JSON object");
            return n;
        } catch (WorkforceException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new WorkforceException(Kind.INVALID, "the body is not valid JSON");
        }
    }

    private static String text(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isString()) throw new WorkforceException(Kind.INVALID, f + " must be text");
        return n.asString();
    }

    private static Long integer(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isIntegralNumber() || !n.canConvertToLong()) throw new WorkforceException(Kind.INVALID, f + " must be a whole number");
        return n.asLong();
    }

    private static Long amount(JsonNode b, String f) {
        JsonNode n = b.get(f);
        if (n == null || n.isNull()) return null;
        if (!n.isIntegralNumber() || !n.canConvertToLong()) throw new WorkforceException(Kind.INVALID, f + " must be a whole number of XAF (no decimals)");
        return n.asLong();
    }

    private static long zero(JsonNode b, String f) { Long v = amount(b, f); return v == null ? 0 : v; }

    private static LocalDate requiredDate(JsonNode b, String f) {
        String v = text(b, f);
        if (v == null || v.isBlank()) throw new WorkforceException(Kind.INVALID, f + " is required (yyyy-MM-dd)");
        try { return LocalDate.parse(v); } catch (DateTimeParseException e) { throw new WorkforceException(Kind.INVALID, f + " must be a date yyyy-MM-dd"); }
    }
}
