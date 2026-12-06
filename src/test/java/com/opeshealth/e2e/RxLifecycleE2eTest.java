package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.orders_medication.application.DispenseConsumer;
import com.opeshealth.platform.domain.TenantContext;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/**
 * The main story of the W1 prescription lifecycle over real HTTP, real security chain, PostgreSQL as the NOBYPASSRLS role, in a tenant of its own (ten_rxe):
 * consultation saved (stock untouched) -> order (licensed prescriber) -> verify (pharmacist) -> partial dispensing -> second dispensing -> stock and invoice exactly right ->
 * replays change nothing -> audited return -> roles, concurrency, facility and tenant isolation. The clinic's own tariff (nothing is seeded) prices the medication line. All data is synthetic.
 */
class RxLifecycleE2eTest extends RxE2eBase {
    static final String T = "ten_rxe";
    static final String BASE = "/api/v1/orders-medication/prescription-orders";
    @Autowired DispenseConsumer dispense;

    static {
        OWNER.update("insert into platform.tenants (tenant_id, display_name) values ('ten_rxe', 'Tenant RX') on conflict do nothing");
        for (String f : MODULE_FLAGS) OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values ('ten_rxe', ?, true) on conflict (tenant_id, flag) do update set enabled = true", f);
    }

    private final RequestPostProcessor admin = login(T, "admin");
    private final RequestPostProcessor doctor = login(T, "clinician");
    private final RequestPostProcessor pharmacist = login(T, "pharmacist");

    @Test
    void orderVerifyPartialDispenseSecondDispenseStockAndInvoiceAreExact() throws Exception {
        // the clinic's own tariff and catalogue (the platform seeds none), a patient and a stock lot of 100
        post("/api/v1/revenue-cycle/tariff-prices", admin, "{\"category\":\"pharmacy\",\"minsanteTariffCode\":\"RXE-MED\",\"name\":\"RXE medication tariff\",\"standardPriceXaf\":1200,\"cnpsCoPayPercentage\":0,"
                + "\"subsidizedPriceXaf\":0,\"ledgerAccountCode\":\"7000\",\"ledgerAccountName\":\"Synthetic revenue\",\"isTaxExempt\":false}", "rxe-tariff").andExpect(status().isAccepted());
        approveTariffDrafts(T, login(T, "admin", "u-checker-" + T));
        post("/api/v1/revenue-cycle/catalogue-items", admin, "{\"kind\":\"medication\",\"code\":\"RXE-ACT\",\"name\":\"RXE Synthetic ACT\",\"tariffCode\":\"RXE-MED\"}", "rxe-cat").andExpect(status().isCreated());
        String pid = json(post("/api/v1/patient-access/patients", admin, "{\"facilityId\":\"fac_a\",\"fullName\":\"Rx Patient\",\"age\":40,\"gender\":\"female\",\"phone\":\"+237600000888\",\"village\":\"V\",\"preferredLanguage\":\"fr\"}", "rxe-p")
                .andExpect(status().isCreated())).get("id").asString();
        String lotId = json(post("/api/v1/orders-medication/stock-lots", admin, "{\"facilityId\":\"fac_a\",\"name\":\"RXE Synthetic ACT\",\"genericName\":\"g\",\"category\":\"antimalarial\",\"form\":\"tablet\",\"unit\":\"strips\","
                + "\"quantity\":100,\"minThreshold\":10,\"batchNumber\":\"B-RXE\",\"expiryDate\":\"2031-01-01\"}", "rxe-lot").andExpect(status().isCreated())).get("id").asString();

        // the consultation is saved with a prescription line: stock is NOT touched, not by the save and not by the event consumer
        String encId = json(post("/api/v1/outpatient-clinical/encounters", doctor, "{\"patientId\":\"" + pid + "\",\"clinicianName\":\"Dr. Synthetic\",\"clinicianRole\":\"doctor\",\"chiefComplaint\":\"Fever\","
                + "\"examinationNotes\":\"ok\",\"primaryDiagnosis\":\"Malaria\",\"followUpRequired\":false,\"vitals\":{\"temperatureC\":38.2},\"labTests\":[],\"prescriptions\":[{\"medicationId\":\"" + lotId
                + "\",\"medicationName\":\"RXE Synthetic ACT\",\"dosage\":\"4 tabs\",\"frequency\":\"BD\",\"durationDays\":3,\"quantityDispensed\":30,\"instructions\":\"with food\"}]}", "rxe-enc").andExpect(status().isCreated()))
                .at("/encounter/id").asString();
        dispense.drain(new TenantContext(T, Set.of("*"), "system:dispense", Set.of(DispenseConsumer.SYSTEM_ROLE), false), 100);
        assertThat(stock(lotId)).isEqualTo(100);

        // ---- order: only a licensed prescriber (clinician), linked to the consultation, with licence number and signature ------------------------
        String body = "{\"encounterId\":\"" + encId + "\",\"prescriberLicenceNumber\":\"LIC-777\",\"signatureRef\":\"SIG-777\",\"lines\":[{\"medicationId\":\"" + lotId
                + "\",\"medicationName\":\"RXE Synthetic ACT\",\"dosage\":\"4 tabs\",\"frequency\":\"BD\",\"durationDays\":3,\"quantity\":30,\"instructions\":\"with food\"}]}";
        post(BASE, pharmacist, body, "rxe-o-1").andExpect(status().isForbidden());                        // a pharmacist cannot prescribe
        post(BASE, admin, body, "rxe-o-1").andExpect(status().isForbidden());
        post(BASE, doctor, body.replace("LIC-777", ""), "rxe-o-2").andExpect(status().isBadRequest());    // the licence number is required
        post(BASE, doctor, body.replace(encId, "no-such-consultation"), "rxe-o-3").andExpect(status().isNotFound());
        JsonNode o = json(post(BASE, doctor, body, "rxe-o-4").andExpect(status().isCreated()));
        String id = o.get("id").asString();
        assertThat(o.get("state").asString()).isEqualTo("ordered");
        assertThat(o.get("encounterId").asString()).isEqualTo(encId);
        assertThat(o.get("patientId").asString()).isEqualTo(pid);
        assertThat(o.get("prescriberLicenceNumber").asString()).isEqualTo("LIC-777");
        assertThat(o.get("signatureRef").asString()).isEqualTo("SIG-777");
        assertThat(json(post(BASE, doctor, body, "rxe-o-4")).get("id").asString()).isEqualTo(id);          // idempotent replay
        assertThat(stock(lotId)).isEqualTo(100);

        // ---- verify: only a pharmacist; dispensing before verification is refused ----------------------------------------------------------------
        String items10 = "{\"items\":[{\"lineNo\":0,\"quantity\":10}]}";
        sendIfMatch("POST", BASE + "/" + id + "/dispensings", pharmacist, items10, "rxe-d-0", 1).andExpect(status().isConflict());
        sendIfMatch("POST", BASE + "/" + id + "/verification", doctor, null, null, 1).andExpect(status().isForbidden());
        sendIfMatch("POST", BASE + "/" + id + "/verification", admin, null, null, 1).andExpect(status().isForbidden());
        sendIfMatch("POST", BASE + "/" + id + "/verification", pharmacist, null, null, 99).andExpect(status().isPreconditionFailed());   // stale If-Match
        JsonNode v = json(sendIfMatch("POST", BASE + "/" + id + "/verification", pharmacist, null, null, 1).andExpect(status().isOk()));
        assertThat(v.get("state").asString()).isEqualTo("pharmacist_verified");
        assertThat(v.get("verifiedBy").asString()).isEqualTo("u-pharmacist-" + T);
        sendIfMatch("PUT", BASE + "/" + id, doctor, "{\"prescriberLicenceNumber\":\"LIC-777\",\"signatureRef\":\"S\",\"lines\":[{\"medicationId\":\"" + lotId + "\",\"medicationName\":\"x\",\"quantity\":1}]}", null, v.get("version").asLong())
                .andExpect(status().isConflict());                                                          // a verified order cannot be amended
        sendIfMatch("POST", BASE + "/" + id + "/dispensings", doctor, items10, "rxe-d-x", v.get("version").asLong()).andExpect(status().isForbidden());   // only a pharmacist dispenses
        assertThat(stock(lotId)).isEqualTo(100);

        // ---- partial dispensing: 10 of 30 -------------------------------------------------------------------------------------------------------
        JsonNode d1 = json(sendIfMatch("POST", BASE + "/" + id + "/dispensings", pharmacist, items10, "rxe-d-1", v.get("version").asLong()).andExpect(status().isOk()));
        assertThat(d1.at("/order/state").asString()).isEqualTo("partially_dispensed");
        assertThat(d1.at("/dispensings/0/quantity").asInt()).isEqualTo(10);
        assertThat(d1.get("unpriced").asBoolean()).isFalse();
        assertThat(stock(lotId)).isEqualTo(90);
        assertThat(invoiceQuantities(pid)).containsExactly(10);
        assertThat(invoiceTotal(pid)).isEqualTo(12000);                                                    // 10 x 1200: exactly the quantity supplied
        // a replay of the same key supplies and bills nothing again
        assertThat(json(sendIfMatch("POST", BASE + "/" + id + "/dispensings", pharmacist, items10, "rxe-d-1", v.get("version").asLong()).andExpect(status().isOk())).get("replay").asBoolean()).isTrue();
        assertThat(stock(lotId)).isEqualTo(90);
        assertThat(invoiceQuantities(pid)).containsExactly(10);
        // more than what is left is refused
        sendIfMatch("POST", BASE + "/" + id + "/dispensings", pharmacist, "{\"items\":[{\"lineNo\":0,\"quantity\":21}]}", "rxe-d-big", d1.at("/order/version").asLong()).andExpect(status().isBadRequest());

        // ---- second dispensing: the remaining 20 ------------------------------------------------------------------------------------------------
        JsonNode d2 = json(sendIfMatch("POST", BASE + "/" + id + "/dispensings", pharmacist, "{\"items\":[{\"lineNo\":0,\"quantity\":20}]}", "rxe-d-2", d1.at("/order/version").asLong()).andExpect(status().isOk()));
        assertThat(d2.at("/order/state").asString()).isEqualTo("dispensed");
        assertThat(stock(lotId)).isEqualTo(70);
        assertThat(invoiceQuantities(pid)).containsExactlyInAnyOrder(10, 20);
        assertThat(invoiceTotal(pid)).isEqualTo(36000);                                                    // 30 x 1200
        assertThat(owned("select count(*) from orders_medication.stock_movement where tenant_id = ? and lot_id = ? and kind = 'dispense'", T, lotId)).isEqualTo(2);
        JsonNode list = json(get(BASE + "/" + id + "/dispensings", doctor).andExpect(status().isOk())).get("items");
        assertThat(list).hasSize(2);
        assertThat(list.get(0).get("billingRef").asString()).startsWith("rxbill:");
        sendIfMatch("POST", BASE + "/" + id + "/dispensings", pharmacist, items10, "rxe-d-3", d2.at("/order/version").asLong()).andExpect(status().isConflict());   // fully dispensed

        // ---- audited return: the only way stock is reversed ------------------------------------------------------------------------------------------
        long ver = d2.at("/order/version").asLong();
        sendIfMatch("POST", BASE + "/" + id + "/returns", doctor, "{\"items\":[{\"lineNo\":0,\"quantity\":4,\"reason\":\"unopened\"}]}", "rxe-r-0", ver).andExpect(status().isForbidden());
        sendIfMatch("POST", BASE + "/" + id + "/returns", pharmacist, "{\"items\":[{\"lineNo\":0,\"quantity\":4}]}", "rxe-r-1", ver).andExpect(status().isBadRequest());   // a reason is required
        JsonNode r = json(sendIfMatch("POST", BASE + "/" + id + "/returns", pharmacist, "{\"items\":[{\"lineNo\":0,\"quantity\":4,\"reason\":\"patient returned unopened\"}]}", "rxe-r-2", ver).andExpect(status().isOk()));
        assertThat(r.at("/dispensings/0/kind").asString()).isEqualTo("return");
        assertThat(stock(lotId)).isEqualTo(74);
        assertThat(owned("select count(*) from orders_medication.stock_movement where tenant_id = ? and lot_id = ? and kind = 'return' and quantity = 4", T, lotId)).isEqualTo(1);
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = ? and action = 'DISPENSE_INVENTORY' and entity_id = ? and actor_id = ?", T, id, "u-pharmacist-" + T)).isEqualTo(3);   // 2 dispensings + 1 return
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = ? and action = 'GENERATE_DOCUMENT' and entity_id = ?", T, id)).isEqualTo(2);                             // ordered + verified
        String encounterOrders = BASE + "?encounterId=" + encId;
        assertThat(json(get(encounterOrders, doctor).andExpect(status().isOk())).get("items")).hasSize(1);
        JsonNode ownOrders = json(get(encounterOrders, pharmacist).andExpect(status().isOk())).get("items");
        assertThat(ownOrders).hasSize(1);
        assertThat(ownOrders.get(0).get("id").asString()).isEqualTo(id);

        // Tenant A has the same feature enabled and may already have prescriptions of its own.
        var otherPharmacist = login(A, "pharmacist");
        get(BASE + "/" + id, otherPharmacist).andExpect(status().isNotFound());
        assertThat(json(get(encounterOrders, otherPharmacist).andExpect(status().isOk())).get("items")).isEmpty();
        JsonNode otherOrders = json(get(BASE, otherPharmacist).andExpect(status().isOk())).get("items");
        for (JsonNode order : otherOrders) assertThat(order.get("id").asString()).isNotEqualTo(id);
        get(BASE + "/" + id, login(B, "admin")).andExpect(status().isNotFound());
    }

    private int stock(String lotId) throws Exception { return json(get("/api/v1/orders-medication/stock-lots/" + lotId, doctor).andExpect(status().isOk())).get("stockQuantity").asInt(); }

    private java.util.List<Integer> invoiceQuantities(String pid) {
        return OWNER.queryForList("select l.quantity from revenue_cycle.invoice_line l join revenue_cycle.invoice i on i.tenant_id = l.tenant_id and i.id = l.invoice_id where i.tenant_id = ? and i.patient_id = ? and l.category = 'pharmacy' order by l.quantity",
                Integer.class, T, pid);
    }

    private long invoiceTotal(String pid) {
        return OWNER.queryForObject("select coalesce(sum(l.quantity * l.unit_price), 0) from revenue_cycle.invoice_line l join revenue_cycle.invoice i on i.tenant_id = l.tenant_id and i.id = l.invoice_id where i.tenant_id = ? and i.patient_id = ? and l.category = 'pharmacy'",
                Long.class, T, pid);
    }
}
