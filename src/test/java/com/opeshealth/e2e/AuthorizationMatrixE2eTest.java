package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/**
 * D290: the AUTHORIZATION MATRIX SWEEP. For EVERY operation of openapi/opes-v1.json, over real HTTP with the real security chain and PostgreSQL as the
 * NOBYPASSRLS application role:
 * (1) no credentials is 401 (the only public routes are listed in {@link #PUBLIC_ROUTES}); (2) a malformed / forged / expired / wrong-scheme bearer is 401
 * with ONE fixed body, never 500; (3) a valid token with the module flag ON but a role the table does not allow is 403 and writes nothing;
 * (4) a second tenant's admin (every flag ON) against the first tenant's REAL ids never gets the data (403/404, no marker strings, nothing written);
 * (5) an API key scoped to every product EXCEPT the route's own is refused by the key gateway, and the platform / unmapped routes are refused for a key
 * scoped to everything grantable. The expected-role table src/test/resources/authz/expected-roles.json is checked against the spec in both directions,
 * so a new operation without an entry (or a stale entry) fails the build; docs/AUTHORIZATION_MATRIX.md is generated from it and checked for freshness.
 * Regenerate with -Dauthz.regen=true; -Dauthz.probe=true writes the observed role behaviour to target/authz-probe.json (never used as the oracle).
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@org.springframework.context.annotation.Import(AuthorizationMatrixE2eTest.AuthzJwt.class)
class AuthorizationMatrixE2eTest extends E2eBase {
    static final String X = "ten_x";   // owner of the data, every module flag ON
    static final String Y = "ten_y";   // the attacker tenant, every module flag ON too (so the flag gate is NOT what keeps X's data away)
    static final String MARK = "AZMX";
    static final List<String> ROLES = List.of("saas_admin", "research_officer", "admin", "clinician", "patient", "fhir_partner", "platform_admin",
            "triage_nurse", "pharmacist", "cashier", "lab_technician", "radiographer", "hr_payroll", "accountant", "pharmacy_assistant", "auditor", "ward_nurse");   // feat/rbac-tightening: + ward_nurse; feat/workspaces D6: + pharmacy_assistant; + accountant (finance read-only); D831: + hr_payroll; D760: + the five DESK login roles; each is refused on every route its desk does not own (step 3)
    /** The ONLY routes reachable without credentials. Spec operations: none. Outside the spec: the actuator health probe. */
    static final Set<String> PUBLIC_ROUTES = Set.of("GET /actuator/health");
    /** Operations whose body is validated BEFORE the role is checked (known, no write, recorded in docs/BLOCKERS.md AUTHZ-2): a refused role may see 400 instead of 403 there. */
    static final Set<String> VALIDATION_FIRST = Set.of();   // AUTHZ-2 fixed (fix/rbac-audit): both former entries now check the role first and must answer 403
    /** An allowed role is still refused with 403 here for a reason that is not the role: the text the body must carry. */
    static final Map<String, String> ALLOWED_BUT_GATED = Map.ofEntries(
            Map.entry("POST /api/v1/analytics-ai/ner-scrub-requests", "AI is disabled for this tenant"),
            Map.entry("POST /api/v1/platform/control-plane/tenants/{id}/impersonations", ""),
            // device interop (D1200): ingest and partner reads also require an active interop partner binding of the caller (module 86 partner authentication)
            Map.entry("POST /api/v1/device-interop/lab-interface/messages", "not bound to an active interop partner"),
            Map.entry("POST /api/v1/device-interop/remote-monitoring/observations", "not bound to an active interop partner"),
            Map.entry("GET /api/v1/device-interop/remote-monitoring/devices", "not bound to an active interop partner"),
            Map.entry("GET /api/v1/device-interop/remote-monitoring/devices/{id}", "not bound to an active interop partner"),
            Map.entry("GET /api/v1/device-interop/remote-monitoring/patients/{patientId}/observations", "not bound to an active interop partner"),
            Map.entry("POST /api/v1/revenue-cycle/refunds/{id}/decision", "dual control"),   // the probe's admin also requested the refund (W4 dual control), not a role refusal
            Map.entry("POST /api/v1/diagnostics/radiology-studies/{id}/final-report", "authorised radiologist or responsible doctor"),   // W3 D1058: a clinician must also be in the clinic's signer list (empty by default)
            Map.entry("POST /api/v1/telehealth/join", "join token is invalid"),
            Map.entry("POST /api/v1/care-plans/templates/{id}/versions/{versionNo}/verification", "clinician who also holds admin rights"),   // D3: a clinician-only token is refused for that reason, not the role
            Map.entry("POST /api/v1/telehealth/sessions/{id}/signals", "has not joined"),
            Map.entry("GET /api/v1/telehealth/sessions/{id}/signals", "has not joined"),
            Map.entry("POST /api/v1/analytics-ai/ai-services/suggestions", "AI is disabled for this tenant"),
            // feat/rbac-tightening: the pharmacy assistant takes payment for a PHARMACY SALE only; the seeded invoice is a consultation, so the desk is refused on it (not a role refusal)
            Map.entry("GET /api/v1/revenue-cycle/invoices/{id}", "pharmacy sale only"),
            Map.entry("GET /api/v1/revenue-cycle/invoices/{id}/payments", "pharmacy sale only"),
            Map.entry("POST /api/v1/revenue-cycle/invoices/{id}/payments", "pharmacy sale only"),
            Map.entry("POST /api/v1/revenue-cycle/payment-collections", "pharmacy sale only"),
            Map.entry("GET /api/v1/revenue-cycle/payment-collections/{id}", "pharmacy sale only"),
            Map.entry("POST /api/v1/revenue-cycle/payment-collections/{id}/refresh", "pharmacy sale only"));
    /** DESK roles (D760) pass the route gate but may meet a 403 on an item of ANOTHER desk's queue: the text such a refusal must carry (the same table row still asserts the role gate for everyone else). */
    static final Map<String, String> OWN_QUEUE_ONLY = Map.of(
            "GET /api/v1/hospital-operations/worklist-items/{id}", "role not permitted for this queue",
            "POST /api/v1/hospital-operations/worklist-items/{id}/complete", "role not permitted for this queue",
            "POST /api/v1/hospital-operations/worklist-items/{id}/dispense", "role not permitted for this queue");
    /** Nurse audit: on the cold-chain register the triage nurse may only create its fridge temperature log; the generated body names another form, so the nurse meets this refusal (any other 403 still fails). */
    static final Map<String, String> NURSE_FORM_ONLY = Map.of("POST /api/v1/immunisation-cold-chain/records", "role not permitted for this form",
            "POST /api/v1/inventory-procurement/records", "role not permitted for this form");
    /** Pharmacy audit: the roles limited to some forms of a register (cold chain: the fridge log; procurement: the pharmacist's requisition). */
    static final Set<String> FORM_LIMITED_ROLES = Set.of("triage_nurse", "pharmacist");
    /** Pharmacy audit: a cashier closes only their own shift; the probe's shift may belong to another user (any other 403 still fails). */
    static final Map<String, String> OWN_SHIFT_ONLY = Map.of("POST /api/v1/revenue-cycle/cashier-shifts/{id}/close", "a cashier closes only their own shift",
            "GET /api/v1/revenue-cycle/cashier-shifts/{id}", "a cashier reads only their own shift");
    /** Membership-gated routes (module 74): a thread is a private conversation, so an allowed role that is NOT a member of the seeded thread (or, for closing, not its creator) legitimately gets 403 with this text. The role gate itself is still asserted for every other role by the table row; only a 403 carrying exactly this text is accepted, a 401, a 5xx or any other 403 still fails. */
    static final Map<String, String> MEMBERSHIP_GATED = Map.of(
            "GET /api/v1/patient-engagement/secure-comms/threads/{id}", "not a member of this thread",
            "GET /api/v1/patient-engagement/secure-comms/threads/{id}/messages", "not a member of this thread",
            "POST /api/v1/patient-engagement/secure-comms/threads/{id}/messages", "not a member of this thread",
            "POST /api/v1/patient-engagement/secure-comms/threads/{id}/closures", "only the creator or an admin may close a thread");
    static final Set<String> DESK_ROLES = Set.of("triage_nurse", "pharmacist", "cashier", "lab_technician", "radiographer", "pharmacy_assistant");   // feat/rbac-tightening: + pharmacy_assistant (pharmacy queue)
    /** Routes that are open to every authenticated role on purpose, with the reason (shown in the matrix document). */
    static final Map<String, String> OPEN_BY_DESIGN = Map.of(
            "GET /api/v1/platform/api-flags", "the caller's own tenant's module switches, so any client knows which modules to call",
            "GET /api/v1/platform/identity/me", "who the server says the caller is; any authenticated caller (the SPA's source for tenant, facilities and permissions)",
            "POST /api/v1/platform/identity/token-exchange", "firebase mode with opes.security.identity.exchange.enabled only: then it is the one public route (it validates the presented identity token itself and answers a short bearer); in this keycloak-mode run it is not mapped and is 401 without credentials",
            "GET /api/v1/platform/webhooks/event-types", "static catalogue of event names (no tenant data); the subscription routes themselves are admin only");
    /** GET-by-id routes whose id is not a record of the other tenant (a facility, a subject, a parent with a list) and that answer 200 with the CALLER's own (empty) data. */
    static final Set<String> OWN_SCOPE_GET = Set.of("GET /api/v1/patient-access/numbering/{id}", "GET /api/v1/governance/forms/{id}/submissions", "GET /api/v1/platform/user-memberships/{subjectId}/history",
            "GET /api/v1/platform/user-memberships/{subjectId}/claims", "GET /api/v1/orders-medication/stock-summaries/{id}",
            // audit trail: filters by actor/patient id inside the caller's own tenant (RLS); another tenant's id simply matches nothing
            "GET /api/v1/governance/audit/actors/{actorId}/activity", "GET /api/v1/governance/patients/{patientId}/disclosures", "GET /api/v1/governance/actors/{actorId}/disclosures");
    static final Path TABLE = Path.of("src/test/resources/authz/expected-roles.json");
    static final Path DOC = Path.of("docs/AUTHORIZATION_MATRIX.md");
    static final boolean REGEN = Boolean.getBoolean("authz.regen");
    private static final String ZERO = "00000000-0000-0000-0000-000000000000";

    record Op(String method, String path, JsonNode node) {
        String key() { return method + " " + path; }
        String product() { return node.path("x-opes-product").asString(""); }
        boolean writes() { return !method.equals("GET"); }
        String flag() {
            String tag = node.get("tags").get(0).asString();
            if (path.startsWith("/api/v1/patient-access/gateway")) return "api.integration_gateway";
            if (!"platform".equals(tag)) return "api." + tag;
            if (path.startsWith("/api/v1/platform/control-plane")) return "api.platform_admin";
            if (path.startsWith("/api/v1/platform/webhooks")) return "api.webhooks";
            if (path.startsWith("/api/v1/platform/my-subscription")) return "api.platform_subscription";
            if (path.startsWith("/api/v1/platform/api-clients") || path.startsWith("/api/v1/platform/api-keys") || path.startsWith("/api/v1/platform/api-usage")) return "api.keys";
            return "";
        }
    }

    /** The matrix itself calls PUT /platform/w3-gates with generated bodies (which can switch a gate OFF); every test starts with both tenants' gates ON again. */
    @org.junit.jupiter.api.BeforeEach void w3GatesOn() { enableW3Gates(X); enableW3Gates(Y); }

    static final JsonNode SPEC;
    static final List<Op> OPS = new ArrayList<>();
    static final Map<String, List<String>> TABLE_ROLES = new TreeMap<>();
    static {
        try {
            SPEC = JSON.readTree(Files.readString(Path.of("openapi/opes-v1.json")));
            for (var p : SPEC.get("paths").properties()) for (var o : p.getValue().properties())
                if (List.of("get", "post", "put", "patch", "delete").contains(o.getKey())) OPS.add(new Op(o.getKey().toUpperCase(), p.getKey(), o.getValue()));
            for (var e : JSON.readTree(Files.readString(TABLE)).properties()) {
                List<String> l = new ArrayList<>();
                e.getValue().forEach(r -> l.add(r.asString()));
                TABLE_ROLES.put(e.getKey(), l);
            }
            OWNER.update("insert into platform.tenants (tenant_id, display_name) values ('ten_x','Tenant X'),('ten_y','Tenant Y') on conflict do nothing");
            for (String t : List.of(X, Y)) for (String f : java.util.stream.Stream.concat(MODULE_FLAGS.stream(), java.util.stream.Stream.of("api.platform_admin")).toList())
                OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values (?,?,true) on conflict (tenant_id, flag) do update set enabled = true", t, f);
            for (String t : List.of(X, Y)) { enableW3Gates(t); enableClinicalGates(t); OWNER.update("insert into diagnostics.site_code (tenant_id, facility_id, code, set_by, set_at) values (?, 'fac_x', 'AZX', 'e2e', now()) on conflict do nothing", t); }   // W3: both tenants have the record-control gates ON, so a gate is not what keeps X's data away
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }

    // A real local JWKS: a signature is actually verified, so "forged" and "expired" are judged by the real decoder (the base class points the JWKS at a dead port).
    static final com.nimbusds.jose.jwk.RSAKey KEY;
    static final com.nimbusds.jose.jwk.RSAKey OTHER_KEY;
    static final String JWKS_URL;
    static {
        try {
            KEY = new com.nimbusds.jose.jwk.gen.RSAKeyGenerator(2048).keyID("az-1").generate();
            OTHER_KEY = new com.nimbusds.jose.jwk.gen.RSAKeyGenerator(2048).keyID("az-1").generate();   // same kid, different key: a forgery
            byte[] jwks = new com.nimbusds.jose.jwk.JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            com.sun.net.httpserver.HttpServer srv = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
            srv.createContext("/jwks", ex -> { ex.getResponseHeaders().add("Content-Type", "application/json"); ex.sendResponseHeaders(200, jwks.length); ex.getResponseBody().write(jwks); ex.close(); });
            srv.setExecutor(null);
            srv.start();
            JWKS_URL = "http://127.0.0.1:" + srv.getAddress().getPort() + "/jwks";
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }

    /** The decoder the real chain uses in this test: Spring's own Nimbus decoder pointed at the local JWKS (the base class's property points at a dead port). */
    @org.springframework.boot.test.context.TestConfiguration
    static class AuthzJwt {
        @org.springframework.context.annotation.Bean @org.springframework.context.annotation.Primary
        org.springframework.security.oauth2.jwt.JwtDecoder authzJwtDecoder() { return org.springframework.security.oauth2.jwt.NimbusJwtDecoder.withJwkSetUri(JWKS_URL).build(); }
    }

    @org.springframework.test.context.DynamicPropertySource
    static void authzProps(org.springframework.test.context.DynamicPropertyRegistry r) { r.add("OPES_AI_MODEL", () -> "az-model"); }

    // D522: the matrix calls every operation, including platform-wide control-plane writes (pricing band, plan prices, plan entitlements) that are NOT
    // tenant-scoped. E2e classes share one database, so the platform rows are saved before and restored after this class: no other class may see its sample bodies.
    private static final String[] GLOBAL_TABLES = {"cp_pricing_settings", "cp_plans", "cp_plan_entitlements"};

    @BeforeAll
    static void saveGlobalControlPlaneState() {
        for (String t : GLOBAL_TABLES) OWNER.execute("drop table if exists public.authz_saved_" + t + "; create table public.authz_saved_" + t + " as select * from platform." + t);
    }

    @AfterAll
    static void restoreGlobalControlPlaneState() {
        OWNER.update("update platform.cp_pricing_settings p set min_monthly_fee_xaf = s.min_monthly_fee_xaf, max_monthly_fee_xaf = s.max_monthly_fee_xaf, quarterly_discount_pct = s.quarterly_discount_pct, "
                + "annual_discount_pct = s.annual_discount_pct, trial_months = s.trial_months, updated_at = s.updated_at, updated_by = s.updated_by from public.authz_saved_cp_pricing_settings s where p.singleton = s.singleton");
        OWNER.update("update platform.cp_plans p set display_name = s.display_name, monthly_fee_xaf = s.monthly_fee_xaf, updated_at = s.updated_at, updated_by = s.updated_by "
                + "from public.authz_saved_cp_plans s where p.plan_id = s.plan_id");
        OWNER.update("update platform.cp_plan_entitlements p set max_beds = s.max_beds, max_active_staff_users = s.max_active_staff_users, max_facilities = s.max_facilities, "
                + "api_modules = s.api_modules, updated_at = s.updated_at, updated_by = s.updated_by from public.authz_saved_cp_plan_entitlements s where p.plan_id = s.plan_id");
        for (String t : GLOBAL_TABLES) OWNER.execute("drop table if exists public.authz_saved_" + t);
    }

    /** A signed token: tenant, roles, expiry offset in seconds from now (negative = already expired), optional not-before offset. */
    private static String token(com.nimbusds.jose.jwk.RSAKey key, String tenant, List<String> roles, long expiresInSeconds, Long notBeforeInSeconds) throws Exception {
        long now = System.currentTimeMillis();
        var c = new com.nimbusds.jwt.JWTClaimsSet.Builder().subject("u-az").expirationTime(new java.util.Date(now + expiresInSeconds * 1000)).issueTime(new java.util.Date(now - 3_600_000))
                .claim("realm_access", Map.of("roles", roles)).claim("allowed_facility_ids", List.of("*"));
        if (tenant != null) c.claim("tenant_id", tenant);
        if (notBeforeInSeconds != null) c.notBeforeTime(new java.util.Date(now + notBeforeInSeconds * 1000));
        var jwt = new com.nimbusds.jwt.SignedJWT(new com.nimbusds.jose.JWSHeader.Builder(com.nimbusds.jose.JWSAlgorithm.RS256).keyID("az-1").build(), c.build());
        jwt.sign(new com.nimbusds.jose.crypto.RSASSASigner(key));
        return jwt.serialize();
    }

    private final AtomicInteger seq = new AtomicInteger();

    // ------------------------------------------------------------------------------------------------------------------------- request building
    private static JsonNode resolve(JsonNode param) { return param.has("$ref") ? SPEC.at("/" + param.get("$ref").asString().substring(2)) : param; }

    private static JsonNode sample(JsonNode schema, int depth) { return sample(schema, depth, ""); }

    /** A real id of tenant X for a property such as {@code patientId} or {@code templateId}: the first id of the table whose name matches, or null. */
    private static String idFor(String prop) {
        Map<String, List<String>> d = harvested;
        if (d == null || !prop.endsWith("Id") || prop.length() < 4) return null;
        return pick(d, prop.substring(0, prop.length() - 2).replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase());
    }

    private static String idForB(String prop) {
        Map<String, List<String>> d = harvested;
        if (d == null || !prop.endsWith("IdB")) return null;
        String snake = prop.substring(0, prop.length() - 3).replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase();
        List<String> l = d.get(snake);
        return l == null ? null : l.get(Math.min(1, l.size() - 1));
    }

    private static JsonNode sample(JsonNode schema, int depth, String prop) {
        var f = JSON.getNodeFactory();
        if (schema == null || schema.isMissingNode()) return f.objectNode();
        if (schema.has("$ref")) return sample(SPEC.at("/" + schema.get("$ref").asString().substring(2)), depth, prop);
        if (schema.has("enum")) return schema.get("enum").get(prop.toLowerCase().contains("credit") && schema.get("enum").size() > 1 ? 1 : 0);
        if (schema.has("allOf")) return sample(schema.get("allOf").get(0), depth, prop);
        if (schema.has("oneOf")) return sample(schema.get("oneOf").get(0), depth, prop);
        if (schema.has("anyOf")) {
            for (JsonNode alt : schema.get("anyOf")) if (!"null".equals(alt.path("type").asString(""))) return sample(alt, depth, prop);
            return f.nullNode();
        }
        JsonNode t = schema.path("type");
        String type = "object";
        if (t.isArray()) { for (JsonNode x : t) if (!"null".equals(x.asString())) { type = x.asString(); break; } }
        else if (t.isString()) type = t.asString();
        switch (type) {
            case "integer", "number": return f.numberNode(Math.max(1, schema.path("minimum").asInt(1)));
            case "boolean": return f.booleanNode(false);
            case "string": {
                if (prop.equals("id")) return f.stringNode("az-" + java.util.UUID.randomUUID());
                if (prop.equals("facilityId")) return f.stringNode("fac_x");
                String real = idForB(prop) != null ? idForB(prop) : idFor(prop);
                if (real != null) return f.stringNode(real);
                String lp = prop.toLowerCase();
                if (schema.path("format").asString("").equals("date-time")) return f.stringNode(lp.startsWith("end") || lp.contains("until") ? "2030-01-15T10:00:00Z" : "2030-01-15T08:00:00Z");
                if (lp.contains("email")) return f.stringNode("az@example.com");
                if (lp.contains("phone")) return f.stringNode("+237600009100");
                if (lp.equals("starttime")) return f.stringNode("08:00");
                if (lp.equals("endtime")) return f.stringNode("16:00");
                if (lp.equals("periodmonth")) return f.stringNode("2030-01");
                if (lp.equals("url")) return f.stringNode("https://hooks.example.com/az");
                return f.stringNode(switch (schema.path("format").asString("")) {
                    case "date-time" -> "2030-01-01T00:00:00Z";
                    case "date" -> "2030-01-01";
                    case "uuid" -> java.util.UUID.randomUUID().toString();
                    default -> "SMPLx";
                });
            }
            case "array": {
                var a = f.arrayNode();
                if (prop.equals("facilityIds")) { a.add("fac_x"); return a; }
                if (prop.equals("eventTypes")) { a.add("patient_access.patient.registered"); return a; }
                if (depth < 2 && schema.has("items")) a.add(sample(schema.get("items"), depth + 1, prop));
                return a;
            }
            default:
                var o = f.objectNode();
                if (depth < 3 && schema.has("properties")) for (var e : schema.get("properties").properties()) o.set(e.getKey(), sample(e.getValue(), depth + 1, e.getKey()));
                return o;
        }
    }

    /** The URL with each path parameter replaced by {@code ids} (by the segment that precedes it) or the all-zero uuid. */
    private static String url(Op op, Map<String, String> ids) {
        String[] seg = op.path().split("/");
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < seg.length; i++) {
            sb.append('/');
            if (seg[i].startsWith("{")) sb.append(ids.getOrDefault(seg[i - 1], ZERO)); else sb.append(seg[i]);
        }
        return sb.toString();
    }

    private MockHttpServletRequestBuilder req(Op op, String url) {
        curSchema = op.node().get("tags").get(0).asString();
        MockHttpServletRequestBuilder r = MockMvcRequestBuilders.request(HttpMethod.valueOf(op.method()), url);
        if (op.node().has("parameters")) for (JsonNode raw : op.node().get("parameters")) {
            JsonNode p = resolve(raw);
            if ("query".equals(p.path("in").asString("")) && p.path("required").asBoolean(false)) r.param(p.get("name").asString(), "x");
        }
        r.header("Idempotency-Key", "az-" + seq.incrementAndGet()).header("If-Match", "1");
        if (op.node().has("requestBody")) r.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(sample(op.node().at("/requestBody/content/application~1json/schema"), 0)));
        return r;
    }

    private MockHttpServletResponse run(MockHttpServletRequestBuilder r) throws Exception { return mvc.perform(r).andReturn().getResponse(); }

    // ------------------------------------------------------------------------------------------------------------------------- setup (tenant X data)
    private static volatile Map<String, List<String>> harvested;
    private static final Object LOCK = new Object();

    private static String id(JsonNode n) { return n.get("id").asString(); }

    /** Creates real, marker-bearing data for tenant X through the API, then reads back every id it owns (by table). */
    private Map<String, List<String>> data() throws Exception {
        synchronized (LOCK) {
            if (harvested != null) return harvested;
            RequestPostProcessor admin = login(X, "admin"), clin = login(X, "clinician");
            String pid = id(json(post("/api/v1/patient-access/patients", admin, "{\"facilityId\":\"fac_x\",\"fullName\":\"" + MARK + " Patient\",\"age\":34,\"gender\":\"female\",\"phone\":\"+237600009001\",\"village\":\"" + MARK + " Village\"}", "azs-pt").andExpect(status().isCreated())));
            post("/api/v1/patient-access/patients", admin, "{\"facilityId\":\"fac_x\",\"fullName\":\"" + MARK + " Second\",\"age\":35,\"gender\":\"male\",\"phone\":\"+237600009002\",\"village\":\"V\"}", "azs-pt2").andExpect(status().isCreated());
            post("/api/v1/orders-medication/stock-lots", clin, "{\"facilityId\":\"fac_x\",\"name\":\"" + MARK + " ACT\",\"genericName\":\"g\",\"category\":\"antimalarial\",\"form\":\"tablet\",\"unit\":\"strips\",\"quantity\":40,\"minThreshold\":10,\"batchNumber\":\"B-AZ\",\"expiryDate\":\"2031-01-01\"}", "azs-lot").andExpect(status().isCreated());
            JsonNode visit = json(post("/api/v1/outpatient-clinical/preconsults", clin, "{\"patientId\":\"" + pid + "\",\"reasonForVisit\":\"" + MARK + " fever\",\"symptoms\":[\"fever\"],\"durationValue\":2,\"durationUnit\":\"days\",\"tookPriorMedication\":false,\"painScore\":3,\"vitals\":{\"heartRate\":72,\"temperatureC\":38.5}}", "azs-tri").andExpect(status().isCreated()));
            post("/api/v1/outpatient-clinical/encounters", clin, "{\"patientId\":\"" + pid + "\",\"preconsultId\":\"" + visit.at("/preconsult/id").asString() + "\",\"clinicianName\":\"Dr. " + MARK + "\",\"clinicianRole\":\"doctor\",\"chiefComplaint\":\"" + MARK + " Fever\",\"examinationNotes\":\"ok\",\"primaryDiagnosis\":\"" + MARK + " Malaria\",\"followUpRequired\":true,\"followUpDate\":\"2027-02-01\",\"vitals\":{\"temperatureC\":38.2}}", "azs-enc").andExpect(status().isCreated());
            String order = id(json(post("/api/v1/diagnostics/lab-orders", clin, "{\"patientId\":\"" + pid + "\",\"testCategory\":\"hematology\",\"testName\":\"" + MARK + " FBC\",\"specimenType\":\"blood\",\"urgency\":\"urgent\"}", "azs-lab").andExpect(status().isCreated())));
            post("/api/v1/diagnostics/lab-orders/" + order + "/specimen", clin, "{\"specimenStatus\":\"collected\",\"note\":\"ok\"}", null).andExpect(status().isOk());
            JsonNode inv = json(post("/api/v1/revenue-cycle/invoices", admin, "{\"patientId\":\"" + pid + "\",\"dueDate\":\"2030-01-31\",\"lines\":[{\"description\":\"" + MARK + " Consult\",\"quantity\":2,\"unitPrice\":5000,\"category\":\"consultation\"}],\"tax\":0,\"discount\":0}", "azs-inv").andExpect(status().isCreated()));
            post("/api/v1/revenue-cycle/invoices/" + id(inv) + "/payments", admin, "{\"amount\":2000,\"method\":\"cash\"}", "azs-pay").andExpect(status().isCreated());
            String ward = id(json(post("/api/v1/inpatient-acute/wards", admin, "{\"facilityId\":\"fac_x\",\"name\":\"" + MARK + " Ward\",\"category\":\"general\",\"capacity\":2}", null).andExpect(status().isCreated())));
            String bed = id(json(post("/api/v1/inpatient-acute/wards/" + ward + "/beds", admin, "{\"label\":\"AZ-01\"}", null).andExpect(status().isCreated())));
            post("/api/v1/inpatient-acute/census-signoffs", admin, "{\"facilityId\":\"fac_x\",\"reference\":\"AZ-CENSUS\"}", "azs-census").andExpect(status().isCreated());   // W3 D1063: the gate is ON for X, so the census is signed before the first admission
            post("/api/v1/inpatient-acute/admissions", clin, "{\"patientId\":\"" + pid + "\",\"bedId\":\"" + bed + "\",\"provisionalDiagnosis\":\"" + MARK + " Malaria\"}", "azs-adm").andExpect(status().isCreated());
            String res = id(json(post("/api/v1/hospital-operations/resources", admin, "{\"facilityId\":\"fac_x\",\"name\":\"" + MARK + " Room\",\"category\":\"ROOM\",\"description\":\"d\",\"status\":\"AVAILABLE\",\"location\":\"L\"}", "azs-res").andExpect(status().isCreated())));
            // a product barcode only tenant X holds (natural-key route /product-identifiers/barcodes/{code}): the cross-tenant probe uses it, so tenant Y's own
            // schema-seeded synthetic barcode can never be mistaken for X's (W1 eMAR barcodes + W5 product master share the "barcodes" segment)
            post("/api/v1/orders-medication/product-identifiers", admin, "{\"facilityId\":\"fac_x\",\"itemName\":\"" + MARK + " ACT\",\"kind\":\"barcode\",\"value\":\"PID-ONLY-TENANT-X1\"}", "azs-pid").andExpect(status().isCreated());
            post("/api/v1/hospital-operations/bookings", clin, "{\"resourceId\":\"" + res + "\",\"purpose\":\"" + MARK + " booking\",\"patientId\":\"" + pid + "\",\"startsAt\":\"2030-01-15T09:00:00Z\",\"endsAt\":\"2030-01-15T10:00:00Z\"}", "azs-bk");
            // generic best-effort seeding: every collection POST (no path parameter) with its schema-derived body, so that every module has real rows to attack
            harvested = harvest();
            for (int pass = 0; pass < 3; pass++) {
              for (Op op : OPS) if (op.method().equals("POST") && !op.path().contains("{") && !op.path().startsWith("/api/v1/platform/control-plane")) {
                try {
                    MockHttpServletResponse sr = run(req(op, url(op, Map.of())).with(pass == 1 ? clin : admin));
                    if (pass == 2 && sr.getStatus() >= 300) System.out.println("AUTHZ seed " + op.key() + " -> " + sr.getStatus() + " " + sr.getContentAsString().replaceAll("\\s+", " ").substring(0, Math.min(160, sr.getContentAsString().length())));
                } catch (Exception ignored) { /* seeding only */ }
              }
              if (pass == 0) OWNER.update("insert into workforce.employee_pay_config (tenant_id, id, employee_id, version_no, effective_from, base_salary_xaf, created_at, created_by) "
                      + "select tenant_id, 'azs-pay-' || id, id, 1, date '2000-01-01', 100000, now(), 'azs-seed' from workforce.staff_employee where tenant_id = ? on conflict do nothing", X);   // D834: a payslip needs the clinic's pay configuration (synthetic test figure), so the payslip routes still have real rows to attack
              harvested = harvest();
            }
            // dual control (refund decisions): the seeded refund was requested by someone other than the admin who will decide it
            OWNER.update("update revenue_cycle.refund set requested_by = 'u-seed-requester' where tenant_id = ?", X);
            System.out.println("AUTHZ harvested tables: " + harvested.keySet());
            return harvested;
        }
    }

    private static final Map<String, String> SCHEMA_OF = new java.util.concurrent.ConcurrentHashMap<>();
    private static volatile String curSchema = "";

    /** Every key tenant X owns, by table name: the first non-tenant primary-key column of every table with a tenant_id, read with the owner connection (never by the application). */
    private Map<String, List<String>> harvest() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (var t : OWNER.queryForList("select k.table_schema s, k.table_name t, (array_agg(k.column_name order by k.ordinal_position) filter (where k.column_name <> 'tenant_id'))[1] c "
                + "from information_schema.key_column_usage k join information_schema.table_constraints tc on tc.constraint_name = k.constraint_name and tc.table_schema = k.table_schema and tc.table_name = k.table_name and tc.constraint_type = 'PRIMARY KEY' "
                + "where exists (select 1 from information_schema.columns c where c.table_schema = k.table_schema and c.table_name = k.table_name and c.column_name = 'tenant_id') "
                + "group by 1, 2 order by 1, 2")) {
            String s = (String) t.get("s"), n = (String) t.get("t"), c = (String) t.get("c");
            if (c == null) continue;
            SCHEMA_OF.put(n, s);
            out.computeIfAbsent(n, k -> new ArrayList<>()).addAll(OWNER.queryForList("select cast(r." + c + " as text) from " + s + "." + n + " r where r.tenant_id = ? order by (r::text like '%" + MARK + "%') desc, 1 limit 3", String.class, X));   // D396: rows carrying the marker first, then by key: deterministic and independent of heap order / other classes
        }
        out.values().removeIf(List::isEmpty);
        return out;
    }

    /** The tenant X key whose table matches a snake_case name, preferring the schema of the operation under test. */
    private static String pick(Map<String, List<String>> d, String snake) {
        String one = snake.endsWith("ies") ? snake.substring(0, snake.length() - 3) + "y" : snake.endsWith("s") ? snake.substring(0, snake.length() - 1) : snake;
        List<java.util.function.Predicate<String>> rules = List.of(t -> t.equals(snake) || t.equals(one) || t.equals(snake + "s"), t -> t.endsWith("_" + one) || t.endsWith("_" + snake), t -> t.startsWith(one + "_"));
        for (var rule : rules) {
            for (var e : d.entrySet()) if (curSchema.equals(SCHEMA_OF.get(e.getKey())) && rule.test(e.getKey())) return e.getValue().get(0);
            for (var e : d.entrySet()) if (rule.test(e.getKey())) return e.getValue().get(0);
        }
        return null;
    }

    /** Ids for the parameters of an operation: the tenant X key whose table matches the segment before the parameter, or none. */
    private Map<String, String> realIds(Op op) throws Exception {
        Map<String, List<String>> d = data();
        Map<String, String> ids = new LinkedHashMap<>();
        String[] seg = op.path().split("/");
        curSchema = op.node().get("tags").get(0).asString();
        for (int i = 1; i < seg.length; i++) {
            if (!seg[i].startsWith("{")) continue;
            String name = seg[i - 1];
            String v = switch (name) {
                case "numbering", "licensing-agreements" -> "fac_x";          // keyed by facility
                case "user-memberships" -> "SMPLx";                           // keyed by subject
                case "stock-summaries" -> "current";       // the one summary is the literal id "current"
                case "barcodes" -> op.path().startsWith("/api/v1/orders-medication/product-identifiers/") ? "PID-ONLY-TENANT-X1" : pick(d, "barcodes");   // tenant X's own product barcode (seeded above)
                case "api-clients" -> pick(d, "api_client");
                case "api-keys" -> pick(d, "api_key");
                default -> pick(d, name.replace('-', '_'));
            };
            if (v != null) ids.put(name, v);
        }
        return ids;
    }

    private List<String> countedTables;

    /** Row counts of tenant X in every table that has a tenant_id column (exact, owner connection, RLS bypassed on purpose). */
    private Map<String, Long> snapshot() {
        if (countedTables == null) {
            countedTables = OWNER.queryForList("select c.table_schema || '.' || c.table_name from information_schema.columns c join information_schema.tables x on x.table_schema = c.table_schema "
                    + "and x.table_name = c.table_name and x.table_type = 'BASE TABLE' where c.column_name = 'tenant_id' and c.table_schema not in ('pg_catalog','information_schema') order by 1", String.class);
        }
        StringBuilder q = new StringBuilder();
        for (String t : countedTables) q.append(q.length() == 0 ? "" : " union all ").append("select '").append(t).append("', count(*) from ").append(t).append(" where tenant_id = 'ten_x'");
        Map<String, Long> m = new TreeMap<>();
        OWNER.query(q.toString(), rs -> { m.put(rs.getString(1), rs.getLong(2)); });
        return m;
    }

    private static String diff(Map<String, Long> a, Map<String, Long> b) {
        List<String> d = new ArrayList<>();
        for (var e : a.entrySet()) if (!e.getValue().equals(b.get(e.getKey()))) d.add(e.getKey() + " " + e.getValue() + "->" + b.get(e.getKey()));
        return String.join(", ", d);
    }

    // ------------------------------------------------------------------------------------------------------------------------- table checks
    @Test @Order(1)
    void expectedRoleTableCoversEveryOperationAndNothingElse() {
        Set<String> spec = new TreeSet<>();
        OPS.forEach(o -> spec.add(o.key()));
        Set<String> missing = new TreeSet<>(spec);
        missing.removeAll(TABLE_ROLES.keySet());
        Set<String> stale = new TreeSet<>(TABLE_ROLES.keySet());
        stale.removeAll(spec);
        assertThat(missing).as("operations in openapi/opes-v1.json WITHOUT an entry in src/test/resources/authz/expected-roles.json. Add the roles the service allows (its *_ROLES constants / requireRole calls)").isEmpty();
        assertThat(stale).as("table entries for operations that no longer exist in the spec").isEmpty();
        TABLE_ROLES.forEach((k, v) -> assertThat(ROLES).as("roles of " + k).containsAll(v));
        assertThat(OPS.size()).isGreaterThan(250);
    }

    @Test @Order(2)
    void matrixDocumentIsFresh() throws Exception {
        String doc = document();
        if (REGEN) { Files.writeString(DOC, doc); return; }
        assertThat(Files.readString(DOC)).as("docs/AUTHORIZATION_MATRIX.md is stale: run mvn test -Dtest=AuthorizationMatrixE2eTest -Dauthz.regen=true and commit it").isEqualTo(doc);
    }

    private String document() {
        StringBuilder s = new StringBuilder();
        s.append("# Authorization matrix\n\nGenerated by `AuthorizationMatrixE2eTest` (D290) from `openapi/opes-v1.json` and `src/test/resources/authz/expected-roles.json`; the test fails when this file is stale. ")
         .append("Regenerate: `mvn test -Dtest=AuthorizationMatrixE2eTest -Dauthz.regen=true`.\n\n");
        s.append("Each row is asserted over real HTTP (real security chain, PostgreSQL as the NOBYPASSRLS role):\n\n")
         .append("1. no credentials: 401 (public routes: `GET /actuator/health` only; no spec operation is public)\n")
         .append("2. malformed, unsigned, forged or expired bearer, wrong scheme: 401 with one fixed body, never 500\n")
         .append("3. valid token, module flag ON, a role NOT in the Allowed column: 403 and nothing written (row counts of every tenant table unchanged for writes)\n")
         .append("4. a second tenant's admin (every flag ON) against the first tenant's real ids: 403/404, no marker strings from the owner's data, nothing written\n")
         .append("5. an API key scoped to every product except the row's product: refused by the key gateway (403, scope detail); `platform` and unmapped routes refused even for a key scoped to every grantable product\n")
         .append("6. each Allowed role is not refused (never 401/403)\n\n");
        s.append("Roles tested: ").append(String.join(", ", ROLES)).append(".\n\n");
        s.append("| Operation | Product | Flag | Allowed roles | API key | Note |\n|---|---|---|---|---|---|\n");
        for (Op o : OPS.stream().sorted(java.util.Comparator.comparing(Op::path).thenComparing(Op::method)).toList()) {
            String p = o.product(), flag = o.flag();
            boolean keyable = !p.isEmpty() && !p.equals("platform");
            s.append("| `").append(o.method()).append(' ').append(o.path()).append("` | ").append(p.isEmpty() ? "(none)" : p).append(" | ").append(flag.isEmpty() ? "-" : flag).append(" | ")
             .append(String.join(", ", TABLE_ROLES.getOrDefault(o.key(), List.of("?")))).append(" | ").append(keyable ? "scope " + p + (o.writes() ? ":write" : ":read") : "never").append(" | ")
             .append(OPEN_BY_DESIGN.getOrDefault(o.key(), VALIDATION_FIRST.contains(o.key()) ? "body validated before the role (BLOCKERS AUTHZ-2)" : ALLOWED_BUT_GATED.containsKey(o.key()) ? "also gated by a tenant/MFA precondition" : MEMBERSHIP_GATED.containsKey(o.key()) ? "members of the thread only (a non-member is 403 'not a member of this thread')" : OWN_QUEUE_ONLY.containsKey(o.key()) ? "desk roles: items of their own queue only" : NURSE_FORM_ONLY.containsKey(o.key()) ? (o.path().contains("cold-chain") ? "triage nurse and pharmacist: the fridge temperature log form only (another form is 403)" : "pharmacist: the requisition (purchase request) form only (another form is 403)") : OWN_SHIFT_ONLY.containsKey(o.key()) ? "cashier: their own shift only (another shift is 403)" : o.path().endsWith("/queues/{queue}") ? "desk roles: their own queue only (another queue is 403)" : "")).append(" |\n");
        }
        Map<String, Integer> perRole = new TreeMap<>();
        for (Op o : OPS) for (String r : TABLE_ROLES.getOrDefault(o.key(), List.of())) perRole.merge(r, 1, Integer::sum);
        s.append("\n## Operations reachable per role\n\n");
        for (String r : ROLES) s.append("- ").append(r).append(": ").append(perRole.getOrDefault(r, 0)).append(" of ").append(OPS.size()).append('\n');
        return s.toString();
    }

    // ------------------------------------------------------------------------------------------------------------------------- 1 and 2
    @Test @Order(3)
    void noCredentialsIs401EverywhereExceptTheListedPublicRoutes() throws Exception {
        List<String> bad = new ArrayList<>();
        for (Op op : OPS) {
            assertThat(PUBLIC_ROUTES).as("spec operation must not be public").doesNotContain(op.key());
            MockHttpServletResponse r = run(req(op, url(op, Map.of())));
            if (r.getStatus() != 401) bad.add(op.key() + " -> " + r.getStatus());
        }
        assertThat(bad).as("operations answering something other than 401 without credentials").isEmpty();
        mvc.perform(MockMvcRequestBuilders.get("/actuator/health")).andExpect(status().isOk());
        for (String p : List.of("/actuator/info", "/actuator/metrics", "/actuator/env", "/v3/api-docs", "/swagger-ui.html", "/api/v1/unknown", "/")) {
            assertThat(run(MockMvcRequestBuilders.get(p)).getStatus()).as(p).isEqualTo(401);
        }
    }

    @Test @Order(4)
    void malformedForgedOrExpiredBearerIs401WithOneFixedBody() throws Exception {
        String forged = enc("{\"alg\":\"RS256\",\"typ\":\"JWT\",\"kid\":\"k\"}") + "." + enc("{\"sub\":\"u\",\"tenant_id\":\"ten_x\",\"realm_access\":{\"roles\":[\"admin\"]},\"exp\":1}") + "." + enc("forged-signature");
        String unsigned = enc("{\"alg\":\"none\"}") + "." + enc("{\"sub\":\"u\",\"tenant_id\":\"ten_x\",\"realm_access\":{\"roles\":[\"saas_admin\"]},\"exp\":4102444800}") + ".";
        String expired = token(KEY, X, List.of("admin"), -3600, null);                 // genuinely signed, genuinely expired
        String notYet = token(KEY, X, List.of("admin"), 7200, 3600L);                  // genuinely signed, not valid yet
        String wrongKey = token(OTHER_KEY, X, List.of("admin"), 3600, null);           // same kid, signed by someone else
        List<String> headers = List.of("Bearer not-a-jwt", "Bearer " + forged, "Bearer " + unsigned, "Bearer ", "Bearer a.b.c", "Basic YWRtaW46YWRtaW4=", "Token " + forged, "Bearer " + forged + " extra",
                "Bearer " + expired, "Bearer " + notYet, "Bearer " + wrongKey);
        List<String> bad = new ArrayList<>();
        Set<String> bodies = new TreeSet<>();
        for (Op op : OPS) {
            for (String h : headers) {
                MockHttpServletResponse r = run(req(op, url(op, Map.of())).header("Authorization", h));
                if (r.getStatus() != 401) bad.add(op.key() + " [" + h.substring(0, Math.min(h.length(), 14)) + "] -> " + r.getStatus());
                bodies.add(r.getContentAsString());
                assertThat(r.getContentAsString()).as("the response never echoes a credential or tenant").doesNotContain("ten_x").doesNotContain("forged").doesNotContain("not-a-jwt");
            }
        }
        assertThat(bad).as("a bad bearer must be 401, never 500 or anything else").isEmpty();
        assertThat(bodies).as("one fixed 401 body for every bad credential").hasSize(1);
    }

    @Test @Order(8)
    void aRealSignedTokenIsJudgedByTheRealChain() throws Exception {
        String good = token(KEY, X, List.of("admin"), 3600, null);
        String list = "/api/v1/patient-access/patients";
        assertThat(run(MockMvcRequestBuilders.get(list).header("Authorization", "Bearer " + good)).getStatus()).isEqualTo(200);
        assertThat(run(MockMvcRequestBuilders.get(list).header("Authorization", "Bearer " + token(KEY, X, List.of("admin"), -60, null))).getStatus()).isEqualTo(401);
        assertThat(run(MockMvcRequestBuilders.get(list).header("Authorization", "Bearer " + token(OTHER_KEY, X, List.of("admin"), 3600, null))).getStatus()).isEqualTo(401);
        assertThat(run(MockMvcRequestBuilders.get(list).header("Authorization", "Bearer " + token(KEY, null, List.of("admin"), 3600, null))).getStatus()).as("no tenant claim fails closed").isEqualTo(403);
        assertThat(run(MockMvcRequestBuilders.get(list).header("Authorization", "Bearer " + token(KEY, X, List.of("superuser", "root"), 3600, null))).getStatus()).as("unknown roles are dropped, so no role").isEqualTo(403);
        assertThat(run(MockMvcRequestBuilders.get(list).header("Authorization", "Bearer " + token(KEY, X, List.of("patient"), 3600, null))).getStatus()).isEqualTo(403);
        // a token for tenant Y never reads tenant X's patients, even with the right role and a valid signature
        MockHttpServletResponse y = run(MockMvcRequestBuilders.get(list).header("Authorization", "Bearer " + token(KEY, Y, List.of("admin"), 3600, null)));
        assertThat(y.getStatus()).isEqualTo(200);
        assertThat(y.getContentAsString()).doesNotContain(MARK);
    }

    private static String enc(String s) { return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8)); }

    // ------------------------------------------------------------------------------------------------------------------------- 3
    @Test @Order(5)
    void aRoleTheRouteDoesNotAllowIs403AndWritesNothing() throws Exception {
        data();
        List<String> bad = new ArrayList<>();
        int denied = 0;
        for (Op op : OPS) {
            List<String> allowed = TABLE_ROLES.getOrDefault(op.key(), List.of());
            Map<String, Long> before = op.writes() ? snapshot() : null;
            for (String role : ROLES) {
                if (allowed.contains(role)) continue;
                MockHttpServletResponse r = run(req(op, url(op, realIds(op))).with(login(X, role)));
                denied++;
                boolean validationFirst = VALIDATION_FIRST.contains(op.key()) && r.getStatus() == 400;
                if (r.getStatus() != 403 && !validationFirst) bad.add(op.key() + " as " + role + " -> " + r.getStatus() + " " + r.getContentAsString());
            }
            if (before != null) {
                String d = diff(before, snapshot());
                if (!d.isEmpty()) bad.add(op.key() + " wrote while refused: " + d);
            }
        }
        assertThat(denied).isGreaterThan(1000);
        assertThat(bad).as("refused roles must get 403 and write nothing").isEmpty();
    }

    // ------------------------------------------------------------------------------------------------------------------------- 4
    @Test @Order(6)
    void anotherTenantsAdminNeverGetsTheOwnersRowsOrChangesThem() throws Exception {
        data();
        RequestPostProcessor attacker = login(Y, "admin");
        List<String> bad = new ArrayList<>();
        List<String> real = new ArrayList<>(), probeOnly = new ArrayList<>();
        for (Op op : OPS) {
            boolean byId = op.path().contains("{");
            Map<String, String> ids = byId ? realIds(op) : Map.of();
            if (byId) (ids.isEmpty() ? probeOnly : real).add(op.key());
            Map<String, Long> before = op.writes() ? snapshot() : null;
            MockHttpServletResponse r = run(req(op, url(op, ids)).with(attacker));
            String body = r.getContentAsString();
            if (body.contains(MARK) || body.contains(X)) bad.add(op.key() + " leaked marker/tenant: " + body);
            boolean refused = r.getStatus() == 403 || r.getStatus() == 404;
            boolean invalidBody = op.writes() && List.of(400, 409, 412).contains(r.getStatus());   // the schema-derived body is rejected before any lookup; nothing is written (checked below)
            boolean ownScope = OWN_SCOPE_GET.contains(op.key()) && r.getStatus() == 200;
            if (byId && !refused && !invalidBody && !ownScope) bad.add(op.key() + " (id route) -> " + r.getStatus() + " " + body);
            if (!byId && r.getStatus() >= 500) bad.add(op.key() + " -> " + r.getStatus());
            if (before != null) { String d = diff(before, snapshot()); if (!d.isEmpty()) bad.add(op.key() + " changed tenant X: " + d); }
        }
        // the control: the owner's admin reads the same ids, so the 403/404 above is isolation and not an invalid id
        int controls = 0;
        RequestPostProcessor owner = login(X, "admin");
        for (Op op : OPS) {
            if (!op.method().equals("GET") || !op.path().contains("{")) continue;
            Map<String, String> ids = realIds(op);
            if (ids.isEmpty()) continue;
            MockHttpServletResponse r = run(req(op, url(op, ids)).with(owner));
            if (r.getStatus() == 200 && r.getContentAsString().contains(MARK)) controls++;
        }
        System.out.println("AUTHZ cross-tenant: id routes with a real id=" + real.size() + ", probe-only (no id available)=" + probeOnly.size() + ", GET controls returning X's marker=" + controls);
        System.out.println("AUTHZ probe-only: " + probeOnly);
        assertThat(bad).as("tenant Y must not read or change tenant X").isEmpty();
        assertThat(controls).as("GET-by-id controls where the owner really reads the marker").isGreaterThanOrEqualTo(5);
    }

    // ------------------------------------------------------------------------------------------------------------------------- 5
    @Test @Order(7)
    void anApiKeyForAnotherProductOrThePlatformSurfaceIs403() throws Exception {
        data();
        RequestPostProcessor admin = login(X, "admin");
        String client = id(json(post("/api/v1/platform/api-clients", admin, "{\"name\":\"AZ Partner\",\"facilityIds\":[\"fac_x\"]}", "az-client").andExpect(status().isCreated())));
        Set<String> products = new TreeSet<>(com.opeshealth.platform.domain.ApiProducts.PRODUCTS);
        Map<String, String> allBut = new LinkedHashMap<>();
        for (String p : products) {
            StringBuilder sc = new StringBuilder();
            for (String q : products) if (!q.equals(p)) sc.append(sc.length() == 0 ? "" : ",").append("{\"product\":\"").append(q).append("\",\"access\":\"write\"}");
            allBut.put(p, issue(admin, client, sc.toString(), "az-key-but-" + p));
        }
        StringBuilder every = new StringBuilder();
        for (String q : products) every.append(every.length() == 0 ? "" : ",").append("{\"product\":\"").append(q).append("\",\"access\":\"write\"}");
        String all = issue(admin, client, every.toString(), "az-key-all");
        post("/api/v1/platform/api-clients/" + client + "/keys", admin, "{\"scopes\":[{\"product\":\"platform\",\"access\":\"write\"}]}", "az-key-plat").andExpect(status().isBadRequest());   // platform is not grantable
        List<String> bad = new ArrayList<>();
        for (Op op : OPS) {
            String p = op.product();
            boolean keyable = !p.isEmpty() && !p.equals("platform");
            if (keyable) assertThat(products).as("spec product of " + op.key() + " is a grantable product").contains(p);
            String key = keyable ? allBut.get(p) : all;
            MockHttpServletResponse r = run(req(op, url(op, realIds(op))).header("Authorization", "ApiKey " + key));
            if (r.getStatus() != 403 || !r.getContentAsString().contains("does not carry the scope")) bad.add(op.key() + " [" + p + "] -> " + r.getStatus() + " " + r.getContentAsString());
        }
        assertThat(bad).as("a key without the product scope (or any key on platform/unmapped routes) is refused by the key gateway").isEmpty();
        // the mapping is not merely deny-all: a read-only key for patient-health-id gets through its own GET routes and is stopped on its writes by scope
        String ro = issue(admin, client, "{\"product\":\"patient-health-id\",\"access\":\"read\"}", "az-key-ro");
        assertThat(run(MockMvcRequestBuilders.get("/api/v1/patient-access/patients").header("Authorization", "ApiKey " + ro)).getStatus()).isEqualTo(200);
        MockHttpServletResponse w = run(MockMvcRequestBuilders.post("/api/v1/patient-access/patients").header("Authorization", "ApiKey " + ro).contentType("application/json").header("Idempotency-Key", "az-ro-w").content("{}"));
        assertThat(w.getStatus()).isEqualTo(403);
        assertThat(w.getContentAsString()).contains("does not carry the scope");
    }

    private String issue(RequestPostProcessor admin, String client, String scopes, String idem) throws Exception {
        String body = "{\"scopes\":[" + scopes + "],\"ttlDays\":30}";
        return json(post("/api/v1/platform/api-clients/" + client + "/keys", admin, body, idem).andExpect(status().isCreated())).get("apiKey").asString();
    }

    // ------------------------------------------------------------------------------------------------------------------------- 6 and probe
    @Test @Order(9)
    void everyAllowedRoleIsNotRefusedAndNothingAnswers5xx() throws Exception {
        data();
        Map<String, List<String>> observed = new TreeMap<>();
        Map<String, String> statuses = new TreeMap<>();
        List<String> bad = new ArrayList<>();
        for (Op op : OPS) {
            List<String> seen = new ArrayList<>();
            StringBuilder st = new StringBuilder();
            for (String role : ROLES) {
                MockHttpServletResponse r = run(req(op, url(op, realIds(op))).with(login(X, role)));
                if (op.key().equals("PUT /api/v1/platform/w3-gates")) enableW3Gates(X);   // a generated body may switch a gate OFF; the next route needs it ON
                if (r.getStatus() >= 500) bad.add(op.key() + " as " + role + " -> " + r.getStatus() + " " + r.getContentAsString());
                if (r.getStatus() != 401 && r.getStatus() != 403) seen.add(role);
                st.append(r.getStatus()).append(' ');
                boolean gated = r.getStatus() == 403 && ((ALLOWED_BUT_GATED.containsKey(op.key()) && r.getContentAsString().contains(ALLOWED_BUT_GATED.get(op.key())))
                        || (MEMBERSHIP_GATED.containsKey(op.key()) && r.getContentAsString().contains(MEMBERSHIP_GATED.get(op.key())))
                        || (DESK_ROLES.contains(role) && OWN_QUEUE_ONLY.containsKey(op.key()) && r.getContentAsString().contains(OWN_QUEUE_ONLY.get(op.key())))
                        || (FORM_LIMITED_ROLES.contains(role) && NURSE_FORM_ONLY.containsKey(op.key()) && r.getContentAsString().contains(NURSE_FORM_ONLY.get(op.key())))
                        || ("cashier".equals(role) && OWN_SHIFT_ONLY.containsKey(op.key()) && r.getContentAsString().contains(OWN_SHIFT_ONLY.get(op.key()))));
                if (TABLE_ROLES.getOrDefault(op.key(), List.of()).contains(role) && (r.getStatus() == 401 || r.getStatus() == 403) && !gated) bad.add(op.key() + " table allows " + role + " but got " + r.getStatus() + " " + r.getContentAsString());
            }
            observed.put(op.key(), seen);
            statuses.put(op.key(), st.toString().trim());
        }
        if (Boolean.getBoolean("authz.probe")) {
            Files.createDirectories(Path.of("target"));
            Files.writeString(Path.of("target/authz-probe.json"), JSON.writerWithDefaultPrettyPrinter().writeValueAsString(observed));
            Files.writeString(Path.of("target/authz-probe-status.json"), JSON.writerWithDefaultPrettyPrinter().writeValueAsString(statuses));
        }
        assertThat(bad).as("allowed roles must not be refused and no operation may answer 5xx").isEmpty();
    }
}
