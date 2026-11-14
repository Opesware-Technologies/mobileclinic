package com.opeshealth.governance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.governance.domain.Forms;
import com.opeshealth.governance.domain.Forms.*;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Pure rules of the form builder: validation against the locked version and the SHA-256 seal. */
class FormsDomainTest {
    private static Field f(String key, FieldType type, boolean required, List<String> options, String condKey, String condVal) {
        return new Field("id-" + key, key, key + " en", key + " fr", type, required, options, null, condKey, condVal);
    }

    private static Version v() {
        return new Version(1, "v1.0", "sec", 5, "T en", "T fr", List.of(
                f("name", FieldType.TEXT, true, null, null, null),
                f("age", FieldType.NUMBER, false, null, null, null),
                f("consent", FieldType.CHECKBOX, false, null, null, null),
                f("visit_date", FieldType.DATE, false, null, null, null),
                f("asa", FieldType.SELECT, false, List.of("ASA I", "ASA II"), null, null),
                f("pregnant", FieldType.SELECT, false, List.of("yes", "no"), null, null),
                f("edd", FieldType.DATE, true, null, "pregnant", "yes")), "note", "u", Instant.EPOCH);
    }

    private static Map<String, Object> vals(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    @Test
    void validValuesPassAndConditionalRequirementsOnlyApplyWhenTheConditionHolds() {
        Forms.validate(v(), vals("name", "Ada", "age", 41, "consent", true, "visit_date", "2026-11-14", "asa", "ASA II"));
        Forms.validate(v(), vals("name", "Ada", "pregnant", "no"));                            // edd not required
        assertThatThrownBy(() -> Forms.validate(v(), vals("name", "Ada", "pregnant", "yes"))).isInstanceOf(FormValidationException.class).hasMessageContaining("edd is required");
        Forms.validate(v(), vals("name", "Ada", "pregnant", "yes", "edd", "2027-01-01"));
    }

    @Test
    void invalidValuesAreRejectedWithEveryProblemListed() {
        assertThatThrownBy(() -> Forms.validate(v(), vals())).hasMessageContaining("name is required");
        assertThatThrownBy(() -> Forms.validate(v(), vals("name", "A", "unknown", 1))).hasMessageContaining("unknown field");
        assertThatThrownBy(() -> Forms.validate(v(), vals("name", "A", "age", "forty"))).hasMessageContaining("age must be a number");
        assertThatThrownBy(() -> Forms.validate(v(), vals("name", "A", "consent", "yes"))).hasMessageContaining("consent must be true or false");
        assertThatThrownBy(() -> Forms.validate(v(), vals("name", "A", "visit_date", "14/11/2026"))).hasMessageContaining("visit_date must be a date");
        assertThatThrownBy(() -> Forms.validate(v(), vals("name", "A", "asa", "ASA IX"))).hasMessageContaining("asa must be one of the options");
        assertThatThrownBy(() -> Forms.validate(v(), vals("name", " ", "age", "x", "consent", "y"))).hasMessageContaining("name is required").hasMessageContaining("age must be a number").hasMessageContaining("consent must be true or false");
    }

    @Test
    void versionStructureIsValidated() {
        assertThatThrownBy(() -> new Version(1, "v1.0", "s", 1, "t", "t", List.of(), "", "u", Instant.EPOCH)).isInstanceOf(FormValidationException.class);
        assertThatThrownBy(() -> new Version(1, "v1.0", "s", 1, "t", "t", List.of(f("a", FieldType.TEXT, false, null, null, null), f("a", FieldType.TEXT, false, null, null, null)), "", "u", Instant.EPOCH)).hasMessageContaining("unique");
        assertThatThrownBy(() -> new Version(1, "v1.0", "s", 1, "t", "t", List.of(f("a", FieldType.TEXT, false, null, "ghost", "x")), "", "u", Instant.EPOCH)).hasMessageContaining("unknown conditional");
        assertThatThrownBy(() -> new Field("i", "k", "en", "fr", FieldType.SELECT, false, List.of(), null, null, null)).hasMessageContaining("options");
        assertThatThrownBy(() -> new Field("i", "k", "", "fr", FieldType.TEXT, false, null, null, null, null)).hasMessageContaining("labels");
    }

    @Test
    void theSealIsARealSha256ThatIsDeterministicOrderIndependentAndSensitiveToEveryInput() {
        Instant at = Instant.parse("2026-11-14T10:00:00Z");
        String a = Forms.seal("FRM-1", 2, "p1", "u1", at, vals("a", 1, "b", "x", "c", List.of(1, 2)));
        assertThat(a).matches("SHA256-[0-9A-F]{64}");
        assertThat(Forms.seal("FRM-1", 2, "p1", "u1", at, vals("c", List.of(1, 2), "b", "x", "a", 1))).isEqualTo(a);   // key order does not matter
        assertThat(Forms.seal("FRM-2", 2, "p1", "u1", at, vals("a", 1, "b", "x", "c", List.of(1, 2)))).isNotEqualTo(a);
        assertThat(Forms.seal("FRM-1", 3, "p1", "u1", at, vals("a", 1, "b", "x", "c", List.of(1, 2)))).isNotEqualTo(a);
        assertThat(Forms.seal("FRM-1", 2, "p2", "u1", at, vals("a", 1, "b", "x", "c", List.of(1, 2)))).isNotEqualTo(a);
        assertThat(Forms.seal("FRM-1", 2, "p1", "u2", at, vals("a", 1, "b", "x", "c", List.of(1, 2)))).isNotEqualTo(a);
        assertThat(Forms.seal("FRM-1", 2, "p1", "u1", at.plusSeconds(1), vals("a", 1, "b", "x", "c", List.of(1, 2)))).isNotEqualTo(a);
        assertThat(Forms.seal("FRM-1", 2, "p1", "u1", at, vals("a", 2, "b", "x", "c", List.of(1, 2)))).isNotEqualTo(a);   // one value changed
        assertThat(Forms.seal("FRM-1", 2, "p1", "u1", at, vals("a", 1, "b", "x\"", "c", List.of(1, 2)))).isNotEqualTo(a);
    }
}
