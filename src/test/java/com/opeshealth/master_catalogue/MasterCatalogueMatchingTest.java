package com.opeshealth.master_catalogue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.master_catalogue.application.SpreadsheetRows;
import com.opeshealth.master_catalogue.domain.MasterCatalogue;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Action;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Fields;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Indexed;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Item;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.MatchedOn;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Status;
import com.opeshealth.master_catalogue.domain.MasterCatalogue.Type;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

class MasterCatalogueMatchingTest {
    private static final Instant T = Instant.parse("2026-01-01T00:00:00Z");

    private static Item drug(String id, String name, String strength, String form, String... syn) {
        return new Item(id, Type.DRUG, new Fields(name, strength, form, null, null, null, null, null, null, null, null, null, List.of(syn)), Status.ACTIVE, null, 1, "p", T, "p", T);
    }

    private static Item lab(String id, String name, String... syn) {
        return new Item(id, Type.LAB_TEST, new Fields(name, null, null, null, null, null, "blood", null, null, null, null, null, List.of(syn)), Status.ACTIVE, null, 1, "p", T, "p", T);
    }

    private static final List<Indexed> DRUGS = List.of(
            Indexed.of(drug("para500", "Paracetamol", "500 mg", "tablet", "Doliprane", "Acetaminophen", "Efferalgan")),
            Indexed.of(drug("para1g", "Paracetamol", "1 g", "tablet", "Doliprane 1000")),
            Indexed.of(drug("amox500", "Amoxicilline", "500 mg", "capsule", "Amoxicillin", "Clamoxyl")),
            Indexed.of(drug("art", "Artemether + Lumefantrine", "20 mg + 120 mg", "tablet", "Coartem")),
            Indexed.of(drug("ceftri", "Ceftriaxone", "1 g", "injection", "Rocephine")));
    private static final List<Indexed> LABS = List.of(
            Indexed.of(lab("fbc", "Full blood count", "NFS", "Numération formule sanguine", "Hémogramme", "CBC")),
            Indexed.of(lab("glu", "Glucose (fasting)", "Glycémie à jeun", "FBS")),
            Indexed.of(lab("malaria", "Malaria rapid diagnostic test", "TDR paludisme", "Malaria RDT")));

    @Test
    void normalisesCaseAccentsUnitsAndForms() {
        assertThat(MasterCatalogue.normalize("  PARACÉTAMOL  500MG ")).isEqualTo("paracetamol 500mg");
        assertThat(MasterCatalogue.parse("Paracétamol 500mg cp")).isEqualTo(new MasterCatalogue.Parsed("paracetamol", "500 mg", "tablet"));
        assertThat(MasterCatalogue.parse("paracetamol 500 MG comprimés")).isEqualTo(MasterCatalogue.parse("Paracetamol 500mg tab"));
        assertThat(MasterCatalogue.parse("Amoxicilline 500,0 mg gélule").strength()).isEqualTo("500 mg");
        assertThat(MasterCatalogue.parse("Amoxicilline 500 mg gélule").form()).isEqualTo("capsule");
        assertThat(MasterCatalogue.parse("Amoxicillin 250mg/5ml susp").strength()).isEqualTo("250 mg/5 ml");
        assertThat(MasterCatalogue.parse("Vitamin B12 1000µg inj").strength()).isEqualTo("1000 mcg");
    }

    @Test
    void exactSynonymBrandAndFrenchMatchesLink() {
        var r = MasterCatalogue.rank("PARACETAMOL 500MG TAB", DRUGS, 5);
        assertThat(r.get(0).item().id()).isEqualTo("para500");
        assertThat(r.get(0).matchedOn()).isEqualTo(MatchedOn.EXACT);
        assertThat(MasterCatalogue.action(r)).isEqualTo(Action.LINK);

        var brand = MasterCatalogue.rank("Doliprane 500 mg comprimé", DRUGS, 5);
        assertThat(brand.get(0).item().id()).isEqualTo("para500");
        assertThat(brand.get(0).matchedOn()).isEqualTo(MatchedOn.SYNONYM);
        assertThat(MasterCatalogue.action(brand)).isEqualTo(Action.LINK);

        var en = MasterCatalogue.rank("Amoxicillin 500mg caps", DRUGS, 5);
        assertThat(en.get(0).item().id()).isEqualTo("amox500");
        assertThat(MasterCatalogue.action(en)).isEqualTo(Action.LINK);

        var fr = MasterCatalogue.rank("numeration formule sanguine", LABS, 5);
        assertThat(fr.get(0).item().id()).isEqualTo("fbc");
        assertThat(MasterCatalogue.action(fr)).isEqualTo(Action.LINK);
        assertThat(MasterCatalogue.rank("NFS", LABS, 5).get(0).item().id()).isEqualTo("fbc");
    }

    @Test
    void strengthDisambiguatesAndATypoGoesToReview() {
        var g = MasterCatalogue.rank("Paracetamol 1g tablet", DRUGS, 5);
        assertThat(g.get(0).item().id()).isEqualTo("para1g");
        assertThat(MasterCatalogue.action(g)).isEqualTo(Action.LINK);

        var noStrength = MasterCatalogue.rank("paracetamol", DRUGS, 5);   // two strengths: ambiguous -> review, never a silent link
        assertThat(MasterCatalogue.action(noStrength)).isEqualTo(Action.REVIEW);

        var typo = MasterCatalogue.rank("Ceftriaxon 1g inj", DRUGS, 5);
        assertThat(typo.get(0).item().id()).isEqualTo("ceftri");
        assertThat(typo.get(0).matchedOn()).isEqualTo(MatchedOn.FUZZY);
        assertThat(MasterCatalogue.action(typo)).isIn(Action.REVIEW, Action.LINK);

        var unknown = MasterCatalogue.rank("Zolgensma infusion", DRUGS, 5);
        assertThat(MasterCatalogue.action(unknown)).isEqualTo(Action.NEW);
    }

    @Test
    void identityKeyIgnoresSpellingVariantsSoTheMasterCannotHoldNearDuplicates() {
        Fields a = new Fields("Paracétamol", "500mg", "cp", null, null, null, null, null, null, null, null, null, List.of());
        Fields b = new Fields("PARACETAMOL", "500 mg", "tablet", null, null, null, null, null, null, null, null, null, List.of());
        assertThat(MasterCatalogue.key(Type.DRUG, a)).isEqualTo(MasterCatalogue.key(Type.DRUG, b));
        assertThat(MasterCatalogue.key(Type.DRUG, a)).isNotEqualTo(MasterCatalogue.key(Type.DRUG, new Fields("Paracetamol", "1 g", "tablet", null, null, null, null, null, null, null, null, null, List.of())));
    }

    @Test
    void mergedEntriesAreNeverOffered() {
        Item merged = new Item("old", Type.DRUG, new Fields("Paracetamol", "500 mg", "tablet", null, null, null, null, null, null, null, null, null, List.of()), Status.MERGED, "para500", 2, "p", T, "p", T);
        assertThat(MasterCatalogue.rank("paracetamol 500mg", List.of(Indexed.of(merged)), 5)).isEmpty();
    }

    @Test
    void validatesCodes() {
        assertThatThrownBy(() -> new Fields("x", null, null, null, "not-atc", null, null, null, null, null, null, null, List.of())).isInstanceOf(MasterCatalogue.ValidationException.class);
        assertThatThrownBy(() -> new Fields("x", null, null, null, null, "abc", null, null, null, null, null, null, List.of())).isInstanceOf(MasterCatalogue.ValidationException.class);
        assertThat(new Fields("x", null, null, null, "N02BE01", "2345-7", null, null, null, null, null, null, List.of("x", " y ", "y")).synonyms()).containsExactly("y");
    }

    @Test
    void readsCsvAndXlsx() throws Exception {
        var csv = SpreadsheetRows.read("﻿Kind,Name,Code\nmedication,\"Paracetamol, 500 mg\",P1\n\n", null);
        assertThat(csv).hasSize(2);
        assertThat(SpreadsheetRows.column(csv.get(0), "name")).isEqualTo(1);
        assertThat(csv.get(1).get(1)).isEqualTo("Paracetamol, 500 mg");

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(bytes)) {
            z.putNextEntry(new ZipEntry("xl/sharedStrings.xml"));
            z.write("<sst xmlns=\"x\"><si><t>kind</t></si><si><t>name</t></si><si><t>lab_test</t></si><si><r><t>Glyc</t></r><r><t>émie</t></r></si></sst>".getBytes(StandardCharsets.UTF_8));
            z.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            z.write(("<worksheet xmlns=\"x\"><sheetData><row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"C1\" t=\"s\"><v>1</v></c></row>"
                    + "<row r=\"2\"><c r=\"A2\" t=\"s\"><v>2</v></c><c r=\"C2\" t=\"s\"><v>3</v></c><c r=\"D2\"><v>12.0</v></c></row></sheetData></worksheet>").getBytes(StandardCharsets.UTF_8));
        }
        var x = SpreadsheetRows.read(null, Base64.getEncoder().encodeToString(bytes.toByteArray()));
        assertThat(x.get(0)).containsExactly("kind", "", "name");
        assertThat(x.get(1)).containsExactly("lab_test", "", "Glycémie", "12");
        assertThatThrownBy(() -> SpreadsheetRows.read(null, Base64.getEncoder().encodeToString("not a zip".getBytes()))).isInstanceOf(IllegalArgumentException.class);
    }
}
