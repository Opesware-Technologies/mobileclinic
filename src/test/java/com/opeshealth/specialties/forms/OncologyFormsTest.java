package com.opeshealth.specialties.forms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.infrastructure.persistence.JdbcTenantFeatureFlags;
import com.opeshealth.specialties.api.SpecialtiesProblemAdvice;
import com.opeshealth.specialties.api.oncology.OncologyRecordsController;
import com.opeshealth.specialties.api.oncology.OncologyRegimensController;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.application.forms.SpecialtyFormsService;
import com.opeshealth.specialties.application.forms.SpecialtyFormsService.FormInput;
import com.opeshealth.specialties.application.forms.SpecialtyFormsService.Revision;
import com.opeshealth.specialties.application.forms.SpecialtyModule;
import com.opeshealth.specialties.application.oncology.OncologyModule;
import com.opeshealth.specialties.application.oncology.RegimenCatalogueService;
import com.opeshealth.specialties.application.oncology.RegimenCatalogueService.RegimenInput;
import com.opeshealth.specialties.infrastructure.OutboxSpecialtiesEvents;
import com.opeshealth.specialties.infrastructure.oncology.JdbcRegimenRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Module 28 oncology & radiation oncology (D529-D530): shared form checks plus the clinic regimen catalogue (EMPTY by default, admin-written, reference only). */
class OncologyFormsTest extends SpecialtyFormsTestBase {
    @Override protected SpecialtyModule module() { return OncologyModule.SPEC; }
    @Override protected Object controller(SpecialtyFormsService svc, JdbcTenantFeatureFlags flags) { return new OncologyRecordsController(svc, flags); }

    private RegimenCatalogueService catalogue() { return new RegimenCatalogueService(tx, new JdbcRegimenRepository(app), new OutboxSpecialtiesEvents(app), idem, CLOCK); }
    private SpecialtyFormsService linked() { return build().withRegimens(new JdbcRegimenRepository(app)); }

    @Test
    void theRegimenCatalogueIsEmptyByDefaultAdminWrittenAndTenantIsolated() {
        var cat = catalogue();
        var admin = ctx("ten_sf8", "admin", "*");
        assertThat(cat.list(admin, null, null, 50).items()).isEmpty();                                   // nothing seeded
        assertThat(count(admin, "select count(*) from specialties.oncology_regimen")).isZero();
        assertThat(kind(() -> cat.create(ctx("ten_sf8", "clinician", "*"), null, null))).isEqualTo(Kind.FORBIDDEN);   // role before body
        assertThat(kind(() -> cat.create(admin, new RegimenInput(" ", null, null), "r0"))).isEqualTo(Kind.INVALID);
        var r = cat.create(admin, new RegimenInput("Clinic protocol A (synthetic)", "clinic-written text", null), "r1");
        assertThat(r.active()).isTrue();
        assertThat(cat.create(admin, new RegimenInput("Clinic protocol A (synthetic)", "clinic-written text", null), "r1").id()).isEqualTo(r.id());
        assertThat(cat.get(ctx("ten_sf8", "clinician", "f1"), r.id()).name()).isEqualTo("Clinic protocol A (synthetic)");
        var off = cat.update(admin, r.id(), 1L, new RegimenInput("Clinic protocol A (synthetic)", null, false));
        assertThat(off.active()).isFalse();
        assertThat(kind(() -> cat.update(admin, r.id(), 1L, new RegimenInput("x", null, true)))).isEqualTo(Kind.PRECONDITION_FAILED);
        assertThat(cat.list(admin, true, null, 50).items()).isEmpty();
        assertThat(kind(() -> cat.get(ctx("ten_sf5", "admin", "*"), r.id()))).isEqualTo(Kind.NOT_FOUND);                // RLS
        assertThat(tx.execute(ctx("ten_sf5", "admin", "*"), () -> app.update("update specialties.oncology_regimen set name = 'hijack'"))).isZero();
        assertThatThrownBy(() -> tx.execute(admin, () -> app.update("delete from specialties.oncology_regimen"))).isInstanceOf(Exception.class);
        assertThat(count(admin, "select count(*) from platform.outbox_events where event_type like 'specialties.oncology.regimen_%'")).isEqualTo(2);
    }

    @Test
    void formsReferenceOnlyActiveRegimensOfTheirOwnTenantAndComputeNothing() {
        var cat = catalogue();
        var svc = linked();
        var admin = ctx("ten_sf10", "admin", "*");
        var c = ctx("ten_sf10", "clinician", "f1");
        var p = patient("ten_sf10", "f1");
        var r = cat.create(admin, new RegimenInput("Clinic protocol B (synthetic)", null, true), "rb");
        // dose values are recorded exactly as entered; nothing is derived from them
        var f = svc.create(c, new FormInput(p.id(), null, OncologyModule.BSA_CHEMOTHERAPY_DOSING_ADMINISTRATION, null, obj("{\"recordedDose\":\"as entered\"}"), r.id()), "f1");
        assertThat(f.regimenId()).isEqualTo(r.id());
        assertThat(f.answersJson()).isEqualTo("{\"recordedDose\":\"as entered\"}");
        var other = catalogue().create(ctx("ten_sf11", "admin", "*"), new RegimenInput("Other tenant", null, true), "ro");
        assertThat(kind(() -> svc.create(c, new FormInput(p.id(), null, OncologyModule.TNM_STAGING, null, null, other.id()), "f2"))).isEqualTo(Kind.INVALID);
        cat.update(admin, r.id(), 1L, new RegimenInput("Clinic protocol B (synthetic)", null, false));
        assertThat(kind(() -> svc.create(c, new FormInput(p.id(), null, OncologyModule.TNM_STAGING, null, null, r.id()), "f3"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.update(c, f.id(), 1L, new Revision(null, null, r.id())))).isEqualTo(Kind.INVALID);  // now inactive
        assertThat(svc.update(c, f.id(), 1L, new Revision("n", null, null)).regimenId()).isNull();
    }

    @Test
    void theSpillChecklistIsAFacilityLevelForm() {
        var svc = linked();
        var c = ctx("ten_sf10", "clinician", "f1");
        var p = patient("ten_sf10", "f1");
        String spill = OncologyModule.CHEMOTHERAPY_SPILL_CLEANUP_CHECKLIST;
        var s = svc.create(c, new FormInput(null, "f1", spill, null, obj("{\"done\":true}"), null), "s1");
        assertThat(s.patientId()).isNull();
        assertThat(s.facilityId()).isEqualTo("f1");
        assertThat(kind(() -> svc.create(c, new FormInput(p.id(), "f1", spill, null, null, null), "s2"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.create(c, new FormInput(null, null, spill, null, null, null), "s3"))).isEqualTo(Kind.INVALID);
        assertThat(kind(() -> svc.create(c, new FormInput(null, "f9", spill, null, null, null), "s4"))).isEqualTo(Kind.FACILITY_FORBIDDEN);
        assertThat(count(c, "select count(*) from platform.outbox_events where event_type = 'specialties.oncology.record_created' and payload->>'patientId' is null")).isEqualTo(1);
    }

    @Test
    void regimenHttpFlagOffAndRoles() throws Exception {
        var m = MockMvcBuilders.standaloneSetup(new OncologyRegimensController(catalogue(), flags)).setControllerAdvice(new SpecialtiesProblemAdvice()).build();
        TenantContextHolder.set(ctx("ten_sf7", "admin", "*"));
        m.perform(get("/api/v1/specialties/oncology/regimens")).andExpect(status().isNotFound());
        TenantContextHolder.set(ctx("ten_sf9", "clinician", "*"));
        m.perform(post("/api/v1/specialties/oncology/regimens").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\"}").header("Idempotency-Key", "a")).andExpect(status().isForbidden());
        TenantContextHolder.set(ctx("ten_sf9", "admin", "*"));
        m.perform(post("/api/v1/specialties/oncology/regimens").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\"}")).andExpect(status().isBadRequest());
        m.perform(post("/api/v1/specialties/oncology/regimens").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Synthetic\"}").header("Idempotency-Key", "b")).andExpect(status().isCreated());
        m.perform(get("/api/v1/specialties/oncology/regimens").param("active", "true")).andExpect(status().isOk());
        assertThat(List.of(OncologyModule.SPEC.formTypes().size())).containsExactly(7);
    }
}
