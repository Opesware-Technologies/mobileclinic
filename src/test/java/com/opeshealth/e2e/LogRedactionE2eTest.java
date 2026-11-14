package com.opeshealth.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.read.ListAppender;
import com.opeshealth.orders_medication.application.DispenseConsumer;
import com.opeshealth.platform.domain.TenantContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;

/**
 * D276: log redaction. Runs the clinical flow, offline sync, a legacy import with bad records, failing validations and API-key use over HTTP with
 * distinctive SYNTHETIC markers, captures EVERY log event at every level (root logger set to TRACE for the test, all appenders), and asserts that no
 * patient name, phone, diagnosis, clinical note, API-key secret or bearer token appears in any formatted message, argument, MDC value or stack trace.
 */
class LogRedactionE2eTest extends E2eBase {
    @Autowired DispenseConsumer dispense;

    private static final String NAME = "Zyxwq Redactova";
    private static final String PHONE = "+237699887766";
    private static final String DIAGNOSIS = "Qwertymalaria Redactis";
    private static final String NOTE = "Plokijuh secret clinical note";
    private static final String BEARER = "eyJredaction.test.bearer-token-value";

    @Test
    void noPhiOrSecretReachesTheLogs() throws Exception {
        Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        Level before = root.getLevel();
        ListAppender<ILoggingEvent> captured = new ListAppender<>();
        captured.start();
        root.addAppender(captured);
        root.setLevel(Level.TRACE);
        String apiSecret;
        try {
            RequestPostProcessor admin = login(A, "admin"), clinician = login(A, "clinician");
            String pid = json(post("/api/v1/patient-access/patients", admin, "{\"facilityId\":\"fac_a\",\"fullName\":\"" + NAME + "\",\"age\":41,\"gender\":\"female\",\"phone\":\"" + PHONE
                    + "\",\"village\":\"Redactville\",\"preferredLanguage\":\"fr\"}", "redact-pt-1").andExpect(status().isCreated())).get("id").asString();
            // validation failures that echo nothing back into logs
            post("/api/v1/patient-access/patients", admin, "{\"facilityId\":\"fac_a\",\"fullName\":\"" + NAME + "\",\"age\":-4,\"gender\":\"nonsense\",\"phone\":\"" + PHONE + "\"}", "redact-pt-2");
            String lot = json(post("/api/v1/orders-medication/stock-lots", clinician, "{\"facilityId\":\"fac_a\",\"name\":\"Redact ACT\",\"genericName\":\"g\",\"category\":\"antimalarial\",\"form\":\"tablet\","
                    + "\"unit\":\"strips\",\"quantity\":40,\"minThreshold\":10,\"batchNumber\":\"B-RED\",\"expiryDate\":\"2031-01-01\"}", "redact-lot-1").andExpect(status().isCreated())).get("id").asString();
            String visit = json(post("/api/v1/outpatient-clinical/preconsults", clinician, "{\"patientId\":\"" + pid + "\",\"reasonForVisit\":\"" + NOTE + "\",\"symptoms\":[\"fever\"],"
                    + "\"durationValue\":2,\"durationUnit\":\"days\",\"tookPriorMedication\":false,\"painScore\":3,\"vitals\":{\"heartRate\":72,\"temperatureC\":38.5}}", "redact-tri-1")
                    .andExpect(status().isCreated())).at("/preconsult/id").asString();
            post("/api/v1/outpatient-clinical/encounters", clinician, "{\"patientId\":\"" + pid + "\",\"preconsultId\":\"" + visit + "\",\"clinicianName\":\"Dr. R\",\"clinicianRole\":\"doctor\","
                    + "\"chiefComplaint\":\"" + NOTE + "\",\"examinationNotes\":\"" + NOTE + "\",\"primaryDiagnosis\":\"" + DIAGNOSIS + "\",\"followUpRequired\":false,\"vitals\":{\"temperatureC\":38.2},"
                    + "\"prescriptions\":[{\"medicationId\":\"" + lot + "\",\"medicationName\":\"Redact ACT\",\"dosage\":\"4 tabs\",\"frequency\":\"BD\",\"durationDays\":3,\"quantityDispensed\":6,\"instructions\":\"" + NOTE + "\"}]}",
                    "redact-enc-1").andExpect(status().isCreated());
            dispense.drain(new TenantContext(A, Set.of("*"), "system:dispense", Set.of(DispenseConsumer.SYSTEM_ROLE), false), 100);
            String order = json(post("/api/v1/diagnostics/lab-orders", clinician, "{\"patientId\":\"" + pid + "\",\"testCategory\":\"hematology\",\"testName\":\"FBC\",\"specimenType\":\"blood\","
                    + "\"urgency\":\"urgent\",\"clinicalIndication\":\"" + DIAGNOSIS + "\"}", "redact-lab-1").andExpect(status().isCreated())).get("id").asString();
            post("/api/v1/diagnostics/lab-orders/" + order + "/results", clinician, "{\"results\":[{\"parameter\":\"Hb\",\"value\":\"5\",\"unit\":\"g/dL\",\"referenceRange\":\"12-16\",\"flag\":\"critical\"}],"
                    + "\"interpretation\":\"" + NOTE + "\"}", null);
            // offline sync with good and bad changes
            post("/api/v1/sync/push", clinician, "{\"changes\":[{\"opId\":\"redact-op-1\",\"entity\":\"patient\",\"recordId\":\"redact-dev-1\",\"facilityId\":\"fac_a\",\"baseVersion\":0,\"action\":\"UPSERT\","
                    + "\"payload\":{\"fullName\":\"" + NAME + "\",\"age\":41,\"gender\":\"female\",\"phone\":\"" + PHONE + "\",\"village\":\"V\"}},"
                    + "{\"opId\":\"redact-op-2\",\"entity\":\"encounter\",\"recordId\":\"redact-dev-2\",\"facilityId\":\"fac_a\",\"baseVersion\":0,\"action\":\"UPSERT\",\"payload\":{\"patientId\":\"ghost\",\"primaryDiagnosis\":\"" + DIAGNOSIS + "\"}}]}", null);
            // legacy import with a rejected record carrying PHI
            post("/api/v1/patient-access/migrations", admin, "{\"facilityId\":\"fac_a\",\"dryRun\":true,\"data\":{\"patients\":[{\"id\":\"bad id!\",\"fullName\":\"" + NAME + "\",\"phone\":\"" + PHONE + "\"}]}}", null);
            // API key issue + use, and a forged bearer token
            String client = json(post("/api/v1/platform/api-clients", admin, "{\"name\":\"Redact Partner\",\"facilityIds\":[\"fac_a\"]}", "redact-client-1").andExpect(status().isCreated())).get("id").asString();
            apiSecret = json(post("/api/v1/platform/api-clients/" + client + "/keys", admin, "{\"scopes\":[{\"product\":\"patient-health-id\",\"access\":\"read\"}],\"ttlDays\":30}", "redact-key-1")
                    .andExpect(status().isCreated())).get("apiKey").asString();
            mvc.perform(MockMvcRequestBuilders.get("/api/v1/patient-access/patients").header("Authorization", "ApiKey " + apiSecret));
            mvc.perform(MockMvcRequestBuilders.get("/api/v1/revenue-cycle/invoices").header("Authorization", "ApiKey " + apiSecret));
            mvc.perform(MockMvcRequestBuilders.get("/api/v1/patient-access/patients").header("Authorization", "ApiKey " + apiSecret + "x"));
            mvc.perform(MockMvcRequestBuilders.get("/api/v1/patient-access/patients").header("Authorization", "Bearer " + BEARER));
        } finally {
            root.setLevel(before);
            root.detachAppender(captured);
        }

        assertThat(captured.list).as("the flows produced log output to inspect").isNotEmpty();
        List<String> leaks = new ArrayList<>();
        for (ILoggingEvent e : captured.list) {
            StringBuilder text = new StringBuilder(String.valueOf(e.getFormattedMessage())).append(' ').append(e.getLoggerName());
            if (e.getArgumentArray() != null) for (Object a : e.getArgumentArray()) text.append(' ').append(a);
            e.getMDCPropertyMap().forEach((k, v) -> text.append(' ').append(k).append('=').append(v));
            for (IThrowableProxy t = e.getThrowableProxy(); t != null; t = t.getCause()) text.append(' ').append(t.getClassName()).append(' ').append(t.getMessage());
            String s = text.toString();
            for (String marker : List.of(NAME, "Zyxwq", PHONE, "699887766", DIAGNOSIS, "Qwertymalaria", NOTE, "Plokijuh", BEARER, apiSecret)) {
                if (s.contains(marker)) leaks.add(e.getLevel() + " " + e.getLoggerName() + ": contains [" + (marker.equals(apiSecret) ? "API key secret" : marker) + "]");
            }
        }
        assertThat(leaks).as("log events leaking PHI or secrets").isEmpty();
    }
}
