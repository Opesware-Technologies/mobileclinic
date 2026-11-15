package com.opeshealth.control_plane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.control_plane.application.PlatformPriceCsv;
import com.opeshealth.control_plane.domain.ControlPlane.ControlPlaneValidationException;
import com.opeshealth.control_plane.domain.PlatformPricing;
import com.opeshealth.control_plane.domain.PlatformPricing.Charges;
import com.opeshealth.control_plane.domain.PlatformPricing.Price;
import com.opeshealth.control_plane.domain.PlatformPricing.Source;
import com.opeshealth.control_plane.domain.PlatformPricing.Use;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** D850-D869 pure rules. Every amount is a synthetic test value; the domain class defines none. */
class PlatformPricingUnitTest {
    private static final LocalDate D1 = LocalDate.parse("2030-01-01"), D2 = LocalDate.parse("2030-04-01"), D3 = LocalDate.parse("2030-09-01");

    private static Price p(String tenant, String kind, String code, String unit, long amount, String cur, LocalDate from, boolean active) {
        return PlatformPricing.price(tenant, kind, code, unit, amount, cur, from, active, tenant == null ? null : "negotiated");
    }

    @Test
    void effectiveDateSelectionTakesTheLatestVersionAlreadyStarted() {
        List<Price> v = List.of(p(null, "module", "m1", "per_month", 100, "XAF", D1, true), p(null, "module", "m1", "per_month", 150, "XAF", D2, true), p(null, "module", "m1", "per_month", 0, "XAF", D3, false));
        assertThat(PlatformPricing.effective(v, "module", "m1", LocalDate.parse("2029-12-31"))).isEmpty();
        assertThat(PlatformPricing.effective(v, "module", "m1", D1).get().amount()).isEqualTo(100);
        assertThat(PlatformPricing.effective(v, "module", "m1", LocalDate.parse("2030-03-31")).get().amount()).isEqualTo(100);
        assertThat(PlatformPricing.effective(v, "module", "m1", D2).get().amount()).isEqualTo(150);
        assertThat(PlatformPricing.effective(v, "module", "m1", D3).get().active()).isFalse();
        assertThat(PlatformPricing.effective(v, "module", "other", D3)).isEmpty();
    }

    @Test
    void anOverrideBeatsTheCatalogueAWithdrawnOverrideHandsBackAndNothingIsDefaulted() {
        List<Price> cat = List.of(p(null, "addon", "a1", "per_month", 1000, "XAF", D1, true), p(null, "addon", "gone", "per_month", 5, "XAF", D1, true), p(null, "addon", "gone", "per_month", 5, "XAF", D2, false));
        List<Price> ov = List.of(p("t1", "addon", "a1", "per_month", 400, "XAF", D1, true), p("t1", "addon", "a1", "per_month", 0, "XAF", D3, false));
        var r = PlatformPricing.resolve(cat, ov, "addon", "a1", D2);
        assertThat(r.source()).isEqualTo(Source.OVERRIDE);
        assertThat(r.price().amount()).isEqualTo(400);
        var back = PlatformPricing.resolve(cat, ov, "addon", "a1", D3);
        assertThat(back.source()).isEqualTo(Source.CATALOGUE);
        assertThat(back.price().amount()).isEqualTo(1000);
        assertThat(PlatformPricing.resolve(cat, List.of(), "addon", "gone", D3).reason()).isEqualTo("WITHDRAWN");
        var none = PlatformPricing.resolve(cat, ov, "addon", "never-priced", D3);
        assertThat(none.priced()).isFalse();
        assertThat(none.reason()).isEqualTo("NO_PRICE");
    }

    @Test
    void validationNeverDefaultsAndExplainsInPlainWords() {
        assertThatThrownBy(() -> PlatformPricing.price(null, "module", "m1", "per_month", null, "XAF", D1, true, null)).isInstanceOf(ControlPlaneValidationException.class).hasMessageContaining("amount is required");
        assertThatThrownBy(() -> PlatformPricing.price(null, "module", "m1", "per_month", 1L, null, D1, true, null)).hasMessageContaining("currency");
        assertThatThrownBy(() -> PlatformPricing.price(null, "module", "m1", "per_month", 1L, "XAF", null, true, null)).hasMessageContaining("effectiveFrom");
        assertThatThrownBy(() -> PlatformPricing.price(null, "bogus", "m1", "per_month", 1L, "XAF", D1, true, null)).hasMessageContaining("kind");
        assertThatThrownBy(() -> PlatformPricing.price(null, "module", "M 1", "per_month", 1L, "XAF", D1, true, null)).hasMessageContaining("code");
        assertThatThrownBy(() -> PlatformPricing.price(null, "module", "m1", "per_month", -1L, "XAF", D1, true, null)).hasMessageContaining("negative");
        assertThatThrownBy(() -> PlatformPricing.price(null, "tax", "platform_tax", "per_month", 1L, "XAF", D1, true, null)).hasMessageContaining("percent_bp");
        assertThatThrownBy(() -> PlatformPricing.price(null, "module", "m1", "percent_bp", 1L, "XAF", D1, true, null)).hasMessageContaining("only for discount and tax");
        assertThatThrownBy(() -> PlatformPricing.price(null, "discount", "volume", "percent_bp", 10_001L, "XAF", D1, true, null)).hasMessageContaining("0-10000");
        assertThatThrownBy(() -> PlatformPricing.price("t1", "module", "m1", "per_month", 1L, "XAF", D1, true, null)).hasMessageContaining("reason");
        // the 5000..55000 band is NOT a limit of the catalogue: a clinic-specific price above 55000 is an ordinary row
        assertThat(PlatformPricing.price(null, "licence", "enterprise", "per_year", 9_000_000L, "XAF", D1, true, null).amount()).isEqualTo(9_000_000L);
    }

    @Test
    void assembleAppliesUnitsCycleDiscountAssignedDiscountsAndTaxWithIntegerMathAndFlagsUnpriced() {
        List<Price> cat = List.of(
                p(null, "module", "m1", "per_month", 1000, "XAF", D1, true), p(null, "storage", "gb", "per_month", 200, "XAF", D1, true), p(null, "api_metering", "api_calls.x", "per_1000", 30, "XAF", D1, true),
                p(null, "messaging", "sms", "per_unit", 7, "XAF", D1, true), p(null, "licence", "setup", "once", 5000, "XAF", D1, true), p(null, "support", "gold", "per_year", 12_000, "XAF", D1, true),
                p(null, "discount", "volume", "percent_bp", 500, "XAF", D1, true), p(null, "tax", "platform_tax", "percent_bp", 1925, "XAF", D1, true), p(null, "addon", "usd", "per_month", 5, "USD", D1, true));
        List<Use> uses = List.of(new Use("module", "m1", 1, LocalDate.EPOCH), new Use("storage", "gb", 10, LocalDate.EPOCH), new Use("api_metering", "api_calls.x", 2500, LocalDate.EPOCH),
                new Use("messaging", "sms", 100, LocalDate.EPOCH), new Use("licence", "setup", 1, LocalDate.parse("2030-06-10")), new Use("support", "gold", 1, LocalDate.EPOCH),
                new Use("addon", "unpriced-addon", 1, LocalDate.EPOCH), new Use("addon", "usd", 1, LocalDate.EPOCH), new Use("discount", "volume", 1, LocalDate.EPOCH), new Use("discount", "no-such", 1, LocalDate.EPOCH));
        LocalDate start = LocalDate.parse("2030-06-01");
        Charges c = PlatformPricing.assemble(10_000, 10, 3, start, start.plusMonths(3), uses, (k, code) -> PlatformPricing.resolve(cat, List.of(), k, code, LocalDate.parse("2030-06-15")));
        // per_month m1 3000 + storage 200*10*3=6000 + metering floor(30*2500/1000)=75 + sms 700 + once 5000 + support floor(12000*3/12)=3000 = 17775
        assertThat(c.chargesXaf()).isEqualTo(17_775);
        // cycle discount 10% on recurring (3000 + 6000 + 3000 = 12000) = 1200
        assertThat(c.cycleDiscountXaf()).isEqualTo(1_200);
        long net = 10_000 + 17_775 - 1_200;
        assertThat(c.extraDiscountXaf()).isEqualTo(net * 500 / 10_000);
        assertThat(c.taxableXaf()).isEqualTo(net - net * 500 / 10_000);
        assertThat(c.taxXaf()).isEqualTo(c.taxableXaf() * 1925 / 10_000);
        assertThat(c.totalDueXaf()).isEqualTo(c.taxableXaf() + c.taxXaf());
        assertThat(c.unpriced()).containsExactlyInAnyOrder("addon/unpriced-addon", "addon/usd", "discount/no-such");
        assertThat(c.complete()).isFalse();
        assertThat(c.lines()).filteredOn(Charges_unpriced()).extracting(l -> l.reason()).containsExactlyInAnyOrder("NO_PRICE", "CURRENCY_MISMATCH", "NO_PRICE");
    }

    private static java.util.function.Predicate<PlatformPricing.Line> Charges_unpriced() { return PlatformPricing.Line::unpriced; }

    @Test
    void aOnceChargeOutsideThePeriodAndNoTaxConfiguredAreExplicit() {
        List<Price> cat = List.of(p(null, "licence", "setup", "once", 5000, "XAF", D1, true));
        LocalDate start = LocalDate.parse("2030-06-01");
        Charges c = PlatformPricing.assemble(1_000, 0, 1, start, start.plusMonths(1), List.of(new Use("licence", "setup", 1, LocalDate.parse("2030-02-01"))), (k, code) -> PlatformPricing.resolve(cat, List.of(), k, code, start));
        assertThat(c.chargesXaf()).isZero();
        assertThat(c.taxConfigured()).isFalse();
        assertThat(c.taxBp()).isNull();
        assertThat(c.totalDueXaf()).isEqualTo(1_000);
        assertThat(c.complete()).isTrue();
    }

    @Test
    void csvRoundTripKeepsQuotesAndIsRejectedWhenMalformed() {
        Price a = PlatformPricing.price("t1", "addon", "a1", "per_month", 400L, "XAF", D1, true, "negotiated, with \"quote\"");
        String csv = PlatformPriceCsv.write(List.of(a));
        var rows = PlatformPriceCsv.parse(csv);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).note()).isEqualTo("negotiated, with \"quote\"");
        assertThat(rows.get(0).tenantId()).isEqualTo("t1");
        assertThatThrownBy(() -> PlatformPriceCsv.parse("kind,code\r\nmodule,m1")).hasMessageContaining("header");
        assertThatThrownBy(() -> PlatformPriceCsv.parse("kind,code,unit,amount,currency,effectiveFrom\n\"unterminated")).hasMessageContaining("quote");
    }
}
