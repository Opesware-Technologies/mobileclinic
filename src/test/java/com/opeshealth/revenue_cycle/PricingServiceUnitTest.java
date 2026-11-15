package com.opeshealth.revenue_cycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.PricingService;
import com.opeshealth.revenue_cycle.application.RevenueException;
import java.lang.reflect.Method;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Pure checks of the pricing service: the role gate runs before anything else and the CSV helpers are safe. The database behaviour is PricingConfigE2eTest. */
class PricingServiceUnitTest {
    private static final PricingService NO_DB = new PricingService(null, null, null, null, null, null);
    private static TenantContext ctx(String role) { return new TenantContext("t", Set.of("*"), "u", Set.of(role), true); }

    @Test
    void everyWriteIsRefusedForANonAdminBeforeTheBodyIsLooked() {
        for (String role : new String[] {"clinician", "saas_admin", "cashier", "system"}) {
            assertThatThrownBy(() -> NO_DB.importPrices(ctx(role), null, false)).isInstanceOfSatisfying(RevenueException.class, e -> assertThat(e.kind()).isEqualTo(RevenueException.Kind.FORBIDDEN));
            assertThatThrownBy(() -> NO_DB.importStarter(ctx(role), "garbage", true)).isInstanceOfSatisfying(RevenueException.class, e -> assertThat(e.kind()).isEqualTo(RevenueException.Kind.FORBIDDEN));
            assertThatThrownBy(() -> NO_DB.saveSettings(ctx(role), null)).isInstanceOfSatisfying(RevenueException.class, e -> assertThat(e.kind()).isEqualTo(RevenueException.Kind.FORBIDDEN));
        }
        assertThatThrownBy(() -> NO_DB.readiness(ctx("cashier"))).isInstanceOf(RevenueException.class);
        assertThatThrownBy(() -> NO_DB.exportCsv(ctx("cashier"))).isInstanceOf(RevenueException.class);
    }

    @Test
    void anAdminWithAnEmptyOrHeaderlessFileIsToldWhy() {
        assertThatThrownBy(() -> NO_DB.importPrices(ctx("admin"), "  ", true)).hasMessageContaining("csv");
        assertThatThrownBy(() -> NO_DB.importPrices(ctx("admin"), "a,b\n1,2\n", true)).hasMessageContaining("standardPriceXaf");
        assertThatThrownBy(() -> NO_DB.importStarter(ctx("admin"), "kind,name,price\nservice,x,1\n", true)).hasMessageContaining("names only");
    }

    @Test
    void codesAreDerivedFromNamesAndSpreadsheetFormulasAreNeutralised() throws Exception {
        Method slug = PricingService.class.getDeclaredMethod("slug", String.class);
        slug.setAccessible(true);
        assertThat(slug.invoke(null, "  Consultation générale (adulte) ")).isEqualTo("CONSULTATION-GENERALE-ADULTE");
        assertThat(slug.invoke(null, "!!!")).isEqualTo("");
        assertThat(((String) slug.invoke(null, "x".repeat(80))).length()).isLessThanOrEqualTo(50);
        Method csv = PricingService.class.getDeclaredMethod("csv", String.class);
        csv.setAccessible(true);
        assertThat(csv.invoke(null, "=HYPERLINK(\"x\")")).isEqualTo("\" =HYPERLINK(\"\"x\"\")\"");
        assertThat(csv.invoke(null, "a,b")).isEqualTo("\"a,b\"");
        assertThat(csv.invoke(null, "plain")).isEqualTo("plain");
    }
}
