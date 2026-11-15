package com.opeshealth.outpatient_clinical;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.outpatient_clinical.domain.Encounter;
import com.opeshealth.outpatient_clinical.domain.FhirBundle;
import com.opeshealth.outpatient_clinical.domain.VitalSigns;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * D592 golden-vector parity: src/test/resources/fhir/golden.json is produced by running the REAL TypeScript generateFhirBundle on synthetic fixtures with a
 * frozen clock (npx tsx scripts/generate-fhir-golden.ts). The Java port must produce exactly the same JSON for every case.
 */
class FhirBundleParityTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static String text(JsonNode n, String f) { return n.hasNonNull(f) ? n.get(f).asString() : null; }

    private static Double num(JsonNode n, String f) { return n.hasNonNull(f) ? n.get(f).asDouble() : null; }

    @Test
    void javaBundleEqualsTheTypeScriptOutputForEveryGoldenCase() throws Exception {
        JsonNode g = JSON.readTree(Files.readString(Path.of("src/test/resources/fhir/golden.json")));
        Instant now = Instant.parse(g.get("frozenNow").asString());
        Map<String, FhirBundle.Demographics> pats = new HashMap<>();
        for (JsonNode p : g.get("patients")) {
            pats.put(p.get("id").asString(), new FhirBundle.Demographics(p.get("id").asString(), text(p, "clinicNumber"), text(p, "nationalHealthId"), text(p, "fullName"),
                    p.get("age").asInt(), text(p, "gender"), text(p, "phone"), text(p, "village"), text(p, "region"), text(p, "healthDistrict")));
        }
        Map<String, Encounter> encs = new HashMap<>();
        for (JsonNode e : g.get("encounters")) {
            JsonNode v = e.get("vitals");
            List<Encounter.PrescribedItem> rx = new ArrayList<>();
            for (JsonNode r : e.get("prescriptions")) {
                rx.add(new Encounter.PrescribedItem(text(r, "medicationId"), text(r, "medicationName"), text(r, "dosage"), text(r, "frequency"), r.get("durationDays").asInt(),
                        r.get("quantityDispensed").asInt(), text(r, "instructions")));
            }
            encs.put(e.get("id").asString(), new Encounter(e.get("id").asString(), "fac_g", text(e, "patientId"), text(e, "patientName"), text(e, "clinicNumber"), null, "u",
                    text(e, "clinicianName"), Encounter.ClinicianRole.fromDb(text(e, "clinicianRole")), LocalDate.parse(text(e, "date")), text(e, "chiefComplaint"),
                    text(e, "examinationNotes"), text(e, "primaryDiagnosis"), null,
                    new VitalSigns(num(v, "systolicBp"), num(v, "diastolicBp"), num(v, "heartRate"), num(v, "respiratoryRate"), num(v, "temperatureC"), num(v, "spO2Percent"),
                            num(v, "bloodGlucoseMgDl"), num(v, "weightKg")),
                    List.of(), rx, false, null, null, null, now));
        }
        int n = 0;
        for (JsonNode c : g.get("cases")) {
            Encounter enc = c.hasNonNull("encounterId") ? encs.get(c.get("encounterId").asString()) : null;
            FhirBundle.Demographics pat = pats.get(enc != null ? enc.patientId() : c.get("patientId").asString());
            JsonNode actual = JSON.readTree(JSON.writeValueAsString(FhirBundle.build(pat, enc, now)));
            assertThat(actual).as(c.get("name").asString()).isEqualTo(c.get("expected"));
            n++;
        }
        assertThat(n).isEqualTo(5);
    }
}
