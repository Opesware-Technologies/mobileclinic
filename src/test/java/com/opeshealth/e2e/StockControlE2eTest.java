package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/**
 * W2 stock control over real HTTP, real security chain, PostgreSQL as the NOBYPASSRLS role (tenant ten_stk): lots are received, a dispense follows FEFO, an expired lot is blocked, a non-FEFO choice
 * needs the pharmacist and a reason, and a lot status changes only by the pharmacist. All data is synthetic.
 */
class StockControlE2eTest extends E2eBase {
    static final String T = "ten_stk";
    static final String B = "/api/v1/orders-medication";
    static final String FAC = "fac_stk";

    static {
        OWNER.update("insert into platform.tenants (tenant_id, display_name) values ('ten_stk', 'Tenant Stock') on conflict do nothing");
        for (String f : MODULE_FLAGS) OWNER.update("insert into platform.tenant_feature_flags (tenant_id, flag, enabled) values ('ten_stk', ?, true) on conflict (tenant_id, flag) do update set enabled = true", f);
    }

    private final RequestPostProcessor admin = login(T, "admin");
    private final RequestPostProcessor clinician = login(T, "clinician");
    private final RequestPostProcessor pharmacist = login(T, "pharmacist");
    private static int seq;

    private static synchronized String key(String p) { return "stk-" + p + "-" + (++seq); }

    private JsonNode receive(String name, String batch, String expiry, int qty) throws Exception {
        String exp = expiry == null ? "" : ",\"expiryDate\":\"" + expiry + "\"";
        return json(post(B + "/stock-lots", admin, "{\"facilityId\":\"" + FAC + "\",\"name\":\"" + name + "\",\"genericName\":\"g\",\"category\":\"antimalarial\",\"form\":\"tablet\",\"unit\":\"strips\",\"quantity\":" + qty
                + ",\"minThreshold\":2,\"batchNumber\":\"" + batch + "\"" + exp + "}", key("rcv")).andExpect(status().isCreated()));
    }

    private String dispenseBody(String ref, int qty, String chosen, String reason) {
        return "{\"facilityId\":\"" + FAC + "\",\"medicationRef\":\"" + ref + "\",\"quantity\":" + qty + (chosen == null ? "" : ",\"chosenLotId\":\"" + chosen + "\"") + (reason == null ? "" : ",\"overrideReason\":\"" + reason + "\"") + "}";
    }

    @Test
    void receiveThenDispenseFefoBlockExpiredAndRequirePharmacistReasonForAnotherLot() throws Exception {
        String today = LocalDate.now().toString();
        JsonNode late = receive("Stk ACT", "S-LATE", LocalDate.now().plusDays(300).toString(), 10);
        JsonNode early = receive("Stk ACT", "S-EARLY", LocalDate.now().plusDays(20).toString(), 10);
        JsonNode expired = receive("Stk ACT", "S-OLD", LocalDate.now().minusDays(5).toString(), 10);
        JsonNode noExpiry = receive("Stk ACT", "S-NONE", null, 10);
        assertThat(late.get("status").asString()).isEqualTo("available");
        assertThat(expired.get("status").asString()).isEqualTo("expired");
        assertThat(expired.get("usable").asBoolean()).isFalse();
        assertThat(noExpiry.get("status").asString()).isEqualTo("quarantined");
        assertThat(noExpiry.get("expiryDate").isNull()).isTrue();

        // the recommendation is the earliest-expiring valid lot, whichever lot is asked about
        JsonNode rec = json(get(B + "/stock-lots/" + late.get("id").asString() + "/fefo-recommendation", pharmacist).andExpect(status().isOk()));
        assertThat(rec.at("/recommended/id").asString()).isEqualTo(early.get("id").asString());
        assertThat(rec.get("usableLots").asInt()).isEqualTo(2);

        // automatic dispense: FEFO lot first, no lot choice, no reason needed
        JsonNode d = json(post(B + "/stock-dispenses", pharmacist, dispenseBody(late.get("id").asString(), 4, null, null), key("d")).andExpect(status().isOk()));
        assertThat(d.get("lotId").asString()).isEqualTo(early.get("id").asString());
        assertThat(d.get("deducted").asInt()).isEqualTo(4);
        assertThat(json(get(B + "/stock-lots/" + early.get("id").asString(), admin).andExpect(status().isOk())).get("stockQuantity").asInt()).isEqualTo(6);

        // an expired, a quarantined lot: hard block 409 for the pharmacist even with a reason
        post(B + "/stock-dispenses", pharmacist, dispenseBody(late.get("id").asString(), 1, expired.get("id").asString(), "need it"), key("d")).andExpect(status().isConflict());
        post(B + "/stock-dispenses", pharmacist, dispenseBody(late.get("id").asString(), 1, noExpiry.get("id").asString(), "need it"), key("d")).andExpect(status().isConflict());
        assertThat(json(get(B + "/stock-lots/" + expired.get("id").asString(), admin)).get("stockQuantity").asInt()).isEqualTo(10);

        // non-FEFO choice: the pharmacist alone, and only with a reason; recorded on the ledger
        post(B + "/stock-dispenses", pharmacist, dispenseBody(late.get("id").asString(), 1, late.get("id").asString(), null), key("d")).andExpect(status().isBadRequest());
        post(B + "/stock-dispenses", clinician, dispenseBody(late.get("id").asString(), 1, late.get("id").asString(), "reason"), key("d")).andExpect(status().isForbidden());
        post(B + "/stock-dispenses", admin, dispenseBody(late.get("id").asString(), 1, null, null), key("d")).andExpect(status().isForbidden());
        String idem = key("ov");
        JsonNode ov = json(post(B + "/stock-dispenses", pharmacist, dispenseBody(late.get("id").asString(), 2, late.get("id").asString(), "first lot box crushed"), idem).andExpect(status().isOk()));
        assertThat(ov.get("lotId").asString()).isEqualTo(late.get("id").asString());
        JsonNode replay = json(post(B + "/stock-dispenses", pharmacist, dispenseBody(late.get("id").asString(), 2, late.get("id").asString(), "first lot box crushed"), idem).andExpect(status().isOk()));
        assertThat(replay.get("replay").asBoolean()).isTrue();
        post(B + "/stock-dispenses", pharmacist, dispenseBody(late.get("id").asString(), 3, late.get("id").asString(), "first lot box crushed"), idem).andExpect(status().isConflict());
        assertThat(owned("select count(*) from orders_medication.stock_movement where tenant_id = ? and lot_id = ? and fefo_override_reason = 'first lot box crushed' and fefo_authorised_by = 'u-pharmacist-" + T + "'",
                T, late.get("id").asString())).isEqualTo(1);
        assertThat(json(get(B + "/stock-lots/" + late.get("id").asString() + "/movements", admin).andExpect(status().isOk())).at("/items/0/fefoOverrideReason").asString()).isEqualTo("first lot box crushed");
        assertThat(owned("select count(*) from governance.audit_entry where tenant_id = ? and action = 'DISPENSE_INVENTORY' and details like 'FEFO override%'", T)).isEqualTo(1);

        // the manual decrement route cannot be used to dodge FEFO or to use a blocked lot
        post(B + "/stock-lots/" + late.get("id").asString() + "/decrements", clinician, "{\"quantity\":1}", key("dec")).andExpect(status().isForbidden());
        post(B + "/stock-lots/" + expired.get("id").asString() + "/decrements", clinician, "{\"quantity\":1}", key("dec")).andExpect(status().isConflict());

        // lot status: pharmacist only; role is checked before the body (an empty body still answers 403 for a clinician)
        String id = early.get("id").asString();
        long version = json(get(B + "/stock-lots/" + id, admin)).get("version").asLong();
        post(B + "/stock-lots/" + id + "/status-transitions", clinician, "{}", key("st")).andExpect(status().isForbidden());
        post(B + "/stock-lots/" + id + "/status-transitions", admin, "{\"status\":\"recalled\",\"reason\":\"x\",\"expectedVersion\":" + version + "}", key("st")).andExpect(status().isForbidden());
        post(B + "/stock-lots/" + id + "/status-transitions", pharmacist, "{\"status\":\"recalled\",\"expectedVersion\":" + version + "}", key("st")).andExpect(status().isBadRequest());
        post(B + "/stock-lots/" + id + "/status-transitions", pharmacist, "{\"status\":\"recalled\",\"reason\":\"supplier recall\",\"expectedVersion\":" + (version + 9) + "}", key("st")).andExpect(status().isConflict());
        JsonNode recalled = json(post(B + "/stock-lots/" + id + "/status-transitions", pharmacist, "{\"status\":\"recalled\",\"reason\":\"supplier recall\",\"expectedVersion\":" + version + "}", key("st")).andExpect(status().isOk()));
        assertThat(recalled.get("status").asString()).isEqualTo("recalled");
        assertThat(owned("select count(*) from orders_medication.stock_lot_status_event where tenant_id = ? and lot_id = ?", T, id)).isEqualTo(1);
        // with the early lot recalled, FEFO now recommends the late lot and the recalled lot is refused
        assertThat(json(get(B + "/stock-lots/" + id + "/fefo-recommendation", pharmacist)).at("/recommended/id").asString()).isEqualTo(late.get("id").asString());
        post(B + "/stock-dispenses", pharmacist, dispenseBody(late.get("id").asString(), 1, id, "x"), key("d")).andExpect(status().isConflict());
        assertThat(today).isNotBlank();

        // another tenant sees none of it (its flag is OFF, so the module is 404)
        get(B + "/stock-lots/" + id, login(B_TENANT, "admin")).andExpect(status().isNotFound());
    }

    private static final String B_TENANT = E2eBase.B;
}
