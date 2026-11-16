package com.opeshealth.orders_medication.domain.safety;

import com.opeshealth.orders_medication.domain.safety.SafetyDataset.*;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Medication safety checks evaluated against an imported dataset (see {@link SafetyDataset}). Pure function; no pharmacology is built in. A check that has no dataset entry
 * for a drug is reported under {@code notChecked}: the absence of a finding is never a statement that a drug is safe. CLINICAL-RISK: clinician review required.
 */
public final class MedicationSafetyEngine {
    private MedicationSafetyEngine() {}

    public static final String REVIEW = "Clinician review required. Findings come from the clinic's imported dataset; no finding does not mean safe, and every finding needs a clinician's decision.";

    public record Line(Code drug, Double dailyDose, String unit) {}
    public record Request(List<Line> proposed, List<Line> current, List<Code> allergies, Double egfr, String ageGroup) {}
    public record Finding(String type, String severity, String message, List<String> codes, String reference) {}
    public record Result(List<Finding> findings, List<String> notChecked, String review) {
        public boolean hasFindings() { return !findings.isEmpty(); }
    }

    public static Result check(Parsed ds, Request rq) {
        var findings = new ArrayList<Finding>();
        var notChecked = new LinkedHashSet<String>();
        List<Line> proposed = rq.proposed() == null ? List.of() : rq.proposed();
        List<Line> current = rq.current() == null ? List.of() : rq.current();
        List<Code> allergies = rq.allergies() == null ? List.of() : rq.allergies();
        var all = new ArrayList<Line>(proposed); all.addAll(current);

        // 1. allergy: the proposed drug is, or is listed as cross-reactive with, a recorded allergen
        for (Line p : proposed) {
            for (Code al : allergies) {
                if (al.covers(p.drug())) findings.add(new Finding("allergy", "contraindicated", "Proposed drug " + p.drug() + " matches the recorded allergy " + al + ".", List.of(p.drug().toString(), al.toString()), null));
                for (AllergyGroup g : ds.allergyGroups()) {
                    if (!g.allergen().matches(al)) continue;
                    if (g.crossReactive().stream().anyMatch(c -> c.covers(p.drug())))
                        findings.add(new Finding("allergy_cross_reactivity", "major", "Proposed drug " + p.drug() + " is listed as cross-reactive with the recorded allergy " + al + (g.reaction() == null ? "." : " (" + g.reaction() + ")."), List.of(p.drug().toString(), al.toString()), null));
                }
            }
        }
        if (!allergies.isEmpty() && ds.allergyGroups().isEmpty()) notChecked.add("allergy cross-reactivity: the dataset has no allergy groups (direct matches were still compared)");
        if (allergies.isEmpty() && !proposed.isEmpty()) notChecked.add("allergy: no allergy was supplied (an empty list is not a recorded 'no known allergies')");

        // 2. interactions: every pair among proposed and current medications that includes at least one proposed drug
        for (int i = 0; i < proposed.size(); i++) {
            for (int j = 0; j < all.size(); j++) {
                Line x = proposed.get(i), y = all.get(j);
                if (x == y || (j < proposed.size() && j <= i)) continue;
                for (Interaction it : ds.interactions())
                    if ((it.a().covers(x.drug()) && it.b().covers(y.drug())) || (it.b().covers(x.drug()) && it.a().covers(y.drug())))
                        findings.add(new Finding("interaction", it.severity(), "Interaction between " + x.drug() + " and " + y.drug() + (it.mechanism() == null ? "" : ": " + it.mechanism()) + (it.management() == null ? "" : ". Management: " + it.management()),
                                List.of(x.drug().toString(), y.drug().toString()), it.evidenceRef()));
            }
        }

        // 3. duplicate therapy: same code twice, or two members of one dataset class
        for (int i = 0; i < proposed.size(); i++) {
            for (int j = 0; j < all.size(); j++) {
                Line x = proposed.get(i), y = all.get(j);
                if (x == y || (j < proposed.size() && j <= i)) continue;
                if (x.drug().equals(y.drug())) { findings.add(new Finding("duplicate_therapy", "major", "The same drug " + x.drug() + " appears more than once.", List.of(x.drug().toString()), null)); continue; }
                for (TherapeuticClass c : ds.classes())
                    if (c.members().stream().anyMatch(m -> m.covers(x.drug())) && c.members().stream().anyMatch(m -> m.covers(y.drug())))
                        findings.add(new Finding("duplicate_therapy", "major", "Drugs " + x.drug() + " and " + y.drug() + " are in the same therapeutic class (" + (c.name() == null ? c.id() : c.name()) + ").", List.of(x.drug().toString(), y.drug().toString()), c.id()));
            }
        }
        if (!proposed.isEmpty() && ds.classes().isEmpty()) notChecked.add("duplicate therapy by class: the dataset has no therapeutic classes (identical codes were still compared)");

        // 4. maximum daily dose: total of the same drug across proposed and current lines, same unit
        for (Line p : proposed) {
            var rules = ds.maxDailyDoses().stream().filter(r -> r.drug().covers(p.drug()) && (r.population().equals("any") || r.population().equals(rq.ageGroup()))).toList();
            if (rules.isEmpty()) { notChecked.add("max daily dose: no dataset rule for " + p.drug() + (rq.ageGroup() == null ? " (age group not supplied; population-specific rules were skipped)" : "")); continue; }
            for (MaxDailyDose r : rules) {
                if (p.dailyDose() == null || p.unit() == null) { notChecked.add("max daily dose: dose and unit are required for " + p.drug()); continue; }
                if (!p.unit().equals(r.unit())) { notChecked.add("max daily dose: unit " + p.unit() + " differs from the dataset unit " + r.unit() + " for " + p.drug() + " (no conversion is attempted)"); continue; }
                double total = 0;
                for (Line l : all) if (l.drug().equals(p.drug()) && r.unit().equals(l.unit()) && l.dailyDose() != null) total += l.dailyDose();
                if (total > r.maxPerDay()) findings.add(new Finding("max_daily_dose", "major", "Total daily dose of " + p.drug() + " is " + total + " " + r.unit() + ", above the dataset maximum of " + r.maxPerDay() + " " + r.unit() + ".", List.of(p.drug().toString()), null));
            }
        }

        // 5. renal dose adjustment hook
        for (Line p : proposed) {
            var rules = ds.renalRules().stream().filter(r -> r.drug().covers(p.drug())).toList();
            if (rules.isEmpty()) continue;
            if (rq.egfr() == null) { notChecked.add("renal adjustment: eGFR not supplied for " + p.drug() + " (the dataset has a renal rule)"); continue; }
            for (RenalRule r : rules)
                if (rq.egfr() < r.egfrBelow())
                    findings.add(new Finding("renal_adjustment", r.action().equals("avoid") ? "major" : "moderate", "eGFR " + rq.egfr() + " is below " + r.egfrBelow() + " for " + p.drug() + ": " + r.action() + (r.note() == null ? "" : ". " + r.note()), List.of(p.drug().toString()), null));
        }
        return new Result(List.copyOf(findings), List.copyOf(notChecked), REVIEW);
    }
}
