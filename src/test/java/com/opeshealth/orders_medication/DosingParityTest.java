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
            Suggestion s = DosingSuggestions.suggest(it.get("name").asString(), it.get("category").asString(), it.get("form").asString(), it.get("unit").asString(), w, age,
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

    @Test
    void defaultWeightAndPediatricRuleMatchTypeScript() {
        List<String> mismatches = new ArrayList<>();
        for (JsonNode v : golden.get("weights")) {
            Double initial = v.get("initialWeight").isNull() ? null : v.get("initialWeight").asDouble();
            double actual = DosingSuggestions.defaultWeightKg(initial, v.get("age").asDouble(), v.get("gender").asString());
            if (actual != v.get("out").asDouble() && mismatches.size() < 5) mismatches.add(v + " actual=" + actual);
        }
        for (JsonNode v : golden.get("pediatric")) {
            if (DosingSuggestions.isPediatricPatient(v.get("age").asDouble(), v.get("weight").asDouble()) != v.get("out").asBoolean() && mismatches.size() < 5) mismatches.add(v.toString());
        }
        assertThat(golden.get("weights").size()).isEqualTo(1092);
        assertThat(mismatches).isEmpty();
    }

    @Test
    void documentedQuirksArePreservedNotFixed() {
        Texts en = new Texts("3 times a day (TDS)", "Not indicated for young pediatric patients without specialist order");
        // the drug is picked by name substring or category, not by an identifier
        assertThat(DosingSuggestions.suggest("Torsemide 10mg", "antihypertensive", "tablet", "strips", 70, 40, false, en).formulaReason()).startsWith("Adult Rehydration");
        assertThat(DosingSuggestions.suggest("Ibuprofen 400mg", "analgesic", "tablet", "strips", 70, 40, false, en).formulaReason()).startsWith("Adult Standard: 500–1000mg");
        // no maximum-dose or interaction logic: the paediatric dose text scales with weight without any cap
        assertThat(DosingSuggestions.suggest("Paracetamol", "analgesic", "tablet", "strips", 39, 11, true, en).formulaReason()).contains("~527mg based on 39 kg");
        // weight printing follows JavaScript (no trailing .0)
        assertThat(DosingSuggestions.suggest("Paracetamol", "analgesic", "tablet", "strips", 12.5, 3, true, en).formulaReason()).contains("based on 12.5 kg");
        assertThat(DosingSuggestions.suggest("Amoxicillin", "antibiotic", "tablet", "strips", 12, 3, true, en).formulaReason()).contains("for 12 kg");
    }
}
