package com.opeshealth.modules_c;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.modules_c.domain.ModulesC;
import com.opeshealth.modules_c.domain.ModulesCCatalogue;
import org.junit.jupiter.api.Test;

/** The catalogue mirrors the blueprint: flows exist only where stated, are forward-only, and module keys and numbers are unique. */
class ModulesCDomainTest {
    @Test
    void flowsAreForwardOnlyAndPlainFormsHaveNoSuccessor() {
        var f = ModulesCCatalogue.require("housekeeping").form("cleaning_request").orElseThrow();
        assertThat(f.statuses()).containsExactly("requested", "assigned", "cleaned", "inspected", "available");   // blueprint 16: request -> assigned -> cleaned -> inspected -> available
        assertThat(f.initialStatus()).isEqualTo("requested");
        assertThat(f.next("requested")).contains("assigned");
        assertThat(f.next("inspected")).contains("available");
        assertThat(f.next("available")).isEmpty();
        assertThat(f.next("unknown")).isEmpty();
        var p = ModulesCCatalogue.require("cssd").form("sterilisation_cycle_log").orElseThrow();
        assertThat(p.initialStatus()).isEqualTo(ModulesC.PLAIN_STATUS);
        assertThat(p.next(ModulesC.PLAIN_STATUS)).isEmpty();
    }

    @Test
    void moduleKeysAndNumbersAreUniqueAndNoneIsOutsideTheBatch() {
        assertThat(ModulesCCatalogue.ALL.stream().map(m -> m.key()).distinct().count()).isEqualTo(ModulesCCatalogue.ALL.size());
        assertThat(ModulesCCatalogue.ALL.stream().map(m -> m.number()).distinct().count()).isEqualTo(ModulesCCatalogue.ALL.size());
        var allowed = java.util.Set.of(34, 35, 36, 37, 38, 39, 40, 41, 43, 44, 49, 54, 56, 57, 58, 59, 60, 61, 62, 63);
        assertThat(ModulesCCatalogue.ALL).allSatisfy(m -> assertThat(allowed).contains(m.number()));
        for (var m : ModulesCCatalogue.ALL) assertThat(m.forms().stream().map(f -> f.key()).distinct().count()).isEqualTo(m.forms().size());
        assertThat(ModulesCCatalogue.require("budgeting_treasury_assets").forms()).extracting("key").containsExactly("generic");
    }

    @org.junit.jupiter.api.Test
    void g3SupplyAndEquipmentModulesCarryNoPresetValues() {
        var eq = ModulesCCatalogue.require("biomedical_equipment");
        assertThat(eq.number()).isEqualTo(59);
        assertThat(eq.form("breakdown_ticket").orElseThrow().statuses()).containsExactly("reported", "triaged", "repaired", "back_in_service");
        assertThat(eq.form("calibration_record")).isPresent();
        var inv = ModulesCCatalogue.require("inventory_procurement");
        assertThat(inv.number()).isEqualTo(58);
        assertThat(inv.form("requisition").orElseThrow().statuses()).containsExactly("requested", "approved", "quoted", "ordered", "goods_received");
        assertThat(inv.form("supplier_record")).isPresent();
        assertThat(inv.form("reorder_level")).isPresent();
    }
}
