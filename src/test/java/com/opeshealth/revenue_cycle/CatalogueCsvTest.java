package com.opeshealth.revenue_cycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.revenue_cycle.application.CatalogueCsv;
import com.opeshealth.revenue_cycle.application.CatalogueService.ImportRow;
import com.opeshealth.revenue_cycle.domain.Billing;
import com.opeshealth.revenue_cycle.domain.Catalogue;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class CatalogueCsvTest {
    @Test
    void parsesQuotedFieldsCrLfAndOptionalColumns() {
        List<ImportRow> rows = CatalogueCsv.parse("kind,code,name,tariffCode,active\r\nlab_test,FBC,\"Full blood count, adult\",T-1,true\r\nservice,\"D\"\"X\",Dressing,,false\r\n\r\n");
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)).isEqualTo(new ImportRow("lab_test", "FBC", "Full blood count, adult", "T-1", true));
        assertThat(rows.get(1).code()).isEqualTo("D\"X");
        assertThat(rows.get(1).active()).isFalse();
        assertThat(CatalogueCsv.parse("name,code,kind\nA,a,bed").get(0)).isEqualTo(new ImportRow("bed", "a", "A", null, null));   // column order free
    }

    @Test
    void rejectsBadFiles() {
        assertThatThrownBy(() -> CatalogueCsv.parse("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CatalogueCsv.parse("code,name\nA,B")).hasMessageContaining("kind");
        assertThatThrownBy(() -> CatalogueCsv.parse("kind,code,name\nbed,\"x,y")).hasMessageContaining("quote");
    }

    @Test
    void catalogueItemRulesAndTheInvoiceLineCategories() {
        Instant t = Instant.parse("2031-01-01T00:00:00Z");
        assertThatThrownBy(() -> new Catalogue.Item("1", Catalogue.Kind.BED, " ", "n", null, true, "u", t, t, 1)).isInstanceOf(Catalogue.CatalogueValidationException.class);
        assertThat(new Catalogue.Item("1", Catalogue.Kind.BED, " c ", " n ", "  ", true, "u", t, t, 1)).extracting("code", "name", "tariffCode").containsExactly("c", "n", null);
        assertThat(Catalogue.Kind.MEDICATION.lineCategory()).isEqualTo(Billing.Category.PHARMACY);
        assertThat(Catalogue.Kind.LAB_TEST.lineCategory()).isEqualTo(Billing.Category.LAB);
        assertThat(Catalogue.Kind.BED.lineCategory()).isEqualTo(Billing.Category.BED);
        assertThat(Catalogue.Kind.IMAGING.lineCategory()).isEqualTo(Billing.Category.PROCEDURE);
    }

    @Test
    void anUnpricedLineIsFreeAndAddingLinesGrowsTheInvoiceExactly() {
        assertThatThrownBy(() -> new Billing.Line("x", 1, 5, Billing.Category.LAB, true, null, "k")).isInstanceOf(Billing.BillingValidationException.class);
        Billing.Invoice inv = Billing.Invoice.create("i", "f", "INV-2031-081", "p", "P", Instant.parse("2031-01-01T00:00:00Z"), java.time.LocalDate.parse("2031-01-01"), Billing.Status.UNPAID,
                List.of(new Billing.Line("a", 2, 100, Billing.Category.LAB)), 0, 0, null, "u");
        Billing.Invoice more = inv.withLine(new Billing.Line("b", 3, 50, Billing.Category.BED, false, "T", "k1")).withLine(new Billing.Line("c", 1, 0, Billing.Category.LAB, true, null, "k2"));
        assertThat(more.subtotal()).isEqualTo(350);
        assertThat(more.totalAmount()).isEqualTo(350);
        assertThat(more.balanceDue()).isEqualTo(350);
        assertThat(more.lines()).hasSize(3);
        Billing.Invoice paid = inv.withPayment(200);
        assertThatThrownBy(() -> paid.withLine(new Billing.Line("d", 1, 1, Billing.Category.LAB))).isInstanceOf(Billing.BillingValidationException.class);   // a paid invoice is never reopened
    }
}
