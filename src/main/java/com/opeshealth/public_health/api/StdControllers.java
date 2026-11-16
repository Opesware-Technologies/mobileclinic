package com.opeshealth.public_health.api;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.public_health.application.StdException;
import com.opeshealth.public_health.application.StdException.Kind;
import com.opeshealth.public_health.application.StdRepository.Filter;
import com.opeshealth.public_health.application.StdRepository.Rec;
import com.opeshealth.public_health.application.StdService;
import com.opeshealth.public_health.domain.EpiStandard;
import com.opeshealth.public_health.domain.IdsrStandard;
import com.opeshealth.public_health.domain.MalariaStandard;
import com.opeshealth.public_health.domain.NcdStandard;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Controllers of the published-standard registers. Order everywhere: tenant context + per-tenant flag (default OFF => 404), then the ROLE, then the body is parsed.
 * Writes: Idempotency-Key on create, If-Match (record version) on update. Rules and citations: the domain classes and docs/CERTIFICATION_REGISTER.md.
 */
public final class StdControllers {
    private StdControllers() {}

    static final JsonMapper JSON = JsonMapper.builder().build();

    abstract static class Base {
        final StdService svc; private final TenantFeatureFlags flags; final String module;

        Base(StdService svc, TenantFeatureFlags flags, String module) { this.svc = svc; this.flags = flags; this.module = module; }

        TenantContext gate() {
            TenantContext ctx = TenantContextHolder.require();
            if (!flags.isEnabled(ctx, "api." + module)) throw new StdException(Kind.NOT_FOUND, "module API not enabled for this tenant");
            return ctx;
        }

        static String key(String k) { if (k == null || k.isBlank()) throw new StdException(Kind.INVALID, "Idempotency-Key header is required"); return k; }

        static long ifMatch(String v) {
            if (v == null || v.isBlank()) throw new StdException(Kind.INVALID, "If-Match header (record version) is required");
            try { return Long.parseLong(v.trim().replace("\"", "").replace("W/", "")); } catch (NumberFormatException e) { throw new StdException(Kind.INVALID, "If-Match must be the record version"); }
        }

        static Map<String, Object> body(String b) {
            if (b == null || b.isBlank()) throw new StdException(Kind.INVALID, "request body is required");
            try { return JSON.readValue(b, new TypeReference<Map<String, Object>>() {}); } catch (Exception e) { throw new StdException(Kind.INVALID, "request body must be a JSON object"); }
        }

        static LocalDate date(String v, String what) {
            if (v == null) return null;
            try { return LocalDate.parse(v); } catch (RuntimeException e) { throw new StdException(Kind.INVALID, what + " must be yyyy-MM-dd"); }
        }

        static Map<String, Object> view(Rec r) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.id()); m.put("kind", r.kind()); m.put("facilityId", r.facilityId()); m.put("subjectRef", r.subjectRef()); m.put("parentId", r.parentId());
            m.put("code", r.code()); m.put("eventDate", r.eventDate().toString()); m.put("isoYear", r.isoYear()); m.put("isoWeek", r.isoWeek());
            m.put("classification", r.classification()); m.put("status", r.status()); m.put("data", r.data()); m.put("createdBy", r.createdBy());
            m.put("createdAt", r.createdAt().toString()); m.put("updatedAt", r.updatedAt().toString()); m.put("version", r.version());
            return m;
        }

        Map<String, Object> page(com.opeshealth.public_health.application.StdRepository.Page<Rec> p) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("items", p.items().stream().map(Base::view).toList()); m.put("nextCursor", p.nextCursor());
            return m;
        }

        Map<String, Object> create(String kind, String bodyText, String idem) {
            var ctx = gate();
            svc.requireWrite(ctx);
            key(idem);
            Map<String, Object> b = body(bodyText);
            @SuppressWarnings("unchecked") Map<String, Object> data = b.get("data") instanceof Map<?, ?> d ? (Map<String, Object>) d : null;
            return view(svc.create(ctx, module, kind, new StdService.Input(str(b, "facilityId"), str(b, "subjectRef"), str(b, "parentId"), data), idem));
        }

        Map<String, Object> patch(String kind, String id, String ifm, String bodyText) {
            var ctx = gate();
            svc.requireWrite(ctx);
            long v = ifMatch(ifm);
            Map<String, Object> b = body(bodyText);
            @SuppressWarnings("unchecked") Map<String, Object> data = b.get("data") instanceof Map<?, ?> d ? (Map<String, Object>) d : null;
            return view(svc.update(ctx, module, kind, id, data, v));
        }

        Map<String, Object> getOne(String kind, String id) { return view(svc.get(gate(), module, kind, id)); }

        Map<String, Object> list(String kind, Filter f, String cursor, int limit) { return page(svc.list(gate(), module, kind, f, cursor, limit)); }

        Map<String, Object> putConfig(String key, String ifm, String bodyText) {
            var ctx = gate();
            svc.requireConfig(ctx);
            long v = ifMatch(ifm);
            var e = svc.putConfig(ctx, module, key, body(bodyText), v);
            return Map.of("value", e.value(), "version", e.version());
        }

        static int intParam(String v, String what) {
            try { return Integer.parseInt(v == null ? "" : v.trim()); } catch (NumberFormatException e) { throw new StdException(Kind.INVALID, what + " is required and must be a whole number"); }
        }

        static String str(Map<String, Object> m, String k) { Object o = m.get(k); return o == null ? null : String.valueOf(o); }

        static Map<String, Object> thr(IdsrStandard.Threshold t) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("method", t.method()); m.put("alertCount", t.alertCount()); m.put("epidemicCount", t.epidemicCount()); m.put("windowWeeks", t.windowWeeks()); m.put("historyYears", t.historyYears());
            m.put("alertPer100k", t.alertPer100k()); m.put("epidemicPer100k", t.epidemicPer100k()); m.put("population", t.population());
            return m;
        }
    }

    // ---- disease surveillance (module 45) ------------------------------------------------------------------------------------------------
    @RestController @RequestMapping("/api/v1/disease-surveillance") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class DiseaseSurveillance extends Base {
        public DiseaseSurveillance(StdService s, TenantFeatureFlags f) { super(s, f, StdService.SURVEILLANCE); }

        @GetMapping("/catalogue")
        public Map<String, Object> catalogue() {
            var ctx = gate(); svc.requireRead(ctx);
            var tl = svc.thresholdsInEffect(ctx);
            List<Map<String, Object>> ds = new ArrayList<>();
            for (int i = 0; i < IdsrStandard.CATALOGUE.size(); i++) {
                var d = IdsrStandard.CATALOGUE.get(i);
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("code", d.code()); m.put("name", d.name()); m.put("immediateNotification", d.immediateNotification()); m.put("classes", d.classes());
                m.put("suspected", d.suspected()); m.put("probable", d.probable()); m.put("confirmed", d.confirmed()); m.put("threshold", thr(tl.get(i)));
                ds.add(m);
            }
            return Map.of("standard", IdsrStandard.STANDARD, "version", IdsrStandard.CATALOGUE_VERSION, "ageBands", List.of("under5", "over5"), "diseases", ds);
        }

        @PutMapping("/thresholds/{diseaseCode}")
        public Map<String, Object> putThreshold(@PathVariable String diseaseCode, @RequestHeader(value = "If-Match", required = false) String ifm, @RequestBody(required = false) String body) {
            return putConfig("idsr_threshold:" + diseaseCode, ifm, body);
        }

        @PostMapping("/case-reports") @ResponseStatus(HttpStatus.CREATED)
        public Map<String, Object> create(@RequestBody(required = false) String body, @RequestHeader(value = "Idempotency-Key", required = false) String k) { return create(StdService.CASE_REPORT, body, k); }

        @GetMapping("/case-reports")
        public Map<String, Object> list(@RequestParam(required = false) String diseaseCode, @RequestParam(required = false) String classification, @RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                        @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
            return list(StdService.CASE_REPORT, new Filter(diseaseCode, classification, null, null, null, date(from, "from"), date(to, "to"), null, null), cursor, limit);
        }

        @GetMapping("/case-reports/{id}") public Map<String, Object> get(@PathVariable String id) { return getOne(StdService.CASE_REPORT, id); }

        @PatchMapping("/case-reports/{id}")
        public Map<String, Object> update(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifm, @RequestBody(required = false) String body) { return patch(StdService.CASE_REPORT, id, ifm, body); }

        @GetMapping("/reports/weekly")
        public Map<String, Object> weekly(@RequestParam(required = false) String isoYear, @RequestParam(required = false) String isoWeek) {
            var ctx = gate(); svc.requireRead(ctx);
            int y = intParam(isoYear, "isoYear"), w = intParam(isoWeek, "isoWeek");
            var rows = svc.weekly(ctx, y, w);
            return Map.of("standard", IdsrStandard.STANDARD, "version", IdsrStandard.CATALOGUE_VERSION, "isoYear", y, "isoWeek", w, "rows", rows);
        }

        @GetMapping("/alerts")
        public Map<String, Object> alerts(@RequestParam(required = false) String isoYear, @RequestParam(required = false) String isoWeek) {
            var ctx = gate(); svc.requireRead(ctx);
            int y = intParam(isoYear, "isoYear"), w = intParam(isoWeek, "isoWeek");
            return Map.of("standard", IdsrStandard.STANDARD, "version", IdsrStandard.CATALOGUE_VERSION, "isoYear", y, "isoWeek", w, "items", svc.alerts(ctx, y, w));
        }
    }

    // ---- malaria register (module 42) --------------------------------------------------------------------------------------------------
    @RestController @RequestMapping("/api/v1/malaria-register") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class MalariaRegister extends Base {
        public MalariaRegister(StdService s, TenantFeatureFlags f) { super(s, f, StdService.MALARIA); }

        @GetMapping("/catalogue")
        public Map<String, Object> catalogue() {
            var ctx = gate(); svc.requireRead(ctx);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("standard", MalariaStandard.STANDARD); m.put("version", MalariaStandard.CATALOGUE_VERSION);
            m.put("testMethods", MalariaStandard.TEST_METHODS); m.put("testResults", MalariaStandard.TEST_RESULTS); m.put("species", MalariaStandard.SPECIES);
            m.put("severeCriteria", MalariaStandard.SEVERE_CRITERIA); m.put("origins", MalariaStandard.ORIGINS); m.put("pregnancy", MalariaStandard.PREGNANCY);
            m.put("outcomes", MalariaStandard.OUTCOMES); m.put("treatmentFields", MalariaStandard.TREATMENT_FIELDS);
            return m;
        }

        @PostMapping("/cases") @ResponseStatus(HttpStatus.CREATED)
        public Map<String, Object> create(@RequestBody(required = false) String body, @RequestHeader(value = "Idempotency-Key", required = false) String k) { return create(StdService.MALARIA_CASE, body, k); }

        @GetMapping("/cases")
        public Map<String, Object> list(@RequestParam(required = false) String classification, @RequestParam(required = false) String species, @RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                        @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
            return list(StdService.MALARIA_CASE, new Filter(species, classification, null, null, null, date(from, "from"), date(to, "to"), null, null), cursor, limit);
        }

        @GetMapping("/cases/{id}") public Map<String, Object> get(@PathVariable String id) { return getOne(StdService.MALARIA_CASE, id); }

        @PatchMapping("/cases/{id}")
        public Map<String, Object> update(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifm, @RequestBody(required = false) String body) { return patch(StdService.MALARIA_CASE, id, ifm, body); }

        @GetMapping("/reports/monthly")
        public Map<String, Object> monthly(@RequestParam(required = false) String month) {
            var ctx = gate(); svc.requireRead(ctx);
            YearMonth ym;
            try { ym = YearMonth.parse(month); } catch (RuntimeException e) { throw new StdException(Kind.INVALID, "month must be yyyy-MM"); }
            return Map.of("standard", MalariaStandard.STANDARD, "version", MalariaStandard.CATALOGUE_VERSION, "summary", svc.monthly(ctx, ym));
        }
    }

    // ---- NCD register ------------------------------------------------------------------------------------------------------------------
    @RestController @RequestMapping("/api/v1/ncd-register") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class NcdRegister extends Base {
        public NcdRegister(StdService s, TenantFeatureFlags f) { super(s, f, StdService.NCD); }

        @GetMapping("/catalogue")
        public Map<String, Object> catalogue() {
            var ctx = gate();
            var cfg = svc.config(ctx, module, "ncd_settings", Map.of("glycaemicScheme", "WHO"));
            return Map.of("standard", NcdStandard.STANDARD, "version", NcdStandard.CATALOGUE_VERSION, "conditions", NcdStandard.CONDITIONS, "settings", cfg.value(), "settingsVersion", cfg.version(),
                    "bpCategories", List.of("optimal", "normal", "high_normal", "grade_1_hypertension", "grade_2_hypertension", "grade_3_hypertension", "isolated_systolic_hypertension"));
        }

        @PutMapping("/settings")
        public Map<String, Object> putSettings(@RequestHeader(value = "If-Match", required = false) String ifm, @RequestBody(required = false) String body) { return putConfig("ncd_settings", ifm, body); }

        @PostMapping("/enrolments") @ResponseStatus(HttpStatus.CREATED)
        public Map<String, Object> enrol(@RequestBody(required = false) String body, @RequestHeader(value = "Idempotency-Key", required = false) String k) { return create(StdService.NCD_ENROLMENT, body, k); }

        @GetMapping("/enrolments")
        public Map<String, Object> list(@RequestParam(required = false) String condition, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
            return list(StdService.NCD_ENROLMENT, new Filter(condition, null, null, null, null, null, null, null, null), cursor, limit);
        }

        @GetMapping("/enrolments/{id}") public Map<String, Object> get(@PathVariable String id) { return getOne(StdService.NCD_ENROLMENT, id); }

        @PatchMapping("/enrolments/{id}")
        public Map<String, Object> update(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifm, @RequestBody(required = false) String body) { return patch(StdService.NCD_ENROLMENT, id, ifm, body); }

        @PostMapping("/enrolments/{id}/visits") @ResponseStatus(HttpStatus.CREATED)
        public Map<String, Object> visit(@PathVariable String id, @RequestBody(required = false) String body, @RequestHeader(value = "Idempotency-Key", required = false) String k) {
            var ctx = gate(); svc.requireWrite(ctx); key(k);
            Map<String, Object> b = body(body);
            @SuppressWarnings("unchecked") Map<String, Object> data = b.get("data") instanceof Map<?, ?> d ? (Map<String, Object>) d : null;
            return view(svc.create(ctx, module, StdService.NCD_VISIT, new StdService.Input(null, null, id, data), k));
        }

        @GetMapping("/enrolments/{id}/visits")
        public Map<String, Object> visits(@PathVariable String id, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
            svc.get(gate(), module, StdService.NCD_ENROLMENT, id);   // 404 when the enrolment is not this tenant's / facility's
            return list(StdService.NCD_VISIT, new Filter(null, null, null, id, null, null, null, null, null), cursor, limit);
        }

        @PatchMapping("/visits/{id}")
        public Map<String, Object> updateVisit(@PathVariable String id, @RequestHeader(value = "If-Match", required = false) String ifm, @RequestBody(required = false) String body) { return patch(StdService.NCD_VISIT, id, ifm, body); }

        @GetMapping("/reports/control-status")
        public Map<String, Object> control(@RequestParam(required = false) String asOf, @RequestParam(required = false) String condition) {
            var s = svc.controlStatus(gate(), asOf == null ? LocalDate.now(java.time.ZoneOffset.UTC) : date(asOf, "asOf"), condition);
            return Map.of("standard", NcdStandard.STANDARD, "version", NcdStandard.CATALOGUE_VERSION, "summary", s);
        }
    }

    // ---- immunisation (module 43; flag api.immunisation_cold_chain) --------------------------------------------------------------------------
    @RestController @RequestMapping("/api/v1/immunisation-cold-chain") @ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
    public static class Immunisation extends Base {
        public Immunisation(StdService s, TenantFeatureFlags f) { super(s, f, StdService.IMMUNISATION); }

        @GetMapping("/schedule")
        public Map<String, Object> schedule() {
            var s = svc.schedule(gate());
            return Map.of("standard", EpiStandard.STANDARD, "version", s.version(), "overridden", s.overridden(), "configVersion", s.configVersion(), "graceDays", s.graceDays(), "entries", EpiStandard.toMaps(s.entries()));
        }

        @PutMapping("/schedule")
        public Map<String, Object> putSchedule(@RequestHeader(value = "If-Match", required = false) String ifm, @RequestBody(required = false) String body) { return putConfig("epi_schedule", ifm, body); }

        @PostMapping("/due-calculation")
        public Map<String, Object> due(@RequestBody(required = false) String body) {
            var ctx = gate(); svc.requireRead(ctx);
            Map<String, Object> b = body(body);
            LocalDate dob = date(str(b, "dateOfBirth"), "dateOfBirth"), asOf = date(str(b, "asOf"), "asOf");
            if (dob == null || asOf == null) throw new StdException(Kind.INVALID, "dateOfBirth and asOf are required");
            List<EpiStandard.Given> given = new ArrayList<>();
            if (b.get("given") instanceof List<?> l) for (Object o : l) {
                if (!(o instanceof Map<?, ?> g)) throw new StdException(Kind.INVALID, "given entries must be objects");
                try { given.add(new EpiStandard.Given(String.valueOf(g.get("vaccine")), Integer.parseInt(String.valueOf(g.get("dose"))), LocalDate.parse(String.valueOf(g.get("date"))))); }
                catch (RuntimeException e) { throw new StdException(Kind.INVALID, "given entries need vaccine, dose and date (yyyy-MM-dd)"); }
            }
            var items = svc.due(ctx, dob, asOf, str(b, "subjectRef"), given, Boolean.TRUE.equals(b.get("includeConditional")));
            return Map.of("standard", EpiStandard.STANDARD, "items", items);
        }

        @PostMapping("/vaccinations") @ResponseStatus(HttpStatus.CREATED)
        public Map<String, Object> vaccinate(@RequestBody(required = false) String body, @RequestHeader(value = "Idempotency-Key", required = false) String k) { return create(StdService.VACCINATION, body, k); }

        @GetMapping("/vaccinations")
        public Map<String, Object> vaccinations(@RequestParam(required = false) String subjectRef, @RequestParam(required = false) String vaccine, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
            return list(StdService.VACCINATION, new Filter(vaccine, null, null, null, subjectRef, null, null, null, null), cursor, limit);
        }

        @PostMapping("/stock-log") @ResponseStatus(HttpStatus.CREATED)
        public Map<String, Object> stock(@RequestBody(required = false) String body, @RequestHeader(value = "Idempotency-Key", required = false) String k) { return create(StdService.STOCK_LOG, body, k); }

        @GetMapping("/stock-log")
        public Map<String, Object> stockLog(@RequestParam(required = false) String vaccine, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
            return list(StdService.STOCK_LOG, new Filter(vaccine, null, status, null, null, null, null, null, null), cursor, limit);
        }

        @GetMapping("/stock-balance")
        public Map<String, Object> balance() { return Map.of("standard", EpiStandard.STANDARD, "items", svc.stockBalance(gate())); }
    }
}
