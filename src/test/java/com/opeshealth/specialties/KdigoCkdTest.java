package com.opeshealth.specialties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.api.FormRegisterProblemAdvice;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.api.nephrology.CkdClassificationController;
import com.opeshealth.specialties.domain.nephrology.KdigoCkd;
import com.opeshealth.specialties.domain.nephrology.KdigoCkd.*;
import java.math.BigDecimal;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** KDIGO 2012/2024 CKD classification: every printed boundary, the heat map, and the HTTP gate order (flag, role, body). Pure unit plus MockMvc: no database. */
class KdigoCkdTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    @Test
    void gfrCategoryBoundaries() {
        assertThat(KdigoCkd.gfrCategory(d("120"))).isEqualTo(Gfr.G1);
        assertThat(KdigoCkd.gfrCategory(d("90"))).isEqualTo(Gfr.G1);
        assertThat(KdigoCkd.gfrCategory(d("89.9"))).isEqualTo(Gfr.G2);
        assertThat(KdigoCkd.gfrCategory(d("60"))).isEqualTo(Gfr.G2);
        assertThat(KdigoCkd.gfrCategory(d("59.9"))).isEqualTo(Gfr.G3A);
        assertThat(KdigoCkd.gfrCategory(d("45"))).isEqualTo(Gfr.G3A);
        assertThat(KdigoCkd.gfrCategory(d("44.9"))).isEqualTo(Gfr.G3B);
        assertThat(KdigoCkd.gfrCategory(d("30"))).isEqualTo(Gfr.G3B);
        assertThat(KdigoCkd.gfrCategory(d("29.9"))).isEqualTo(Gfr.G4);
        assertThat(KdigoCkd.gfrCategory(d("15"))).isEqualTo(Gfr.G4);
        assertThat(KdigoCkd.gfrCategory(d("14.9"))).isEqualTo(Gfr.G5);
        assertThat(KdigoCkd.gfrCategory(d("0"))).isEqualTo(Gfr.G5);
        assertThatThrownBy(() -> KdigoCkd.gfrCategory(d("-1"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void albuminuriaBoundariesInBothUnits() {
        assertThat(KdigoCkd.albuminuriaCategory(d("29.9"), AcrUnit.MG_PER_G)).isEqualTo(Alb.A1);
        assertThat(KdigoCkd.albuminuriaCategory(d("30"), AcrUnit.MG_PER_G)).isEqualTo(Alb.A2);
        assertThat(KdigoCkd.albuminuriaCategory(d("300"), AcrUnit.MG_PER_G)).isEqualTo(Alb.A2);
        assertThat(KdigoCkd.albuminuriaCategory(d("300.1"), AcrUnit.MG_PER_G)).isEqualTo(Alb.A3);
        assertThat(KdigoCkd.albuminuriaCategory(d("2.9"), AcrUnit.MG_PER_MMOL)).isEqualTo(Alb.A1);
        assertThat(KdigoCkd.albuminuriaCategory(d("3"), AcrUnit.MG_PER_MMOL)).isEqualTo(Alb.A2);
        assertThat(KdigoCkd.albuminuriaCategory(d("30"), AcrUnit.MG_PER_MMOL)).isEqualTo(Alb.A2);
        assertThat(KdigoCkd.albuminuriaCategory(d("30.1"), AcrUnit.MG_PER_MMOL)).isEqualTo(Alb.A3);
    }

    @Test
    void heatMapMatchesTheGuideline() {
        Risk L = Risk.LOW, M = Risk.MODERATELY_INCREASED, H = Risk.HIGH, V = Risk.VERY_HIGH;
        Risk[][] expected = {{L, M, H}, {L, M, H}, {M, H, V}, {H, V, V}, {V, V, V}, {V, V, V}};
        for (Gfr g : Gfr.values()) for (Alb a : Alb.values()) assertThat(KdigoCkd.risk(g, a)).as(g + "/" + a).isEqualTo(expected[g.ordinal()][a.ordinal()]);
        assertThat(KdigoCkd.classify(d("50"), null).risk()).isNull();   // no albuminuria given: no risk is invented
    }

    private static TenantContext ctx(String tenant, String role) { return new TenantContext(tenant, Set.of("*"), "u-" + role, Set.of(role), false); }

    @Test
    void httpGateIsFlagThenRoleThenBody() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new CkdClassificationController(new TenantFeatureFlags() {
            public boolean aiEnabled(TenantContext c) { return false; }
            public boolean isEnabled(TenantContext c, String flag) { return c.tenantId().equals("on"); }
        })).setControllerAdvice(new FormRegisterProblemAdvice()).build();
        String url = "/api/v1/specialties/nephrology-scores/ckd-classification";
        TenantContextHolder.set(ctx("off", "clinician"));
        mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"egfr\":50}")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("on", "cashier"));
        mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"egfr\":\"junk\"}")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("on", "clinician"));
        mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"egfr\":\"junk\"}")).andExpect(status().isBadRequest());
        mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"egfr\":50,\"acr\":10,\"albuminuriaCategory\":\"A1\"}")).andExpect(status().isBadRequest());
        mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"egfr\":-3}")).andExpect(status().isBadRequest());
        mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"egfr\":50,\"acr\":400}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.gfrCategory").value("G3a")).andExpect(jsonPath("$.albuminuriaCategory").value("A3")).andExpect(jsonPath("$.riskLevel").value("very_high"));
        mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"egfr\":95}")).andExpect(status().isOk()).andExpect(jsonPath("$.riskLevel").doesNotExist());
    }
}
