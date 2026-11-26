#!/usr/bin/env python3
"""Generates the SYNTHETIC institutional catalogues read by ClinicalJourneySeeder (src/main/resources/seed/clinical/*.csv).

Run from the repo root: python3 scripts/seed/gen_catalogues.py
Deterministic: same input, same output. Prices are indicative institutional XAF values, not tied to any supplier; the clinic
admin edits names in the revenue catalogue screen and prices through the tariff-change (maker-checker) screen after loading.
"""
import csv
import os

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
OUT = os.path.join(ROOT, "src", "main", "resources", "seed", "clinical")

# code, name, LabOrder.Category, specimen, price XAF, parameters "name:unit:low:high:critLow:critHigh" (blank = not numeric / no limit)
LAB = [
    ("LAB-001", "Full blood count (FBC)", "HEMATOLOGY", "BLOOD", 3500, "Haemoglobin:g/dL:12:17:6:20;WBC:x10^9/L:4:11:1.5:30;Platelets:x10^9/L:150:450:20:1000"),
    ("LAB-002", "Haemoglobin", "HEMATOLOGY", "BLOOD", 1000, "Haemoglobin:g/dL:12:17:6:20"),
    ("LAB-003", "Haematocrit", "HEMATOLOGY", "BLOOD", 1000, "Haematocrit:%:36:50:18:60"),
    ("LAB-004", "Erythrocyte sedimentation rate (ESR)", "HEMATOLOGY", "BLOOD", 1500, "ESR:mm/h:0:20::"),
    ("LAB-005", "Blood group and Rhesus", "HEMATOLOGY", "BLOOD", 2000, ""),
    ("LAB-006", "Sickling test (Emmel)", "HEMATOLOGY", "BLOOD", 1500, ""),
    ("LAB-007", "Haemoglobin electrophoresis", "HEMATOLOGY", "BLOOD", 8000, ""),
    ("LAB-008", "Reticulocyte count", "HEMATOLOGY", "BLOOD", 2500, "Reticulocytes:%:0.5:2.5::"),
    ("LAB-009", "Prothrombin time / INR", "HEMATOLOGY", "BLOOD", 4000, "INR:ratio:0.8:1.2::5"),
    ("LAB-010", "Activated partial thromboplastin time (aPTT)", "HEMATOLOGY", "BLOOD", 4000, "aPTT:s:25:35::100"),
    ("LAB-011", "Bleeding and clotting time", "HEMATOLOGY", "BLOOD", 2000, ""),
    ("LAB-012", "Peripheral blood smear", "HEMATOLOGY", "BLOOD", 2500, ""),
    ("LAB-013", "CD4 count", "HEMATOLOGY", "BLOOD", 5000, "CD4:cells/uL:500:1500:200:"),
    ("LAB-014", "Malaria rapid diagnostic test (RDT)", "PARASITOLOGY", "BLOOD", 1000, ""),
    ("LAB-015", "Malaria thick and thin blood smear", "PARASITOLOGY", "BLOOD", 1500, "Parasite density:parasites/uL:0:0::250000"),
    ("LAB-016", "Stool examination (ova and parasites)", "PARASITOLOGY", "STOOL", 1500, ""),
    ("LAB-017", "Stool occult blood", "PARASITOLOGY", "STOOL", 2000, ""),
    ("LAB-018", "Microfilaria (Loa loa) day blood smear", "PARASITOLOGY", "BLOOD", 2000, ""),
    ("LAB-019", "Skin snip (onchocerciasis)", "PARASITOLOGY", "SWAB", 2500, ""),
    ("LAB-020", "Urine schistosoma ova", "PARASITOLOGY", "URINE", 1500, ""),
    ("LAB-021", "Trypanosome screening (CATT)", "PARASITOLOGY", "BLOOD", 3000, ""),
    ("LAB-022", "Fasting blood glucose", "BIOCHEMISTRY", "BLOOD", 1000, "Glucose:mmol/L:3.9:5.6:2.5:25"),
    ("LAB-023", "Random blood glucose", "BIOCHEMISTRY", "BLOOD", 1000, "Glucose:mmol/L:3.9:7.8:2.5:25"),
    ("LAB-024", "HbA1c", "BIOCHEMISTRY", "BLOOD", 7000, "HbA1c:%:4:5.6::"),
    ("LAB-025", "Oral glucose tolerance test", "BIOCHEMISTRY", "BLOOD", 4000, "Glucose 2h:mmol/L:3.9:7.8:2.5:25"),
    ("LAB-026", "Serum creatinine", "BIOCHEMISTRY", "SERUM", 2000, "Creatinine:umol/L:60:110::700"),
    ("LAB-027", "Blood urea", "BIOCHEMISTRY", "SERUM", 2000, "Urea:mmol/L:2.5:7.5::35"),
    ("LAB-028", "Electrolytes (Na, K, Cl)", "BIOCHEMISTRY", "SERUM", 5000, "Sodium:mmol/L:135:145:120:160;Potassium:mmol/L:3.5:5.1:2.5:6.5;Chloride:mmol/L:98:107::"),
    ("LAB-029", "Liver function tests", "BIOCHEMISTRY", "SERUM", 8000, "ALT:U/L:7:56::1000;AST:U/L:10:40::1000;Total bilirubin:umol/L:5:21::300;ALP:U/L:44:147::"),
    ("LAB-030", "ALT (SGPT)", "BIOCHEMISTRY", "SERUM", 2000, "ALT:U/L:7:56::1000"),
    ("LAB-031", "AST (SGOT)", "BIOCHEMISTRY", "SERUM", 2000, "AST:U/L:10:40::1000"),
    ("LAB-032", "Total and direct bilirubin", "BIOCHEMISTRY", "SERUM", 3000, "Total bilirubin:umol/L:5:21::300;Direct bilirubin:umol/L:0:5::"),
    ("LAB-033", "Lipid profile", "BIOCHEMISTRY", "SERUM", 8000, "Total cholesterol:mmol/L:0:5.2::;LDL cholesterol:mmol/L:0:3.4::;HDL cholesterol:mmol/L:1:3::;Triglycerides:mmol/L:0:1.7::11"),
    ("LAB-034", "Uric acid", "BIOCHEMISTRY", "SERUM", 2500, "Uric acid:umol/L:150:420::"),
    ("LAB-035", "Total protein and albumin", "BIOCHEMISTRY", "SERUM", 3000, "Albumin:g/L:35:50:15:"),
    ("LAB-036", "C-reactive protein (CRP)", "BIOCHEMISTRY", "SERUM", 4000, "CRP:mg/L:0:5::"),
    ("LAB-037", "Calcium", "BIOCHEMISTRY", "SERUM", 2500, "Calcium:mmol/L:2.15:2.6:1.6:3.5"),
    ("LAB-038", "Magnesium", "BIOCHEMISTRY", "SERUM", 3000, "Magnesium:mmol/L:0.7:1.05:0.4:2"),
    ("LAB-039", "Amylase", "BIOCHEMISTRY", "SERUM", 4000, "Amylase:U/L:30:110::"),
    ("LAB-040", "Troponin I", "BIOCHEMISTRY", "SERUM", 12000, "Troponin I:ng/L:0:26::"),
    ("LAB-041", "Thyroid stimulating hormone (TSH)", "BIOCHEMISTRY", "SERUM", 9000, "TSH:mIU/L:0.4:4.0::"),
    ("LAB-042", "Free T4", "BIOCHEMISTRY", "SERUM", 9000, "Free T4:pmol/L:12:22::"),
    ("LAB-043", "Prolactin", "BIOCHEMISTRY", "SERUM", 10000, "Prolactin:ng/mL:4:23::"),
    ("LAB-044", "Beta-hCG (quantitative)", "BIOCHEMISTRY", "SERUM", 8000, ""),
    ("LAB-045", "PSA (prostate-specific antigen)", "BIOCHEMISTRY", "SERUM", 10000, "PSA:ng/mL:0:4::"),
    ("LAB-046", "Ferritin", "BIOCHEMISTRY", "SERUM", 9000, "Ferritin:ug/L:30:400::"),
    ("LAB-047", "Lactate", "BIOCHEMISTRY", "BLOOD", 5000, "Lactate:mmol/L:0.5:2.2::4"),
    ("LAB-048", "Widal test (Salmonella typhi O/H)", "SEROLOGY", "SERUM", 2000, ""),
    ("LAB-049", "HIV 1/2 rapid test", "SEROLOGY", "BLOOD", 1500, ""),
    ("LAB-050", "HIV viral load", "SEROLOGY", "BLOOD", 15000, ""),
    ("LAB-051", "Hepatitis B surface antigen (HBsAg)", "SEROLOGY", "SERUM", 2500, ""),
    ("LAB-052", "Hepatitis C antibody (HCV)", "SEROLOGY", "SERUM", 3000, ""),
    ("LAB-053", "Syphilis test (VDRL/TPHA)", "SEROLOGY", "SERUM", 2500, ""),
    ("LAB-054", "Urine pregnancy test", "SEROLOGY", "URINE", 1000, ""),
    ("LAB-055", "Toxoplasma IgG/IgM", "SEROLOGY", "SERUM", 8000, ""),
    ("LAB-056", "Rubella IgG", "SEROLOGY", "SERUM", 8000, ""),
    ("LAB-057", "Helicobacter pylori antigen", "SEROLOGY", "STOOL", 5000, ""),
    ("LAB-058", "Rheumatoid factor", "SEROLOGY", "SERUM", 4000, ""),
    ("LAB-059", "ASO titre", "SEROLOGY", "SERUM", 4000, ""),
    ("LAB-060", "Chlamydia antigen", "SEROLOGY", "SWAB", 6000, ""),
    ("LAB-061", "Dengue NS1/IgM rapid test", "SEROLOGY", "SERUM", 5000, ""),
    ("LAB-062", "Urinalysis (dipstick)", "URINALYSIS", "URINE", 1000, ""),
    ("LAB-063", "Urine microscopy (sediment)", "URINALYSIS", "URINE", 1500, ""),
    ("LAB-064", "Urine protein (24 h)", "URINALYSIS", "URINE", 3000, "Protein:g/24h:0:0.15::"),
    ("LAB-065", "Urine microalbumin", "URINALYSIS", "URINE", 5000, "Microalbumin:mg/L:0:30::"),
    ("LAB-066", "Urine culture and sensitivity", "MICROBIOLOGY", "URINE", 6000, ""),
    ("LAB-067", "Blood culture and sensitivity", "MICROBIOLOGY", "BLOOD", 10000, ""),
    ("LAB-068", "Stool culture", "MICROBIOLOGY", "STOOL", 6000, ""),
    ("LAB-069", "Sputum AFB (Ziehl-Neelsen)", "MICROBIOLOGY", "SPUTUM", 1500, ""),
    ("LAB-070", "GeneXpert MTB/RIF", "MICROBIOLOGY", "SPUTUM", 5000, ""),
    ("LAB-071", "High vaginal swab culture", "MICROBIOLOGY", "SWAB", 6000, ""),
    ("LAB-072", "Urethral swab Gram stain", "MICROBIOLOGY", "SWAB", 3000, ""),
    ("LAB-073", "CSF analysis (cell count, protein, glucose)", "MICROBIOLOGY", "CSF", 6000, "CSF glucose:mmol/L:2.5:4.4:1.5:;CSF protein:g/L:0.15:0.45::"),
    ("LAB-074", "Wound swab culture", "MICROBIOLOGY", "SWAB", 6000, ""),
]

# code, name, RadiologyStudy.Type (or PROCEDURE for a non-imaging diagnostic billed as a service), body part, price XAF
IMAGING = [
    ("IMG-001", "Chest X-ray (PA)", "XRAY", "Chest", 10000),
    ("IMG-002", "Chest X-ray (PA and lateral)", "XRAY", "Chest", 15000),
    ("IMG-003", "Abdominal X-ray (ASP)", "XRAY", "Abdomen", 12000),
    ("IMG-004", "Pelvis X-ray", "XRAY", "Pelvis", 12000),
    ("IMG-005", "Lumbar spine X-ray", "XRAY", "Lumbar spine", 15000),
    ("IMG-006", "Cervical spine X-ray", "XRAY", "Cervical spine", 15000),
    ("IMG-007", "Skull X-ray", "XRAY", "Skull", 12000),
    ("IMG-008", "Sinus X-ray (Blondeau)", "XRAY", "Paranasal sinuses", 12000),
    ("IMG-009", "Limb X-ray (two views)", "XRAY", "Limb", 10000),
    ("IMG-010", "Hysterosalpingography", "XRAY", "Uterus and tubes", 35000),
    ("IMG-011", "Intravenous urography", "XRAY", "Urinary tract", 45000),
    ("IMG-012", "Mammography (bilateral)", "XRAY", "Breasts", 30000),
    ("IMG-013", "Abdominal ultrasound", "ULTRASOUND", "Abdomen", 15000),
    ("IMG-014", "Pelvic ultrasound", "ULTRASOUND", "Pelvis", 15000),
    ("IMG-015", "Obstetric ultrasound", "ULTRASOUND", "Gravid uterus", 15000),
    ("IMG-016", "Transvaginal ultrasound", "ULTRASOUND", "Pelvis", 20000),
    ("IMG-017", "Prostate and bladder ultrasound", "ULTRASOUND", "Prostate", 15000),
    ("IMG-018", "Thyroid ultrasound", "ULTRASOUND", "Thyroid", 15000),
    ("IMG-019", "Breast ultrasound", "ULTRASOUND", "Breasts", 15000),
    ("IMG-020", "Scrotal ultrasound", "ULTRASOUND", "Scrotum", 15000),
    ("IMG-021", "Echocardiography", "ULTRASOUND", "Heart", 35000),
    ("IMG-022", "Doppler ultrasound (lower limbs)", "ULTRASOUND", "Lower limb vessels", 30000),
    ("IMG-023", "Soft tissue ultrasound", "ULTRASOUND", "Soft tissue", 12000),
    ("IMG-024", "Brain CT scan", "CT", "Head", 60000),
    ("IMG-025", "Chest CT scan", "CT", "Chest", 80000),
    ("IMG-026", "Abdominopelvic CT scan", "CT", "Abdomen and pelvis", 100000),
    ("IMG-027", "Spine CT scan", "CT", "Spine", 80000),
    ("IMG-028", "Brain MRI", "MRI", "Head", 150000),
    ("IMG-029", "Lumbar spine MRI", "MRI", "Lumbar spine", 150000),
    ("IMG-030", "Knee MRI", "MRI", "Knee", 150000),
    ("IMG-031", "Electrocardiogram (ECG, 12-lead)", "PROCEDURE", "Heart", 8000),
]

FORM = {  # free-text dosage form -> StockLot.Form (the stock module's coarse enum); the full form stays in the item name
    "solution for injection": "INJECTION", "powder for injection": "INJECTION", "powder for infusion": "INJECTION", "solution for infusion": "INJECTION",
    "suspension for injection": "INJECTION", "emulsion for injection": "INJECTION", "solvent": "INJECTION", "prefilled syringe": "INJECTION",
    "syrup": "SYRUP", "suspension": "SYRUP", "powder for suspension": "SYRUP", "oral solution": "SYRUP", "nebuliser solution": "SOLUTION",
    "nebuliser suspension": "SOLUTION", "cream": "CREAM", "ointment": "CREAM", "gel": "CREAM", "oral gel": "CREAM", "eye ointment": "CREAM", "lotion": "CREAM",
    "shampoo": "SOLUTION", "solution": "SOLUTION", "eye drops": "SOLUTION", "ear drops": "SOLUTION", "nasal drops": "SOLUTION", "nasal drops (paediatric)": "SOLUTION",
    "nasal spray": "SOLUTION", "mouthwash": "SOLUTION", "medicinal gas": "KIT", "inhalation aerosol": "KIT", "inhalation powder": "KIT", "inhalation vapour": "SOLUTION",
    "implant": "KIT", "intrauterine device": "KIT", "kit": "KIT",
}


def stock_form(form):
    f = form.lower()
    if f in FORM:
        return FORM[f]
    if "injection" in f or "infusion" in f:
        return "INJECTION"
    return "TABLET"   # tablets, capsules, granules, sachets, suppositories, pessaries, paste, powder


def main():
    os.makedirs(OUT, exist_ok=True)
    rows = []
    with open(os.path.join(ROOT, "scripts", "seed", "cameroon-drugs.src.txt"), encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            inn, atc, cat, pres = line.split("|")
            for p in pres.split(";"):
                strength, form, route, pack, price = p.split(":")
                rows.append((inn, strength, form, route, pack, atc, cat.upper(), stock_form(form), int(price)))
    if len(rows) < 500:
        raise SystemExit(f"only {len(rows)} drug presentations; need 500")
    rows = rows[:500]
    with open(os.path.join(OUT, "drugs.csv"), "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["code", "inn", "strength", "form", "route", "pack", "atc", "stockCategory", "stockForm", "priceXaf"])
        for i, r in enumerate(rows, 1):
            w.writerow([f"DRG-{i:04d}"] + list(r))
    with open(os.path.join(OUT, "lab_tests.csv"), "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["code", "name", "category", "specimen", "priceXaf", "parameters"])
        w.writerows(LAB)
    with open(os.path.join(OUT, "imaging.csv"), "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f)
        w.writerow(["code", "name", "type", "bodyPart", "priceXaf"])
        w.writerows(IMAGING)
    print(f"drugs={len(rows)} lab={len(LAB)} imaging={len(IMAGING)}")


if __name__ == "__main__":
    main()
