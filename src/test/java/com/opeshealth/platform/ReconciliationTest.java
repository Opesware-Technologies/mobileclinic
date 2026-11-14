package com.opeshealth.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The shared reconciliation primitives, including a mutation check: any change to a record between source and target must break the checksum. */
class ReconciliationTest {
    @Test
    void checksumIsOrderIndependentAndSensitiveToEveryCharacter() {
        List<String> lines = List.of("A|1|x", "B|2|y", "C|3|z");
        String base = Reconciliation.checksum(lines);
        assertThat(Reconciliation.checksum(List.of("C|3|z", "A|1|x", "B|2|y"))).isEqualTo(base);
        // mutation check: tamper with each record in turn, drop one, add one, duplicate one
        for (int i = 0; i < lines.size(); i++) {
            List<String> mutated = new ArrayList<>(lines);
            mutated.set(i, lines.get(i).replace('|', '/'));
            assertThat(Reconciliation.checksum(mutated)).as("mutating record " + i).isNotEqualTo(base);
            List<String> dropped = new ArrayList<>(lines);
            dropped.remove(i);
            assertThat(Reconciliation.checksum(dropped)).isNotEqualTo(base);
        }
        assertThat(Reconciliation.checksum(List.of("A|1|x", "B|2|y", "C|3|z", "C|3|z"))).isNotEqualTo(base);
        assertThat(Reconciliation.checksum(List.of("A|1|x", "B|2|y", "C|3|z", "D"))).isNotEqualTo(base);
    }

    @Test
    void anEntityRunAccountsForEveryRecordAndFlagsATargetThatDiffersFromTheSource() {
        EntityRun ok = new EntityRun("things", 4);
        ok.imported("a", "a");
        ok.skip("b", "b");
        ok.reject("c", "bad c");
        ok.reject("d", null);                                              // a rejection always carries a reason
        var r = ok.finish();
        assertThat(r.source()).isEqualTo(r.imported() + r.skippedExisting() + r.rejected()).isEqualTo(4);
        assertThat(r.rejections()).extracting(Reconciliation.Rejection::reason).doesNotContain("", (String) null);
        assertThat(r.checksumMatch()).isTrue();
        assertThat(Reconciliation.reconciled(List.of(r))).isTrue();

        EntityRun drifted = new EntityRun("things", 1);
        drifted.imported("a|1", "a|2");                                    // what was written is not what was read
        assertThat(drifted.finish().checksumMatch()).isFalse();
        assertThat(Reconciliation.reconciled(List.of(drifted.finish()))).isFalse();

        EntityRun lost = new EntityRun("things", 3);                       // a record that vanished (neither imported, skipped nor rejected)
        lost.imported("a", "a");
        assertThat(Reconciliation.reconciled(List.of(lost.finish()))).isFalse();
    }

    @Test
    void reportedRejectionsAreCappedButCountedInFull() {
        EntityRun run = new EntityRun("things", 500);
        for (int i = 0; i < 500; i++) run.reject("r" + i, "no");
        var r = run.finish();
        assertThat(r.rejected()).isEqualTo(500);
        assertThat(r.rejections()).hasSize(Reconciliation.MAX_REPORTED_REJECTIONS);
    }

    @Test
    void validators() {
        Reconciliation.validId("p-1_A");
        for (String bad : new String[] {null, "", "has space", "x".repeat(121), "semi;colon"}) assertThatThrownBy(() -> Reconciliation.validId(bad)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Reconciliation.required(" ", "name")).hasMessage("name is required");
        assertThatThrownBy(() -> Reconciliation.len("abc", 2, "f")).hasMessageContaining("longer than 2");
        assertThatThrownBy(() -> Reconciliation.checkSizes(java.util.Collections.nCopies(Reconciliation.MAX_RECORDS + 1, "x"))).hasMessageContaining("at most");
    }
}
