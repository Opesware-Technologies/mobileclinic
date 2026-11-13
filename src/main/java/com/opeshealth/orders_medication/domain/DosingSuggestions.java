package com.opeshealth.orders_medication.domain;

import static com.opeshealth.orders_medication.domain.JsNumber.str;

/**
 * Weight-based dosing suggestions (checklist 9/10/16; BR-008). EXACT port of {@code suggestRegimen} in src/lib/dosing.ts (extracted verbatim from
 * PrescriptionHelper.tsx), verified against 4,290 golden vectors generated from the TypeScript code in English and French (DosingParityTest).
 * CLINICAL-RISK: not clinically validated; every regimen, weight band, quantity and wording is exactly what the app has always shown.
 *
 * <p>Quirks kept on purpose (docs/CLINICAL_REVIEW_TODO.md): the drug is chosen by free-text name SUBSTRING or by category, so "Torsemide" (contains
 * "ors") gets the ORS regimen and any "analgesic" gets the paracetamol regimen; there is no allergy, interaction, renal or maximum-dose check; fixed
 * quantities are not derived from the dose; two regimens are contraindicated under 18 years (metformin, amlodipine).
 */
public final class DosingSuggestions {
    private DosingSuggestions() {}

    /** The two translated strings the rules read (translations.ts: freqTDS, contraindicatedChild). */
    public record Texts(String freqTDS, String contraindicatedChild) {}

    public record Suggestion(boolean suitable, String dosage, String frequency, int durationDays, int quantityDispensed, String instructions, String formulaReason, String warningNote,
                             boolean pediatricRegimen) {}

    /** Default weight when none is recorded: 0-1y 8 kg, 1-5y (age*2)+8, 6-12y min(38, (age*3)+3), adults 70 (male) / 65 (otherwise). */
    public static double defaultWeightKg(Double initialWeight, double patientAge, String patientGender) {
        if (initialWeight != null && initialWeight > 0) return initialWeight;
        if (patientAge <= 1) return 8;
        if (patientAge <= 5) return patientAge * 2 + 8;
        if (patientAge < 12) return Math.min(38, patientAge * 3 + 3);
        return "male".equals(patientGender) ? 70 : 65;
    }

    /** Paediatric regimen when the patient is under 12 OR weighs under 40 kg. */
    public static boolean isPediatricPatient(double patientAge, double currentWeight) { return patientAge < 12 || currentWeight < 40; }

    public static Suggestion suggest(String itemName, String itemCategory, String itemForm, String itemUnit, double currentWeight, double patientAge, boolean isPediatric, Texts t) {
        String name = itemName.toLowerCase();
        String cat = itemCategory.toLowerCase();
        boolean suitable = true;
        String dosage = "500mg";
        String frequency = t.freqTDS();
        int durationDays = 5;
        int quantityDispensed = 10;
        String instructions = "Take after meals with water.";
        String formulaReason = "Standard clinical dose";
        String warningNote = null;
        boolean isPediatricRegimen = isPediatric;

        // 1. Artemether + Lumefantrine (Coartem)
        if (name.contains("artemether") || name.contains("coartem") || cat.equals("antimalarial")) {
            durationDays = 3;
            frequency = "2 times a day (BD)";
            if (currentWeight < 15) {
                dosage = "1 tablet (20/120mg)";
                quantityDispensed = 6;
                formulaReason = "Pediatric Band (<15 kg): 1 tab per dose @ 0h, 8h, 24h, 36h, 48h, 60h (Total 6 tabs)";
            } else if (currentWeight < 25) {
                dosage = "2 tablets (40/240mg)";
                quantityDispensed = 12;
                formulaReason = "Pediatric Band (15–24 kg): 2 tabs per dose @ 0h, 8h, 24h, 36h, 48h, 60h (Total 12 tabs)";
            } else if (currentWeight < 35) {
                dosage = "3 tablets (60/360mg)";
                quantityDispensed = 18;
                formulaReason = "Adolescent Band (25–34 kg): 3 tabs per dose @ 0h, 8h, 24h, 36h, 48h, 60h (Total 18 tabs)";
            } else {
                dosage = "4 tablets (80/480mg)";
                quantityDispensed = 24;
                formulaReason = "Adult Band (≥35 kg): 4 tabs per dose @ 0h, 8h, 24h, 36h, 48h, 60h (Total 24 tabs)";
                isPediatricRegimen = false;
            }
            instructions = "Take with milk or fatty meal for optimal absorption. Finish full 3-day course.";
        }

        // 2. Paracetamol 500mg
        else if (name.contains("paracetamol") || name.contains("acetaminophen") || cat.equals("analgesic")) {
            durationDays = 3;
            if (isPediatric) {
                long doseMg = Math.round(currentWeight * 13.5);
                if (currentWeight < 20) {
                    dosage = "250mg (1/2 tablet)";
                    quantityDispensed = 10;
                    instructions = "Dissolve 1/2 tablet in water or crush with food every 8 hours for fever/pain.";
                } else {
                    dosage = "375mg - 500mg (1 tablet)";
                    quantityDispensed = 12;
                    instructions = "Take 1 tablet every 8 hours with water. Do not exceed 4 tablets in 24 hours.";
                }
                frequency = "3 times a day (TDS)";
                formulaReason = "Pediatric Dosing: 10–15 mg/kg per dose (~" + doseMg + "mg based on " + str(currentWeight) + " kg)";
            } else {
                dosage = "500mg - 1000mg (1-2 tabs)";
                frequency = "3 times a day (TDS)";
                durationDays = 5;
                quantityDispensed = 15;
                instructions = "Take 1-2 tablets every 6-8 hours with water after meals as needed. Max 4000mg/day.";
                formulaReason = "Adult Standard: 500–1000mg TDS PRN for acute pain or pyrexia";
                isPediatricRegimen = false;
            }
        }

        // 3. Amoxicillin 500mg
        else if (name.contains("amoxicillin") || cat.equals("antibiotic")) {
            durationDays = 5;
            frequency = "3 times a day (TDS)";
            if (isPediatric) {
                long doseMg = Math.round((currentWeight * 35) / 3);
                if (currentWeight < 25) {
                    dosage = "250mg (1/2 tablet)";
                    quantityDispensed = 10;
                    instructions = "Take 1/2 tablet every 8 hours with clean water. Complete the entire 5-day course.";
                } else {
                    dosage = "500mg (1 tablet)";
                    quantityDispensed = 15;
                    instructions = "Take 1 tablet every 8 hours with clean water. Do not stop early.";
                }
                formulaReason = "Pediatric: 35 mg/kg/day divided in 3 doses (~" + doseMg + "mg TDS for " + str(currentWeight) + " kg)";
            } else {
                dosage = "500mg (1 tablet)";
                durationDays = 7;
                quantityDispensed = 21;
                instructions = "Take 1 tablet every 8 hours with water. Finish all 21 tablets even if feeling recovered.";
                formulaReason = "Adult Standard: 500mg TDS for 7-day therapeutic respiratory/bacterial coverage";
                isPediatricRegimen = false;
            }
        }

        // 4. Oral Rehydration Salts (ORS)
        else if (name.contains("rehydration") || name.contains("ors") || cat.equals("supplies")) {
            durationDays = 3;
            frequency = "As needed for hydration";
            if (isPediatric) {
                dosage = "1 sachet / 1 Litre solution";
                quantityDispensed = 3;
                instructions = "Dissolve 1 sachet in exactly 1L clean water. Sip 100-200 mL after each loose stool.";
                formulaReason = "WHO Pediatric ORS Protocol: 50–100 mL/kg over 4h + replace ongoing fluid losses";
            } else {
                dosage = "1 sachet / 1 Litre solution";
                quantityDispensed = 6;
                instructions = "Dissolve 1 sachet per 1L drinking water. Drink 200-400 mL after each loose stool.";
                formulaReason = "Adult Rehydration: Maintain volume balance and replace sodium/potassium";
                isPediatricRegimen = false;
            }
        }

        // 5. Metformin 500mg
        else if (name.contains("metformin") || cat.equals("antidiabetic")) {
            if (patientAge < 18) {
                suitable = false;
                warningNote = t.contraindicatedChild();
                dosage = "Contraindicated";
                quantityDispensed = 0;
                instructions = "Specialist referral required for pediatric diabetes.";
                formulaReason = "Not approved for routine mobile field clinic pediatric use";
            } else {
                dosage = "500mg (1 tablet)";
                frequency = "2 times a day (BD)";
                durationDays = 30;
                quantityDispensed = 60;
                instructions = "Take with or immediately after morning and evening meals to minimize GI upset.";
                formulaReason = "Adult T2DM Starter: 500mg BD with meals. Titrate based on fasting glucose";
                isPediatricRegimen = false;
            }
        }

        // 6. Amlodipine 5mg
        else if (name.contains("amlodipine") || cat.equals("antihypertensive")) {
            if (patientAge < 18) {
                suitable = false;
                warningNote = t.contraindicatedChild();
                dosage = "Contraindicated";
                quantityDispensed = 0;
                instructions = "Specialist referral required for pediatric hypertension.";
                formulaReason = "Not indicated for routine pediatric patients in mobile outreach";
            } else {
                dosage = "5mg (1 tablet)";
                frequency = "Once daily (OD)";
                durationDays = 30;
                quantityDispensed = 30;
                instructions = "Take 1 tablet every morning with water. Monitor blood pressure at next stop.";
                formulaReason = "Adult Stage 1-2 HTN: Standard initial monotherapy dose 5mg OD";
                isPediatricRegimen = false;
            }
        }

        // 7. Salbutamol Inhaler 100mcg
        else if (name.contains("salbutamol") || cat.equals("respiratory")) {
            dosage = "1 - 2 puffs (100-200mcg)";
            frequency = "As needed for wheezing (PRN)";
            durationDays = 30;
            quantityDispensed = 1;
            if (isPediatric) {
                instructions = "Shake inhaler. Administer 1 puff via pediatric spacer chamber when breathless or wheezing.";
                formulaReason = "Pediatric Bronchospasm: 100mcg per puff with spacer PRN (max 4-6x daily)";
            } else {
                instructions = "Shake inhaler. Inhale 1-2 puffs deeply when short of breath. Repeat after 4 hours if needed.";
                formulaReason = "Adult Bronchospasm: 1-2 actuations PRN for acute bronchoconstriction";
                isPediatricRegimen = false;
            }
        }

        // 8. Generic / other stocked items
        else {
            dosage = isPediatric ? "1/2 tablet" : "1 tablet";
            frequency = t.freqTDS();
            durationDays = 5;
            quantityDispensed = isPediatric ? 8 : 15;
            instructions = "Take with water after meals as directed.";
            formulaReason = "Estimated from unit stock: " + itemForm + " (" + itemUnit + ")";
        }

        return new Suggestion(suitable, dosage, frequency, durationDays, quantityDispensed, instructions, formulaReason, warningNote, isPediatricRegimen);
    }
}
