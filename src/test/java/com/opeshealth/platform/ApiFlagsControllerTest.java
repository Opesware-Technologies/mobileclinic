package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.api.ApiFlagsController;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantContextMissingException;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The flag read endpoint reports only the caller's own tenant, defaults every module to false, and needs a verified tenant. */
class ApiFlagsControllerTest {
    /** Per-tenant switches; a tenant or module that is absent is OFF (like the JDBC implementation). */
    private static final Map<String, Set<String>> ON = Map.of("ten_a", Set.of("api.patient_access", "api.diagnostics"), "ten_b", Set.of("api.governance"));
    private final TenantFeatureFlags flags = new TenantFeatureFlags() {
        public boolean aiEnabled(TenantContext ctx) { return false; }
        public boolean isEnabled(TenantContext ctx, String flag) { return ON.getOrDefault(ctx.tenantId(), Set.of()).contains(flag); }
    };

    @AfterEach
    void clear() { TenantContextHolder.clear(); }

    private static void as(String tenant) { TenantContextHolder.set(new TenantContext(tenant, Set.of("*"), "u1", Set.of("clinician"), false)); }

    @Test
    void reportsOnlyTheCallersTenant() {
        as("ten_a");
        var a = new ApiFlagsController(flags).get().flags();
        assertThat(a.get("patient_access")).isTrue();
        assertThat(a.get("diagnostics")).isTrue();
        assertThat(a.get("governance")).isFalse();
        as("ten_b");
        var b = new ApiFlagsController(flags).get().flags();
        assertThat(b.get("governance")).isTrue();
        assertThat(b.get("patient_access")).isFalse();
    }

    @Test
    void unknownTenantIsAllOffAndAllModulesListed() {
        as("ten_none");
        var f = new ApiFlagsController(flags).get().flags();
        assertThat(f).hasSize(com.opeshealth.platform.domain.ApiModules.ALL.size()).containsOnlyKeys(com.opeshealth.platform.domain.ApiModules.ALL).doesNotContainValue(true);   // 17 + the five 11a clinic-forms modules (D541)
    }

    @Test
    void requiresVerifiedTenant() {
        assertThatThrownBy(() -> new ApiFlagsController(flags).get()).isInstanceOf(TenantContextMissingException.class);
    }
}
