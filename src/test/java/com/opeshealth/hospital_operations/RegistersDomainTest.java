package com.opeshealth.hospital_operations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.hospital_operations.domain.Registers;
import com.opeshealth.hospital_operations.domain.Registers.CatalogueItem;
import com.opeshealth.hospital_operations.domain.Registers.FieldDef;
import com.opeshealth.hospital_operations.domain.Registers.RegisterValidationException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Pure rules of the operational registers (D600): the flow vocabulary is the blueprint's, everything else is configuration. */
class RegistersDomainTest {
    private static final Instant T = Instant.parse("2030-01-01T00:00:00Z");

    private static CatalogueItem item(String module, List<String> flow, List<FieldDef> fields, BigDecimal min, BigDecimal max) {
        return new CatalogueItem("i1", module, "kind-1", "Kind", true, flow, fields, min, max, false, "u", T, T, 1);
    }

    @Test
    void blueprintFlowsAreTheStatedStatesInOrder() {
        assertThat(Registers.moduleOf("medical_waste").stateNames()).containsExactly("segregated", "collected", "stored", "disposed", "manifest_signed");
        assertThat(Registers.moduleOf("mortuary").stateNames()).containsExactly("received", "stored", "autopsy", "release_verified", "handed_over");
        assertThat(Registers.moduleOf("ambulance_fleet").stateNames()).containsExactly("call_received", "dispatched", "tracking", "on_scene", "transporting", "handed_over");
        assertThat(Registers.MODULES).hasSize(10);
        assertThat(Registers.moduleOf("mortuary").isOptional("autopsy")).isTrue();
        assertThat(Registers.moduleOf("mortuary").isOptional("stored")).isFalse();
    }

    @Test
    void anItemFlowIsAnOrderedSubsetOfTheModuleStatesAndDefaultsToAll() {
        assertThat(item("medical_waste", null, null, null, null).flow()).hasSize(5);
        assertThat(item("medical_waste", List.of("collected", "disposed"), null, null, null).initialStatus()).isEqualTo("collected");
        assertThatThrownBy(() -> item("medical_waste", List.of("disposed", "collected"), null, null, null)).isInstanceOf(RegisterValidationException.class).hasMessageContaining("order");
        assertThatThrownBy(() -> item("medical_waste", List.of("collected", "collected"), null, null, null)).isInstanceOf(RegisterValidationException.class);
        assertThatThrownBy(() -> item("medical_waste", List.of("flying"), null, null, null)).isInstanceOf(RegisterValidationException.class).hasMessageContaining("unknown state");
        assertThatThrownBy(() -> item("medical_waste", null, null, BigDecimal.TEN, BigDecimal.ONE)).isInstanceOf(RegisterValidationException.class);
        assertThatThrownBy(() -> new CatalogueItem("i", "medical_waste", "Bad Code", "n", true, null, null, null, null, false, "u", T, T, 1)).isInstanceOf(RegisterValidationException.class);
    }

    @Test
    void transitionsMoveForwardOnlyAndSkipOnlyOptionalStates() {
        var m = Registers.moduleOf("mortuary");
        var it = new CatalogueItem("i", "mortuary", "body", "Body", true, null, null, null, null, false, "u", T, T, 1);
        Registers.checkTransition(m, it, "received", "stored");
        Registers.checkTransition(m, it, "stored", "autopsy");
        Registers.checkTransition(m, it, "stored", "release_verified");   // autopsy is optional: "autopsy if needed"
        assertThatThrownBy(() -> Registers.checkTransition(m, it, "received", "release_verified")).hasMessageContaining("cannot be skipped");
        assertThatThrownBy(() -> Registers.checkTransition(m, it, "stored", "received")).isInstanceOf(RegisterValidationException.class);
        assertThatThrownBy(() -> Registers.checkTransition(m, it, "stored", "stored")).isInstanceOf(RegisterValidationException.class);
        assertThatThrownBy(() -> Registers.checkTransition(m, it, "handed_over", "stored")).isInstanceOf(RegisterValidationException.class);
        assertThatThrownBy(() -> Registers.checkTransition(m, it, "stored", "nonsense")).hasMessageContaining("not a state");
    }

    @Test
    void payloadMustMatchTheClinicsFieldDefinitions() {
        var fields = List.of(new FieldDef("bagCount", "number", true, null), new FieldDef("colour", "choice", false, List.of("red", "yellow")), new FieldDef("signedOn", "date", false, null),
                new FieldDef("sealed", "boolean", false, null), new FieldDef("note", "text", false, null));
        var it = item("medical_waste", null, fields, null, null);
        Registers.validatePayload(it, Map.of("bagCount", 3, "colour", "red", "signedOn", "2030-02-03", "sealed", true, "note", "ok"));
        Registers.validatePayload(it, Map.of("bagCount", 2.5));
        assertThatThrownBy(() -> Registers.validatePayload(it, Map.of())).hasMessageContaining("required");
        assertThatThrownBy(() -> Registers.validatePayload(it, Map.of("bagCount", 1, "extra", 1))).hasMessageContaining("unknown field");
        assertThatThrownBy(() -> Registers.validatePayload(it, Map.of("bagCount", "three"))).hasMessageContaining("not a valid number");
        assertThatThrownBy(() -> Registers.validatePayload(it, Map.of("bagCount", 1, "colour", "blue"))).hasMessageContaining("colour");
        assertThatThrownBy(() -> Registers.validatePayload(it, Map.of("bagCount", 1, "signedOn", "03/02/2030"))).hasMessageContaining("signedOn");
        // no field definitions at all: nothing but an empty payload is accepted (no free-form data)
        Registers.validatePayload(item("medical_waste", null, null, null, null), null);
        assertThatThrownBy(() -> Registers.validatePayload(item("medical_waste", null, null, null, null), Map.of("x", 1))).isInstanceOf(RegisterValidationException.class);
        assertThatThrownBy(() -> new FieldDef("c", "choice", false, null)).isInstanceOf(RegisterValidationException.class);
    }

    @Test
    void outOfRangeUsesOnlyTheLimitsTheClinicConfiguredAndTheLimitsThemselvesAreInRange() {
        var none = item("facility_preparedness", null, null, null, null);
        assertThat(Registers.outOfRange(none, new BigDecimal("999999"))).isFalse();
        var lim = item("facility_preparedness", null, null, new BigDecimal("10"), new BigDecimal("20"));
        assertThat(Registers.outOfRange(lim, new BigDecimal("10"))).isFalse();
        assertThat(Registers.outOfRange(lim, new BigDecimal("20"))).isFalse();
        assertThat(Registers.outOfRange(lim, new BigDecimal("9.99"))).isTrue();
        assertThat(Registers.outOfRange(lim, new BigDecimal("20.01"))).isTrue();
        assertThat(Registers.outOfRange(lim, null)).isFalse();
        var onlyMax = item("facility_preparedness", null, null, null, new BigDecimal("5"));
        assertThat(Registers.outOfRange(onlyMax, new BigDecimal("-100"))).isFalse();
        assertThat(Registers.outOfRange(onlyMax, new BigDecimal("6"))).isTrue();
    }
}
