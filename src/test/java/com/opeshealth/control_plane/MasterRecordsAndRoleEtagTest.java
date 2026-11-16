package com.opeshealth.control_plane;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.control_plane.domain.ControlPlane;
import com.opeshealth.control_plane.domain.ControlPlane.MasterRecordCount;
import com.opeshealth.control_plane.domain.ControlPlane.MasterRecords;
import com.opeshealth.platform.application.RoleCatalogueService;
import com.opeshealth.platform.application.RoleCatalogueService.PermissionState;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Golden vectors for the facility-admin and RBAC parity pieces (pure, no database). */
class MasterRecordsAndRoleEtagTest {
    @Test void totalsSumPerKindAndKeepAllKinds() {
        var r = MasterRecords.of(null, null, List.of(new MasterRecordCount("t1", "f1", "patients", 3), new MasterRecordCount("t1", null, "patients", 2),
                new MasterRecordCount("t2", "f9", "encounters", 7)));
        assertThat(r.scope()).isEqualTo("all_tenants");
        assertThat(r.totals()).containsExactly(org.assertj.core.api.Assertions.entry("patients", 5L), org.assertj.core.api.Assertions.entry("encounters", 7L),
                org.assertj.core.api.Assertions.entry("prescriptions", 0L), org.assertj.core.api.Assertions.entry("lab_orders", 0L), org.assertj.core.api.Assertions.entry("admissions", 0L));
        assertThat(ControlPlane.MASTER_RECORD_KINDS).hasSize(5);
    }

    @Test void scopeFollowsFilters() {
        assertThat(MasterRecords.of("t1", null, List.of()).scope()).isEqualTo("tenant");
        assertThat(MasterRecords.of("t1", "f1", List.of()).scope()).isEqualTo("facility");
    }

    @Test void roleEtagGoldenVectorAndIfMatch() {
        String etag = RoleCatalogueService.etagOf("senior_doctor", List.of(new PermissionState("manage_tenants", "x", false), new PermissionState("clinical_consult", "y", true)));
        assertThat(etag).isEqualTo("\"ed40da724341be065c93d06f3f6ef476\"");
        assertThat(RoleCatalogueService.ifMatchSatisfied(etag, etag)).isTrue();
        assertThat(RoleCatalogueService.ifMatchSatisfied("ed40da724341be065c93d06f3f6ef476", etag)).isTrue();
        assertThat(RoleCatalogueService.ifMatchSatisfied("*", etag)).isTrue();
        assertThat(RoleCatalogueService.ifMatchSatisfied("\"other\"", etag)).isFalse();
    }
}
