package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.api.TrialScopeGateInterceptor;
import com.opeshealth.platform.application.ClinicalGates;
import com.opeshealth.platform.application.FeatureNotEnabledException;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.domain.ClinicalGate;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.domain.TrialScopeRoutes;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class TrialScopeGatesTest {
    @AfterEach void clear() { TenantContextHolder.clear(); }

    private static TenantContext ctx(String... roles) { return new TenantContext("t1", Set.of("*"), "u1", Set.of(roles), true); }

    private static MockHttpServletRequest req(String path, String auth) {
        MockHttpServletRequest r = new MockHttpServletRequest("GET", path);
        if (auth != null) r.addHeader("Authorization", auth);
        return r;
    }

    @Test void routeTableMapsEachTrialScopeArea() {
        assertThat(TrialScopeRoutes.gateFor("/api/v1/specialties/pregnancy-records/x")).contains(ClinicalGate.PREGNANCY_PROGRAMME);
        assertThat(TrialScopeRoutes.gateFor("/api/v1/specialties/hiv-program-records")).contains(ClinicalGate.HIV_PROGRAMME);
        assertThat(TrialScopeRoutes.gateFor("/api/v1/patient-engagement/messages")).contains(ClinicalGate.MESSAGING);
        assertThat(TrialScopeRoutes.gateFor("/api/v1/workforce/payslips/1")).contains(ClinicalGate.PAYROLL);
        assertThat(TrialScopeRoutes.gateFor("/api/v1/research-ctms/licensing-agreements/f1/signature")).contains(ClinicalGate.E_SIGNATURE);
        assertThat(TrialScopeRoutes.gateFor("/api/v1/research-ctms/pipelines")).contains(ClinicalGate.RESEARCH_DATA);
        assertThat(TrialScopeRoutes.gateFor("/api/v1/governance/workflow-rules")).contains(ClinicalGate.WORKFLOW_RULES);
        assertThat(TrialScopeRoutes.gateFor("/api/v1/platform/clinical-gates")).isEmpty();      // the switch itself is never gated
        assertThat(TrialScopeRoutes.gateFor("/api/v1/specialties/pregnancy-recordsX")).isEmpty(); // whole segments only
    }

    @Test void offByDefaultThenOn() {
        TenantContextHolder.set(ctx("clinician"));
        var off = new TrialScopeGateInterceptor(ClinicalGates.ALL_OFF);
        assertThatThrownBy(() -> off.preHandle(req("/api/v1/specialties/hiv-program-records", null), new MockHttpServletResponse(), null)).isInstanceOf(FeatureNotEnabledException.class);
        var on = new TrialScopeGateInterceptor((c, g) -> g == ClinicalGate.HIV_PROGRAMME);
        assertThat(on.preHandle(req("/api/v1/specialties/hiv-program-records", null), new MockHttpServletResponse(), null)).isTrue();
        assertThatThrownBy(() -> on.preHandle(req("/api/v1/specialties/pregnancy-records", null), new MockHttpServletResponse(), null)).isInstanceOf(FeatureNotEnabledException.class);
    }

    @Test void partnerKeyAndPatientPortalNeedTheirGates() {
        var off = new TrialScopeGateInterceptor(ClinicalGates.ALL_OFF);
        TenantContextHolder.set(ctx("fhir_partner"));
        assertThatThrownBy(() -> off.preHandle(req("/api/v1/outpatient-clinical/fhir-bundle", "ApiKey opk_x"), new MockHttpServletResponse(), null))
                .isInstanceOfSatisfying(FeatureNotEnabledException.class, e -> assertThat(e.gate()).isEqualTo(ClinicalGate.PARTNER_API_ACCESS));
        TenantContextHolder.set(ctx("patient"));
        assertThatThrownBy(() -> off.preHandle(req("/api/v1/patient-access/patients", null), new MockHttpServletResponse(), null))
                .isInstanceOfSatisfying(FeatureNotEnabledException.class, e -> assertThat(e.gate()).isEqualTo(ClinicalGate.PATIENT_PORTAL_REAL_DATA));
    }

    @Test void noTenantContextIsLeftToTheController() {
        assertThat(new TrialScopeGateInterceptor(ClinicalGates.ALL_OFF).preHandle(req("/api/v1/workforce/payslips", null), new MockHttpServletResponse(), null)).isTrue();
    }
}
