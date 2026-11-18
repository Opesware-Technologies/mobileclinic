package com.opeshealth.orders_medication.domain;

import static com.opeshealth.orders_medication.domain.JsNumber.str;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Weight-based dosing suggestions (checklist 9/10/16; BR-008). EXACT port of {@code suggestRegimen} in src/lib/dosing.ts (extracted verbatim from
 * PrescriptionHelper.tsx), verified against 4,290 golden vectors generated from the TypeScript code in English and French (DosingParityTest).
 * CLINICAL-RISK: not clinically validated; every regimen, weight band, quantity and wording is exactly what the app has always shown.
 * Runs only behind the per-tenant gate {@code dosing_suggestions}.
 *
 * <p>W1 changes (D1009, D1011): the regimen is chosen by the clinic's mapping of a DRUG IDENTIFIER (never by a substring of the name or by category, which put
 * "Torsemide" on the ORS regimen), and the weight is always the measured weight (the age/sex weight estimate was removed). Quirks kept on purpose
 * (docs/CLINICAL_REVIEW_TODO.md): there is no allergy, interaction, renal or maximum-dose check; fixed
 * quantities are not derived from the dose; two regimens are contraindicated under 18 years (metformin, amlodipine).
 */
public final class DosingSuggestions {
    private DosingSuggestions() {}

    /** The two translated strings the rules read (translations.ts: freqTDS, contraindicatedChild). */
    public record Texts(String freqTDS, String contraindicatedChild) {}

    public record Suggestion(boolean suitable, String dosage, String frequency, int durationDays, int quantityDispensed, String instructions, String formulaReason, String warningNote,
                             boolean pediatricRegimen) {}

    /** The regimen family a drug identifier is mapped to by the clinic (orders_medication.drug_regimen_map). Selecting by name or category is NOT done (W1, D1011). */
    public enum Regimen { ARTEMETHER_LUMEFANTRINE, PARACETAMOL, AMOXICILLIN, ORS, METFORMIN, AMLODIPINE, SALBUTAMOL, GENERIC }

    /**
     * Fields a regimen block may set; a null field leaves the earlier value. Text placeholders: {@code {freqTDS}} and {@code {contraindicatedChild}} (the translated strings the
     * caller supplies), {@code {doseMg}} (weight x mg/kg / divisor, rounded), {@code {weight}}, {@code {form}}, {@code {unit}}.
     */
    public record Block(Boolean suitable, String dosage, String frequency, Integer durationDays, Integer quantityDispensed, String instructions, String formulaReason, String warningNote, Boolean pediatricRegimen) {
        static Block of(String dosage, String frequency, Integer durationDays, Integer quantity, String instructions, String reason) { return new Block(null, dosage, frequency, durationDays, quantity, instructions, reason, null, null); }
        Block notPediatric() { return new Block(suitable, dosage, frequency, durationDays, quantityDispensed, instructions, formulaReason, warningNote, false); }
    }

    /** A weight band: applies when the measured weight is below {@code belowKg}; {@code belowKg == null} is the catch-all last band. */
    public record Band(Double belowKg, Block block) {}

    /**
     * One regimen as data. Applied in this order: {@code base}; then EITHER the first matching {@code weightBands} (when present, any age), OR, for age below
     * {@code contraindicatedBelowAge}, the {@code contraindicated} block and otherwise {@code adult}, OR the {@code pediatric} block plus the first matching
     * {@code pediatricWeightBands} for a paediatric patient and {@code adult} for an adult. {@code doseMgPerKg}/{@code doseDivisor} feed {@code {doseMg}}.
     */
    public record RegimenSpec(Block base, List<Band> weightBands, Integer contraindicatedBelowAge, Block contraindicated, Block pediatric, List<Band> pediatricWeightBands, Block adult,
                              Double doseMgPerKg, Double doseDivisor) {}

    /** Everything configurable (BR-008, BR-009): who counts as a paediatric patient, the starting values and every regimen. Allergy/interaction/renal checks do not exist and are not parameters. */
    public record Params(int paediatricAgeBelowYears, double paediatricWeightBelowKg, Block defaults, Map<Regimen, RegimenSpec> regimens) {
        /** The legacy-ported default (version 0, "legacy-ported, owner-provisional"). */
        public static Params legacy() { return LEGACY; }
    }

    private static Block b(String dosage, String freq, Integer days, Integer qty, String instr, String reason) { return Block.of(dosage, freq, days, qty, instr, reason); }

    private static final String TDS = "3 times a day (TDS)", BD = "2 times a day (BD)";

    private static final Params LEGACY = new Params(12, 40,
            new Block(true, "500mg", "{freqTDS}", 5, 10, "Take after meals with water.", "Standard clinical dose", null, null),
            legacyRegimens());

    private static Map<Regimen, RegimenSpec> legacyRegimens() {
        Map<Regimen, RegimenSpec> m = new EnumMap<>(Regimen.class);
        m.put(Regimen.ARTEMETHER_LUMEFANTRINE, new RegimenSpec(b(null, BD, 3, null, "Take with milk or fatty meal for optimal absorption. Finish full 3-day course.", null),
                List.of(new Band(15.0, b("1 tablet (20/120mg)", null, null, 6, null, "Pediatric Band (<15 kg): 1 tab per dose @ 0h, 8h, 24h, 36h, 48h, 60h (Total 6 tabs)")),
                        new Band(25.0, b("2 tablets (40/240mg)", null, null, 12, null, "Pediatric Band (15–24 kg): 2 tabs per dose @ 0h, 8h, 24h, 36h, 48h, 60h (Total 12 tabs)")),
                        new Band(35.0, b("3 tablets (60/360mg)", null, null, 18, null, "Adolescent Band (25–34 kg): 3 tabs per dose @ 0h, 8h, 24h, 36h, 48h, 60h (Total 18 tabs)")),
                        new Band(null, b("4 tablets (80/480mg)", null, null, 24, null, "Adult Band (≥35 kg): 4 tabs per dose @ 0h, 8h, 24h, 36h, 48h, 60h (Total 24 tabs)").notPediatric())),
                null, null, null, null, null, null, null));
        m.put(Regimen.PARACETAMOL, new RegimenSpec(b(null, null, 3, null, null, null), null, null, null,
                b(null, TDS, null, null, null, "Pediatric Dosing: 10–15 mg/kg per dose (~{doseMg}mg based on {weight} kg)"),
                List.of(new Band(20.0, b("250mg (1/2 tablet)", null, null, 10, "Dissolve 1/2 tablet in water or crush with food every 8 hours for fever/pain.", null)),
                        new Band(null, b("375mg - 500mg (1 tablet)", null, null, 12, "Take 1 tablet every 8 hours with water. Do not exceed 4 tablets in 24 hours.", null))),
                b("500mg - 1000mg (1-2 tabs)", TDS, 5, 15, "Take 1-2 tablets every 6-8 hours with water after meals as needed. Max 4000mg/day.", "Adult Standard: 500–1000mg TDS PRN for acute pain or pyrexia").notPediatric(), 13.5, 1.0));
        m.put(Regimen.AMOXICILLIN, new RegimenSpec(b(null, TDS, 5, null, null, null), null, null, null,
                b(null, null, null, null, null, "Pediatric: 35 mg/kg/day divided in 3 doses (~{doseMg}mg TDS for {weight} kg)"),
                List.of(new Band(25.0, b("250mg (1/2 tablet)", null, null, 10, "Take 1/2 tablet every 8 hours with clean water. Complete the entire 5-day course.", null)),
                        new Band(null, b("500mg (1 tablet)", null, null, 15, "Take 1 tablet every 8 hours with clean water. Do not stop early.", null))),
                b("500mg (1 tablet)", null, 7, 21, "Take 1 tablet every 8 hours with water. Finish all 21 tablets even if feeling recovered.", "Adult Standard: 500mg TDS for 7-day therapeutic respiratory/bacterial coverage").notPediatric(), 35.0, 3.0));
        m.put(Regimen.ORS, new RegimenSpec(b(null, "As needed for hydration", 3, null, null, null), null, null, null,
                b("1 sachet / 1 Litre solution", null, null, 3, "Dissolve 1 sachet in exactly 1L clean water. Sip 100-200 mL after each loose stool.", "WHO Pediatric ORS Protocol: 50–100 mL/kg over 4h + replace ongoing fluid losses"), null,
                b("1 sachet / 1 Litre solution", null, null, 6, "Dissolve 1 sachet per 1L drinking water. Drink 200-400 mL after each loose stool.", "Adult Rehydration: Maintain volume balance and replace sodium/potassium").notPediatric(), null, null));
        m.put(Regimen.METFORMIN, new RegimenSpec(null, null, 18,
                new Block(false, "Contraindicated", null, null, 0, "Specialist referral required for pediatric diabetes.", "Not approved for routine mobile field clinic pediatric use", "{contraindicatedChild}", null), null, null,
                b("500mg (1 tablet)", BD, 30, 60, "Take with or immediately after morning and evening meals to minimize GI upset.", "Adult T2DM Starter: 500mg BD with meals. Titrate based on fasting glucose").notPediatric(), null, null));
        m.put(Regimen.AMLODIPINE, new RegimenSpec(null, null, 18,
                new Block(false, "Contraindicated", null, null, 0, "Specialist referral required for pediatric hypertension.", "Not indicated for routine pediatric patients in mobile outreach", "{contraindicatedChild}", null), null, null,
                b("5mg (1 tablet)", "Once daily (OD)", 30, 30, "Take 1 tablet every morning with water. Monitor blood pressure at next stop.", "Adult Stage 1-2 HTN: Standard initial monotherapy dose 5mg OD").notPediatric(), null, null));
        m.put(Regimen.SALBUTAMOL, new RegimenSpec(b("1 - 2 puffs (100-200mcg)", "As needed for wheezing (PRN)", 30, 1, null, null), null, null, null,
                b(null, null, null, null, "Shake inhaler. Administer 1 puff via pediatric spacer chamber when breathless or wheezing.", "Pediatric Bronchospasm: 100mcg per puff with spacer PRN (max 4-6x daily)"), null,
                b(null, null, null, null, "Shake inhaler. Inhale 1-2 puffs deeply when short of breath. Repeat after 4 hours if needed.", "Adult Bronchospasm: 1-2 actuations PRN for acute bronchoconstriction").notPediatric(), null, null));
        m.put(Regimen.GENERIC, new RegimenSpec(b(null, "{freqTDS}", 5, null, "Take with water after meals as directed.", "Estimated from unit stock: {form} ({unit})"), null, null, null,
                b("1/2 tablet", null, null, 8, null, null), null, b("1 tablet", null, null, 15, null, null), null, null));
        return m;
    }

    /** Paediatric patient when under the age OR under the weight in the legacy-ported default (12 years, 40 kg). */
    public static boolean isPediatricPatient(double patientAge, double currentWeight) { return isPediatricPatient(patientAge, currentWeight, LEGACY); }

    public static boolean isPediatricPatient(double patientAge, double currentWeight, Params p) { return patientAge < p.paediatricAgeBelowYears() || currentWeight < p.paediatricWeightBelowKg(); }

    /** The weight is the MEASURED weight of the patient; there is no default and no estimate from age or sex (W1, D1009). Legacy-ported default parameters. */
    public static Suggestion suggest(Regimen regimen, String itemForm, String itemUnit, double currentWeight, double patientAge, boolean isPediatric, Texts t) {
        return suggest(regimen, itemForm, itemUnit, currentWeight, patientAge, isPediatric, t, LEGACY);
    }

    private static final class State {
        boolean suitable; String dosage, frequency, instructions, formulaReason, warningNote; int durationDays, quantityDispensed; boolean pediatricRegimen;

        void apply(Block b) {
            if (b == null) return;
            if (b.suitable() != null) suitable = b.suitable();
            if (b.dosage() != null) dosage = b.dosage();
            if (b.frequency() != null) frequency = b.frequency();
            if (b.durationDays() != null) durationDays = b.durationDays();
            if (b.quantityDispensed() != null) quantityDispensed = b.quantityDispensed();
            if (b.instructions() != null) instructions = b.instructions();
            if (b.formulaReason() != null) formulaReason = b.formulaReason();
            if (b.warningNote() != null) warningNote = b.warningNote();
            if (b.pediatricRegimen() != null) pediatricRegimen = b.pediatricRegimen();
        }
    }

    private static void band(State st, List<Band> bands, double weight) {
        if (bands == null) return;
        for (Band band : bands) if (band.belowKg() == null || weight < band.belowKg()) { st.apply(band.block()); return; }
    }

    public static Suggestion suggest(Regimen regimen, String itemForm, String itemUnit, double currentWeight, double patientAge, boolean isPediatric, Texts t, Params p) {
        RegimenSpec spec = p.regimens().get(regimen);
        State st = new State();
        st.pediatricRegimen = isPediatric;
        st.apply(p.defaults());
        st.apply(spec.base());
        if (spec.weightBands() != null) {
            band(st, spec.weightBands(), currentWeight);
        } else if (spec.contraindicatedBelowAge() != null) {
            if (patientAge < spec.contraindicatedBelowAge()) st.apply(spec.contraindicated()); else st.apply(spec.adult());
        } else if (isPediatric) {
            st.apply(spec.pediatric());
            band(st, spec.pediatricWeightBands(), currentWeight);
        } else {
            st.apply(spec.adult());
        }
        String doseMg = spec.doseMgPerKg() == null ? "" : String.valueOf(Math.round((currentWeight * spec.doseMgPerKg()) / (spec.doseDivisor() == null ? 1.0 : spec.doseDivisor())));
        return new Suggestion(st.suitable, fill(st.dosage, t, doseMg, currentWeight, itemForm, itemUnit), fill(st.frequency, t, doseMg, currentWeight, itemForm, itemUnit), st.durationDays, st.quantityDispensed,
                fill(st.instructions, t, doseMg, currentWeight, itemForm, itemUnit), fill(st.formulaReason, t, doseMg, currentWeight, itemForm, itemUnit),
                st.warningNote == null ? null : fill(st.warningNote, t, doseMg, currentWeight, itemForm, itemUnit), st.pediatricRegimen);
    }

    private static String fill(String s, Texts t, String doseMg, double weight, String form, String unit) {
        return s.replace("{freqTDS}", t.freqTDS()).replace("{contraindicatedChild}", t.contraindicatedChild()).replace("{doseMg}", doseMg).replace("{weight}", str(weight)).replace("{form}", String.valueOf(form)).replace("{unit}", String.valueOf(unit));
    }
}
