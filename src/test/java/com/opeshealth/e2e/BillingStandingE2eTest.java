package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.domain.BillingSafePaths;
import com.opeshealth.platform.domain.BillingStanding;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/** W4/W5 platform billing standing (D1120-D1129): configurable per contract, UNCONFIGURED restricts nothing, read-only never blocks care or reads. Synthetic values only. */
class BillingStandingE2eTest extends E2eBase {
    static final String CLINIC = "ten_bs1", OPS = "ten_bs0";
    static final String CP = "/api/v1/platform/control-plane";

    static {
        for (String t : List.of(CLINIC, OPS)) {
            OWNER.update("insert into platform.tenants (tenant_id, display_name) values (?, ?) on conflict do nothing", t, "Tenant " + t);
            for (String f : MODULE_FLAGS) OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values (?, ?, true) on conflict (tenant_id, flag) do update set enabled = true", t, f);
        }
        OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values (?, 'api.platform_admin', true) on conflict (tenant_id, flag) do update set enabled = true", OPS);   // the operator's own tenant
    }

    private String terms(long grace, String action) { return "{\"contractReference\":\"CONTRACT-TEST-1\",\"graceDays\":" + grace + ",\"afterGraceAction\":\"" + action + "\",\"reason\":\"signed contract test\"}"; }

    private void setTerms(RequestPostProcessor op, long ifMatch, String body) throws Exception {
        sendMatch("PUT", CP + "/tenants/" + CLINIC + "/billing-terms", op, body, null, ifMatch).andExpect(status().isOk());
    }

    private void overdue(RequestPostProcessor op, Instant since) throws Exception {
        send("PUT", CP + "/tenants/" + CLINIC + "/billing-overdue", op, "{\"overdueSince\":" + (since == null ? "null" : "\"" + since + "\"") + ",\"reason\":\"test\"}", null).andExpect(status().isOk());
    }

    @Test
    void graceAndReadOnlyComeFromTheContractAndNeverBlockCareOrReads() throws Exception {
        var op = login(OPS, "platform_admin");
        var admin = login(CLINIC, "admin");
        var clinician = login(CLINIC, "clinician");
        String unsafeWrite = "/api/v1/revenue-cycle/tariff-prices";   // outside the safe routes; an empty body is judged only AFTER the standing

        // ---- nothing configured: UNCONFIGURED, nothing restricted -------------------------------------------------------------------------
        assertThat(json(get("/api/v1/platform/billing-standing", admin).andExpect(status().isOk())).get("state").asString()).isEqualTo("UNCONFIGURED");
        assertThat(json(get(CP + "/tenants/" + CLINIC + "/billing-terms", op).andExpect(status().isOk())).get("unconfigured").asBoolean()).isTrue();
        overdue(op, Instant.now().minus(400, ChronoUnit.DAYS));                                       // overdue for a year, but no term was configured
        post(unsafeWrite, admin, "{}", "bs-w0").andExpect(status().isBadRequest());                      // reaches the controller: not blocked
        assertThat(json(get("/api/v1/platform/billing-standing", admin)).get("state").asString()).isEqualTo("UNCONFIGURED");

        // ---- role before body, validation, version ---------------------------------------------------------------------------------------
        sendMatch("PUT", CP + "/tenants/" + CLINIC + "/billing-terms", login(OPS, "admin"), "{}", null, 0).andExpect(status().isForbidden());       // an admin of the operator tenant is not a platform_admin: 403 before the body is judged
        sendMatch("PUT", CP + "/tenants/" + CLINIC + "/billing-terms", admin, "{}", null, 0).andExpect(status().isNotFound());          // the control plane is not even enabled for a clinic
        sendMatch("PUT", CP + "/tenants/" + CLINIC + "/billing-terms", op, "{\"graceDays\":5,\"reason\":\"x\"}", null, 1).andExpect(status().isBadRequest());    // both or neither
        sendMatch("PUT", CP + "/tenants/" + CLINIC + "/billing-terms", op, "{\"graceDays\":5,\"afterGraceAction\":\"suspend_all\",\"reason\":\"x\"}", null, 1).andExpect(status().isBadRequest());
        sendMatch("PUT", CP + "/tenants/" + CLINIC + "/billing-terms", op, terms(5, "read_only").replace("signed contract test", ""), null, 1).andExpect(status().isBadRequest());   // reason required
        long v = json(get(CP + "/tenants/" + CLINIC + "/billing-terms", op)).get("version").asLong();
        sendMatch("PUT", CP + "/tenants/" + CLINIC + "/billing-terms", op, terms(5, "read_only"), null, v + 7).andExpect(status().is4xxClientError());   // stale version

        // ---- configured, inside grace: still nothing restricted ---------------------------------------------------------------------------
        setTerms(op, v, terms(5, "read_only"));
        overdue(op, Instant.now().minus(1, ChronoUnit.DAYS));
        assertThat(json(get("/api/v1/platform/billing-standing", admin)).get("state").asString()).isEqualTo("GRACE");
        post(unsafeWrite, admin, "{}", "bs-w1").andExpect(status().isBadRequest());

        // ---- past grace and read_only: writes outside the safe routes are refused; reads, care and emergency patient registration are not --
        overdue(op, Instant.now().minus(30, ChronoUnit.DAYS));
        JsonNode st = json(get("/api/v1/platform/billing-standing", clinician).andExpect(status().isOk()));
        assertThat(st.get("state").asString()).isEqualTo("READ_ONLY");
        assertThat(st.get("restrictsWrites").asBoolean()).isTrue();
        JsonNode blocked = json(post(unsafeWrite, admin, "{}", "bs-w2").andExpect(status().isForbidden()));
        assertThat(blocked.get("code").asString()).isEqualTo("BILLING_READ_ONLY");
        get("/api/v1/revenue-cycle/invoices", admin).andExpect(status().isOk());                               // existing records stay readable
        get("/api/v1/revenue-cycle/tariff-prices", admin).andExpect(status().isOk());
        post("/api/v1/patient-access/patients", admin, "{\"facilityId\":\"fac_a\",\"fullName\":\"Emergency Person\",\"age\":30,\"gender\":\"male\",\"phone\":\"+237600000606\",\"village\":\"V\",\"preferredLanguage\":\"fr\"}", "bs-p1").andExpect(status().isCreated());   // emergency registration works
        post("/api/v1/platform/user-memberships/nobody/suspension", admin, "{\"version\":1,\"reason\":\"x\"}", null).andExpect(status().is4xxClientError());   // reaches the controller (not BILLING_READ_ONLY)
        assertThat(BillingSafePaths.isSafe("/api/v1/outpatient-clinical/emergency/visits")).isTrue();
        assertThat(BillingSafePaths.isSafe("/api/v1/inpatient-acute/news2")).isTrue();
        assertThat(BillingSafePaths.isSafe("/api/v1/revenue-cycle/invoices")).isFalse();

        // ---- another tenant is unaffected; the operator can clear it ----------------------------------------------------------------------
        assertThat(json(get("/api/v1/platform/billing-standing", login(OPS, "admin"))).get("state").asString()).isEqualTo("UNCONFIGURED");
        overdue(op, null);
        assertThat(json(get("/api/v1/platform/billing-standing", admin)).get("state").asString()).isEqualTo("CURRENT");
        post(unsafeWrite, admin, "{}", "bs-w3").andExpect(status().isBadRequest());

        // ---- notify_only after grace: flagged, not restricted ------------------------------------------------------------------------------
        long v2 = json(get(CP + "/tenants/" + CLINIC + "/billing-terms", op)).get("version").asLong();
        setTerms(op, v2, terms(2, "notify_only"));
        overdue(op, Instant.now().minus(30, ChronoUnit.DAYS));
        assertThat(json(get("/api/v1/platform/billing-standing", admin)).get("state").asString()).isEqualTo("OVERDUE_NO_RESTRICTION");
        post(unsafeWrite, admin, "{}", "bs-w4").andExpect(status().isBadRequest());

        // ---- every change is in the append-only history -------------------------------------------------------------------------------------
        assertThat(owned("select count(*) from platform.tenant_billing_terms_history where tenant_id = ?", CLINIC)).isGreaterThanOrEqualTo(5);
    }

    @Test
    void theStandingRulesArePureData() {
        var now = Instant.parse("2030-01-31T00:00:00Z");
        assertThat(BillingStanding.evaluate(null, null, now.minusSeconds(999999), now).state()).isEqualTo(BillingStanding.State.UNCONFIGURED);
        assertThat(BillingStanding.evaluate(3, "read_only", null, now).state()).isEqualTo(BillingStanding.State.CURRENT);
        assertThat(BillingStanding.evaluate(3, "read_only", now.minus(2, ChronoUnit.DAYS), now).state()).isEqualTo(BillingStanding.State.GRACE);
        assertThat(BillingStanding.evaluate(0, "read_only", now.minusSeconds(1), now).state()).isEqualTo(BillingStanding.State.READ_ONLY);
        assertThat(BillingStanding.evaluate(3, "notify_only", now.minus(9, ChronoUnit.DAYS), now).restrictsWrites()).isFalse();
    }
}
