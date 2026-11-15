package com.opeshealth.registers;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.registers.domain.RegisterModules;
import com.opeshealth.registers.domain.Registers;
import org.junit.jupiter.api.Test;

/** The catalogue mirrors the blueprint: flows exist only where stated, are forward-only, and module keys are unique. */
class RegistersDomainTest {
    @Test
    void flowsAreForwardOnlyAndPlainFormsHaveNoSuccessor() {
        var f = RegisterModules.require("health_information_mgmt").form("record_request_chart_tracer").orElseThrow();
        assertThat(f.initialStatus()).isEqualTo("requested");
        assertThat(f.next("requested")).contains("tracked_out");
        assertThat(f.next("tracked_in")).isEmpty();
        assertThat(f.next("unknown")).isEmpty();
        var p = RegisterModules.require("clinical_media").form("capture_log").orElseThrow();
        assertThat(p.initialStatus()).isEqualTo(Registers.PLAIN_STATUS);
        assertThat(p.next(Registers.PLAIN_STATUS)).isEmpty();
    }

    @Test
    void moduleKeysAndNumbersAreUnique() {
        assertThat(RegisterModules.ALL.stream().map(m -> m.key()).distinct().count()).isEqualTo(RegisterModules.ALL.size());
        assertThat(RegisterModules.ALL.stream().map(m -> m.number()).distinct().count()).isEqualTo(RegisterModules.ALL.size());
    }

    @Test
    void part2FlowsMatchTheBlueprintStatesExactly() {
        var policy = RegisterModules.require("committees_policies").form("policy_sop_approval").orElseThrow();
        assertThat(policy.statuses()).containsExactly("draft", "review", "approved", "published");
        var grievance = RegisterModules.require("patient_relations").form("grievance_complaint_feedback").orElseThrow();
        assertThat(grievance.statuses()).containsExactly("received", "acknowledged", "investigated", "response", "closed");
        assertThat(RegisterModules.require("school_health").forms()).allMatch(f -> f.flow() == null);
        assertThat(RegisterModules.require("correctional_health").forms()).allMatch(f -> f.flow() == null);
    }

    @Test
    void part3FlowsMatchTheBlueprintStatesExactly() {
        assertThat(RegisterModules.require("infection_control").form("hai_log").orElseThrow().statuses()).containsExactly("identified", "confirmed", "reported");
        assertThat(RegisterModules.require("medico_legal_roi").form("roi_request_fee_invoice").orElseThrow().statuses()).containsExactly("requested", "authority_checked", "approved", "redacted", "released");
        assertThat(RegisterModules.require("vigilance").form("adr_report").orElseThrow().statuses()).containsExactly("reported", "assessed", "causality_assessed", "submitted");
        assertThat(RegisterModules.require("document_services").forms()).hasSize(1);
    }
}
