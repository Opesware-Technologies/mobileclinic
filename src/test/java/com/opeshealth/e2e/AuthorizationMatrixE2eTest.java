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
    static final List<String> ROLES = List.of("saas_admin", "research_officer", "admin", "clinician", "patient", "fhir_partner", "platform_admin");
    /** The ONLY routes reachable without credentials. Spec operations: none. Outside the spec: the actuator health probe. */
    static final Set<String> PUBLIC_ROUTES = Set.of("GET /actuator/health");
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
            if (!"platform".equals(tag)) return "api." + tag;
            if (path.startsWith("/api/v1/platform/webhooks")) return "api.webhooks";
            if (path.startsWith("/api/v1/platform/api-clients") || path.startsWith("/api/v1/platform/api-keys") || path.startsWith("/api/v1/platform/api-usage")) return "api.keys";
            return "";
        }
    }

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
            for (String t : List.of(X, Y)) for (String f : MODULE_FLAGS)
                OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values (?,?,true) on conflict (tenant_id, flag) do update set enabled = true", t, f);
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

    private static JsonNode sample(JsonNode schema, int depth) {
        var f = JSON.getNodeFactory();
        if (schema == null || schema.isMissingNode()) return f.objectNode();
        if (schema.has("$ref")) return sample(SPEC.at("/" + schema.get("$ref").asString().substring(2)), depth);
        if (schema.has("enum")) return schema.get("enum").get(0);
        if (schema.has("allOf")) return sample(schema.get("allOf").get(0), depth);
        if (schema.has("oneOf")) return sample(schema.get("oneOf").get(0), depth);
        if (schema.has("anyOf")) {
            for (JsonNode alt : schema.get("anyOf")) if (!"null".equals(alt.path("type").asString(""))) return sample(alt, depth);
            return f.nullNode();
        }
        JsonNode t = schema.path("type");
        String type = "object";
        if (t.isArray()) { for (JsonNode x : t) if (!"null".equals(x.asString())) { type = x.asString(); break; } }
        else if (t.isString()) type = t.asString();
        switch (type) {
            case "integer", "number": return f.numberNode(Math.max(1, schema.path("minimum").asInt(1)));
            case "boolean": return f.booleanNode(false);
            case "string":
                return f.stringNode(switch (schema.path("format").asString("")) {
                    case "date-time" -> "2030-01-01T00:00:00Z";
                    case "date" -> "2030-01-01";
                    case "uuid" -> java.util.UUID.randomUUID().toString();
                    default -> "x";
                });
            case "array": return f.arrayNode();
            default:
                var o = f.objectNode();
                if (depth < 3 && schema.has("properties")) for (var e : schema.get("properties").properties()) o.set(e.getKey(), sample(e.getValue(), depth + 1));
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
            post("/api/v1/inpatient-acute/admissions", clin, "{\"patientId\":\"" + pid + "\",\"bedId\":\"" + bed + "\",\"provisionalDiagnosis\":\"" + MARK + " Malaria\"}", "azs-adm").andExpect(status().isCreated());
            String res = id(json(post("/api/v1/hospital-operations/resources", admin, "{\"facilityId\":\"fac_x\",\"name\":\"" + MARK + " Room\",\"category\":\"ROOM\",\"description\":\"d\",\"status\":\"AVAILABLE\",\"location\":\"L\"}", "azs-res").andExpect(status().isCreated())));
            post("/api/v1/hospital-operations/bookings", clin, "{\"resourceId\":\"" + res + "\",\"purpose\":\"" + MARK + " booking\",\"patientId\":\"" + pid + "\",\"startsAt\":\"2030-01-15T09:00:00Z\",\"endsAt\":\"2030-01-15T10:00:00Z\"}", "azs-bk");
            harvested = harvest();
            return harvested;
        }
    }

    /** Every id tenant X owns, by table name, read with the owner connection (never by the application). */
    private Map<String, List<String>> harvest() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (var t : OWNER.queryForList("select c.table_schema s, c.table_name t from information_schema.columns c join information_schema.columns d on d.table_schema = c.table_schema and d.table_name = c.table_name "
                + "join information_schema.tables x on x.table_schema = c.table_schema and x.table_name = c.table_name and x.table_type = 'BASE TABLE' "
                + "where c.column_name = 'tenant_id' and d.column_name = 'id' order by 1, 2")) {
            String s = (String) t.get("s"), n = (String) t.get("t");
            out.computeIfAbsent(n, k -> new ArrayList<>()).addAll(OWNER.queryForList("select cast(id as text) from " + s + "." + n + " where tenant_id = ? limit 3", String.class, X));
        }
        out.values().removeIf(List::isEmpty);
        return out;
    }

    /** Ids for the parameters of an operation: the tenant X id whose table matches the segment before the parameter, or none. */
    private Map<String, String> realIds(Op op) throws Exception {
        Map<String, List<String>> d = data();
        Map<String, String> ids = new LinkedHashMap<>();
        String[] seg = op.path().split("/");
        for (int i = 1; i < seg.length; i++) {
            if (!seg[i].startsWith("{")) continue;
            String s = seg[i - 1].replace('-', '_');
            String one = s.endsWith("ies") ? s.substring(0, s.length() - 3) + "y" : s.endsWith("s") ? s.substring(0, s.length() - 1) : s;
            for (var e : d.entrySet()) {
                String t = e.getKey();
                if (t.equals(s) || t.equals(one) || t.equals(s + "s")) { ids.put(seg[i - 1], e.getValue().get(0)); break; }
            }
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
        s.append("| Operation | Product | Flag | Allowed roles | API key |\n|---|---|---|---|---|\n");
        for (Op o : OPS.stream().sorted(java.util.Comparator.comparing(Op::path).thenComparing(Op::method)).toList()) {
            String p = o.product(), flag = o.flag();
            boolean keyable = !p.isEmpty() && !p.equals("platform");
            s.append("| `").append(o.method()).append(' ').append(o.path()).append("` | ").append(p.isEmpty() ? "(none)" : p).append(" | ").append(flag.isEmpty() ? "-" : flag).append(" | ")
             .append(String.join(", ", TABLE_ROLES.getOrDefault(o.key(), List.of("?")))).append(" | ").append(keyable ? "scope " + p + (o.writes() ? ":write" : ":read") : "never").append(" |\n");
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
                if (r.getStatus() != 403) bad.add(op.key() + " as " + role + " -> " + r.getStatus() + " " + r.getContentAsString());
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
            if (byId && r.getStatus() != 403 && r.getStatus() != 404) bad.add(op.key() + " (id route) -> " + r.getStatus() + " " + body);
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
        List<String> bad = new ArrayList<>();
        for (Op op : OPS) {
            List<String> seen = new ArrayList<>();
            for (String role : ROLES) {
                MockHttpServletResponse r = run(req(op, url(op, realIds(op))).with(login(X, role)));
                if (r.getStatus() >= 500) bad.add(op.key() + " as " + role + " -> " + r.getStatus() + " " + r.getContentAsString());
                if (r.getStatus() != 401 && r.getStatus() != 403) seen.add(role);
                if (TABLE_ROLES.getOrDefault(op.key(), List.of()).contains(role) && (r.getStatus() == 401 || r.getStatus() == 403)) bad.add(op.key() + " table allows " + role + " but got " + r.getStatus() + " " + r.getContentAsString());
            }
            observed.put(op.key(), seen);
        }
        if (Boolean.getBoolean("authz.probe")) {
            Files.createDirectories(Path.of("target"));
            Files.writeString(Path.of("target/authz-probe.json"), JSON.writerWithDefaultPrettyPrinter().writeValueAsString(observed));
        }
        assertThat(bad).as("allowed roles must not be refused and no operation may answer 5xx").isEmpty();
    }
}
