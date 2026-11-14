package com.opeshealth.patient_engagement;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.patient_engagement.domain.Engagement;
import com.opeshealth.patient_engagement.domain.Engagement.*;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** PARITY with renderBilingualTemplateMessage: every golden vector was produced by the real TypeScript (src/db/__tests__/templateRenderGolden.test.ts). */
class TemplateRenderParityTest {
    private static JsonNode golden;

    @BeforeAll
    static void load() throws Exception {
        try (InputStream in = TemplateRenderParityTest.class.getResourceAsStream("/golden/template-render-vectors.json")) {
            assertThat(in).as("golden vectors on the classpath").isNotNull();
            golden = JsonMapper.builder().build().readTree(in);
        }
    }

    private static Category category(String label) { return Category.fromDb(label); }

    @Test
    void everyRenderedMessageMatchesTypeScript() {
        List<String> mismatches = new ArrayList<>();
        int n = 0, english = 0, french = 0, results = 0;
        for (JsonNode v : golden.get("vectors")) {
            n++;
            JsonNode t = v.get("template");
            Template tpl = new Template("t", t.get("code").asString(), category(t.get("category").asString()), "n", "n", List.of(Channel.SMS), "s", "s", t.get("bodyEn").asString(), t.get("bodyFr").asString(), List.of(), true, true, "a", java.time.Instant.EPOCH, 1);
            String lang = v.get("language").isNull() ? null : v.get("language").asString();
            Rendered r = Engagement.render(tpl, lang, v.get("patientName").asString(), v.get("facilityName").asString(), Channel.fromDb(v.get("channel").asString()), LocalDate.parse(v.get("date").asString()));
            JsonNode o = v.get("out");
            if (!r.message().equals(o.get("message").asString()) || !r.type().db().equals(o.get("type").asString())) {
                if (mismatches.size() < 8) mismatches.add(v.get("language") + "/" + t.get("code") + " expected " + o + " got " + r);
            }
            if (Engagement.english(lang)) english++; else french++;
            if (tpl.category() == Category.RESULTS) results++;
        }
        assertThat(mismatches).as("mismatches against the TypeScript vectors").isEmpty();
        assertThat(n).isGreaterThan(900);
        assertThat(english).isGreaterThan(300);
        assertThat(french).isGreaterThan(400);
        assertThat(results).isGreaterThan(100);
    }

    @Test
    void namesWithDollarSequencesAreInsertedLiterally() {
        Template tpl = new Template("t", "TPL-X", Category.APPOINTMENTS, "n", "n", List.of(Channel.SMS), "s", "s", "Hi {{patientName}} @ {{facilityName}}", "Bonjour {{patientName}}", List.of(), true, true, "a", java.time.Instant.EPOCH, 1);
        Rendered r = Engagement.render(tpl, "en", "O$&Brien $1 $$", "Clinic $'", Channel.SMS, LocalDate.of(2026, 1, 2));
        assertThat(r.message()).isEqualTo("[SMS] · EN · TPL-X: Hi O$&Brien $1 $$ @ Clinic $'");
    }
}
