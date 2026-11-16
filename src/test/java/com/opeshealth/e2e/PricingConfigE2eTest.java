package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.hospital_operations.application.ChargePort;
import com.opeshealth.hospital_operations.application.WorkflowConsumer;
import com.opeshealth.platform.domain.TenantContext;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/**
 * Pricing is configuration (D801-D809), proven end to end on real PostgreSQL as the NOBYPASSRLS role with synthetic data: two clinics load the same service names, price them DIFFERENTLY with the CSV tools,
 * and the same service produces different invoice totals; a service nobody priced is a flagged UNPRICED line, shows in the readiness check, and nothing is defaulted. All prices below are made up for the test.
 */
class PricingConfigE2eTest extends E2eBase {
    static final String P1 = "ten_pr1", P2 = "ten_pr2";
    static final String BASE = "/api/v1/revenue-cycle/pricing";

    static {
        for (String t : List.of(P1, P2)) {
            OWNER.update("insert into platform.tenants (tenant_id, display_name) values (?, ?) on conflict do nothing", t, "Tenant " + t);
            for (String f : MODULE_FLAGS) OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values (?, ?, true) on conflict (tenant_id, flag) do update set enabled = true", t, f);
        }
    }

    @Autowired ChargePort charges;

    private static String csvBody(String csv, boolean dryRun) { return "{\"csv\":" + JSON.writeValueAsString(csv) + ",\"dryRun\":" + dryRun + "}"; }

    private String patient(RequestPostProcessor admin, String name, String key) throws Exception {
        return json(post("/api/v1/patient-access/patients", admin, "{\"facilityId\":\"fac_a\",\"fullName\":\"" + name + "\",\"age\":40,\"gender\":\"female\",\"phone\":\"+237600000303\",\"village\":\"Village A\",\"preferredLanguage\":\"fr\"}", key)
                .andExpect(status().isCreated())).get("id").asString();
    }

    private ChargePort.Posted charge(String tenant, String patientId, String ref, String key) {
        var system = new TenantContext(tenant, Set.of("*"), "system:pricing-test", Set.of(WorkflowConsumer.SYSTEM_ROLE), false);
        return charges.post(system, new ChargePort.Charge(patientId, ChargePort.Kind.SERVICE, List.of(ref), "General consultation", 1, key));
    }

    private JsonNode invoice(RequestPostProcessor admin, String invoiceId) throws Exception { return json(get("/api/v1/revenue-cycle/invoices/" + invoiceId, admin).andExpect(status().isOk())); }

    @Test
    void twoClinicsPriceTheSameServiceDifferentlyAndAnUnpricedLineIsFlagged() throws Exception {
        var a1 = login(P1, "admin");
        var a2 = login(P2, "admin");
        var clin = login(P1, "clinician");
        String starter = "kind,name\nservice,General consultation\nlab_test,Full blood count\nbed,icu\n";

        // ---- starter template: names only, dry run counts, apply creates unpriced items, replay changes nothing --------------------------
        assertThat(owned("select count(*) from revenue_cycle.catalogue_item where tenant_id = ?", P1)).isZero();   // nothing is seeded
        JsonNode dry = json(post(BASE + "/starter-template", a1, csvBody(starter, true), null).andExpect(status().isOk()));
        assertThat(dry.get("dryRun").asBoolean()).isTrue();
        assertThat(dry.get("created").asInt()).isEqualTo(3);
        assertThat(owned("select count(*) from revenue_cycle.catalogue_item where tenant_id = ?", P1)).isZero();   // dry run wrote nothing
        assertThat(json(post(BASE + "/starter-template", a1, csvBody(starter, false), null).andExpect(status().isOk())).get("created").asInt()).isEqualTo(3);
        JsonNode again = json(post(BASE + "/starter-template", a1, csvBody(starter, false), null).andExpect(status().isOk()));
        assertThat(again.get("created").asInt()).isZero();
        assertThat(again.get("unchanged").asInt()).isEqualTo(3);
        assertThat(owned("select count(*) from revenue_cycle.catalogue_item where tenant_id = ? and tariff_code is not null", P1)).isZero();   // no price was invented
        post(BASE + "/starter-template", a1, csvBody("kind,name,standardPriceXaf\nservice,X,100\n", true), null).andExpect(status().isBadRequest());   // names only

        // ---- the readiness check lists every unpriced item; not ready ---------------------------------------------------------------------
        JsonNode r0 = json(get(BASE + "/readiness", a1).andExpect(status().isOk()));
        assertThat(r0.get("ready").asBoolean()).isFalse();
        assertThat(r0.get("catalogued").asInt()).isEqualTo(3);
        assertThat(r0.get("unpricedItems").asInt()).isEqualTo(3);
        assertThat(r0.get("gaps")).hasSize(3);
        assertThat(r0.get("gaps").get(0).get("reason").asString()).isEqualTo("NO_TARIFF_LINKED");
        assertThat(r0.get("categories").size()).isEqualTo(6);

        // ---- an automatic charge for the unpriced service is a flagged UNPRICED line (0), never a default number ------------------------
        String pid1 = patient(a1, "Synthetic Pricing One", "pr1-p");
        var posted = charge(P1, pid1, "General consultation", "pr1:consult");
        assertThat(posted.unpriced()).isTrue();
        JsonNode inv1 = invoice(a1, posted.invoiceId());
        assertThat(inv1.get("totalAmount").asLong()).isZero();
        assertThat(inv1.get("lines").get(0).get("unpriced").asBoolean()).isTrue();
        assertThat(json(get(BASE + "/readiness", a1)).get("unpricedInvoiceLines").asLong()).isEqualTo(1);

        // ---- role is checked BEFORE the body: a clinician gets 403 whatever the body says ---------------------------------------------------
        post(BASE + "/import", clin, "{\"csv\":\"not,a,valid,header\\n\"}", null).andExpect(status().isForbidden());
        post(BASE + "/starter-template", clin, "{}", null).andExpect(status().isForbidden());
        send("PUT", BASE + "/settings", clin, "{\"currencyCode\":\"zzz\"}", null).andExpect(status().isForbidden());
        get(BASE + "/readiness", clin).andExpect(status().isOk());   // tariffs are readable by clinicians
        post(BASE + "/import", a1, "{}", null).andExpect(status().isBadRequest());

        // ---- price import: dry run reports per-row reasons, apply is all or nothing ---------------------------------------------------------
        String bad = "kind,code,standardPriceXaf,category\nservice,GENERAL-CONSULTATION,12.5,consultation\nlab_test,FULL-BLOOD-COUNT,3500,\nservice,NOPE,100,consultation\nservice,GENERAL-CONSULTATION,,consultation\nbed,ICU,,\n";
        JsonNode d = json(post(BASE + "/import", a1, csvBody(bad, true), null).andExpect(status().isOk()));
        assertThat(d.get("rejected").asInt()).isEqualTo(4);
        assertThat(d.get("created").asInt()).isEqualTo(1);
        assertThat(d.get("rejects").get(0).get("row").asInt()).isEqualTo(1);
        assertThat(d.get("rejects").get(0).get("reason").asString()).contains("whole number");
        assertThat(d.get("rejects").get(1).get("reason").asString()).contains("no catalogue item");
        assertThat(d.get("rejects").get(2).get("reason").asString()).contains("required");
        post(BASE + "/import", a1, csvBody(bad, false), null).andExpect(status().isBadRequest());
        assertThat(owned("select count(*) from revenue_cycle.tariff_price where tenant_id = ?", P1)).isZero();   // nothing partial
        assertThat(owned("select count(*) from revenue_cycle.tariff_change where tenant_id = ?", P1)).isZero();

        String good1 = "kind,code,standardPriceXaf,category\nservice,GENERAL-CONSULTATION,12000,consultation\nlab_test,FULL-BLOOD-COUNT,3500,\nbed,ICU,45000,\n";
        JsonNode ap = json(post(BASE + "/import", a1, csvBody(good1, false), null).andExpect(status().isOk()));
        assertThat(ap.get("created").asInt()).isEqualTo(3);
        assertThat(ap.get("linked").asInt()).isEqualTo(3);
        assertThat(owned("select count(*) from revenue_cycle.tariff_price where tenant_id = ?", P1)).isZero();    // D1080: proposals only, nothing is priced yet
        assertThat(owned("select count(*) from revenue_cycle.tariff_change where tenant_id = ? and status = 'draft'", P1)).isEqualTo(3);
        approveTariffDrafts(P1, login(P1, "admin", "u-checker-" + P1));
        assertThat(owned("select count(*) from revenue_cycle.tariff_price where tenant_id = ? and approval_id is not null", P1)).isEqualTo(3);
        JsonNode rep = json(post(BASE + "/import", a1, csvBody(good1, false), null).andExpect(status().isOk()));   // idempotent
        assertThat(rep.get("created").asInt() + rep.get("updated").asInt() + rep.get("linked").asInt()).isZero();
        assertThat(rep.get("unchanged").asInt()).isEqualTo(3);
        assertThat(owned("select count(*) from revenue_cycle.catalogue_item where tenant_id = ? and tariff_code is not null", P1)).isEqualTo(3);
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = ? and action = 'UPDATE_TARIFF' and details like 'Bulk import proposed tariff%'", P1)).isEqualTo(3);
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = ? and action = 'IMPORT_DATA' and details like 'Imported price list%'", P1)).isEqualTo(2);

        // a price CHANGE is audited and writes the tariff_adjustment journal entry
        JsonNode chg = json(post(BASE + "/import", a1, csvBody("tariffCode,standardPriceXaf\nFULL-BLOOD-COUNT,4000\n", false), null).andExpect(status().isOk()));
        assertThat(chg.get("updated").asInt()).isEqualTo(1);
        approveTariffDrafts(P1, login(P1, "admin", "u-checker-" + P1));
        assertThat(owned("select count(*) from revenue_cycle.accounting_journal_entry where tenant_id = ? and transaction_type = 'tariff_adjustment'", P1)).isEqualTo(1);
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = ? and details like 'Bulk import proposed change of tariff FULL-BLOOD-COUNT: 3500 -> 4000%'", P1)).isEqualTo(1);

        // ---- the posted unpriced line still blocks readiness until the cashier prices it ------------------------------------------------------
        JsonNode r1 = json(get(BASE + "/readiness", a1).andExpect(status().isOk()));
        assertThat(r1.get("unpricedItems").asInt()).isZero();
        assertThat(r1.get("ready").asBoolean()).isFalse();
        assertThat(r1.get("unpricedInvoiceLines").asLong()).isEqualTo(1);
        post("/api/v1/revenue-cycle/invoices/" + posted.invoiceId() + "/lines/0/price", a1, "{\"unitPrice\":12000}", null).andExpect(status().isOk());
        assertThat(json(get(BASE + "/readiness", a1)).get("ready").asBoolean()).isTrue();

        // ---- export is the price list; importing it back changes nothing ---------------------------------------------------------------------
        String csv = get(BASE + "/export", a1).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(csv).startsWith("kind,code,name,tariffCode,category,standardPriceXaf,");
        assertThat(csv).contains("General consultation").contains("12000").contains("4000").contains("45000");
        JsonNode round = json(post(BASE + "/import", a1, csvBody(csv, false), null).andExpect(status().isOk()));
        assertThat(round.get("created").asInt() + round.get("updated").asInt() + round.get("linked").asInt()).isZero();

        // ---- a second clinic prices the SAME service differently: different invoice totals --------------------------------------------------------
        post(BASE + "/starter-template", a2, csvBody("kind,name\nservice,General consultation\n", false), null).andExpect(status().isOk());
        post(BASE + "/import", a2, csvBody("kind,code,standardPriceXaf,category\nservice,GENERAL-CONSULTATION,7000,consultation\n", false), null).andExpect(status().isOk());
        approveTariffDrafts(P2, login(P2, "admin", "u-checker-" + P2));
        String pid2 = patient(a2, "Synthetic Pricing Two", "pr2-p");
        var posted2 = charge(P2, pid2, "General consultation", "pr2:consult");
        assertThat(posted2.unpriced()).isFalse();
        assertThat(invoice(a2, posted2.invoiceId()).get("totalAmount").asLong()).isEqualTo(7000);
        String pid1b = patient(a1, "Synthetic Pricing OneB", "pr1-pb");
        var posted1b = charge(P1, pid1b, "General consultation", "pr1b:consult");
        assertThat(posted1b.unpriced()).isFalse();
        assertThat(invoice(a1, posted1b.invoiceId()).get("totalAmount").asLong()).isEqualTo(12000);   // same service, same code, different clinic, different total

        // ---- tenant isolation: each clinic sees only its own price list; a flag-OFF tenant gets 404 ------------------------------------------------
        String csv2 = get(BASE + "/export", a2).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(csv2).contains("7000").doesNotContain("12000").doesNotContain("45000");
        assertThat(json(get(BASE + "/readiness", a2)).get("catalogued").asInt()).isEqualTo(1);
        get(BASE + "/readiness", login(B, "admin")).andExpect(status().isNotFound());

        // ---- currency and tax display are the clinic's own settings; nothing is defaulted -----------------------------------------------------------
        assertThat(json(get(BASE + "/settings", a1)).get("currencyCode").isNull()).isTrue();
        JsonNode s = json(send("PUT", BASE + "/settings", a1, "{\"currencyCode\":\"xaf\",\"currencySymbol\":\"F\",\"currencyDecimals\":0,\"taxLabel\":\"VAT\",\"defaultTaxRateBp\":1000}", null).andExpect(status().isOk()));
        assertThat(s.get("currencyCode").asString()).isEqualTo("XAF");
        assertThat(json(get(BASE + "/settings", a2)).get("currencyCode").isNull()).isTrue();   // tenant 2 untouched
        send("PUT", BASE + "/settings", a1, "{\"defaultTaxRateBp\":20000}", null).andExpect(status().isBadRequest());
        assertThat(json(get(BASE + "/readiness", a1)).get("taxConfigured").asBoolean()).isTrue();
    }
}
