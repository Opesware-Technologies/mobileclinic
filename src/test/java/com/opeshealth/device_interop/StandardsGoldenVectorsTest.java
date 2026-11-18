package com.opeshealth.device_interop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.device_interop.application.DeviceInteropRepository.ImagingRef;
import com.opeshealth.device_interop.application.DeviceInteropRepository.StoredObservation;
import com.opeshealth.device_interop.application.Fhir;
import com.opeshealth.device_interop.domain.AstmE1394Parser;
import com.opeshealth.device_interop.domain.DicomWeb;
import com.opeshealth.device_interop.domain.Hl7v2OruParser;
import com.opeshealth.device_interop.domain.InterfaceParseException;
import com.opeshealth.device_interop.domain.ParsedLabMessage;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Golden vectors for the standards in docs/CERTIFICATION_REGISTER.md. The messages follow the example structures printed in HL7 v2.5.1 chapter 7 (ORU^R01),
 * ASTM E1394-97 / CLSI LIS02-A2 (H P O R L records, E1381 framing), DICOM PS3.18 (QIDO-RS/WADO-RS URL forms) and the FHIR R4 vital-signs profile examples
 * (heart rate 8867-4, blood pressure panel 85354-9, SpO2 59408-5, body temperature 8310-5, respiratory rate 9279-1, weight 29463-7). Synthetic data only.
 */
class StandardsGoldenVectorsTest {
    static final JsonMapper JSON = JsonMapper.builder().build();

    static final String HL7 = String.join("\r",
            "MSH|^~\\&|LABANALYSER|MAINLAB|OPES|FAC1|20260115093000||ORU^R01^ORU_R01|MSG00001|P|2.5.1",
            "PID|1||MC-0001^^^FAC1^MR||DOE^JANE||19800101|F",
            "OBR|1|ORD-1|ACC-2026-081|58410-2^CBC panel^LN|||20260115090000",
            "OBX|1|NM|718-7^Hemoglobin^LN||13.2|g/dL|12.0-16.0|N|||F|||20260115092500",
            "OBX|2|NM|6690-2^Leukocytes^LN||15.1|10*3/uL|4.0-11.0|HH|||F|||20260115092500",
            "OBX|3|SN|2345-7^Glucose^LN||^95|mg/dL|70_105|N|||F",
            "OBX|4|ST|600-7^Culture note^LN||growth \\F\\ none \\S\\ x|||||F", "");

    @Test
    void hl7OruR01() {
        ParsedLabMessage m = Hl7v2OruParser.parse(HL7);
        assertThat(m.standard()).isEqualTo("hl7v2");
        assertThat(m.version()).isEqualTo("2.5.1");
        assertThat(m.controlId()).isEqualTo("MSG00001");
        assertThat(m.orders()).hasSize(1);
        var o = m.orders().get(0);
        assertThat(o.accession()).isEqualTo("ACC-2026-081");
        assertThat(o.accessionSource()).isEqualTo("OBR-3");
        assertThat(o.patientIds()).containsExactly("MC-0001");
        assertThat(o.results()).hasSize(4);
        var hb = o.results().get(0);
        assertThat(hb.code()).isEqualTo("718-7");
        assertThat(hb.codingSystem()).isEqualTo("LN");
        assertThat(hb.name()).isEqualTo("Hemoglobin");
        assertThat(hb.value()).isEqualTo("13.2");
        assertThat(hb.unit()).isEqualTo("g/dL");
        assertThat(hb.referenceRange()).isEqualTo("12.0-16.0");
        assertThat(hb.abnormalFlag()).isEqualTo("N");
        assertThat(hb.isFinal()).isTrue();
        assertThat(hb.observedAt()).isEqualTo(Instant.parse("2026-01-15T09:25:00Z"));
        assertThat(o.results().get(1).abnormalFlag()).isEqualTo("HH");
        assertThat(o.results().get(2).value()).isEqualTo("95");           // SN ^95
        assertThat(o.results().get(3).value()).isEqualTo("growth | none ^ x");   // \F\ and \S\ escapes
    }

    @Test
    void hl7Spm30WinsOverObr3AndNonFinalIsNotFinal() {
        String msg = String.join("\r", "MSH|^~\\&|A|B|C|D|20260115||ORU^R01|1|P|2.5", "OBR|1||FILLER9", "SPM|1|||||||||||||||||||||||||||||ACC-77", "OBX|1|NM|1^x||1|u|||||P", "");
        var o = Hl7v2OruParser.parse(msg).orders().get(0);
        assertThat(o.accession()).isEqualTo("ACC-77");
        assertThat(o.accessionSource()).isEqualTo("SPM-30");
        assertThat(o.results().get(0).isFinal()).isFalse();
    }

    @Test
    void hl7Rejections() {
        assertThatThrownBy(() -> Hl7v2OruParser.parse("PID|1")).isInstanceOf(InterfaceParseException.class);
        assertThatThrownBy(() -> Hl7v2OruParser.parse("MSH|^~\\&|A|B|C|D|2026||ADT^A01|1|P|2.5.1\rOBR|1\rOBX|1|NM|1^x||1")).hasMessageContaining("ORU^R01");
        assertThatThrownBy(() -> Hl7v2OruParser.parse("MSH|^~\\&|A|B|C|D|2026||ORU^R01|1|P|2.3\rOBR|1\rOBX|1|NM|1^x||1")).hasMessageContaining("version");
        assertThatThrownBy(() -> Hl7v2OruParser.parse("MSH|^~\\&|A|B|C|D|2026||ORU^R01|1|P|2.5.1\rOBX|1|NM|1^x||1")).hasMessageContaining("OBR");
        assertThatThrownBy(() -> Hl7v2OruParser.parse("MSH|^~\\&|A|B|C|D|2026||ORU^R01|1|P|2.5.1\rOBR|1")).hasMessageContaining("OBX");
    }

    static final String ASTM = String.join("\r",
            "H|\\^&|||ANALYSER^1.0|||||LIS||P|LIS2-A2|20260115093000",
            "P|1||MC-0001||DOE^JANE||19800101|F",
            "O|1|ACC-2026-082||^^^GLU|R|20260115090000",
            "R|1|^^^GLU|95|mg/dL|70-110|N||F||TECH1|20260115092000|20260115092500|ANA1",
            "R|2|^^^K|6.8|mmol/L|3.5-5.1|HH||P||TECH1|20260115092000|20260115092500|ANA1",
            "C|1|I|comment",
            "L|1|N", "");

    @Test
    void astmE1394() {
        ParsedLabMessage m = AstmE1394Parser.parse(ASTM);
        assertThat(m.standard()).isEqualTo("astm");
        assertThat(m.version()).isEqualTo("LIS2-A2");
        assertThat(m.sender()).isEqualTo("ANALYSER");
        var o = m.orders().get(0);
        assertThat(o.accession()).isEqualTo("ACC-2026-082");
        assertThat(o.accessionSource()).isEqualTo("O.3");
        assertThat(o.patientIds()).containsExactly("MC-0001");
        assertThat(o.results()).hasSize(2);
        var g = o.results().get(0);
        assertThat(g.code()).isEqualTo("GLU");
        assertThat(g.value()).isEqualTo("95");
        assertThat(g.unit()).isEqualTo("mg/dL");
        assertThat(g.referenceRange()).isEqualTo("70-110");
        assertThat(g.abnormalFlag()).isEqualTo("N");
        assertThat(g.isFinal()).isTrue();
        assertThat(g.observedAt()).isEqualTo(Instant.parse("2026-01-15T09:25:00Z"));
        assertThat(o.results().get(1).isFinal()).isFalse();
    }

    static String frame(int fn, String text, char end) {
        String body = fn + text + end;
        int sum = 0;
        for (char c : body.toCharArray()) sum += c;
        return "\u0002" + body + String.format("%02X", sum & 0xFF) + "\r\n";
    }

    @Test
    void astmE1381FramesChecksumVerified() {
        String text = ASTM;
        String framed = frame(1, text, '\u0003');
        assertThat(AstmE1394Parser.parse(framed).orders().get(0).results()).hasSize(2);
        String bad = framed.replace(framed.substring(framed.length() - 4, framed.length() - 2), "00");
        assertThatThrownBy(() -> AstmE1394Parser.parse(bad)).hasMessageContaining("checksum");
    }

    @Test
    void astmRejections() {
        assertThatThrownBy(() -> AstmE1394Parser.parse("O|1|X")).hasMessageContaining("header");
        assertThatThrownBy(() -> AstmE1394Parser.parse("H|\\^&|||A\rO|1|X\rR|1|^^^G|1\r")).hasMessageContaining("terminator");
        assertThatThrownBy(() -> AstmE1394Parser.parse("H|\\^&|||A\rP|1\rL|1|N")).hasMessageContaining("R record");
    }

    @Test
    void dicomUidAndDicomWebUrls() {
        assertThat(DicomWeb.isUid("1.2.840.113619.2.55.3.604688119.971.1272")).isTrue();
        assertThat(DicomWeb.isUid("1.2.840.10008.1.2")).isTrue();
        assertThat(DicomWeb.isUid("1.02.3")).isFalse();                 // leading zero
        assertThat(DicomWeb.isUid("1")).isFalse();
        assertThat(DicomWeb.isUid("1.2." + "3".repeat(70))).isFalse();   // > 64
        assertThat(DicomWeb.isUid("1.2.a")).isFalse();
        assertThat(DicomWeb.isModality("CT")).isTrue();
        assertThat(DicomWeb.isModality("ct")).isFalse();
        String base = DicomWeb.normaliseBase("https://pacs.example.org/dicom-web/");
        String uid = "1.2.840.113619.2.55.3.604688119.971.1272";
        assertThat(DicomWeb.qidoStudy(base, uid)).isEqualTo("https://pacs.example.org/dicom-web/studies?StudyInstanceUID=" + uid);
        assertThat(DicomWeb.wadoStudy(base, uid)).isEqualTo("https://pacs.example.org/dicom-web/studies/" + uid);
        assertThat(DicomWeb.wadoMetadata(base, uid)).isEqualTo("https://pacs.example.org/dicom-web/studies/" + uid + "/metadata");
        assertThat(DicomWeb.qidoSeries(base, uid)).isEqualTo("https://pacs.example.org/dicom-web/studies/" + uid + "/series");
        assertThatThrownBy(() -> DicomWeb.normaliseBase("http://pacs.example.org")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DicomWeb.normaliseBase("https://user:pw@pacs.example.org")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fhirImagingStudy() {
        var r = new ImagingRef("is1", "fac", "p1", null, "1.2.840.113619.2.55.3.604688119.971.1272", "ACC9", "CT,SR", Instant.parse("2026-01-15T09:00:00Z"), "Chest CT", 2, 300, "https://pacs.example.org/dicom-web",
                "available", "u", Instant.now(), "u", Instant.now(), 1);
        JsonNode s = Fhir.imagingStudy(r);
        assertThat(s.get("resourceType").asString()).isEqualTo("ImagingStudy");
        assertThat(s.get("identifier").get(0).get("system").asString()).isEqualTo("urn:dicom:uid");
        assertThat(s.get("identifier").get(0).get("value").asString()).isEqualTo("urn:oid:1.2.840.113619.2.55.3.604688119.971.1272");
        assertThat(s.get("identifier").get(1).get("type").get("coding").get(0).get("code").asString()).isEqualTo("ACSN");
        assertThat(s.get("status").asString()).isEqualTo("available");
        assertThat(s.get("modality").get(1).get("code").asString()).isEqualTo("SR");
        assertThat(s.get("modality").get(0).get("system").asString()).isEqualTo("http://dicom.nema.org/resources/ontology/DCM");
        assertThat(s.get("subject").get("reference").asString()).isEqualTo("Patient/p1");
        assertThat(s.get("numberOfInstances").asInt()).isEqualTo(300);
        assertThat(s.get("contained").get(0).get("connectionType").get("code").asString()).isEqualTo("dicom-wado-rs");
        assertThat(s.get("contained").get(0).get("address").asString()).isEqualTo("https://pacs.example.org/dicom-web");
        assertThat(s.get("endpoint").get(0).get("reference").asString()).isEqualTo("#dicomweb");
    }

    public static String obs(String loinc, String display, String unit, String value) {
        return "{\"resourceType\":\"Observation\",\"identifier\":[{\"system\":\"urn:dev:1\",\"value\":\"o-" + loinc + "\"}],\"status\":\"final\","
                + "\"category\":[{\"coding\":[{\"system\":\"http://terminology.hl7.org/CodeSystem/observation-category\",\"code\":\"vital-signs\"}]}],"
                + "\"code\":{\"coding\":[{\"system\":\"http://loinc.org\",\"code\":\"" + loinc + "\",\"display\":\"" + display + "\"}]},\"subject\":{\"reference\":\"Patient/p1\"},"
                + "\"effectiveDateTime\":\"2026-01-15T09:30:00+01:00\",\"device\":{\"reference\":\"Device/d1\"},"
                + "\"valueQuantity\":{\"value\":" + value + ",\"unit\":\"" + unit + "\",\"system\":\"http://unitsofmeasure.org\",\"code\":\"" + unit + "\"}}";
    }

    @Test
    void fhirVitalSignsAllSixCodes() {
        String[][] v = {{"8867-4", "Heart rate", "/min", "72"}, {"9279-1", "Respiratory rate", "/min", "16"}, {"8310-5", "Body temperature", "Cel", "36.8"},
                {"59408-5", "SpO2", "%", "97"}, {"29463-7", "Body weight", "kg", "70.5"}};
        for (String[] x : v) {
            var o = Fhir.readObservation(JSON.readTree(obs(x[0], x[1], x[2], x[3])));
            assertThat(o.loinc()).isEqualTo(x[0]);
            assertThat(o.value()).isEqualByComparingTo(new BigDecimal(x[3]));
            assertThat(o.patientId()).isEqualTo("p1");
            assertThat(o.deviceId()).isEqualTo("d1");
            assertThat(o.effectiveAt()).isEqualTo(Instant.parse("2026-01-15T08:30:00Z"));
            assertThat(o.sourceSystem()).isEqualTo("urn:dev:1");
        }
    }

    @Test
    void fhirBloodPressurePanelRoundTrip() {
        String bp = "{\"resourceType\":\"Observation\",\"id\":\"bp1\",\"status\":\"final\",\"category\":[{\"coding\":[{\"system\":\"http://terminology.hl7.org/CodeSystem/observation-category\",\"code\":\"vital-signs\"}]}],"
                + "\"code\":{\"coding\":[{\"system\":\"http://loinc.org\",\"code\":\"85354-9\"}]},\"subject\":{\"reference\":\"Patient/p1\"},\"effectiveDateTime\":\"2026-01-15T09:30:00Z\",\"device\":{\"reference\":\"Device/d1\"},"
                + "\"component\":[{\"code\":{\"coding\":[{\"system\":\"http://loinc.org\",\"code\":\"8480-6\"}]},\"valueQuantity\":{\"value\":120,\"unit\":\"mmHg\",\"system\":\"http://unitsofmeasure.org\",\"code\":\"mm[Hg]\"}},"
                + "{\"code\":{\"coding\":[{\"system\":\"http://loinc.org\",\"code\":\"8462-4\"}]},\"valueQuantity\":{\"value\":80,\"unit\":\"mmHg\",\"system\":\"http://unitsofmeasure.org\",\"code\":\"mm[Hg]\"}}]}";
        var o = Fhir.readObservation(JSON.readTree(bp));
        assertThat(o.value()).isEqualByComparingTo("120");
        assertThat(o.value2()).isEqualByComparingTo("80");
        assertThat(o.sourceValue()).isEqualTo("bp1");
        var out = Fhir.writeObservation(new StoredObservation("x", "p1", "d1", "", "bp1", "final", "85354-9", o.value(), o.value2(), "mm[Hg]", o.effectiveAt(), Instant.now()));
        assertThat(out.get("component").get(0).get("code").get("coding").get(0).get("code").asString()).isEqualTo("8480-6");
        assertThat(out.get("component").get(1).get("valueQuantity").get("value").asInt()).isEqualTo(80);
        assertThat(out.get("meta").get("profile").get(0).asString()).isEqualTo("http://hl7.org/fhir/StructureDefinition/vitalsigns");
    }

    @Test
    void fhirRejections() {
        assertThatThrownBy(() -> Fhir.readObservation(JSON.readTree(obs("8867-4", "x", "kg", "72")))).hasMessageContaining("valueQuantity.code");
        assertThatThrownBy(() -> Fhir.readObservation(JSON.readTree(obs("1234-5", "x", "/min", "72")))).hasMessageContaining("not an accepted vital sign");
        assertThatThrownBy(() -> Fhir.readObservation(JSON.readTree(obs("8867-4", "x", "/min", "-1")))).hasMessageContaining("range");
        assertThatThrownBy(() -> Fhir.readObservation(JSON.readTree(obs("8867-4", "x", "/min", "72").replace("vital-signs", "laboratory")))).hasMessageContaining("vital-signs");
        assertThatThrownBy(() -> Fhir.readObservation(JSON.readTree(obs("8867-4", "x", "/min", "72").replace("+01:00", "")))).hasMessageContaining("time zone");
        assertThatThrownBy(() -> Fhir.readObservation(JSON.readTree(obs("8867-4", "x", "/min", "72").replace("Patient/p1", "Group/p1")))).hasMessageContaining("Patient/");
    }
}
