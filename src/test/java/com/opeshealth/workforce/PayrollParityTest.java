package com.opeshealth.workforce;

import static org.assertj.core.api.Assertions.assertThat;

import com.opeshealth.workforce.domain.CameroonPayroll;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** PARITY with the TypeScript payroll rule: every golden vector was produced by running the real calculateCameroonPayroll (src/db/__tests__/payrollGolden.test.ts). */
class PayrollParityTest {
    private static JsonNode golden;

    @BeforeAll
    static void load() throws Exception {
        try (InputStream in = PayrollParityTest.class.getResourceAsStream("/golden/payroll-vectors.json")) {
            assertThat(in).as("golden vectors on the classpath").isNotNull();
            golden = JsonMapper.builder().build().readTree(in);
        }
    }

    private static boolean same(double java, JsonNode ts) { return Double.compare(java == 0 ? 0.0 : java, ts.asDouble() == 0 ? 0.0 : ts.asDouble()) == 0; }

    @Test
    void everyPayrollResultMatchesTypeScriptExactly() {
        List<String> mismatches = new ArrayList<>();
        int n = 0, taxed = 0, capped = 0, floored = 0;
        for (JsonNode v : golden.get("vectors")) {
            n++;
            JsonNode in = v.get("in");
            JsonNode o = v.get("out");
            var r = CameroonPayroll.calculate(com.opeshealth.workforce.PayrollFixtures.ported(), in.get("baseSalaryXaf").asDouble(), in.get("onCallAllowanceXaf").asDouble(), in.get("clinicalRiskAllowanceXaf").asDouble(), in.get("transportHousingAllowanceXaf").asDouble());
            boolean ok = same(r.grossSalaryXaf(), o.get("grossSalaryXaf")) && same(r.cnpsPvidEmployeeXaf(), o.get("cnpsPvidEmployeeXaf")) && same(r.irppTaxXaf(), o.get("irppTaxXaf"))
                    && same(r.cacSurtaxXaf(), o.get("cacSurtaxXaf")) && same(r.creditFoncierEmployeeXaf(), o.get("creditFoncierEmployeeXaf")) && same(r.ravTaxXaf(), o.get("ravTaxXaf"))
                    && same(r.tdlTaxXaf(), o.get("tdlTaxXaf")) && same(r.totalEmployeeDeductionsXaf(), o.get("totalEmployeeDeductionsXaf"))
                    && same(r.cnpsFamilyAllowanceEmployerXaf(), o.get("cnpsFamilyAllowanceEmployerXaf")) && same(r.cnpsPvidEmployerXaf(), o.get("cnpsPvidEmployerXaf"))
                    && same(r.cnpsWorkInjuryEmployerXaf(), o.get("cnpsWorkInjuryEmployerXaf")) && same(r.totalEmployerCnpsXaf(), o.get("totalEmployerCnpsXaf")) && same(r.netPayableXaf(), o.get("netPayableXaf"));
            if (!ok && mismatches.size() < 10) mismatches.add(in + " expected " + o + " got " + r);
            if (r.irppTaxXaf() > 0) taxed++;
            if (r.grossSalaryXaf() > 750000) capped++;
            if (r.netPayableXaf() == 0) floored++;
        }
        assertThat(mismatches).as("mismatches against the TypeScript vectors").isEmpty();
        assertThat(n).isGreaterThan(4000);
        // the vectors really exercise the interesting regions (guards against a degenerate golden file)
        assertThat(taxed).isGreaterThan(1000);
        assertThat(capped).isGreaterThan(300);
        assertThat(floored).isGreaterThan(3);
    }

    @Test
    void aFewHandCheckedExamples() {
        var r = CameroonPayroll.calculate(com.opeshealth.workforce.PayrollFixtures.ported(), 200000, 0, 0, 0);
        assertThat(r.grossSalaryXaf()).isEqualTo(200000);
        assertThat(r.cnpsPvidEmployeeXaf()).isEqualTo(8400);            // 4.2% of 200,000
        assertThat(r.ravTaxXaf()).isEqualTo(1950);                      // gross >= 100,000 and < 300,000
        assertThat(r.tdlTaxXaf()).isEqualTo(750);
        assertThat(r.totalEmployerCnpsXaf()).isEqualTo(14000 + 8400 + 3500);
        var rich = CameroonPayroll.calculate(com.opeshealth.workforce.PayrollFixtures.ported(), 2000000, 0, 0, 0);
        assertThat(rich.cnpsPvidEmployeeXaf()).isEqualTo(31500);        // capped at the 750,000 ceiling
        assertThat(rich.cnpsWorkInjuryEmployerXaf()).isEqualTo(35000);  // uncapped 1.75%
    }
}
