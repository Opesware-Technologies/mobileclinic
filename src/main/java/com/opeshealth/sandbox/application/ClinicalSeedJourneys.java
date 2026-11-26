package com.opeshealth.sandbox.application;

import com.opeshealth.diagnostics.domain.LabOrder;
import com.opeshealth.outpatient_clinical.domain.VitalSigns;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The deterministic journey plans of the synthetic dataset: common presentations of a Cameroonian outpatient clinic (malaria, typhoid,
 * hypertension, diabetes, pneumonia, gastroenteritis, antenatal care, UTI, asthma, dyspepsia, helminthiasis, URTI, sickle-cell crisis),
 * 7 out of every 20 patients admitted. HIV care is deliberately NOT generated (the hiv_programme gate and its confidentiality rules are off
 * for the test clinic). Same patient count and anchor date = the same plans, value for value (seeded per patient, no wall-clock randomness).
 */
public final class ClinicalSeedJourneys {
    private ClinicalSeedJourneys() {}

    /** kind, code, name, tariff category, price XAF: the non-catalogue services the journeys bill. */
    static final String[][] SERVICES = {
            {"service", "SRV-CONSULT", "General consultation", "consultation", "5000"},
            {"service", "SRV-REVIEW", "Follow-up review", "consultation", "3000"},
            {"service", "SRV-ADMISSION", "Admission and nursing care", "procedure", "10000"},
            {"service", "SRV-INJECTION", "Injection / infusion administration", "procedure", "1000"},
            {"bed", "BED-GENERAL", "Bed day - general ward", "inpatient_bed", "7500"},
            {"bed", "BED-PAED", "Bed day - paediatric ward", "inpatient_bed", "6000"},
    };

    public enum Payment { FULL, PARTIAL, NONE }

    public record Scenario(String id, String complaint, List<String> symptoms, String symptomNotes, int durationDays, String diagnosis, String secondary, boolean antenatal,
                           int followUpDays, String followUpReason, String followUpOutcome, int minAge, int maxAge, boolean admitted) {}
    public record RxLine(String drugCode, String name, String dosage, String frequency, int days, int quantity, String instructions) {}
    public record LabPlan(ClinicalSeedData.LabTest test, LabOrder.Urgency urgency, List<LabOrder.Result> results, String interpretation) {}
    public record Injection(String drugCode, String name, String drugClass, BigDecimal dose, String unit, String route, boolean timeCritical, int[] hours) {}
    public record AdmissionPlan(int days, List<Injection> injections) {}
    public record Plan(String no, Instant arrival, String fullName, int age, boolean female, String phone, String town, List<String> allergies, List<String> chronic, Scenario scenario,
                       VitalSigns vitals, boolean priorMeds, int pain, String avpu, boolean onO2, String examination, String plan, List<RxLine> prescriptions, List<LabPlan> labs,
                       ClinicalSeedData.Imaging imaging, String imagingFindings, String imagingImpression, AdmissionPlan admission, Payment payment, boolean followUpAttended,
                       String dischargeSummary, int severity) {}

    static final Scenario MALARIA = new Scenario("malaria", "Fever and headache", List.of("fever", "headache", "chills", "body aches"), "Intermittent fever with chills since a few days", 3,
            "Uncomplicated falciparum malaria (B50.9)", null, false, 0, null, null, 1, 80, false);
    static final Scenario SEVERE_MALARIA = new Scenario("severe_malaria", "High fever, vomiting and weakness", List.of("fever", "vomiting", "weakness", "confusion"), "Unable to keep oral medication down",
            2, "Severe falciparum malaria (B50.0)", "Malarial anaemia", false, 14, "Post-severe-malaria review and haemoglobin check", "Haemoglobin recovering, no fever", 1, 70, true);
    static final Scenario TYPHOID = new Scenario("typhoid", "Prolonged fever and abdominal pain", List.of("fever", "abdominal pain", "headache", "loss of appetite"), "Step-ladder fever for over a week",
            9, "Typhoid fever (A01.0)", null, false, 14, "Typhoid treatment review", "Afebrile, eating well", 6, 75, false);
    static final Scenario TYPHOID_ADM = new Scenario("typhoid_adm", "Persistent high fever and abdominal pain", List.of("fever", "abdominal pain", "vomiting", "diarrhoea"), "Not improving on home treatment",
            10, "Typhoid fever (A01.0)", "Dehydration", false, 14, "Typhoid treatment review", "Afebrile, abdominal pain resolved", 8, 70, true);
    static final Scenario HYPERTENSION = new Scenario("hypertension", "Headache and dizziness", List.of("headache", "dizziness", "blurred vision"), "Known hypertensive, ran out of medication", 7,
            "Essential hypertension (I10)", null, false, 30, "Blood pressure check and medication review", "BP controlled on treatment", 35, 90, false);
    static final Scenario DIABETES = new Scenario("diabetes", "Excessive thirst and frequent urination", List.of("polyuria", "polydipsia", "fatigue", "weight loss"), "Symptoms over several weeks", 30,
            "Type 2 diabetes mellitus (E11.9)", "Overweight", false, 30, "Glycaemic control review", "Fasting glucose improving, adherent to metformin", 30, 85, false);
    static final Scenario PNEUMONIA = new Scenario("pneumonia", "Cough, fever and chest pain", List.of("cough", "fever", "chest pain", "shortness of breath"), "Productive cough", 5,
            "Community-acquired pneumonia (J18.9)", null, false, 10, "Pneumonia review after antibiotics", "Chest clear, completed antibiotics", 1, 90, false);
    static final Scenario PNEUMONIA_ADM = new Scenario("pneumonia_adm", "Cough, high fever and difficulty breathing", List.of("cough", "fever", "difficulty breathing", "chest pain"), "Breathless at rest",
            4, "Severe community-acquired pneumonia (J18.9)", null, false, 10, "Pneumonia review after discharge", "Chest clear, back to normal activity", 1, 90, true);
    static final Scenario GASTRO_ADM = new Scenario("gastro_adm", "Diarrhoea and vomiting", List.of("diarrhoea", "vomiting", "fever", "reduced urine output"), "Watery stools many times a day", 2,
            "Acute gastroenteritis with moderate dehydration (A09)", "Moderate dehydration", false, 7, "Hydration and weight check", "Well hydrated, stools normal", 0, 12, true);
    static final Scenario ANC = new Scenario("anc", "Antenatal visit", List.of("routine antenatal care"), "Booking / routine antenatal visit", 1,
            "Supervision of normal pregnancy (Z34.9)", null, true, 28, "Next antenatal check-up", "Pregnancy progressing normally", 18, 40, false);
    static final Scenario UTI = new Scenario("uti", "Burning on urination", List.of("dysuria", "frequency", "lower abdominal pain"), "Burning micturition for some days", 4,
            "Urinary tract infection (N39.0)", null, false, 0, null, null, 15, 80, false);
    static final Scenario ASTHMA_ADM = new Scenario("asthma_adm", "Wheezing and breathlessness", List.of("wheeze", "shortness of breath", "cough", "chest tightness"), "Known asthmatic, night symptoms", 1,
            "Acute severe asthma exacerbation (J45.901)", null, false, 14, "Asthma control review", "No night symptoms, inhaler technique checked", 5, 70, true);
    static final Scenario DYSPEPSIA = new Scenario("dyspepsia", "Epigastric pain", List.of("epigastric pain", "heartburn", "bloating"), "Pain worse before meals", 21,
            "Dyspepsia, suspected H. pylori gastritis (K29.7)", null, false, 30, "Gastritis treatment review", "Pain resolved after eradication therapy", 18, 75, false);
    static final Scenario HELMINTH = new Scenario("helminth", "Abdominal pain and poor appetite", List.of("abdominal pain", "poor appetite", "itching"), "Child brought by mother", 14,
            "Intestinal helminthiasis (B82.0)", null, false, 0, null, null, 2, 14, false);
    static final Scenario URTI = new Scenario("urti", "Cough and runny nose", List.of("cough", "runny nose", "sore throat", "mild fever"), "Symptoms since a few days", 3,
            "Acute upper respiratory tract infection (J06.9)", null, false, 0, null, null, 0, 90, false);
    static final Scenario SICKLE_ADM = new Scenario("sickle_adm", "Severe bone pain", List.of("bone pain", "joint pain", "fever", "fatigue"), "Known sickle-cell disease, painful crisis", 1,
            "Sickle-cell disease with vaso-occlusive crisis (D57.0)", "Anaemia", false, 21, "Sickle-cell clinic review", "Pain-free, haemoglobin at baseline", 4, 30, true);
    static final Scenario HTN_DM = new Scenario("htn_dm", "Routine chronic disease visit", List.of("headache", "fatigue"), "Known hypertensive and diabetic", 60,
            "Essential hypertension (I10)", "Type 2 diabetes mellitus (E11.9)", false, 30, "Chronic disease review", "BP and glucose acceptable", 45, 90, false);

    /** 20-slot rotation: 7 admitted presentations in every 20 patients (35%). */
    static final Scenario[] ROTATION = {MALARIA, SEVERE_MALARIA, HYPERTENSION, TYPHOID_ADM, ANC, URTI, PNEUMONIA_ADM, DIABETES, GASTRO_ADM, MALARIA,
            UTI, SEVERE_MALARIA, TYPHOID, ASTHMA_ADM, DYSPEPSIA, HELMINTH, SICKLE_ADM, ANC, HTN_DM, PNEUMONIA};

    public static List<Plan> plans(int count, LocalDate anchor) {
        Map<String, ClinicalSeedData.LabTest> labs = ClinicalSeedData.labTests().stream().collect(Collectors.toMap(ClinicalSeedData.LabTest::code, Function.identity()));
        Map<String, ClinicalSeedData.Imaging> imaging = ClinicalSeedData.imaging().stream().collect(Collectors.toMap(ClinicalSeedData.Imaging::code, Function.identity()));
        List<ClinicalSeedData.Drug> drugs = ClinicalSeedData.drugs();
        List<Plan> out = new ArrayList<>();
        for (int i = 0; i < count; i++) out.add(plan(i, count, anchor, labs, imaging, drugs));
        return out;
    }

    private static Plan plan(int i, int count, LocalDate anchor, Map<String, ClinicalSeedData.LabTest> labs, Map<String, ClinicalSeedData.Imaging> imaging, List<ClinicalSeedData.Drug> drugs) {
        SplittableRandom r = new SplittableRandom(0x5EEDL * 7919 + i);
        Scenario sc = ROTATION[i % ROTATION.length];
        String no = String.format("%03d", i + 1);
        boolean female = sc.antenatal() || (sc == UTI ? r.nextInt(4) != 0 : r.nextBoolean());
        int age = sc.minAge() + r.nextInt(sc.maxAge() - sc.minAge() + 1);
        if (sc == URTI && r.nextInt(3) == 0) age = r.nextInt(6);
        boolean child = age < 15;
        String given = female ? ClinicalSeedData.FEMALE[r.nextInt(ClinicalSeedData.FEMALE.length)] : ClinicalSeedData.MALE[r.nextInt(ClinicalSeedData.MALE.length)];
        String family = ClinicalSeedData.FAMILY[r.nextInt(ClinicalSeedData.FAMILY.length)];
        String fullName = family + " " + given;
        String phone = "+2370000" + String.format("%05d", 10000 + i * 37);
        String town = ClinicalSeedData.TOWNS[r.nextInt(ClinicalSeedData.TOWNS.length)];
        long dayOffset = 90 - (long) i * 89 / Math.max(1, count);
        Instant arrival = anchor.minusDays(dayOffset).atTime(7, 15).toInstant(ZoneOffset.UTC).plusSeconds((i % 6) * 47L * 60);
        int severity = sc.admitted() ? 2 : (r.nextInt(5) == 0 ? 1 : 0);
        double weight = child ? Math.max(3.5, 3.5 + age * 2.6 + r.nextInt(4)) : 52 + r.nextInt(40);
        List<String> allergies = r.nextInt(12) == 0 ? List.of("Penicillin (rash)") : r.nextInt(20) == 0 ? List.of("Sulfonamides") : List.of();
        List<String> chronic = sc == HYPERTENSION ? List.of("Hypertension") : sc == HTN_DM ? List.of("Hypertension", "Type 2 diabetes") : sc == SICKLE_ADM ? List.of("Sickle-cell disease (HbSS)")
                : sc == ASTHMA_ADM ? List.of("Asthma") : List.of();

        VitalSigns v = vitals(sc, severity, age, weight, r);
        boolean onO2 = (sc == PNEUMONIA_ADM || sc == ASTHMA_ADM) && v.spO2Percent() < 92;
        String avpu = sc == SEVERE_MALARIA && r.nextInt(3) == 0 ? "C" : "A";

        List<LabPlan> lp = new ArrayList<>();
        for (String code : labCodes(sc, r)) lp.add(lab(labs.get(code), sc, severity, female, r));

        ClinicalSeedData.Imaging img = switch (sc.id()) {
            case "pneumonia", "pneumonia_adm", "asthma_adm" -> imaging.get("IMG-001");
            case "anc" -> imaging.get("IMG-015");
            case "hypertension", "htn_dm" -> imaging.get("IMG-031");
            case "typhoid_adm", "dyspepsia" -> imaging.get("IMG-013");
            case "uti" -> female ? null : imaging.get("IMG-017");
            default -> null;
        };
        String[] report = imagingReport(img, sc);

        List<RxLine> rx = new ArrayList<>();
        Function<String[], String> code = q -> drugCode(drugs, q[0], q[1], q[2]);
        switch (sc.id()) {
            case "malaria", "severe_malaria" -> {
                if (child) rx.add(line(code.apply(new String[]{"Artemether + lumefantrine", "20 mg/120 mg", "dispersible tablet"}), "1-2 tablets by weight", "twice daily", 3, age < 3 ? 6 : 12, "Take with milk or food"));
                else rx.add(line(code.apply(new String[]{"Artemether + lumefantrine", "20 mg/120 mg", "tablet"}), "4 tablets", "twice daily", 3, 24, "Take with fatty food; complete the 3 days"));
                rx.add(child ? line(code.apply(new String[]{"Paracetamol", "120 mg/5 ml", "syrup"}), "15 mg/kg", "every 6 hours if fever", 3, 1, "Shake well")
                        : line(code.apply(new String[]{"Paracetamol", "500 mg", "tablet"}), "1 g", "three times daily", 3, 18, "Do not exceed 4 g per day"));
                if (sc == SEVERE_MALARIA) rx.add(line(code.apply(new String[]{"Ferrous sulfate + folic acid", "200 mg/0.4 mg", "tablet"}), "1 tablet", "once daily", 30, 30, "After meals"));
            }
            case "typhoid", "typhoid_adm" -> {
                rx.add(child ? line(code.apply(new String[]{"Azithromycin", "200 mg/5 ml", "powder for suspension"}), "10 mg/kg", "once daily", 7, 1, "Reconstitute with water")
                        : line(code.apply(new String[]{"Ciprofloxacin", "500 mg", "tablet"}), "500 mg", "twice daily", 7, 14, "Complete the course"));
                rx.add(line(code.apply(new String[]{"Paracetamol", "500 mg", "tablet"}), "1 g", "three times daily", 3, 18, null));
            }
            case "hypertension" -> {
                rx.add(line(code.apply(new String[]{"Amlodipine", "5 mg", "tablet"}), "5 mg", "once daily", 30, 30, "Every morning"));
                rx.add(line(code.apply(new String[]{"Hydrochlorothiazide", "25 mg", "tablet"}), "25 mg", "once daily", 30, 30, "Every morning"));
            }
            case "diabetes" -> {
                rx.add(line(code.apply(new String[]{"Metformin", "500 mg", "tablet"}), "500 mg", "twice daily", 30, 60, "With meals"));
                if (age > 50) rx.add(line(code.apply(new String[]{"Glibenclamide", "5 mg", "tablet"}), "5 mg", "once daily", 30, 30, "Before breakfast; watch for hypoglycaemia"));
            }
            case "htn_dm" -> {
                rx.add(line(code.apply(new String[]{"Amlodipine", "10 mg", "tablet"}), "10 mg", "once daily", 30, 30, null));
                rx.add(line(code.apply(new String[]{"Metformin", "850 mg", "tablet"}), "850 mg", "twice daily", 30, 60, "With meals"));
                rx.add(line(code.apply(new String[]{"Atorvastatin", "20 mg", "tablet"}), "20 mg", "once daily at night", 30, 30, null));
            }
            case "pneumonia", "pneumonia_adm" -> {
                rx.add(child ? line(code.apply(new String[]{"Amoxicillin", "250 mg/5 ml", "powder for suspension"}), "40 mg/kg", "twice daily", 5, 1, "Keep in a cool place")
                        : line(code.apply(new String[]{"Amoxicillin", "500 mg", "capsule"}), "1 g", "three times daily", 5, 30, "Complete the course"));
                rx.add(child ? line(code.apply(new String[]{"Paracetamol", "120 mg/5 ml", "syrup"}), "15 mg/kg", "every 6 hours if fever", 3, 1, null)
                        : line(code.apply(new String[]{"Paracetamol", "500 mg", "tablet"}), "1 g", "three times daily", 3, 18, null));
            }
            case "gastro_adm" -> {
                rx.add(line(code.apply(new String[]{"Oral rehydration salts (low osmolarity)", "20.5 g/l", "powder for oral solution"}), "1 sachet in 1 litre", "after each loose stool", 3, 6, "Use clean boiled water"));
                rx.add(line(code.apply(new String[]{"Zinc sulfate", "20 mg", "dispersible tablet"}), age < 1 ? "10 mg" : "20 mg", "once daily", 10, 10, "Dissolve in a spoon of water"));
            }
            case "anc" -> {
                rx.add(line(code.apply(new String[]{"Ferrous sulfate + folic acid", "200 mg/0.4 mg", "tablet"}), "1 tablet", "once daily", 30, 30, "Throughout pregnancy"));
                rx.add(line(code.apply(new String[]{"Sulfadoxine + pyrimethamine", "500 mg/25 mg", "tablet"}), "3 tablets", "single dose (IPTp, directly observed)", 1, 3, "Taken at the clinic"));
            }
            case "uti" -> rx.add(female ? line(code.apply(new String[]{"Nitrofurantoin", "100 mg", "tablet"}), "100 mg", "twice daily", 5, 10, "With food")
                    : line(code.apply(new String[]{"Ciprofloxacin", "500 mg", "tablet"}), "500 mg", "twice daily", 7, 14, null));
            case "asthma_adm" -> {
                rx.add(line(code.apply(new String[]{"Salbutamol", "100 mcg/dose", "inhalation aerosol"}), "2 puffs", "when needed", 30, 1, "Use with a spacer"));
                rx.add(line(code.apply(new String[]{"Prednisolone", "5 mg", "tablet"}), "40 mg", "once daily", 5, 40, "In the morning with food"));
            }
            case "dyspepsia" -> {
                rx.add(line(code.apply(new String[]{"Omeprazole", "20 mg", "capsule"}), "20 mg", "twice daily", 14, 28, "Before meals"));
                rx.add(line(code.apply(new String[]{"Amoxicillin", "500 mg", "capsule"}), "1 g", "twice daily", 14, 56, null));
                rx.add(line(code.apply(new String[]{"Clarithromycin", "500 mg", "tablet"}), "500 mg", "twice daily", 14, 28, null));
            }
            case "helminth" -> rx.add(line(code.apply(new String[]{"Albendazole", "400 mg", "tablet"}), age < 2 ? "200 mg" : "400 mg", "single dose", 1, 1, "Chew the tablet"));
            case "urti" -> {
                rx.add(age < 12 ? line(code.apply(new String[]{"Paracetamol", "120 mg/5 ml", "syrup"}), "15 mg/kg", "every 6 hours if fever", 3, 1, null)
                        : line(code.apply(new String[]{"Paracetamol", "500 mg", "tablet"}), "1 g", "three times daily", 3, 18, null));
                if (age >= 6) rx.add(line(code.apply(new String[]{"Cetirizine", "10 mg", "tablet"}), age < 12 ? "5 mg" : "10 mg", "once daily", 5, 10, null));
            }
            case "sickle_adm" -> {
                rx.add(line(code.apply(new String[]{"Folic acid", "5 mg", "tablet"}), "5 mg", "once daily", 30, 30, "Lifelong"));
                rx.add(line(code.apply(new String[]{"Paracetamol", "500 mg", "tablet"}), child ? "500 mg" : "1 g", "three times daily", 5, 30, null));
            }
            default -> { }
        }
        rx.removeIf(x -> x.drugCode() == null);

        AdmissionPlan adm = null;
        if (sc.admitted()) {
            int days = 2 + r.nextInt(4);
            List<Injection> inj = new ArrayList<>();
            switch (sc.id()) {
                case "severe_malaria" -> {
                    inj.add(injection(drugs, "Artesunate", "60 mg", "powder for injection", "antimalarial", bd(Math.round(weight * (child && weight < 20 ? 3.0 : 2.4))), "mg", "IV", true, 8, 20));
                    inj.add(child ? injection(drugs, "Paracetamol", "1 g/100 ml", "solution for infusion", "analgesic", bd(Math.round(weight * 15)), "mg", "IV", false, 6, 14, 22)
                            : injection(drugs, "Paracetamol", "1 g/100 ml", "solution for infusion", "analgesic", bd(1), "g", "IV", false, 6, 14, 22));
                }
                case "typhoid_adm" -> inj.add(injection(drugs, "Ceftriaxone", "1 g", "powder for injection", "antibiotic", child ? bd(Math.round(weight * 75)) : bd(2), child ? "mg" : "g", "IV", false, 8));
                case "pneumonia_adm" -> {
                    inj.add(injection(drugs, "Ceftriaxone", "1 g", "powder for injection", "antibiotic", child ? bd(Math.round(weight * 50)) : bd(1), child ? "mg" : "g", "IV", false, 8));
                    inj.add(injection(drugs, "Gentamicin", "40 mg/ml", "solution for injection", "antibiotic", bd(Math.round(weight * 5)), "mg", "IM", false, 9));
                }
                case "gastro_adm" -> inj.add(injection(drugs, "Ringer lactate", "compound sodium lactate", "solution for infusion", "fluid", bd(Math.round(weight * 20)), "ml", "IV", false, 8, 20));
                case "asthma_adm" -> inj.add(injection(drugs, "Hydrocortisone", "100 mg", "powder for injection", "corticosteroid", child ? bd(Math.round(weight * 4)) : bd(100), "mg", "IV", true, 0, 6, 12, 18));
                case "sickle_adm" -> {
                    inj.add(injection(drugs, "Sodium chloride", "0.9%", "solution for infusion", "fluid", bd(child ? 500 : 1000), "ml", "IV", false, 8, 20));
                    inj.add(injection(drugs, "Diclofenac", "75 mg/3 ml", "solution for injection", "analgesic", bd(75), "mg", "IM", false, 10, 22));
                }
                default -> { }
            }
            inj.removeIf(x -> x.drugCode() == null);
            adm = new AdmissionPlan(days, inj);
        }

        Payment pay = switch (i % 10) { case 6, 7, 8 -> Payment.PARTIAL; case 9 -> Payment.NONE; default -> Payment.FULL; };
        String exam = examination(sc, v, child);
        String planText = "Plan: " + (sc.admitted() ? "admit for parenteral treatment and monitoring; " : "outpatient treatment; ") + "investigations as ordered; counselled on danger signs.";
        String discharge = sc.admitted() ? "Admitted with " + sc.diagnosis() + ". Treated with " + (adm.injections().isEmpty() ? "supportive care" : adm.injections().get(0).name() + " (parenteral)")
                + ", clinical improvement, afebrile for 24 h, tolerating oral intake. Discharged on oral medication as prescribed. Return immediately if danger signs recur." : null;
        return new Plan(no, arrival, fullName, age, female, phone, town, allergies, chronic, sc, v, r.nextInt(3) == 0, Math.min(10, (sc.admitted() ? 5 : 2) + r.nextInt(4)), avpu, onO2, exam, planText,
                List.copyOf(rx), List.copyOf(lp), img, report[0], report[1], adm, pay, i % 4 != 3, discharge, severity);
    }

    // ---- building blocks --------------------------------------------------------------------------------------------------------
    private static RxLine line(String drugCode, String dosage, String frequency, int days, int quantity, String instructions) {
        return drugCode == null ? new RxLine(null, null, null, null, 0, 0, null) : new RxLine(drugCode.split("\\|")[0], drugCode.split("\\|")[1], dosage, frequency, days, quantity, instructions == null ? "As directed by the prescriber" : instructions);
    }

    /** "code|display name" of the first presentation matching INN, strength and form (null when the catalogue was cut below it). */
    private static String drugCode(List<ClinicalSeedData.Drug> drugs, String inn, String strength, String form) {
        return drugs.stream().filter(d -> d.inn().equals(inn) && d.strength().equals(strength) && d.form().equals(form)).findFirst().map(d -> d.code() + "|" + d.displayName()).orElse(null);
    }

    private static Injection injection(List<ClinicalSeedData.Drug> drugs, String inn, String strength, String form, String cls, BigDecimal dose, String unit, String route, boolean timeCritical, int... hours) {
        var d = drugs.stream().filter(x -> x.inn().equals(inn) && x.strength().equals(strength) && x.form().equals(form)).findFirst().orElse(null);
        if (d == null) return new Injection(null, null, null, null, null, null, false, hours);
        return new Injection(d.atc(), d.displayName(), cls, dose, unit, route, timeCritical, hours);
    }

    private static BigDecimal bd(long v) { return BigDecimal.valueOf(Math.max(1, v)); }

    private static List<String> labCodes(Scenario sc, SplittableRandom r) {
        return switch (sc.id()) {
            case "malaria" -> r.nextBoolean() ? List.of("LAB-014", "LAB-015") : List.of("LAB-014", "LAB-015", "LAB-001");
            case "severe_malaria" -> List.of("LAB-014", "LAB-015", "LAB-001", "LAB-023", "LAB-026");
            case "typhoid", "typhoid_adm" -> List.of("LAB-048", "LAB-001", "LAB-014");
            case "hypertension" -> List.of("LAB-026", "LAB-028", "LAB-033", "LAB-062");
            case "diabetes" -> List.of("LAB-022", "LAB-024", "LAB-026", "LAB-065");
            case "htn_dm" -> List.of("LAB-022", "LAB-024", "LAB-026", "LAB-033");
            case "pneumonia", "pneumonia_adm" -> List.of("LAB-001", "LAB-036", "LAB-014");
            case "gastro_adm" -> List.of("LAB-016", "LAB-028", "LAB-014");
            case "anc" -> List.of("LAB-002", "LAB-005", "LAB-053", "LAB-051", "LAB-062");
            case "uti" -> List.of("LAB-062", "LAB-063", "LAB-066");
            case "asthma_adm" -> List.of("LAB-001");
            case "dyspepsia" -> List.of("LAB-057", "LAB-002");
            case "helminth" -> List.of("LAB-016", "LAB-002");
            case "urti" -> r.nextInt(3) == 0 ? List.of("LAB-014") : List.of();
            case "sickle_adm" -> List.of("LAB-001", "LAB-008", "LAB-006", "LAB-032");
            default -> List.of();
        };
    }

    private static LabPlan lab(ClinicalSeedData.LabTest t, Scenario sc, int severity, boolean female, SplittableRandom r) {
        List<LabOrder.Result> res = new ArrayList<>();
        boolean abnormal = false, critical = false;
        if (t.params().isEmpty()) {
            String[] q = qualitative(t.code(), sc, female, r);
            LabOrder.Flag f = LabOrder.Flag.valueOf(q[1]);
            abnormal = f != LabOrder.Flag.NORMAL;
            res.add(new LabOrder.Result(t.name(), q[0], "", q[2], f));
        } else {
            for (var p : t.params()) {
                double lo = num(p.low(), 0), hi = num(p.high(), lo + 1);
                double value;
                String dir = direction(t.code(), p.name(), sc, severity, r);
                value = switch (dir) {
                    case "low" -> lo - (hi - lo) * (0.15 + r.nextDouble() * 0.3);
                    case "high" -> hi + (hi - lo) * (0.2 + r.nextDouble() * 0.8);
                    case "critlow" -> p.criticalLow().isBlank() ? lo * 0.6 : num(p.criticalLow(), lo) * (0.85 + r.nextDouble() * 0.1);
                    case "crithigh" -> p.criticalHigh().isBlank() ? hi * 3 : num(p.criticalHigh(), hi) * (1.05 + r.nextDouble() * 0.5);
                    default -> lo + (hi - lo) * (0.2 + r.nextDouble() * 0.6);
                };
                if (lo == 0 && hi == 0) value = dir.equals("normal") ? 0 : value;
                if (t.code().equals("LAB-015")) value = switch (dir) { case "crithigh" -> 260000 + r.nextInt(150000); case "high" -> 2000 + r.nextInt(60000); default -> 0; };
                value = Math.max(0, value);
                LabOrder.Flag f = switch (dir) { case "low" -> LabOrder.Flag.LOW; case "high" -> LabOrder.Flag.HIGH; case "critlow", "crithigh" -> LabOrder.Flag.CRITICAL; default -> LabOrder.Flag.NORMAL; };
                abnormal |= f != LabOrder.Flag.NORMAL;
                critical |= f == LabOrder.Flag.CRITICAL;
                String range = (p.low().isBlank() ? "" : p.low()) + " - " + (p.high().isBlank() ? "" : p.high());
                res.add(new LabOrder.Result(p.name(), fmt(value), p.unit(), range.trim(), f));
            }
        }
        String interp = critical ? "CRITICAL value: clinician informed by phone and read-back confirmed." : abnormal ? "Abnormal result, see flagged parameters." : "Within reference limits.";
        LabOrder.Urgency u = critical || severity == 2 ? LabOrder.Urgency.URGENT : LabOrder.Urgency.ROUTINE;
        return new LabPlan(t, u, List.copyOf(res), interp);
    }

    /** Which way a numeric parameter goes for this presentation; a few critical values for the sickest patients. */
    private static String direction(String code, String param, Scenario sc, int severity, SplittableRandom r) {
        boolean sick = severity == 2;
        return switch (sc.id()) {
            case "malaria" -> code.equals("LAB-015") ? "high" : param.equals("Platelets") && r.nextBoolean() ? "low" : param.equals("Haemoglobin") && r.nextInt(3) == 0 ? "low" : "normal";
            case "severe_malaria" -> switch (param) {
                case "Parasite density" -> r.nextInt(3) == 0 ? "crithigh" : "high";
                case "Haemoglobin" -> r.nextInt(3) == 0 ? "critlow" : "low";
                case "Platelets" -> "low";
                case "Glucose" -> r.nextInt(5) == 0 ? "critlow" : "normal";
                case "Creatinine" -> r.nextInt(3) == 0 ? "high" : "normal";
                default -> "normal";
            };
            case "typhoid", "typhoid_adm" -> param.equals("WBC") ? "low" : "normal";
            case "hypertension" -> param.equals("Creatinine") && r.nextInt(3) == 0 ? "high" : param.contains("cholesterol") && !param.startsWith("HDL") && r.nextBoolean() ? "high"
                    : param.equals("Potassium") && r.nextInt(6) == 0 ? "low" : "normal";
            case "diabetes", "htn_dm" -> param.equals("Glucose") ? (sick || r.nextInt(8) == 0 ? "crithigh" : "high") : param.equals("HbA1c") ? "high" : param.equals("Microalbumin") && r.nextBoolean() ? "high"
                    : param.equals("Triglycerides") && r.nextBoolean() ? "high" : "normal";
            case "pneumonia", "pneumonia_adm" -> param.equals("WBC") || param.equals("CRP") ? "high" : "normal";
            case "gastro_adm" -> param.equals("Potassium") ? (r.nextInt(4) == 0 ? "critlow" : "low") : param.equals("Sodium") && r.nextBoolean() ? "low" : "normal";
            case "sickle_adm" -> switch (param) {
                case "Haemoglobin" -> r.nextInt(3) == 0 ? "critlow" : "low";
                case "WBC", "Reticulocytes", "Total bilirubin" -> "high";
                default -> "normal";
            };
            case "anc" -> param.equals("Haemoglobin") && r.nextInt(3) == 0 ? "low" : "normal";
            case "helminth", "dyspepsia" -> param.equals("Haemoglobin") && r.nextBoolean() ? "low" : "normal";
            default -> "normal";
        };
    }

    /** value, flag, reference text for a qualitative test. */
    private static String[] qualitative(String code, Scenario sc, boolean female, SplittableRandom r) {
        boolean malaria = sc.id().contains("malaria");
        return switch (code) {
            case "LAB-014" -> malaria ? new String[]{"Positive (P. falciparum, HRP2 band)", "HIGH", "Negative"} : new String[]{"Negative", "NORMAL", "Negative"};
            case "LAB-048" -> sc.id().startsWith("typhoid") ? new String[]{"TO 1/320, TH 1/160", "HIGH", "< 1/80"} : new String[]{"TO 1/40, TH 1/40", "NORMAL", "< 1/80"};
            case "LAB-016" -> sc == HELMINTH ? new String[]{r.nextBoolean() ? "Ascaris lumbricoides eggs seen" : "Hookworm ova seen", "HIGH", "No ova or parasites"}
                    : r.nextInt(3) == 0 ? new String[]{"Entamoeba histolytica cysts seen", "HIGH", "No ova or parasites"} : new String[]{"No ova or parasites seen", "NORMAL", "No ova or parasites"};
            case "LAB-062" -> sc == UTI ? new String[]{"Leucocytes ++, nitrites positive, protein trace", "HIGH", "Negative"}
                    : sc == ANC && r.nextInt(5) == 0 ? new String[]{"Protein +", "HIGH", "Negative"} : new String[]{"Negative for protein, glucose, leucocytes and nitrites", "NORMAL", "Negative"};
            case "LAB-063" -> new String[]{"Pus cells 15-20/hpf, bacteria present", "HIGH", "< 5 pus cells/hpf"};
            case "LAB-066" -> new String[]{"Escherichia coli > 10^5 CFU/ml; sensitive to nitrofurantoin and ciprofloxacin", "HIGH", "No significant growth"};
            case "LAB-005" -> new String[]{new String[]{"O Rh positive", "A Rh positive", "B Rh positive", "AB Rh positive", "O Rh negative"}[r.nextInt(5)], "NORMAL", ""};
            case "LAB-053" -> new String[]{"Non-reactive", "NORMAL", "Non-reactive"};
            case "LAB-051" -> r.nextInt(12) == 0 ? new String[]{"Positive", "HIGH", "Negative"} : new String[]{"Negative", "NORMAL", "Negative"};
            case "LAB-057" -> r.nextInt(3) != 0 ? new String[]{"Positive", "HIGH", "Negative"} : new String[]{"Negative", "NORMAL", "Negative"};
            case "LAB-006" -> sc == SICKLE_ADM ? new String[]{"Positive (sickling seen)", "HIGH", "Negative"} : new String[]{"Negative", "NORMAL", "Negative"};
            case "LAB-054" -> new String[]{female ? "Positive" : "Negative", "NORMAL", ""};
            default -> new String[]{"Negative", "NORMAL", "Negative"};
        };
    }

    private static VitalSigns vitals(Scenario sc, int severity, int age, double weight, SplittableRandom r) {
        boolean child = age < 15;
        double temp = 36.6 + r.nextDouble() * 0.6, hr = child ? 95 + r.nextInt(25) : 70 + r.nextInt(20), rr = child ? 24 + r.nextInt(8) : 14 + r.nextInt(5);
        double sys = child ? 95 + r.nextInt(15) : 112 + r.nextInt(20), dia = child ? 60 + r.nextInt(10) : 70 + r.nextInt(12), spo2 = 97 + r.nextInt(3);
        Double glucose = null;
        switch (sc.id()) {
            case "malaria" -> { temp = 38.3 + r.nextDouble() * 1.2; hr += 15; }
            case "severe_malaria" -> { temp = 39.2 + r.nextDouble() * 1.2; hr += 30; rr += 6; sys -= 12; spo2 = 93 + r.nextInt(4); glucose = 60.0 + r.nextInt(50); }
            case "typhoid", "typhoid_adm" -> { temp = 38.6 + r.nextDouble() * 1.2; hr += severity == 2 ? 20 : 5; }
            case "hypertension" -> { sys = 160 + r.nextInt(35); dia = 98 + r.nextInt(18); }
            case "htn_dm" -> { sys = 142 + r.nextInt(25); dia = 88 + r.nextInt(12); glucose = 150.0 + r.nextInt(120); }
            case "diabetes" -> glucose = 210.0 + r.nextInt(200);
            case "pneumonia" -> { temp = 38.2 + r.nextDouble(); rr += 6; spo2 = 94 + r.nextInt(3); hr += 12; }
            case "pneumonia_adm" -> { temp = 38.9 + r.nextDouble(); rr += 14; spo2 = 87 + r.nextInt(6); hr += 28; }
            case "gastro_adm" -> { temp = 37.9 + r.nextDouble(); hr += 30; sys -= 10; }
            case "asthma_adm" -> { rr += 14; spo2 = 88 + r.nextInt(5); hr += 30; }
            case "sickle_adm" -> { temp = 37.8 + r.nextDouble() * 1.4; hr += 22; }
            case "urti" -> temp = 37.4 + r.nextDouble();
            case "anc" -> { sys = 105 + r.nextInt(20); dia = 62 + r.nextInt(14); }
            default -> { }
        }
        return new VitalSigns(sys, dia, hr, rr, round1(temp), Math.min(100, spo2), glucose, round1(weight));
    }

    /** The inpatient's vitals moving from the admission values toward normal (recovery 0 = admission, 1 = discharge). */
    static VitalSigns recoveringVitals(Plan p, double recovery) {
        VitalSigns a = p.vitals();
        boolean child = p.age() < 15;
        double t = a.temperatureC() + (36.9 - a.temperatureC()) * recovery, hr = a.heartRate() + ((child ? 100 : 78) - a.heartRate()) * recovery;
        double rr = a.respiratoryRate() + ((child ? 24 : 16) - a.respiratoryRate()) * recovery, spo2 = a.spO2Percent() + (97 - a.spO2Percent()) * recovery;
        double sys = a.systolicBp() + ((child ? 100 : 120) - a.systolicBp()) * recovery * 0.8;
        return new VitalSigns((double) Math.round(sys), (double) Math.round(a.diastolicBp()), (double) Math.round(hr), (double) Math.round(rr), round1(t), (double) Math.round(spo2), null, a.weightKg());
    }

    private static String examination(Scenario sc, VitalSigns v, boolean child) {
        String base = String.format(Locale.ROOT, "T %.1f C, HR %.0f, RR %.0f, BP %.0f/%.0f, SpO2 %.0f%%. ", v.temperatureC(), v.heartRate(), v.respiratoryRate(), v.systolicBp(), v.diastolicBp(), v.spO2Percent());
        return base + switch (sc.id()) {
            case "malaria" -> "Febrile, mild pallor, no jaundice, no neck stiffness, spleen not palpable.";
            case "severe_malaria" -> "Prostrate, pale conjunctivae, dehydrated, no focal neurological deficit.";
            case "typhoid", "typhoid_adm" -> "Febrile, coated tongue, diffuse abdominal tenderness, no guarding.";
            case "hypertension", "htn_dm" -> "Alert, no focal deficit, heart sounds normal, no oedema; fundi not examined.";
            case "diabetes" -> "Overweight, no foot ulcers, peripheral pulses present, sensation intact.";
            case "pneumonia", "pneumonia_adm" -> "Crackles and bronchial breathing at the right base" + (child ? ", lower chest indrawing." : ".");
            case "gastro_adm" -> "Sunken eyes, reduced skin turgor, irritable, abdomen soft.";
            case "anc" -> "Fundal height consistent with dates, foetal heart heard, no oedema.";
            case "uti" -> "Suprapubic tenderness, no loin tenderness, afebrile.";
            case "asthma_adm" -> "Widespread expiratory wheeze, using accessory muscles, speaking in phrases.";
            case "dyspepsia" -> "Epigastric tenderness, no mass, no signs of bleeding.";
            case "helminth" -> "Mild pallor, abdomen soft, mildly distended.";
            case "urti" -> "Hyperaemic pharynx, clear chest, no ear discharge.";
            case "sickle_adm" -> "Tender long bones, pale, mildly jaundiced, no chest signs.";
            default -> "Unremarkable.";
        };
    }

    private static String[] imagingReport(ClinicalSeedData.Imaging img, Scenario sc) {
        if (img == null) return new String[]{null, null};
        return switch (img.code()) {
            case "IMG-001" -> sc.id().startsWith("pneumonia") ? new String[]{"Right lower zone homogeneous opacity with air bronchograms. No effusion. Heart size normal.", "Right lower lobe pneumonia."}
                    : new String[]{"Hyperinflated lung fields, no focal consolidation, no pneumothorax.", "Hyperinflation consistent with asthma; no pneumonia."};
            case "IMG-015" -> new String[]{"Single live intrauterine foetus, cephalic, normal liquor volume, posterior placenta, biometry consistent with dates.", "Normal single intrauterine pregnancy."};
            case "IMG-013" -> sc.id().startsWith("typhoid") ? new String[]{"Mild hepatosplenomegaly, mesenteric lymph nodes, no free fluid, gall bladder normal.", "Findings compatible with enteric fever."}
                    : new String[]{"Liver, gall bladder, pancreas, spleen and kidneys normal. No ascites.", "Normal abdominal ultrasound."};
            case "IMG-017" -> new String[]{"Prostate mildly enlarged (32 ml), post-void residual 40 ml, bladder wall normal.", "Mild benign prostatic enlargement."};
            default -> new String[]{"Study performed; no acute abnormality.", "No acute abnormality."};
        };
    }

    private static double num(String v, double fallback) { return v == null || v.isBlank() ? fallback : Double.parseDouble(v); }

    private static double round1(double v) { return Math.round(v * 10) / 10.0; }

    private static String fmt(double v) {
        BigDecimal b = BigDecimal.valueOf(v);
        return (v >= 100 ? b.setScale(0, RoundingMode.HALF_UP) : b.setScale(v >= 10 ? 1 : 2, RoundingMode.HALF_UP)).stripTrailingZeros().toPlainString();
    }
}
