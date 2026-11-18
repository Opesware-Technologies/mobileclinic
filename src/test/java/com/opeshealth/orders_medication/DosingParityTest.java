package com.opeshealth.orders_medication;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.orders_medication.domain.DosingSuggestions;
import com.opeshealth.orders_medication.domain.DosingSuggestions.Suggestion;
import com.opeshealth.orders_medication.domain.DosingSuggestions.Texts;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** PARITY with the TypeScript dosing rules: every golden vector was produced by running the real TypeScript code (src/lib/dosing.golden.test.ts). */
class DosingParityTest {
    private static JsonNode golden;

    @BeforeAll
    static void load() throws Exception {
        try (InputStream in = DosingParityTest.class.getResourceAsStream("/golden/dosing-vectors.json")) {
            assertThat(in).as("golden vectors on the classpath").isNotNull();
            golden = JsonMapper.builder().build().readTree(in);
        }
    }

    @Test
    void everyDosingSuggestionMatchesTypeScript() {
        List<String> mismatches = new ArrayList<>();
        int n = 0, unsuitable = 0, warned = 0;
        for (JsonNode v : golden.get("suggestions")) {
            n++;
            JsonNode it = v.get("item");
            double w = v.get("weight").asDouble();
            double age = v.get("age").asDouble();
            Texts t = new Texts(v.at("/texts/freqTDS").asString(), v.at("/texts/contraindicatedChild").asString());
            Suggestion s = DosingSuggestions.suggest(legacyRegimen(it.get("name").asString(), it.get("category").asString()), it.get("form").asString(), it.get("unit").asString(), w, age,
                    DosingSuggestions.isPediatricPatient(age, w), t);
            JsonNode o = v.get("out");
            String expectedWarning = o.has("warningNote") ? o.get("warningNote").asString() : null;
            boolean ok = s.suitable() == o.get("suitable").asBoolean() && s.dosage().equals(o.get("dosage").asString()) && s.frequency().equals(o.get("frequency").asString())
                    && s.durationDays() == o.get("durationDays").asInt() && s.quantityDispensed() == o.get("quantityDispensed").asInt() && s.instructions().equals(o.get("instructions").asString())
                    && s.formulaReason().equals(o.get("formulaReason").asString()) && java.util.Objects.equals(s.warningNote(), expectedWarning)
                    && s.pediatricRegimen() == o.get("isPediatricRegimen").asBoolean();
            if (!s.suitable()) unsuitable++;
            if (s.warningNote() != null) warned++;
            if (!ok && mismatches.size() < 5) mismatches.add("vector " + n + " item=" + it + " age=" + age + " weight=" + w + "\n  expected=" + o + "\n  actual=" + s);
        }
        assertThat(n).isGreaterThan(4000);
        assertThat(unsuitable).as("contraindicated vectors").isGreaterThan(300);
        assertThat(warned).isEqualTo(unsuitable);
        assertThat(mismatches).as("dosing mismatches").isEmpty();
    }

    /**
     * TEST-ONLY reproduction of the old TypeScript selection (name substring / category), so the golden vectors still prove the number logic is unchanged.
     * Production code no longer selects a regimen this way (W1, D1011): the regimen comes from the clinic's drug-identifier mapping.
     */
    public static DosingSuggestions.Regimen legacyRegimen(String itemName, String itemCategory) {
        String name = itemName.toLowerCase(), cat = itemCategory.toLowerCase();
        if (name.contains("artemether") || name.contains("coartem") || cat.equals("antimalarial")) return DosingSuggestions.Regimen.ARTEMETHER_LUMEFANTRINE;
        if (name.contains("paracetamol") || name.contains("acetaminophen") || cat.equals("analgesic")) return DosingSuggestions.Regimen.PARACETAMOL;
        if (name.contains("amoxicillin") || cat.equals("antibiotic")) return DosingSuggestions.Regimen.AMOXICILLIN;
        if (name.contains("rehydration") || name.contains("ors") || cat.equals("supplies")) return DosingSuggestions.Regimen.ORS;
        if (name.contains("metformin") || cat.equals("antidiabetic")) return DosingSuggestions.Regimen.METFORMIN;
        if (name.contains("amlodipine") || cat.equals("antihypertensive")) return DosingSuggestions.Regimen.AMLODIPINE;
        if (name.contains("salbutamol") || cat.equals("respiratory")) return DosingSuggestions.Regimen.SALBUTAMOL;
        return DosingSuggestions.Regimen.GENERIC;
    }

    @Test
    void pediatricRuleMatchesTypeScript() {
        List<String> mismatches = new ArrayList<>();
        for (JsonNode v : golden.get("pediatric")) {
            if (DosingSuggestions.isPediatricPatient(v.get("age").asDouble(), v.get("weight").asDouble()) != v.get("out").asBoolean() && mismatches.size() < 5) mismatches.add(v.toString());
        }
        assertThat(mismatches).isEmpty();
    }

    @Test
    void noWeightIsInferredFromAgeOrSex() {
        // D1009: the age/sex weight estimate (defaultWeightKg) no longer exists; the weight is always the measured one
        assertThat(java.util.Arrays.stream(DosingSuggestions.class.getDeclaredMethods()).map(java.lang.reflect.Method::getName)).doesNotContain("defaultWeightKg");
    }

    @Test
    void documentedQuirksArePreservedNotFixed() {
        Texts en = new Texts("3 times a day (TDS)", "Not indicated for young pediatric patients without specialist order");
        var para = DosingSuggestions.Regimen.PARACETAMOL;
        // no maximum-dose or interaction logic: the paediatric dose text scales with weight without any cap
        assertThat(DosingSuggestions.suggest(para, "tablet", "strips", 39, 11, true, en).formulaReason()).contains("~527mg based on 39 kg");
        // weight printing follows JavaScript (no trailing .0)
        assertThat(DosingSuggestions.suggest(para, "tablet", "strips", 12.5, 3, true, en).formulaReason()).contains("based on 12.5 kg");
        assertThat(DosingSuggestions.suggest(DosingSuggestions.Regimen.AMOXICILLIN, "tablet", "strips", 12, 3, true, en).formulaReason()).contains("for 12 kg");
    }

    @Test
    void aDrugNameIsNeverMatchedBySubstring() {
        // the old selector put "Torsemide" (contains "ors") on the ORS regimen; production code now has no name or category input at all
        assertThat(legacyRegimen("Torsemide 10mg", "antihypertensive")).isEqualTo(DosingSuggestions.Regimen.ORS);   // the defect, reproduced only in this test helper
        assertThat(java.util.Arrays.stream(DosingSuggestions.class.getDeclaredMethods()).filter(m -> m.getName().equals("suggest"))
                .flatMap(m -> java.util.Arrays.stream(m.getParameterTypes())).filter(t -> t == String.class).count()).isEqualTo(4);   // form and unit only (two overloads: legacy default and explicit params)
    }
}
