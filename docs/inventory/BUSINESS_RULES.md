# BUSINESS_RULES

Every rule below embeds the **verbatim source lines** (pinned to this commit) so that Pass 3 ports them exactly (HARD LIMIT 5: never invent clinical rules). `CLINICAL` = touches triage, vitals, medication, orders, results, allergies, admissions, or billing amounts -> PRs must carry the CLINICAL-RISK flag.

## Index

| ID | Rule | Class | Module | Source |
|---|---|---|---|---|
| BR-001 | Automated triage score (vitals + pain -> emergency/urgent/routine) | CLINICAL | outpatient_clinical (Checklist: triage) | `src/db/offlineSqlEngine.ts:1746-1925` |
| BR-002 | Clinical decision-support (CDS) alerts: sepsis, dehydration/shock, hypoxia, hyperglycaemia, hypertensive crisis | CLINICAL | outpatient_clinical | `src/db/offlineSqlEngine.ts:1641-1735` |
| BR-003 | NEWS2 score and risk level (acute care) | CLINICAL | inpatient_acute | `src/db/wave2Engine.ts:43-83` |
| BR-004 | Patient registration: clinic number and id generation | - | patient_access | `src/db/offlineSqlEngine.ts:1392-1414` |
| BR-005 | Pre-consultation (triage visit) creation | CLINICAL | outpatient_clinical | `src/db/offlineSqlEngine.ts:1545-1580` |
| BR-006 | Encounter save side effects (dispense, follow-up, queue removal) | CLINICAL | outpatient_clinical / orders_medication | `src/db/offlineSqlEngine.ts:2212-2275` |
| BR-007 | Inventory decrement and restock | CLINICAL | orders_medication (pharmacy) | `src/db/offlineSqlEngine.ts:2281-2332` |
| BR-008 | Prescription suggestion / dosing helper (weight-based regimens) | CLINICAL | orders_medication | `src/components/PrescriptionHelper.tsx:80-300` |
| BR-009 | Paediatric dose calculator | CLINICAL | orders_medication | `src/db/offlineSqlEngine.ts:3598-3602` |
| BR-010 | Invoice and payment ledger | CLINICAL-BILLING | revenue_cycle | `src/db/offlineSqlEngine.ts:3282-3314` |
| BR-011 | Inpatient admission, discharge and bed state machine | CLINICAL | inpatient_acute | `src/db/offlineSqlEngine.ts:3420-3494` |
| BR-012 | Lab order lifecycle | CLINICAL | diagnostics | `src/db/offlineSqlEngine.ts:3777-3895` |
| BR-013 | Radiology study lifecycle | CLINICAL | diagnostics | `src/db/offlineSqlEngine.ts:3540-3566` |
| BR-014 | Remote consult (tele-health) request lifecycle | - | outpatient_clinical | `src/db/offlineSqlEngine.ts:3636-3665` |
| BR-015 | Payer conventions and Prise en Charge (letter of guarantee) consumption | CLINICAL-BILLING | revenue_cycle | `src/db/offlineSqlEngine.ts:5922-5958`; `src/db/wave1Engine.ts:88-118` |
| BR-016 | Cashier shift open/close reconciliation | CLINICAL-BILLING | revenue_cycle | `src/db/wave1Engine.ts:127-178`; `src/db/offlineSqlEngine.ts:5967-6030` |
| BR-017 | Cameroon payroll calculation (CNPS, IRPP, CAC, CFC, RAV, TDL) | CLINICAL-BILLING (money; statutory) | workforce | `src/db/wave1SeedData.ts:22-93`; `src/db/wave1Engine.ts:180-222` |
| BR-018 | Login / authentication (demo) | SECURITY | platform | `src/db/offlineSqlEngine.ts:1966-2056` |
| BR-019 | Sync queue ("PostgreSQL sync") behaviour | DATA-SAFETY | platform | `src/db/offlineSqlEngine.ts:2448-2535` |
| BR-020 | Data-licensing compensation claims (in-kind and cash) | BILLING | research_ctms | `src/db/offlineSqlEngine.ts:4924-5020` |
| BR-021 | FHIR dead-letter replay | - | research_ctms / interoperability | `src/db/offlineSqlEngine.ts:4698-4725` |
| BR-022 | Versioned form submission | - | governance | `src/db/offlineSqlEngine.ts:6199-6232` |
| BR-023 | Server permission map and header auth guard | SECURITY | platform | `src/middleware/auth.ts:26-34` |
| BR-024 | Safe Harbor age band + salted tokens (de-identification) | PRIVACY | research_ctms | `src/db/pharmacyDataEngine.ts:929-953` |

## Cross-cutting findings (rules that DO NOT exist today)

- **No allergy check** anywhere at prescribing/dispensing (Patient.knownAllergies is displayed only). Searched components for allergy/interaction/contraindication logic: only age-based contraindications for metformin/amlodipine in PrescriptionHelper.
- **No drug-interaction, duplicate-therapy, max-dose or renal/hepatic dose rules.**
- **FEFO not enforced** at dispense (display sort only); expired stock is not blocked.
- **No payer/patient split calculation**; `coveragePct` is stored but unused. No tariff-driven invoice line pricing found in the engine (tariffs are CRUD only: getTariffPricing E:3974, updateTariffPrice E:3981).
- **No server-side permission checks** except the 4 permission codes in BR-023; the browser enforces nothing beyond hiding sidebar items (see ROLES.md).
- IDs are generated from `Date.now()` or from `array.length + offset` throughout: duplicates/collisions on multi-device use. Pass 3 must use DB sequences / UUIDs and keep display numbers per facility.
- Year `2026` is hard-coded in many identifiers.

## BR-001 - Automated triage score (vitals + pain -> emergency/urgent/routine)
- **Class:** CLINICAL  
- **Module:** outpatient_clinical (Checklist: triage)  
- **Plain-language rule:** Sums points: SBP (>=200:+4, >=170:+3, >=145:+1, <80:+4, <90:+2), HR (>=135:+3, >=115:+2, >=100:+1, <45:+3, <55:+1), SpO2 (<90:+4, <=93:+2, <=95:+1), Temp (>=39.5:+3, >=38.5:+2, >=37.8:+1, <35:+3), glucose (<50:+4, >=350:+3, >=220:+2), RR (>=32:+3, >=24:+1, <9:+4), pain (>=8:+2, >=5:+1). Score>=4 OR any trigger text containing Critical/Crisis/Shock/Hyperpyrexia => emergency; score>=2 or any trigger => urgent; else routine. With NO vitals: pain>=8 => urgent(score 4), else routine(score 1). Falsy values (0) skip the check. The `age` parameter is accepted but unused.  
- **Known issues / gaps:** Emergency override is done by substring-matching English trigger labels (fragile; breaks if wording/i18n changes). Age ignored (paediatric ranges absent). Zero values treated as missing. No test of every band exists apart from characterization tests planned in PR 8.

`src/db/offlineSqlEngine.ts:1746-1925`
```ts
  public calculateAutomatedTriageScore(vitals?: VitalSigns, painScore: number = 0, age?: number): TriageScoreResult {
    let score = 0;
    const triggers: string[] = [];

    if (!vitals) {
      if (painScore >= 8) {
        return {
          score: 4,
          acuity: 'urgent',
          label: 'Urgent Priority',
          colorClass: 'text-amber-700 dark:text-amber-300',
          bgClass: 'bg-amber-50 dark:bg-amber-950/60',
          borderClass: 'border-amber-300 dark:border-amber-700',
          triggers: [`Severe Pain Score: ${painScore}/10`],
          rationale: 'Severe acute discomfort with unassessed vital signs. Immediate clinical review warranted.',
          recommendedAction: 'Expedite pre-consultation intake and prioritize pain management.',
        };
      }
      return {
        score: 1,
        acuity: 'routine',
        label: 'Routine Consultation',
        colorClass: 'text-teal-700 dark:text-teal-300',
        bgClass: 'bg-teal-50 dark:bg-teal-950/60',
        borderClass: 'border-teal-300 dark:border-teal-700',
        triggers: ['Awaiting vital sign entry'],
        rationale: 'Standard outpatient presentation with no acute distress reported.',
        recommendedAction: 'Proceed through standard mobile clinic triage workflow.',
      };
    }

    // 1. Blood Pressure Evaluation (Systolic)
    if (vitals.systolicBp) {
      if (vitals.systolicBp >= 200) {
        score += 4;
        triggers.push(`Hypertensive Urgency/Crisis: SBP ${vitals.systolicBp} mmHg (≥200)`);
      } else if (vitals.systolicBp >= 170) {
        score += 3;
        triggers.push(`Severe Hypertension: SBP ${vitals.systolicBp} mmHg (≥170)`);
      } else if (vitals.systolicBp >= 145) {
        score += 1;
        triggers.push(`Stage 1-2 Hypertension: SBP ${vitals.systolicBp} mmHg (≥145)`);
      } else if (vitals.systolicBp < 80) {
        score += 4;
        triggers.push(`Circulatory Shock / Severe Hypotension: SBP ${vitals.systolicBp} mmHg (<80)`);
      } else if (vitals.systolicBp < 90) {
        score += 2;
        triggers.push(`Hypotension: SBP ${vitals.systolicBp} mmHg (<90)`);
      }
    }

    // 2. Heart Rate Evaluation (bpm)
    if (vitals.heartRate) {
      if (vitals.heartRate >= 135) {
        score += 3;
        triggers.push(`Severe Tachycardia: HR ${vitals.heartRate} bpm (≥135)`);
      } else if (vitals.heartRate >= 115) {
        score += 2;
        triggers.push(`Marked Tachycardia: HR ${vitals.heartRate} bpm (≥115)`);
      } else if (vitals.heartRate >= 100) {
        score += 1;
        triggers.push(`Mild Tachycardia: HR ${vitals.heartRate} bpm (≥100)`);
      } else if (vitals.heartRate < 45) {
        score += 3;
        triggers.push(`Severe Bradycardia: HR ${vitals.heartRate} bpm (<45)`);
      } else if (vitals.heartRate < 55) {
        score += 1;
        triggers.push(`Bradycardia: HR ${vitals.heartRate} bpm (<55)`);
      }
    }

    // 3. Oxygen Saturation (SpO2 %)
    if (vitals.spO2Percent) {
      if (vitals.spO2Percent < 90) {
        score += 4;
        triggers.push(`Critical Hypoxemia: SpO2 ${vitals.spO2Percent}% (<90%)`);
      } else if (vitals.spO2Percent <= 93) {
        score += 2;
        triggers.push(`Moderate Hypoxemia: SpO2 ${vitals.spO2Percent}% (90-93%)`);
      } else if (vitals.spO2Percent <= 95) {
        score += 1;
        triggers.push(`Sub-optimal Oxygenation: SpO2 ${vitals.spO2Percent}% (94-95%)`);
      }
    }

    // 4. Core Temperature (°C)
    if (vitals.temperatureC) {
      if (vitals.temperatureC >= 39.5) {
        score += 3;
        triggers.push(`Hyperpyrexia: Temp ${vitals.temperatureC}°C (≥39.5°C)`);
      } else if (vitals.temperatureC >= 38.5) {
        score += 2;
        triggers.push(`High Fever / Sepsis Risk: Temp ${vitals.temperatureC}°C (≥38.5°C)`);
      } else if (vitals.temperatureC >= 37.8) {
        score += 1;
        triggers.push(`Low-Grade Pyrexia: Temp ${vitals.temperatureC}°C (≥37.8°C)`);
      } else if (vitals.temperatureC < 35.0) {
        score += 3;
        triggers.push(`Hypothermia: Temp ${vitals.temperatureC}°C (<35.0°C)`);
      }
    }

    // 5. Blood Glucose (mg/dL)
    if (vitals.bloodGlucoseMgDl) {
      if (vitals.bloodGlucoseMgDl < 50) {
        score += 4;
        triggers.push(`Severe Hypoglycemia: Glucose ${vitals.bloodGlucoseMgDl} mg/dL (<50)`);
      } else if (vitals.bloodGlucoseMgDl >= 350) {
        score += 3;
        triggers.push(`Hyperglycemic Crisis: Glucose ${vitals.bloodGlucoseMgDl} mg/dL (≥350)`);
      } else if (vitals.bloodGlucoseMgDl >= 220) {
        score += 2;
        triggers.push(`Marked Hyperglycemia: Glucose ${vitals.bloodGlucoseMgDl} mg/dL (≥220)`);
      }
    }

    // 6. Respiration Rate (breaths/min)
    if (vitals.respiratoryRate) {
      if (vitals.respiratoryRate >= 32) {
        score += 3;
        triggers.push(`Severe Tachypnea: Resp ${vitals.respiratoryRate} bpm (≥32)`);
      } else if (vitals.respiratoryRate >= 24) {
        score += 1;
        triggers.push(`Tachypnea: Resp ${vitals.respiratoryRate} bpm (≥24)`);
      } else if (vitals.respiratoryRate < 9) {
        score += 4;
        triggers.push(`Severe Bradypnea / Respiratory Failure: Resp ${vitals.respiratoryRate} bpm (<9)`);
      }
    }

    // 7. Pain Score
    if (painScore >= 8) {
      score += 2;
      triggers.push(`Intense Pain: ${painScore}/10`);
    } else if (painScore >= 5) {
      score += 1;
      triggers.push(`Moderate Pain: ${painScore}/10`);
    }

    // Determine Acuity Category
    if (score >= 4 || triggers.some((t) => t.includes('Critical') || t.includes('Crisis') || t.includes('Shock') || t.includes('Hyperpyrexia'))) {
      return {
        score,
        acuity: 'emergency',
        label: 'Immediate / Red Priority',
        colorClass: 'text-rose-700 dark:text-rose-300',
        bgClass: 'bg-rose-50 dark:bg-rose-950/60',
        borderClass: 'border-rose-400 dark:border-rose-700',
        triggers: triggers.length > 0 ? triggers : ['Composite MEWS critical threshold reached'],
        rationale: 'Critical vital sign deviation indicating acute physiological decompensation or life threat.',
        recommendedAction: 'Immediate MD evaluation, rapid stabilization, and prepare transfer/resuscitation if required.',
      };
    }

    if (score >= 2 || triggers.length > 0) {
      return {
        score,
        acuity: 'urgent',
        label: 'Urgent / Yellow Priority',
        colorClass: 'text-amber-700 dark:text-amber-300',
        bgClass: 'bg-amber-50 dark:bg-amber-950/60',
        borderClass: 'border-amber-400 dark:border-amber-700',
        triggers,
        rationale: 'Abnormal vital signs present requiring expedited clinical review within 30-45 minutes.',
        recommendedAction: 'Prioritize in consultation queue and monitor vital signs every 30 minutes.',
      };
    }

    return {
      score,
      acuity: 'routine',
      label: 'Routine / Green Priority',
      colorClass: 'text-teal-700 dark:text-teal-300',
      bgClass: 'bg-teal-50 dark:bg-teal-950/60',
      borderClass: 'border-teal-400 dark:border-teal-700',
      triggers: ['Vital signs within normal physiological limits'],
      rationale: 'Stable physiological baseline suitable for standard outpatient field consultation.',
      recommendedAction: 'Proceed through standard mobile clinic intake and nurse pre-consultation.',
    };
  }
```

## BR-002 - Clinical decision-support (CDS) alerts: sepsis, dehydration/shock, hypoxia, hyperglycaemia, hypertensive crisis
- **Class:** CLINICAL  
- **Module:** outpatient_clinical  
- **Plain-language rule:** Sepsis: triggers = temp >38.3 or <36; HR >90; RR >20; SBP <=100; alert if >=3 triggers OR (SBP<=100 AND RR>=22). Dehydration/shock: paediatric (<15y) HR >140 (<5y) or >120 (>=5y), SBP < 70+2*age; adult HR >110, SBP <90; alert if >=2 triggers. Hypoxia: SpO2 <90 critical, <94 warning. Glucose >300 critical. SBP >=180 critical. Each alert has severity, message, recommendation text.  
- **Known issues / gaps:** Alert ids use Date.now() (collide within same ms). Recommendations embed treatment advice text (needs clinical sign-off).

`src/db/offlineSqlEngine.ts:1641-1739`
```ts
  public evaluateCdsRules(vitals: VitalSigns, age: number = 30): CdsAlert[] {
    const alerts: CdsAlert[] = [];
    const { systolicBp, heartRate, temperatureC, respiratoryRate, bloodGlucoseMgDl, spO2Percent } = vitals;

    // 1. Sepsis Risk Evaluation (Based on SIRS & qSOFA)
    let sepsisTriggers: string[] = [];
    if (temperatureC && (temperatureC > 38.3 || temperatureC < 36)) sepsisTriggers.push(`Abnormal Temp: ${temperatureC}°C`);
    if (heartRate && heartRate > 90) sepsisTriggers.push(`Tachycardia: ${heartRate} bpm`);
    if (respiratoryRate && respiratoryRate > 20) sepsisTriggers.push(`Tachypnea: ${respiratoryRate} bpm`);
    if (systolicBp && systolicBp <= 100) sepsisTriggers.push(`Low SBP: ${systolicBp} mmHg`);

    if (sepsisTriggers.length >= 3 || (systolicBp && systolicBp <= 100 && respiratoryRate && respiratoryRate >= 22)) {
      alerts.push({
        id: `cds-sepsis-${Date.now()}`,
        type: 'sepsis',
        severity: 'critical',
        title: 'Sepsis Risk Detected',
        message: 'Patient meets 3+ SIRS criteria or qSOFA positive (Low BP + High RR). High risk of systemic infection.',
        recommendation: 'Immediate clinician review. Start IV fluids and broad-spectrum antibiotics per MINSANTE protocol. Consider urgent transfer.',
        triggeredBy: sepsisTriggers,
      });
    }

    // 2. Severe Dehydration Evaluation
    let dehydrationTriggers: string[] = [];
    const isPediatric = age < 15;
    
    if (isPediatric) {
      if (heartRate && ((age < 5 && heartRate > 140) || (age >= 5 && heartRate > 120))) dehydrationTriggers.push(`Marked Tachycardia: ${heartRate} bpm`);
      const hypotensionThreshold = 70 + (2 * age);
      if (systolicBp && systolicBp < hypotensionThreshold) dehydrationTriggers.push(`Pediatric Hypotension: ${systolicBp} mmHg (<${hypotensionThreshold})`);
    } else {
      if (heartRate && heartRate > 110) dehydrationTriggers.push(`High HR: ${heartRate} bpm`);
      if (systolicBp && systolicBp < 90) dehydrationTriggers.push(`Low SBP: ${systolicBp} mmHg`);
    }

    if (dehydrationTriggers.length >= 2) {
      alerts.push({
        id: `cds-dehydration-${Date.now()}`,
        type: 'dehydration',
        severity: 'critical',
        title: 'Severe Dehydration / Shock',
        message: 'Physiological signs indicate potential hypovolemic shock or severe fluid loss.',
        recommendation: 'Assess skin turgor and capillary refill. Initiate IV rehydration (Normal Saline/Ringer\'s) immediately.',
        triggeredBy: dehydrationTriggers,
      });
    }

    // 3. Critical Hypoxia
    if (spO2Percent && spO2Percent < 90) {
      alerts.push({
        id: `cds-hypoxia-${Date.now()}`,
        type: 'hypoxia',
        severity: 'critical',
        title: 'Critical Hypoxia Detected',
        message: `Oxygen saturation is critically low (${spO2Percent}%).`,
        recommendation: 'Administer high-flow oxygen immediately. Monitor respiratory effort and airway patency.',
        triggeredBy: [`SpO2: ${spO2Percent}%`],
      });
    } else if (spO2Percent && spO2Percent < 94) {
      alerts.push({
        id: `cds-hypoxia-warn-${Date.now()}`,
        type: 'hypoxia',
        severity: 'warning',
        title: 'Moderate Hypoxia',
        message: `Oxygen saturation is below normal (${spO2Percent}%).`,
        recommendation: 'Monitor SpO2 closely. Position patient for optimal ventilation.',
        triggeredBy: [`SpO2: ${spO2Percent}%`],
      });
    }

    // 4. Hyperglycemic Crisis
    if (bloodGlucoseMgDl && bloodGlucoseMgDl > 300) {
      alerts.push({
        id: `cds-glucose-${Date.now()}`,
        type: 'hyperglycemia',
        severity: 'critical',
        title: 'Hyperglycemic Crisis (Potential DKA)',
        message: `Blood glucose is critically high (${bloodGlucoseMgDl} mg/dL).`,
        recommendation: 'Check for ketones if available. Assess for Kussmaul breathing. Hydrate and consult for insulin therapy.',
        triggeredBy: [`Glucose: ${bloodGlucoseMgDl} mg/dL`],
      });
    }

    // 5. Hypertensive Crisis
    if (systolicBp && systolicBp >= 180) {
      alerts.push({
        id: `cds-htn-${Date.now()}`,
        type: 'hypertension',
        severity: 'critical',
        title: 'Hypertensive Crisis',
        message: `SBP is critically high (${systolicBp} mmHg). risk of end-organ damage.`,
        recommendation: 'Immediate bed rest. Assess for headache or vision changes. Controlled BP reduction required.',
        triggeredBy: [`SBP: ${systolicBp} mmHg`],
      });
    }

    return alerts;
  }
```

## BR-003 - NEWS2 score and risk level (acute care)
- **Class:** CLINICAL  
- **Module:** inpatient_acute  
- **Plain-language rule:** Standard NEWS2 sub-scores for RR, SpO2 (scale 1), supplemental O2 (+2), SBP, HR, temperature, AVPU (any non-A +3). Risk: >=7 high, >=5 medium, else low. sepsisScreeningRequired when score>=5.  
- **Known issues / gaps:** Does not implement the 'any single parameter scoring 3 => at least low-medium/urgent review' rule of NEWS2. Needs clinical review before relying on it.

`src/db/wave2Engine.ts:43-84`
```ts
export function calculateNews2Score(input: {
  respiratoryRate: number;
  spo2Pct: number;
  onSupplementalO2: boolean;
  systolicBp: number;
  heartRate: number;
  temperatureCelsius: number;
  avpuLevel: 'A' | 'V' | 'P' | 'U';
}): { score: number; riskLevel: 'low' | 'medium' | 'high'; sepsisScreeningRequired: boolean } {
  let score = 0;

  if (input.respiratoryRate <= 8 || input.respiratoryRate >= 25) score += 3;
  else if (input.respiratoryRate >= 21) score += 2;
  else if (input.respiratoryRate <= 11) score += 1;

  if (input.spo2Pct <= 91) score += 3;
  else if (input.spo2Pct <= 93) score += 2;
  else if (input.spo2Pct <= 95) score += 1;

  if (input.onSupplementalO2) score += 2;

  if (input.systolicBp <= 90 || input.systolicBp >= 220) score += 3;
  else if (input.systolicBp <= 100) score += 2;
  else if (input.systolicBp <= 110) score += 1;

  if (input.heartRate <= 40 || input.heartRate >= 131) score += 3;
  else if (input.heartRate >= 111) score += 2;
  else if (input.heartRate <= 50 || input.heartRate >= 91) score += 1;

  if (input.temperatureCelsius <= 35.0) score += 3;
  else if (input.temperatureCelsius >= 39.1) score += 2;
  else if (input.temperatureCelsius <= 36.0 || input.temperatureCelsius >= 38.1) score += 1;

  if (input.avpuLevel !== 'A') score += 3;

  const riskLevel = score >= 7 ? 'high' : score >= 5 ? 'medium' : 'low';
  return {
    score,
    riskLevel,
    sepsisScreeningRequired: score >= 5,
  };
}
```

## BR-004 - Patient registration: clinic number and id generation
- **Class:** operational  
- **Module:** patient_access  
- **Plain-language rule:** Clinic number = 'MC-2026-0' + (patients.length + 85); id = 'p-'+timestamp; registeredAt = now; newest first; writes sync-queue entry + audit entry.  
- **Known issues / gaps:** BUG: number derived from array length => duplicates after deletePatients (line 1416) or across devices; year hard-coded 2026; no duplicate-patient detection here.

`src/db/offlineSqlEngine.ts:1392-1414`
```ts
  public createPatient(patientData: Omit<Patient, 'id' | 'clinicNumber' | 'registeredAt'>): Patient {
    const nextNumber = this.state.patients.length + 85;
    const newPatient: Patient = {
      ...patientData,
      id: `p-${Date.now()}`,
      clinicNumber: `MC-2026-0${nextNumber}`,
      registeredAt: new Date().toISOString(),
    };
    this.state.patients.unshift(newPatient);

    this.logChange(
      'patients',
      newPatient.id,
      'INSERT',
      `Registered new patient ${newPatient.fullName} (${newPatient.clinicNumber}) — ${newPatient.village}`,
      newPatient,
      this.generatePatientPgSql(newPatient)
    );

    this.saveState();
    this.logActivity('CREATE_PATIENT', `Registered new patient: ${newPatient.fullName} (${newPatient.clinicNumber})`, newPatient.id);
    return newPatient;
  }
```

## BR-005 - Pre-consultation (triage visit) creation
- **Class:** CLINICAL  
- **Module:** outpatient_clinical  
- **Plain-language rule:** Creates a queue entry; acuity = calculateAcuity(painScore, vitals) (BR-001). Newest first.  
- **Known issues / gaps:** Vitals are not persisted with the preconsult in this call; `vitals` state array exists separately.

`src/db/offlineSqlEngine.ts:1545-1593`
```ts
  public createPreconsult(
    data: Omit<PreconsultRecord, 'id' | 'createdAt' | 'triageAcuity'>,
    vitals?: VitalSigns,
    staffName: string = 'Nurse Beatrice'
  ): PreconsultRecord {
    const acuity = this.calculateAcuity(data.painScore, vitals);
    const newPreconsult: PreconsultRecord = {
      ...data,
      id: `pc-${Date.now()}`,
      triageAcuity: acuity,
      createdAt: new Date().toISOString(),
    };
    this.state.preconsults.unshift(newPreconsult);

    this.logChange(
      'preconsult_records',
      newPreconsult.id,
      'INSERT',
      `Pre-consult intake for ${data.patientName}: ${data.reasonForVisit.slice(0, 50)}...`,
      newPreconsult,
      this.generatePreconsultPgSql(newPreconsult)
    );

    if (vitals) {
      const vitalsRecord: TriageVitalsRecord = {
        id: `tv-${Date.now()}`,
        patientId: data.patientId,
        preconsultId: newPreconsult.id,
        vitals,
        recordedBy: staffName,
        recordedAt: new Date().toISOString(),
        acuity,
      };
      this.state.vitals.unshift(vitalsRecord);

      this.logChange(
        'triage_vitals',
        vitalsRecord.id,
        'INSERT',
        `Triage vitals: HR ${vitals.heartRate ?? '-'} bpm, BP ${vitals.systolicBp ?? '-'}/${vitals.diastolicBp ?? '-'}, Temp ${vitals.temperatureC ?? '-'}°C (${acuity.toUpperCase()})`,
        vitalsRecord,
        this.generateVitalsPgSql(vitalsRecord)
      );
    }

    this.saveState();
    this.logActivity('CREATE_TRIAGE', `Recorded pre-consult triage for ${data.patientName}`, data.patientId);
    return newPreconsult;
  }
```

## BR-006 - Encounter save side effects (dispense, follow-up, queue removal)
- **Class:** CLINICAL  
- **Module:** outpatient_clinical / orders_medication  
- **Plain-language rule:** On saving an encounter: for each prescription with medicationId, decrement inventory by quantityDispensed; if followUpRequired && followUpDate, create a pending follow-up (assigned to the clinician); remove ALL preconsult entries for that patient; insert encounter dated today (UTC date).  
- **Known issues / gaps:** No allergy check, no interaction check, no stock sufficiency check (see BR-007); not atomic (partial writes possible); removes every queue entry for the patient.

`src/db/offlineSqlEngine.ts:2212-2275`
```ts
  public createEncounter(
    encounterData: Omit<ClinicalEncounter, 'id' | 'date'>
  ): ClinicalEncounter {
    const newEncounter: ClinicalEncounter = {
      ...encounterData,
      id: `enc-${Date.now()}`,
      date: new Date().toISOString().split('T')[0],
    };

    // Auto decrement inventory items
    for (const rx of encounterData.prescriptions) {
      if (rx.medicationId) {
        this.decrementInventory(rx.medicationId, rx.quantityDispensed);
      }
    }

    // Auto schedule follow up if required
    if (encounterData.followUpRequired && encounterData.followUpDate) {
      const patient = this.state.patients.find((p) => p.id === encounterData.patientId);
      const newFollowUp: FollowUpRecord = {
        id: `fu-${Date.now()}`,
        patientId: encounterData.patientId,
        patientName: encounterData.patientName,
        patientPhone: patient?.phone || '',
        encounterId: newEncounter.id,
        dueDate: encounterData.followUpDate,
        reason: encounterData.followUpReason || 'Routine clinical follow-up',
        assignedStaff: encounterData.clinicianName,
        status: 'pending',
        contactNotes: ['Scheduled during encounter'],
      };
      this.state.followups.unshift(newFollowUp);

      this.logChange(
        'follow_up_records',
        newFollowUp.id,
        'INSERT',
        `Follow-up scheduled for ${newFollowUp.patientName} (Due: ${newFollowUp.dueDate})`,
        newFollowUp,
        this.generateFollowUpInsertPgSql(newFollowUp)
      );
    }

    // Remove patient from active preconsult queue
    this.state.preconsults = this.state.preconsults.filter(
      (pc) => pc.patientId !== encounterData.patientId
    );

    this.state.encounters.unshift(newEncounter);

    this.logChange(
      'clinical_encounters',
      newEncounter.id,
      'INSERT',
      `Clinical encounter: ${newEncounter.patientName} — Dx: ${newEncounter.primaryDiagnosis}`,
      newEncounter,
      this.generateEncounterPgSql(newEncounter)
    );

    this.saveState();
    this.logActivity('CREATE_ENCOUNTER', `Saved clinical encounter for ${newEncounter.patientName} (Diagnosis: ${newEncounter.primaryDiagnosis})`, newEncounter.patientId);
    return newEncounter;
  }

```

## BR-007 - Inventory decrement and restock
- **Class:** CLINICAL  
- **Module:** orders_medication (pharmacy)  
- **Plain-language rule:** Decrement: stock = max(0, stock - qty); logs sync + audit 'DISPENSE_INVENTORY'. Restock: match by name (case-insensitive) AND batchNumber; if found add quantity and OVERWRITE expiryDate; else new item.  
- **Known issues / gaps:** BUG/RISK: silently clamps to 0 so over-dispensing is invisible; no block on expired batches; FEFO exists only as a display sort (PharmacyInventory.tsx:46-74), NOT enforced at dispense; restock overwrites expiry of an existing batch. Low-stock = stock <= minThreshold (PharmacyInventory.tsx:78).

`src/db/offlineSqlEngine.ts:2281-2332`
```ts
  public decrementInventory(itemId: string, quantity: number) {
    const item = this.state.inventory.find((i) => i.id === itemId);
    if (item) {
      item.stockQuantity = Math.max(0, item.stockQuantity - quantity);
      this.logChange(
        'inventory_items',
        item.id,
        'UPDATE',
        `Van pharmacy dispense: Deducted ${quantity} ${item.unit} of ${item.name} (Remaining: ${item.stockQuantity})`,
        { itemId: item.id, deducted: quantity, newStock: item.stockQuantity, batchNumber: item.batchNumber },
        this.generateInventoryUpdatePgSql(item)
      );
      this.saveState();
      this.logActivity('DISPENSE_INVENTORY', `Dispensed ${quantity} ${item.unit} of ${item.name} (Batch: ${item.batchNumber})`);
    }
  }

  public restockInventory(itemData: Omit<InventoryItem, 'id'>) {
    const existing = this.state.inventory.find(
      (i) => i.name.toLowerCase() === itemData.name.toLowerCase() && i.batchNumber === itemData.batchNumber
    );
    if (existing) {
      existing.stockQuantity += itemData.stockQuantity;
      existing.expiryDate = itemData.expiryDate;
      this.logChange(
        'inventory_items',
        existing.id,
        'UPDATE',
        `Van pharmacy restocked: ${existing.name} (+${itemData.stockQuantity} ${existing.unit})`,
        existing,
        this.generateInventoryUpdatePgSql(existing)
      );
      this.logActivity('RESTOCK_INVENTORY', `Restocked ${itemData.stockQuantity} ${existing.unit} of ${existing.name} (Batch: ${existing.batchNumber})`);
    } else {
      const newItem: InventoryItem = {
        ...itemData,
        id: `inv-${Date.now()}`,
      };
      this.state.inventory.push(newItem);
      this.logChange(
        'inventory_items',
        newItem.id,
        'INSERT',
        `New pharmacy inventory item added: ${newItem.name} (${newItem.stockQuantity} ${newItem.unit})`,
        newItem,
        this.generateInventoryInsertPgSql(newItem)
      );
      this.logActivity('RESTOCK_INVENTORY', `Added new inventory item: ${newItem.name} (${newItem.stockQuantity} ${newItem.unit})`);
    }
    this.saveState();
  }

```

## BR-008 - Prescription suggestion / dosing helper (weight-based regimens)
- **Class:** CLINICAL  
- **Module:** orders_medication  
- **Plain-language rule:** Default weight when unrecorded: <=1y 8kg; <=5y age*2+8; <12y min(38, age*3+3); else 70 (male) / 65. Paediatric = age<12 OR weight<40. Per-drug regimens (artemether-lumefantrine weight bands, paracetamol, amoxicillin 35 mg/kg/day, ORS, metformin & amlodipine contraindicated <18, salbutamol...) with fixed quantities, frequencies and durations, matched by substring of item name/category.  
- **Known issues / gaps:** ALL DOSING LIVES IN THE UI (no server-side guard). Matched by free-text name => wrong drug can match. Needs pharmacist/clinician sign-off; port exactly, then add max-dose guards as configurable placeholders (CLINICAL_REVIEW_TODO).

`src/components/PrescriptionHelper.tsx:80-300`
```ts
  // Default weight calculation if unrecorded:
  // Pediatric standard: 0-1y: ~8kg, 1-5y: (age*2)+8, 6-12y: (age*3)+3, Adults: female ~65kg, male ~70kg
  const defaultWeight = useMemo(() => {
    if (initialWeight && initialWeight > 0) return initialWeight;
    if (patientAge <= 1) return 8;
    if (patientAge <= 5) return patientAge * 2 + 8;
    if (patientAge < 12) return Math.min(38, patientAge * 3 + 3);
    return patientGender === 'male' ? 70 : 65;
  }, [initialWeight, patientAge, patientGender]);

  const [currentWeight, setCurrentWeight] = useState<number>(defaultWeight);
  const [selectedFilterCategory, setSelectedFilterCategory] = useState<string>('all');
  const [appliedItemIds, setAppliedItemIds] = useState<Set<string>>(new Set());
  const [isExpanded, setIsExpanded] = useState<boolean>(true);

  const isPediatric = patientAge < 12 || currentWeight < 40;

  // Generate standardized dosage suggestions based on weight, age, and local SQLite stock
  const suggestions: CalculatedPrescriptionSuggestion[] = useMemo(() => {
    return inventory.map((item) => {
      const name = item.name.toLowerCase();
      const cat = item.category.toLowerCase();
      let suitable = true;
      let dosage = '500mg';
      let frequency = t.freqTDS;
      let durationDays = 5;
      let quantityDispensed = 10;
      let instructions = 'Take after meals with water.';
      let formulaReason = 'Standard clinical dose';
      let warningNote: string | undefined = undefined;
      let isPediatricRegimen = isPediatric;

      // 1. Artemether + Lumefantrine (Coartem)
      if (name.includes('artemether') || name.includes('coartem') || cat === 'antimalarial') {
        durationDays = 3;
        frequency = '2 times a day (BD)';
        if (currentWeight < 15) {
          dosage = '1 tablet (20/120mg)';
          quantityDispensed = 6;
          formulaReason = `Pediatric Band (<15 kg): 1 tab per dose @ 0h, 8h, 24h, 36h, 48h, 60h (Total 6 tabs)`;
        } else if (currentWeight < 25) {
          dosage = '2 tablets (40/240mg)';
          quantityDispensed = 12;
          formulaReason = `Pediatric Band (15–24 kg): 2 tabs per dose @ 0h, 8h, 24h, 36h, 48h, 60h (Total 12 tabs)`;
        } else if (currentWeight < 35) {
          dosage = '3 tablets (60/360mg)';
          quantityDispensed = 18;
          formulaReason = `Adolescent Band (25–34 kg): 3 tabs per dose @ 0h, 8h, 24h, 36h, 48h, 60h (Total 18 tabs)`;
        } else {
          dosage = '4 tablets (80/480mg)';
          quantityDispensed = 24;
          formulaReason = `Adult Band (≥35 kg): 4 tabs per dose @ 0h, 8h, 24h, 36h, 48h, 60h (Total 24 tabs)`;
          isPediatricRegimen = false;
        }
        instructions = 'Take with milk or fatty meal for optimal absorption. Finish full 3-day course.';
      }

      // 2. Paracetamol 500mg
      else if (name.includes('paracetamol') || name.includes('acetaminophen') || cat === 'analgesic') {
        durationDays = 3;
        if (isPediatric) {
          const doseMg = Math.round(currentWeight * 13.5);
          if (currentWeight < 20) {
            dosage = '250mg (1/2 tablet)';
            quantityDispensed = 10;
            instructions = 'Dissolve 1/2 tablet in water or crush with food every 8 hours for fever/pain.';
          } else {
            dosage = '375mg - 500mg (1 tablet)';
            quantityDispensed = 12;
            instructions = 'Take 1 tablet every 8 hours with water. Do not exceed 4 tablets in 24 hours.';
          }
          frequency = '3 times a day (TDS)';
          formulaReason = `Pediatric Dosing: 10–15 mg/kg per dose (~${doseMg}mg based on ${currentWeight} kg)`;
        } else {
          dosage = '500mg - 1000mg (1-2 tabs)';
          frequency = '3 times a day (TDS)';
          durationDays = 5;
          quantityDispensed = 15;
          instructions = 'Take 1-2 tablets every 6-8 hours with water after meals as needed. Max 4000mg/day.';
          formulaReason = `Adult Standard: 500–1000mg TDS PRN for acute pain or pyrexia`;
          isPediatricRegimen = false;
        }
      }

      // 3. Amoxicillin 500mg
      else if (name.includes('amoxicillin') || cat === 'antibiotic') {
        durationDays = 5;
        frequency = '3 times a day (TDS)';
        if (isPediatric) {
          const doseMg = Math.round((currentWeight * 35) / 3);
          if (currentWeight < 25) {
            dosage = '250mg (1/2 tablet)';
            quantityDispensed = 10;
            instructions = 'Take 1/2 tablet every 8 hours with clean water. Complete the entire 5-day course.';
          } else {
            dosage = '500mg (1 tablet)';
            quantityDispensed = 15;
            instructions = 'Take 1 tablet every 8 hours with clean water. Do not stop early.';
          }
          formulaReason = `Pediatric: 35 mg/kg/day divided in 3 doses (~${doseMg}mg TDS for ${currentWeight} kg)`;
        } else {
          dosage = '500mg (1 tablet)';
          durationDays = 7;
          quantityDispensed = 21;
          instructions = 'Take 1 tablet every 8 hours with water. Finish all 21 tablets even if feeling recovered.';
          formulaReason = `Adult Standard: 500mg TDS for 7-day therapeutic respiratory/bacterial coverage`;
          isPediatricRegimen = false;
        }
      }

      // 4. Oral Rehydration Salts (ORS)
      else if (name.includes('rehydration') || name.includes('ors') || cat === 'supplies') {
        durationDays = 3;
        frequency = 'As needed for hydration';
        if (isPediatric) {
          dosage = '1 sachet / 1 Litre solution';
          quantityDispensed = 3;
          instructions = 'Dissolve 1 sachet in exactly 1L clean water. Sip 100-200 mL after each loose stool.';
          formulaReason = `WHO Pediatric ORS Protocol: 50–100 mL/kg over 4h + replace ongoing fluid losses`;
        } else {
          dosage = '1 sachet / 1 Litre solution';
          quantityDispensed = 6;
          instructions = 'Dissolve 1 sachet per 1L drinking water. Drink 200-400 mL after each loose stool.';
          formulaReason = `Adult Rehydration: Maintain volume balance and replace sodium/potassium`;
          isPediatricRegimen = false;
        }
      }

      // 5. Metformin 500mg
      else if (name.includes('metformin') || cat === 'antidiabetic') {
        if (patientAge < 18) {
          suitable = false;
          warningNote = t.contraindicatedChild;
          dosage = 'Contraindicated';
          quantityDispensed = 0;
          instructions = 'Specialist referral required for pediatric diabetes.';
          formulaReason = 'Not approved for routine mobile field clinic pediatric use';
        } else {
          dosage = '500mg (1 tablet)';
          frequency = '2 times a day (BD)';
          durationDays = 30;
          quantityDispensed = 60;
          instructions = 'Take with or immediately after morning and evening meals to minimize GI upset.';
          formulaReason = `Adult T2DM Starter: 500mg BD with meals. Titrate based on fasting glucose`;
          isPediatricRegimen = false;
        }
      }

      // 6. Amlodipine 5mg
      else if (name.includes('amlodipine') || cat === 'antihypertensive') {
        if (patientAge < 18) {
          suitable = false;
          warningNote = t.contraindicatedChild;
          dosage = 'Contraindicated';
          quantityDispensed = 0;
          instructions = 'Specialist referral required for pediatric hypertension.';
          formulaReason = 'Not indicated for routine pediatric patients in mobile outreach';
        } else {
          dosage = '5mg (1 tablet)';
          frequency = 'Once daily (OD)';
          durationDays = 30;
          quantityDispensed = 30;
          instructions = 'Take 1 tablet every morning with water. Monitor blood pressure at next stop.';
          formulaReason = `Adult Stage 1-2 HTN: Standard initial monotherapy dose 5mg OD`;
          isPediatricRegimen = false;
        }
      }

      // 7. Salbutamol Inhaler 100mcg
      else if (name.includes('salbutamol') || cat === 'respiratory') {
        dosage = '1 - 2 puffs (100-200mcg)';
        frequency = 'As needed for wheezing (PRN)';
        durationDays = 30;
        quantityDispensed = 1;
        if (isPediatric) {
          instructions = 'Shake inhaler. Administer 1 puff via pediatric spacer chamber when breathless or wheezing.';
          formulaReason = `Pediatric Bronchospasm: 100mcg per puff with spacer PRN (max 4-6x daily)`;
        } else {
          instructions = 'Shake inhaler. Inhale 1-2 puffs deeply when short of breath. Repeat after 4 hours if needed.';
          formulaReason = `Adult Bronchospasm: 1-2 actuations PRN for acute bronchoconstriction`;
          isPediatricRegimen = false;
        }
      }

      // 8. Generic / Other stocked items
      else {
        dosage = isPediatric ? '1/2 tablet' : '1 tablet';
        frequency = t.freqTDS;
        durationDays = 5;
        quantityDispensed = isPediatric ? 8 : 15;
        instructions = 'Take with water after meals as directed.';
        formulaReason = `Estimated from unit stock: ${item.form} (${item.unit})`;
      }

      return {
        item,
        suitable,
        dosage,
        frequency,
        durationDays,
        quantityDispensed,
        instructions,
        formulaReason,
        warningNote,
        isPediatricRegimen,
      };
    });
  }, [inventory, currentWeight, patientAge, isPediatric, t]);

  const filteredSuggestions = useMemo(() => {
    if (selectedFilterCategory === 'all') return suggestions;
    return suggestions.filter((s) => s.item.category.toLowerCase() === selectedFilterCategory.toLowerCase());
  }, [suggestions, selectedFilterCategory]);

  const uniqueCategories = useMemo(() => {
    const set = new Set<string>();
    inventory.forEach((i) => set.add(i.category));
    return Array.from(set);
  }, [inventory]);

  const handleApply = (sug: CalculatedPrescriptionSuggestion) => {
```

## BR-009 - Paediatric dose calculator
- **Class:** CLINICAL  
- **Module:** orders_medication  
- **Plain-language rule:** mg = weightKg * mgPerKg; ml = mg / concentration if concentration given.  
- **Known issues / gaps:** No validation (weight<=0, NaN, max single/daily dose cap). Rounding not applied.

`src/db/offlineSqlEngine.ts:3598-3602`
```ts
  public calculatePediatricDose(weightKg: number, mgPerKg: number, concentrationMgPerMl?: number): { mg: number, ml?: number } {
    const mg = weightKg * mgPerKg;
    const ml = concentrationMgPerMl ? mg / concentrationMgPerMl : undefined;
    return { mg, ml };
  }
```

## BR-010 - Invoice and payment ledger
- **Class:** CLINICAL-BILLING  
- **Module:** revenue_cycle  
- **Plain-language rule:** Invoice id = 'INV-2026-' + (count+81, zero-padded 3). Payment id = 'PAY-2026-' + (count+101). Recording a payment subtracts amount from invoice balanceDue; balance<=0 => status 'paid' and balance clamped to 0, else 'partial'.  
- **Known issues / gaps:** BUG: ids from array length (collide, year hard-coded); overpayment accepted silently; payment for unknown invoice is still recorded; negative/zero amounts not rejected; no idempotency; invoice mutated in place; no payer split here (payer split exists only as PEC consumption BR-014).

`src/db/offlineSqlEngine.ts:3282-3314`
```ts
  public createInvoice(invoice: Omit<BillingInvoice, 'id'>): BillingInvoice {
    const existing = this.getInvoices();
    const newInvoice: BillingInvoice = { ...invoice, id: `INV-2026-${String(existing.length + 81).padStart(3, '0')}` };
    this.state.invoices = [newInvoice, ...existing];
    this.saveState();
    this.logActivity('CREATE_INVOICE', `Created invoice ${newInvoice.id} for ${invoice.patientName} (${invoice.totalAmount.toLocaleString()} XAF)`, newInvoice.id);
    return newInvoice;
  }

  public recordPayment(payment: Omit<PaymentTransaction, 'id' | 'timestamp'>): PaymentTransaction {
    const existingPayments = this.getPayments();
    const newPayment: PaymentTransaction = { 
      ...payment, 
      id: `PAY-2026-${String(existingPayments.length + 101).padStart(3, '0')}`, 
      timestamp: new Date().toISOString() 
    };
    this.state.payments = [newPayment, ...existingPayments];
    
    // Update invoice balance
    const inv = this.getInvoices().find(i => i.id === payment.invoiceId);
    if (inv) {
      inv.balanceDue -= payment.amount;
      if (inv.balanceDue <= 0) {
        inv.status = 'paid';
        inv.balanceDue = 0;
      } else {
        inv.status = 'partial';
      }
    }
    this.saveState();
    this.logActivity('RECORD_PAYMENT', `Recorded ${payment.amount.toLocaleString()} XAF payment (${payment.provider || payment.method}) for ${payment.invoiceId}`, newPayment.id);
    return newPayment;
  }
```

## BR-011 - Inpatient admission, discharge and bed state machine
- **Class:** CLINICAL  
- **Module:** inpatient_acute  
- **Plain-language rule:** Admit: creates admission status 'admitted'; target bed -> 'occupied' with currentAdmissionId. Discharge: admission -> 'discharged' (+date, summary); bed -> 'cleaning'. markBedClean: bed -> 'available'. Bed states observed: available, occupied, cleaning.  
- **Known issues / gaps:** No check that bed is available or patient already admitted; discharge has no financial clearance check; no bed history, transfers, attending physician or care team stored; bed state transitions are not validated.

`src/db/offlineSqlEngine.ts:3420-3494`
```ts
  public admitPatient(admission: Omit<InpatientAdmission, 'id' | 'status'>): InpatientAdmission {
    const newAdmission: InpatientAdmission = {
      ...admission,
      id: `adm-${Date.now()}`,
      status: 'admitted',
    };
    this.state.admissions = [newAdmission, ...this.getAdmissions()];

    // Update bed status
    const beds = [...this.getBeds()];
    const bedIdx = beds.findIndex((b) => b.id === admission.bedId);
    if (bedIdx !== -1) {
      beds[bedIdx] = {
        ...beds[bedIdx],
        status: 'occupied',
        currentAdmissionId: newAdmission.id,
      };
      this.state.beds = beds;
    }
    this.saveState();
    this.logActivity(
      'CREATE_ENCOUNTER',
      `Admitted inpatient ${admission.patientName} to bed ${admission.bedId} (${admission.provisionalDiagnosis})`,
      admission.patientId
    );
    return newAdmission;
  }

  public dischargePatient(admissionId: string, summary: string) {
    const admissions = [...this.getAdmissions()];
    const admIdx = admissions.findIndex((a) => a.id === admissionId);
    if (admIdx !== -1) {
      const adm = {
        ...admissions[admIdx],
        status: 'discharged' as const,
        dischargeDate: new Date().toISOString(),
        summary,
      };
      admissions[admIdx] = adm;
      this.state.admissions = admissions;

      const beds = [...this.getBeds()];
      const bedIdx = beds.findIndex((b) => b.id === adm.bedId);
      if (bedIdx !== -1) {
        beds[bedIdx] = {
          ...beds[bedIdx],
          status: 'cleaning',
          currentAdmissionId: undefined,
        };
        this.state.beds = beds;
      }
      this.logActivity(
        'UPDATE_PATIENT',
        `Discharged inpatient ${adm.patientName} from bed ${adm.bedId}: ${summary}`,
        adm.patientId
      );
    }
    this.saveState();
  }

  public markBedClean(bedId: string): boolean {
    const beds = [...this.getBeds()];
    const idx = beds.findIndex((b) => b.id === bedId);
    if (idx === -1) return false;
    beds[idx] = {
      ...beds[idx],
      status: 'available',
      currentAdmissionId: undefined,
    };
    this.state.beds = beds;
    this.saveState();
    this.logActivity('UPDATE_SYSTEM_CONFIG', `Bed ${beds[idx].label} sanitized and marked available`);
    return true;
  }

```

## BR-012 - Lab order lifecycle
- **Class:** CLINICAL  
- **Module:** diagnostics  
- **Plain-language rule:** Order: accession 'ACC-<year>-<count+81 padded>', specimen status default pending_collection, urgency default routine, status pending. Specimen update: collected => collectedAt + in_progress; received => receivedAt + in_progress; processing => in_progress; notes appended to clinicalIndication. Result: stores results/interpretation/performedBy; verifiedBy defaults to current user or the hard-coded 'Dr. Kwame Mensah, MD'; status completed. Critical flag = any result.flag==='critical' (flag is supplied by the UI, not computed). Cancel: see code.  
- **Known issues / gaps:** BUG: accession from array length; verifier silently defaults to a named demo doctor; no verifier != performer check; reference ranges/flags not computed server-side; result edits after completion not versioned.

`src/db/offlineSqlEngine.ts:3777-3915`
```ts
  public createLabOrder(
    orderData: Omit<LabOrderRequest, 'id' | 'accessionNumber' | 'requestedAt' | 'status'> & {
      requestedAt?: string;
    }
  ): LabOrderRequest {
    const existing = this.getLabOrders();
    const count = existing.length + 80;
    const nextAcc = `ACC-${new Date().getFullYear()}-${String(count + 1).padStart(3, '0')}`;
    const newId = `lab-${Date.now()}-${Math.floor(Math.random() * 1000)}`;

    const newOrder: LabOrderRequest = {
      id: newId,
      accessionNumber: nextAcc,
      patientId: orderData.patientId,
      patientName: orderData.patientName,
      clinicNumber: orderData.clinicNumber,
      testCategory: orderData.testCategory,
      testName: orderData.testName,
      specimenType: orderData.specimenType,
      specimenStatus: orderData.specimenStatus || 'pending_collection',
      urgency: orderData.urgency || 'routine',
      clinicalIndication: orderData.clinicalIndication || '',
      requestedBy: orderData.requestedBy || (this.state.currentUser?.fullName || 'Clinician'),
      requestedAt: orderData.requestedAt || new Date().toISOString(),
      status: 'pending',
    };

    this.state.labOrders = [newOrder, ...existing];
    this.saveState();

    this.logActivity(
      'CREATE_LAB_ORDER',
      `Ordered lab test: ${newOrder.testName} (${newOrder.accessionNumber}) for ${newOrder.patientName}`,
      newOrder.patientId
    );

    return newOrder;
  }

  public updateSpecimenStatus(
    orderId: string,
    status: SpecimenCollectionStatus,
    notes?: string
  ): boolean {
    const orders = [...this.getLabOrders()];
    const index = orders.findIndex((o) => o.id === orderId);
    if (index === -1) return false;

    const order = { ...orders[index] };
    order.specimenStatus = status;

    const now = new Date().toISOString();
    if (status === 'collected' && !order.collectedAt) {
      order.collectedAt = now;
      order.status = 'in_progress';
    } else if (status === 'received' && !order.receivedAt) {
      order.receivedAt = now;
      order.status = 'in_progress';
    } else if (status === 'processing') {
      order.status = 'in_progress';
    }

    if (notes) {
      order.clinicalIndication = `${order.clinicalIndication ? order.clinicalIndication + ' | ' : ''}[Specimen Update: ${notes}]`;
    }

    orders[index] = order;
    this.state.labOrders = orders;
    this.saveState();

    this.logActivity(
      'UPDATE_LAB_ORDER',
      `Specimen ${order.accessionNumber} status updated to ${status}`,
      order.patientId
    );

    return true;
  }

  public recordLabResult(
    orderId: string,
    results: LabResultItem[],
    interpretation: string,
    performedBy: string,
    verifiedBy?: string
  ): boolean {
    const orders = [...this.getLabOrders()];
    const index = orders.findIndex((o) => o.id === orderId);
    if (index === -1) return false;

    const order = { ...orders[index] };
    const now = new Date().toISOString();

    order.results = results;
    order.interpretation = interpretation;
    order.performedBy = performedBy;
    order.verifiedBy = verifiedBy || this.state.currentUser?.fullName || 'Dr. Kwame Mensah, MD';
    order.specimenStatus = 'completed';
    order.status = 'completed';
    order.completedAt = now;

    orders[index] = order;
    this.state.labOrders = orders;
    this.saveState();

    const hasCritical = results.some((r) => r.flag === 'critical');
    this.logActivity(
      'UPDATE_LAB_ORDER',
      `Recorded lab results for ${order.accessionNumber} (${order.testName})${hasCritical ? ' [CRITICAL ABNORMAL]' : ''}`,
      order.patientId
    );

    return true;
  }

  public cancelLabOrder(orderId: string, reason?: string): boolean {
    const orders = [...this.getLabOrders()];
    const index = orders.findIndex((o) => o.id === orderId);
    if (index === -1) return false;

    const order = { ...orders[index] };
    order.status = 'cancelled';
    order.specimenStatus = 'rejected';
    if (reason) {
      order.interpretation = `Order cancelled: ${reason}`;
    }

    orders[index] = order;
    this.state.labOrders = orders;
    this.saveState();

    this.logActivity(
      'DELETE_LAB_ORDER',
      `Cancelled lab order ${order.accessionNumber} (${order.testName})`,
      order.patientId
    );

    return true;
  }
```

## BR-013 - Radiology study lifecycle
- **Class:** CLINICAL  
- **Module:** diagnostics  
- **Plain-language rule:** Order id 'RAD-<year>-<count+41>', status 'ordered'; update with findings+interpretation => 'completed'.  
- **Known issues / gaps:** Only two states; no scheduling/performed/reported/verified; id from array length.

`src/db/offlineSqlEngine.ts:3540-3567`
```ts
  public orderRadiology(study: Omit<RadiologyStudy, 'id' | 'orderedAt' | 'status'>): RadiologyStudy {
    const newStudy: RadiologyStudy = {
      ...study,
      id: `RAD-${new Date().getFullYear()}-${String(this.getRadiologyStudies().length + 41).padStart(3, '0')}`,
      orderedAt: new Date().toISOString(),
      status: 'ordered',
    };
    this.state.radiologyStudies = [newStudy, ...this.getRadiologyStudies()];
    this.saveState();
    this.logActivity('CREATE_LAB_ORDER', `Ordered Radiology Study: ${study.type.toUpperCase()} (${study.bodyPart})`, study.patientId);
    return newStudy;
  }

  public updateRadiologyStudy(studyId: string, findings: string, interpretation: string): boolean {
    const list = [...this.getRadiologyStudies()];
    const idx = list.findIndex((s) => s.id === studyId);
    if (idx === -1) return false;
    list[idx] = {
      ...list[idx],
      findings,
      interpretation,
      status: 'completed',
    };
    this.state.radiologyStudies = list;
    this.saveState();
    this.logActivity('UPDATE_LAB_ORDER', `Verified Radiology Report ${studyId}: ${interpretation}`, list[idx].patientId);
    return true;
  }
```

## BR-014 - Remote consult (tele-health) request lifecycle
- **Class:** operational  
- **Module:** outpatient_clinical  
- **Plain-language rule:** Create => status 'queued'. Update status among queued|active|completed|canceled with notes/duration.  
- **Known issues / gaps:** Transitions not validated (can go completed -> queued).

`src/db/offlineSqlEngine.ts:3636-3673`
```ts
  public createRemoteConsultRequest(request: Omit<RemoteConsultRequest, 'id' | 'requestedAt' | 'status'>): RemoteConsultRequest {
    const newRequest: RemoteConsultRequest = {
      ...request,
      id: `rc-${Date.now()}`,
      requestedAt: new Date().toISOString(),
      status: 'queued'
    };
    this.state.remoteConsults = [newRequest, ...(this.state.remoteConsults || [])];
    this.saveState();
    return newRequest;
  }

  public updateRemoteConsultStatus(
    id: string,
    status: 'queued' | 'active' | 'completed' | 'canceled',
    notes?: string,
    durationMinutes?: number
  ): boolean {
    const list = [...this.getRemoteConsults()];
    const index = list.findIndex((r) => r.id === id);
    if (index === -1) return false;

    const req = { ...list[index] };
    req.status = status;
    if (notes !== undefined) req.consultationNotes = notes;
    if (durationMinutes !== undefined) req.durationMinutes = durationMinutes;
    if (status === 'completed') req.completedAt = new Date().toISOString();

    list[index] = req;
    this.state.remoteConsults = list;
    this.saveState();

    this.logActivity(
      'UPDATE_SYSTEM_CONFIG',
      `Remote consult ${req.id} for ${req.patientName} status updated to ${status}`
    );
    return true;
  }
```

## BR-015 - Payer conventions and Prise en Charge (letter of guarantee) consumption
- **Class:** CLINICAL-BILLING  
- **Module:** revenue_cycle  
- **Plain-language rule:** PEC number 'PEC-CM-2026-<8840+count+1>' (engine) vs 8841+count+1 (wave1Engine, duplicate implementation). Consumption: consumed = min(ceiling, consumed+amount); status 'exhausted' when consumed>=ceiling.  
- **Known issues / gaps:** Two divergent implementations (engine vs wave1Engine) with different sequence offsets; coveragePct is stored but never applied to an invoice (no payer/patient split calculation exists); expiry not enforced on consumption; no check that service is in coveredServices.

`src/db/offlineSqlEngine.ts:5922-5958`
```ts
  public issueLetterOfGuarantee(
    pec: Omit<LetterOfGuarantee, 'id' | 'pecNumber' | 'consumedAmountXaf' | 'status'>
  ): LetterOfGuarantee {
    const existing = this.getLettersOfGuarantee();
    const newPec: LetterOfGuarantee = {
      ...pec,
      id: `pec-${Date.now()}`,
      pecNumber: `PEC-CM-2026-${8840 + existing.length + 1}`,
      consumedAmountXaf: 0,
      status: 'active',
    };
    this.state.lettersOfGuarantee = [newPec, ...existing];
    this.saveState();
    this.logActivity(
      'ISSUE_PRISE_EN_CHARGE',
      `Issued Prise en Charge ${newPec.pecNumber} (${newPec.ceilingAmountXaf.toLocaleString()} XAF ceiling) for ${newPec.patientName}`,
      newPec.patientId
    );
    return newPec;
  }

  public consumePriseEnChargeAmount(pecId: string, amountXaf: number): boolean {
    const list = [...this.getLettersOfGuarantee()];
    const idx = list.findIndex((p) => p.id === pecId);
    if (idx === -1) return false;

    const item = { ...list[idx] };
    item.consumedAmountXaf = Math.min(item.ceilingAmountXaf, item.consumedAmountXaf + amountXaf);
    if (item.consumedAmountXaf >= item.ceilingAmountXaf) {
      item.status = 'exhausted';
    }
    list[idx] = item;
    this.state.lettersOfGuarantee = list;
    this.saveState();
    return true;
  }

```

`src/db/wave1Engine.ts:89-126`
```ts
export function issueLetterOfGuaranteeRecord(
  list: LetterOfGuarantee[],
  input: {
    conventionId: string;
    payerName: string;
    patientId: string;
    patientName: string;
    coveragePct: number;
    ceilingAmountXaf: number;
    issuedAt: string;
    expiresAt: string;
    coveredServices: LetterOfGuarantee['coveredServices'];
    authorizedBy: string;
    diagnosisCode?: string;
    notes?: string;
  }
): LetterOfGuarantee {
  const seq = 8841 + list.length + 1;
  const record: LetterOfGuarantee = {
    id: `pec-${Date.now()}`,
    pecNumber: `PEC-CM-2026-${seq}`,
    patientId: input.patientId,
    patientName: input.patientName,
    payerName: input.payerName,
    conventionId: input.conventionId,
    coveragePct: input.coveragePct,
    ceilingAmountXaf: input.ceilingAmountXaf,
    consumedAmountXaf: 0,
    coveredServices: [...input.coveredServices],
    issuedAt: input.issuedAt,
    expiresAt: input.expiresAt,
    authorizedBy: input.authorizedBy,
    diagnosisCode: input.diagnosisCode,
    status: 'active',
    notes: input.notes,
  };
  return record;
}
```

## BR-016 - Cashier shift open/close reconciliation
- **Class:** CLINICAL-BILLING  
- **Module:** revenue_cycle  
- **Plain-language rule:** Open: code 'CSH-<yyyymmdd>-<seq>', expectedClosingCash = openingFloat. Close: expected = expectedClosingCash ?? (float + cashCollected - refunds); variance = counted - expected; status closed_balanced if 0 else closed_variance; supervisor sign-off recorded.  
- **Known issues / gaps:** cashCollected is never incremented by recordPayment (BR-010) so expected cash does not reflect real payments; mobile-money and PEC totals never updated; allows multiple open shifts per cashier; default cashierId 'emp-06'.

`src/db/wave1Engine.ts:128-179`
```ts
export function openCashierShiftRecord(
  list: CashierShiftRecord[],
  input: {
    cashierId?: string;
    cashierName: string;
    deskName: string;
    openingFloatXaf: number;
    notes?: string;
  }
): CashierShiftRecord {
  const now = new Date();
  const datePart = now.toISOString().slice(0, 10).replace(/-/g, '');
  const seq = String(list.length + 1).padStart(2, '0');
  return {
    id: `shift-csh-${Date.now()}`,
    shiftCode: `CSH-${datePart}-${seq}`,
    cashierId: input.cashierId || 'emp-06',
    cashierName: input.cashierName,
    deskName: input.deskName,
    openedAt: now.toISOString(),
    status: 'open',
    openingFloatXaf: input.openingFloatXaf,
    cashCollectedXaf: 0,
    mtnMomoCollectedXaf: 0,
    orangeMoneyCollectedXaf: 0,
    insurancePecVouchersXaf: 0,
    refundsDisbursedXaf: 0,
    expectedClosingCashXaf: input.openingFloatXaf,
    notes: input.notes,
  };
}

export function closeCashierShiftRecord(
  shift: CashierShiftRecord,
  countedPhysicalCashXaf: number,
  supervisorSignOff: string,
  notes?: string
): CashierShiftRecord {
  const expected =
    shift.expectedClosingCashXaf ??
    shift.openingFloatXaf + shift.cashCollectedXaf - shift.refundsDisbursedXaf;
  const varianceXaf = countedPhysicalCashXaf - expected;
  return {
    ...shift,
    closedAt: new Date().toISOString(),
    countedPhysicalCashXaf,
    varianceXaf,
    supervisorSignOff,
    status: varianceXaf === 0 ? 'closed_balanced' : 'closed_variance',
    notes: notes || shift.notes,
  };
}
```

`src/db/offlineSqlEngine.ts:5967-6030`
```ts
  public openCashierShift(data: {
    cashierName: string;
    deskName: string;
    openingFloatXaf: number;
    notes?: string;
  }): CashierShiftRecord {
    const existing = this.getCashierShifts();
    const now = new Date();
    const dateCode = now.toISOString().slice(0, 10).replace(/-/g, '');
    const newShift: CashierShiftRecord = {
      id: `shift-csh-${Date.now()}`,
      shiftCode: `CSH-${dateCode}-${String(existing.length + 1).padStart(2, '0')}`,
      cashierId: this.state.currentUser?.id || 'emp-06',
      cashierName: data.cashierName,
      deskName: data.deskName,
      openedAt: now.toISOString(),
      status: 'open',
      openingFloatXaf: data.openingFloatXaf,
      cashCollectedXaf: 0,
      mtnMomoCollectedXaf: 0,
      orangeMoneyCollectedXaf: 0,
      insurancePecVouchersXaf: 0,
      refundsDisbursedXaf: 0,
      expectedClosingCashXaf: data.openingFloatXaf,
      notes: data.notes,
    };
    this.state.cashierShifts = [newShift, ...existing];
    this.saveState();
    this.logActivity(
      'OPEN_CASHIER_SHIFT',
      `Opened cashier shift ${newShift.shiftCode} at ${newShift.deskName} with float ${newShift.openingFloatXaf.toLocaleString()} XAF`
    );
    return newShift;
  }

  public closeCashierShift(
    shiftId: string,
    countedPhysicalCashXaf: number,
    supervisorSignOff: string,
    notes?: string
  ): CashierShiftRecord | null {
    const shifts = [...this.getCashierShifts()];
    const idx = shifts.findIndex((s) => s.id === shiftId);
    if (idx === -1) return null;

    const current = { ...shifts[idx] };
    const variance = countedPhysicalCashXaf - current.expectedClosingCashXaf;
    current.closedAt = new Date().toISOString();
    current.countedPhysicalCashXaf = countedPhysicalCashXaf;
    current.varianceXaf = variance;
    current.status = variance === 0 ? 'closed_balanced' : 'closed_variance';
    current.supervisorSignOff = supervisorSignOff;
    if (notes) current.notes = notes;

    shifts[idx] = current;
    this.state.cashierShifts = shifts;
    this.saveState();
    this.logActivity(
      'CLOSE_CASHIER_SHIFT',
      `Closed cashier shift ${current.shiftCode} (Counted: ${countedPhysicalCashXaf.toLocaleString()} XAF, Variance: ${variance.toLocaleString()} XAF)`
    );
    return current;
  }

```

## BR-017 - Cameroon payroll calculation (CNPS, IRPP, CAC, CFC, RAV, TDL)
- **Class:** CLINICAL-BILLING (money; statutory)  
- **Module:** workforce  
- **Plain-language rule:** Gross = base + on-call + clinical-risk + transport/housing. CNPS base capped at 750,000: employee PVID 4.2%; employer family 7%, PVID 4.2%, work injury 1.75% (uncapped). IRPP on (gross*0.7 - PVID - 41,667) with brackets 10%/15%/25%/35% (thresholds 166,667/250,000/416,667), only if gross>62,000. CAC 10% of IRPP; CFC 1% gross; RAV 4,550/1,950/750 by gross band; TDL 1,500 (>=300k) else 750. Net = max(0, gross - deductions). Slip number 'PAIE-CM-<period>-<seq>', status 'approved', dipeDeclared always true.  
- **Known issues / gaps:** Rates are hard-coded and described as 'simplified' in code; must be configurable and reviewed by a payroll/legal expert; dipeDeclared set true without any DIPE submission.

`src/db/wave1SeedData.ts:22-93`
```ts
// --- Cameroon Statutory Payroll Calculator (CNPS + IRPP + CAC + CFC + RAV + TDL) ---
export function calculateCameroonPayroll(
  baseSalaryXaf: number,
  onCallAllowanceXaf: number,
  clinicalRiskAllowanceXaf: number,
  transportHousingAllowanceXaf: number
) {
  const grossSalaryXaf =
    baseSalaryXaf +
    onCallAllowanceXaf +
    clinicalRiskAllowanceXaf +
    transportHousingAllowanceXaf;

  // CNPS ceiling in Cameroon is 750,000 XAF / month
  const cnpsPensionableBase = Math.min(grossSalaryXaf, 750000);
  const cnpsPvidEmployeeXaf = Math.round(cnpsPensionableBase * 0.042); // 4.2% employee PVID (max 31,500 XAF)

  // Employer CNPS: 7.0% Family Allowances (capped) + 4.2% PVID (capped) + 1.75% Work Injury (uncapped)
  const cnpsFamilyAllowanceEmployerXaf = Math.round(cnpsPensionableBase * 0.07);
  const cnpsPvidEmployerXaf = Math.round(cnpsPensionableBase * 0.042);
  const cnpsWorkInjuryEmployerXaf = Math.round(grossSalaryXaf * 0.0175);
  const totalEmployerCnpsXaf =
    cnpsFamilyAllowanceEmployerXaf + cnpsPvidEmployerXaf + cnpsWorkInjuryEmployerXaf;

  // Cameroon progressive IRPP (simplified monthly effective brackets after 30% abatement & CNPS deduction)
  const taxableAfterAbatement = Math.max(
    0,
    grossSalaryXaf * 0.7 - cnpsPvidEmployeeXaf - 41667
  );
  let irppTaxXaf = 0;
  if (grossSalaryXaf > 62000) {
    if (taxableAfterAbatement <= 166667) {
      irppTaxXaf = Math.round(taxableAfterAbatement * 0.1);
    } else if (taxableAfterAbatement <= 250000) {
      irppTaxXaf = Math.round(16667 + (taxableAfterAbatement - 166667) * 0.15);
    } else if (taxableAfterAbatement <= 416667) {
      irppTaxXaf = Math.round(29167 + (taxableAfterAbatement - 250000) * 0.25);
    } else {
      irppTaxXaf = Math.round(70834 + (taxableAfterAbatement - 416667) * 0.35);
    }
  }
  const cacSurtaxXaf = Math.round(irppTaxXaf * 0.1); // 10% Centimes Additionnels Communaux
  const creditFoncierEmployeeXaf = Math.round(grossSalaryXaf * 0.01); // 1% CFC
  const ravTaxXaf = grossSalaryXaf >= 300000 ? 4550 : grossSalaryXaf >= 100000 ? 1950 : 750;
  const tdlTaxXaf = grossSalaryXaf >= 300000 ? 1500 : 750;

  const totalEmployeeDeductionsXaf =
    cnpsPvidEmployeeXaf +
    irppTaxXaf +
    cacSurtaxXaf +
    creditFoncierEmployeeXaf +
    ravTaxXaf +
    tdlTaxXaf;

  const netPayableXaf = Math.max(0, grossSalaryXaf - totalEmployeeDeductionsXaf);

  return {
    grossSalaryXaf,
    cnpsPvidEmployeeXaf,
    irppTaxXaf,
    cacSurtaxXaf,
    creditFoncierEmployeeXaf,
    ravTaxXaf,
    tdlTaxXaf,
    totalEmployeeDeductionsXaf,
    cnpsFamilyAllowanceEmployerXaf,
    cnpsPvidEmployerXaf,
    cnpsWorkInjuryEmployerXaf,
    totalEmployerCnpsXaf,
    netPayableXaf,
  };
}
```

`src/db/wave1Engine.ts:181-222`
```ts
export function generatePayrollSlipRecord(
  list: PayrollSlipRecord[],
  staff: StaffEmployee,
  input: {
    periodMonth: string;
    cnpsMatricule?: string;
    baseSalaryXaf: number;
    onCallAllowanceXaf: number;
    clinicalRiskAllowanceXaf: number;
    transportHousingAllowanceXaf: number;
    paymentMethod: string;
  }
): PayrollSlipRecord {
  const calc = calculateCameroonPayroll(
    input.baseSalaryXaf,
    input.onCallAllowanceXaf,
    input.clinicalRiskAllowanceXaf,
    input.transportHousingAllowanceXaf
  );
  const seq = String(list.length + 1).padStart(3, '0');
  return {
    id: `pay-slip-${Date.now()}`,
    payslipNumber: `PAIE-CM-${input.periodMonth}-${seq}`,
    employeeId: staff.id,
    employeeNumber: staff.employeeNumber,
    employeeName: staff.fullName,
    role: staff.role,
    department: staff.department,
    contractType: staff.contractType,
    cnpsMatricule: input.cnpsMatricule || `CNPS-CM-${staff.employeeNumber}`,
    periodMonth: input.periodMonth,
    baseSalaryXaf: input.baseSalaryXaf,
    onCallAllowanceXaf: input.onCallAllowanceXaf,
    clinicalRiskAllowanceXaf: input.clinicalRiskAllowanceXaf,
    transportHousingAllowanceXaf: input.transportHousingAllowanceXaf,
    ...calc,
    paymentMethod: input.paymentMethod,
    dipeDeclared: true,
    status: 'approved',
    generatedAt: new Date().toISOString(),
  };
}
```

## BR-018 - Login / authentication (demo)
- **Class:** SECURITY  
- **Module:** platform  
- **Plain-language rule:** login matches INITIAL_USERS by email or MINSANTE id; expected password = emailPrefix+'123' but check is `pass !== expected && pass.length < 4` => ANY password of 4+ characters succeeds. hasClinicalPhiExportPrivilege: saas_admin/admin always true; clinicians map to RBAC matrix role senior_doctor (doctor) or triage_nurse (nurse) and need CLINICAL_PHI_EXPORT allowed (default false).  
- **Known issues / gaps:** SECURITY BUG (demo only, must not reach production): password check is effectively disabled; client-side only; session stored in localStorage; fallback actor 'Dr. Kwame Mensah, MD'.

`src/db/offlineSqlEngine.ts:1966-2056`
```ts
  public hasClinicalPhiExportPrivilege(user?: UserAccount | null): boolean {
    const target = user || this.getCurrentUser();
    if (!target) return false;
    if (target.role === 'saas_admin' || target.role === 'admin') {
      return true;
    }
    const rbacMatrix = this.state.rbacRoles || INITIAL_RBAC_ROLES;
    const roleMap: Record<string, string> = {
      saas_admin: 'super_admin',
      admin: 'facility_director',
      clinician: target.clinicianRole === 'nurse' ? 'triage_nurse' : 'senior_doctor',
    };
    const matrixKey = roleMap[target.role] || '';
    const matrixEntry = rbacMatrix.find((r) => r.roleKey === matrixKey);
    return Boolean(
      matrixEntry?.permissions.some((p) => p.code === 'CLINICAL_PHI_EXPORT' && p.allowed)
    );
  }
  
  public getUsers(): UserAccount[] {
    const rawUsers = this.state.users || INITIAL_USERS;
    return rawUsers.map((u) => {
      const init = INITIAL_USERS.find((iu) => iu.id === u.id);
      if (init?.biometricCredentials && (!u.biometricCredentials || u.biometricCredentials.length === 0)) {
        return { ...u, biometricCredentials: init.biometricCredentials };
      }
      return u;
    });
  }

  public login(
    email: string,
    password: string,
    rememberMe: boolean = false
  ): { success: boolean; user?: UserAccount; error?: string } {
    const cleanEmail = email.trim().toLowerCase();
    const cleanPass = password.trim();

    if (!cleanEmail) {
      return { success: false, error: 'Email or MINSANTE Professional ID is required.' };
    }
    if (!cleanPass) {
      return { success: false, error: 'Password is required.' };
    }

    const matchedUser = INITIAL_USERS.find(
      (u) =>
        u.email.toLowerCase() === cleanEmail ||
        (u.minSanteId && u.minSanteId.toLowerCase() === cleanEmail)
    );

    if (!matchedUser) {
      return {
        success: false,
        error: 'Account not recognized in local SQLite directory. Use a pre-configured role.',
      };
    }

    const expectedPass = matchedUser.email.split('@')[0] + '123';
    if (cleanPass !== expectedPass && cleanPass.length < 4) {
      return { success: false, error: `Invalid password. Demo password: ${expectedPass}` };
    }

    const sessionUser: UserAccount = {
      ...matchedUser,
      rememberMe,
    };

    this.state.currentUser = sessionUser;
    this.state.rememberMeEmail = rememberMe ? cleanEmail : undefined;

    if (rememberMe) {
      try {
        localStorage.setItem('mobileemr_auth_session', JSON.stringify(sessionUser));
        localStorage.setItem('mobileemr_remember_email', cleanEmail);
      } catch (e) {
        console.error('Storage write error', e);
      }
    } else {
      try {
        localStorage.removeItem('mobileemr_auth_session');
        localStorage.removeItem('mobileemr_remember_email');
      } catch (e) {
        // ignore
      }
    }

    this.saveState();
    this.logActivity('LOGIN', `User logged in from ${sessionUser.facilityName}`);
    return { success: true, user: sessionUser };
  }
```

## BR-019 - Sync queue ("PostgreSQL sync") behaviour
- **Class:** DATA-SAFETY  
- **Module:** platform  
- **Plain-language rule:** syncItem: if offline => failed, retryCount+1; else waits 180 ms and marks item 'synced' with a FABRICATED txn id 'PG-TXN-...'; batch sync logs an audit record with endpoint 'postgresql://db.central-health.org:5432/mobileclinic_main'. purgeSyncedItems deletes synced items.  
- **Known issues / gaps:** CRITICAL: no network call exists; data is never sent anywhere yet is marked synced and can be purged. All offline data is browser-only. Replaced by SYNC_PROTOCOL.md.

`src/db/offlineSqlEngine.ts:2448-2536`
```ts
  public async syncItem(id: string): Promise<{ success: boolean; txnId?: string; error?: string }> {
    const item = this.state.changelog.find((c) => c.id === id);
    if (!item) return { success: false, error: 'Item not found in sync queue' };

    item.status = 'syncing';
    this.saveState();

    const isOffline = this.state.isSimulatedOffline || (typeof navigator !== 'undefined' && !navigator.onLine);
    if (isOffline) {
      item.status = 'failed';
      item.lastAttempt = new Date().toISOString();
      item.retryCount += 1;
      item.errorMessage = 'Network connection failed: Mobile clinic uplink offline. Central PostgreSQL host unreachable.';
      this.saveState();
      return { success: false, error: item.errorMessage };
    }

    // Realistic edge network latency simulation
    await new Promise((r) => setTimeout(r, 180));

    const txnId = `PG-TXN-${new Date().toISOString().slice(0, 10).replace(/-/g, '')}-${Math.floor(100000 + Math.random() * 900000)}`;
    item.status = 'synced';
    item.lastAttempt = new Date().toISOString();
    item.errorMessage = undefined;
    item.pgTxnId = txnId;
    this.state.lastSyncTimestamp = new Date().toISOString();
    this.saveState();

    return { success: true, txnId };
  }

  public async syncBatch(
    ids?: string[],
    onProgress?: (current: number, total: number, item: SyncQueueItem) => void
  ): Promise<{ syncedCount: number; failedCount: number; batchId: string; error?: string }> {
    const isOffline = this.state.isSimulatedOffline || (typeof navigator !== 'undefined' && !navigator.onLine);
    if (isOffline) {
      return {
        syncedCount: 0,
        failedCount: ids ? ids.length : this.getPendingSyncCount(),
        batchId: '',
        error: 'Cannot initiate batch sync: Internet uplink is not detected. Please connect to satellite/cellular or disable simulated offline mode.',
      };
    }

    const targetItems = ids
      ? this.state.changelog.filter((c) => ids.includes(c.id))
      : this.state.changelog.filter((c) => c.status === 'pending' || c.status === 'failed');

    if (targetItems.length === 0) {
      return { syncedCount: 0, failedCount: 0, batchId: '' };
    }

    const batchId = `BATCH-${new Date().toISOString().slice(0, 10).replace(/-/g, '')}-${Math.floor(100 + Math.random() * 900)}`;
    const startTime = performance.now();
    let syncedCount = 0;
    let failedCount = 0;

    for (let i = 0; i < targetItems.length; i++) {
      const item = targetItems[i];
      if (onProgress) {
        onProgress(i + 1, targetItems.length, item);
      }
      const res = await this.syncItem(item.id);
      if (res.success) {
        syncedCount++;
      } else {
        failedCount++;
      }
    }

    const durationMs = Math.round(performance.now() - startTime);
    const auditLog: SyncAuditLog = {
      id: `aud-${Date.now()}`,
      timestamp: new Date().toISOString(),
      itemsCount: syncedCount,
      status: failedCount === 0 ? 'success' : syncedCount > 0 ? 'partial' : 'failed',
      batchId,
      serverEndpoint: 'postgresql://db.central-health.org:5432/mobileclinic_main',
      durationMs,
      details: `Replicated ${syncedCount} of ${targetItems.length} records to central PostgreSQL host.`,
    };

    this.state.syncAuditLogs.unshift(auditLog);
    this.state.lastSyncTimestamp = new Date().toISOString();
    this.saveState();

    return { syncedCount, failedCount, batchId };
  }
```

## BR-020 - Data-licensing compensation claims (in-kind and cash)
- **Class:** BILLING  
- **Module:** research_ctms  
- **Plain-language rule:** In-kind: needs accruedCompensationBalanceXaf >= unitValueXaf*quantity; creates a delivery order with random tracking number. Cash: amount>0 and <= balance; deducts balance, increases totalCashDisbursed, writes global audit.  
- **Known issues / gaps:** Balance arithmetic on floats/number; tracking and txn references random; no actual payment rail.

`src/db/offlineSqlEngine.ts:4924-5028`
```ts
  public claimInKindCompensation(
    facilityId: string,
    productId: string,
    quantity: number = 1
  ): { success: boolean; delivery?: InKindDeliveryOrder; error?: string } {
    const agreement = this.getFacilityLicensingAgreement(facilityId);
    const product = IN_KIND_CATALOG.find((p) => p.id === productId);

    if (!product) {
      return { success: false, error: 'Product SKU not found in in-kind catalog.' };
    }

    const totalRequiredValue = product.unitValueXaf * quantity;
    const requiredRecords = product.equivalentRecordVolume * quantity;

    if (agreement.accruedCompensationBalanceXaf < totalRequiredValue) {
      return {
        success: false,
        error: `Insufficient accrued balance. Required: ${totalRequiredValue.toLocaleString()} XAF (${requiredRecords} records), Current balance: ${agreement.accruedCompensationBalanceXaf.toLocaleString()} XAF.`,
      };
    }

    // Deduct balance and create delivery order
    const trackingSeq = Math.floor(10000 + Math.random() * 90000);
    const partnerPrefix = product.partnerId.includes('laborex') ? 'LBX' : product.partnerId.includes('cename') ? 'CNM' : 'BMD';
    const trackingNumber = `${partnerPrefix}-CMR-${trackingSeq}-SHIP`;
    
    const delivery: InKindDeliveryOrder = {
      id: `del-${Date.now()}-${trackingSeq}`,
      agreementId: agreement.id,
      facilityId,
      facilityName: agreement.facilityName,
      productId: product.id,
      productName: product.name,
      partnerName: product.partnerName,
      quantity,
      totalEquivalentValueXaf: totalRequiredValue,
      recordsDeducted: requiredRecords,
      orderedAt: new Date().toISOString(),
      status: 'in_transit',
      trackingNumber,
      estimatedArrival: new Date(Date.now() + 5 * 24 * 60 * 60 * 1000).toISOString(),
    };

    const updatedAgreement: FacilityDataLicensingAgreement = {
      ...agreement,
      accruedCompensationBalanceXaf: agreement.accruedCompensationBalanceXaf - totalRequiredValue,
      totalInKindClaimedValueXaf: agreement.totalInKindClaimedValueXaf + totalRequiredValue,
      deliveries: [delivery, ...agreement.deliveries],
    };

    const agreements = this.getFacilityLicensingAgreements().map((a) => (a.facilityId === facilityId ? updatedAgreement : a));
    this.state.licensingAgreements = agreements;
    this.saveState();

    this.recordGlobalAuditLog({
      actorName: this.state.currentUser?.fullName || 'Hospital Director',
      actorRole: 'Licensing Compensation Administrator',
      actionType: 'CONFIG_UPDATED',
      facilityId,
      facilityName: agreement.facilityName,
      details: `Claimed In-Kind Compensation: ${quantity}x "${product.name}" from ${product.partnerName}. Tracking: ${trackingNumber}. Deducted ${totalRequiredValue.toLocaleString()} XAF.`,
    });

    return { success: true, delivery };
  }

  public claimCashCompensationPayout(
    facilityId: string,
    amountXaf: number,
    payoutMethod: string,
    accountDetails: string
  ): { success: boolean; txnReference?: string; error?: string } {
    const agreement = this.getFacilityLicensingAgreement(facilityId);

    if (amountXaf <= 0 || agreement.accruedCompensationBalanceXaf < amountXaf) {
      return {
        success: false,
        error: `Invalid payout amount. Current available balance: ${agreement.accruedCompensationBalanceXaf.toLocaleString()} XAF.`,
      };
    }

    const txnReference = `PAY-MOMO-${Date.now().toString().slice(-6)}-${Math.floor(100 + Math.random() * 900)}`;

    const updatedAgreement: FacilityDataLicensingAgreement = {
      ...agreement,
      accruedCompensationBalanceXaf: agreement.accruedCompensationBalanceXaf - amountXaf,
      totalCashDisbursedXaf: agreement.totalCashDisbursedXaf + amountXaf,
    };

    const agreements = this.getFacilityLicensingAgreements().map((a) => (a.facilityId === facilityId ? updatedAgreement : a));
    this.state.licensingAgreements = agreements;
    this.saveState();

    this.recordGlobalAuditLog({
      actorName: this.state.currentUser?.fullName || 'Hospital Director',
      actorRole: 'Licensing Financial Controller',
      actionType: 'CONFIG_UPDATED',
      facilityId,
      facilityName: agreement.facilityName,
      details: `Processed cash licensing compensation payout of ${amountXaf.toLocaleString()} XAF via ${payoutMethod.toUpperCase()} (${accountDetails}). TxnRef: ${txnReference}`,
    });

    return { success: true, txnReference };
  }
```

## BR-021 - FHIR dead-letter replay
- **Class:** operational  
- **Module:** research_ctms / interoperability  
- **Plain-language rule:** Replay: parse payload (override allowed) -> if errors or zero records fail; else ingest bundle, mark entry REPLAYED with timestamp. Dismiss => DISMISSED.  
- **Known issues / gaps:** Dedupe by content (skippedDuplicatesCount) lives in ingestFhirR4Bundle (E:4605).

`src/db/offlineSqlEngine.ts:4698-4725`
```ts
  public replayFhirDeadLetter(dlqId: string, overridePayload?: unknown): {
    success: boolean;
    ingestedCount: number;
    skippedDuplicatesCount: number;
    errors: string[];
  } {
    const list = this.state.fhirDeadLetters || [];
    const target = list.find((d) => d.id === dlqId);
    if (!target) {
      return { success: false, ingestedCount: 0, skippedDuplicatesCount: 0, errors: ['Dead-letter entry not found.'] };
    }
    const payloadToReplay = overridePayload ?? target.rawPayload;
    const parsed = clinicalDeidentifier.parseFhirR4BundleToIngestions(payloadToReplay);
    if (parsed.errors.length > 0 || parsed.records.length === 0) {
      return { success: false, ingestedCount: 0, skippedDuplicatesCount: 0, errors: parsed.errors };
    }
    const res = this.ingestFhirR4Bundle(payloadToReplay);
    target.status = 'REPLAYED';
    target.replayedAt = new Date().toISOString();
    this.saveState();
    return {
      success: true,
      ingestedCount: res.ingestedCount,
      skippedDuplicatesCount: res.skippedDuplicatesCount,
      errors: [],
    };
  }

```

## BR-022 - Versioned form submission
- **Class:** operational  
- **Module:** governance  
- **Plain-language rule:** Locks submission to the form's current version; stores values, submitter, hash.  
- **Known issues / gaps:** BUG: unknown patientId silently falls back to the FIRST patient; verificationHash is random hex, not a hash of content; submitter defaults to the demo doctor.

`src/db/offlineSqlEngine.ts:6199-6232`
```ts
  public submitVersionedForm(
    formId: string,
    patientId: string,
    values: Record<string, any>
  ): FormSubmissionRecord | null {
    const form = this.getVersionedForms().find((f) => f.id === formId);
    const patient = this.getPatients().find((p) => p.id === patientId) || this.getPatients()[0];
    if (!form || !patient) return null;

    const existing = this.getFormSubmissions();
    const submission: FormSubmissionRecord = {
      id: `fsub-${Date.now()}`,
      formId: form.id,
      formCode: form.formCode,
      formTitle: form.titleEn,
      lockedVersion: form.version,
      lockedVersionLabel: form.versionLabel,
      patientId: patient.id,
      patientName: patient.fullName,
      submittedBy: this.state.currentUser?.fullName || 'Dr. Kwame Mensah, MD',
      submittedAt: new Date().toISOString(),
      values,
      verificationHash: `SHA256-FRM-${Math.random().toString(16).slice(2, 9).toUpperCase()}`,
    };

    this.state.formSubmissions = [submission, ...existing];
    this.saveState();
    this.logActivity(
      'SUBMIT_VERSIONED_FORM',
      `Saved ${submission.formCode} locked on schema ${submission.lockedVersionLabel} for ${submission.patientName}`,
      patient.id
    );
    return submission;
  }
```

## BR-023 - Server permission map and header auth guard
- **Class:** SECURITY  
- **Module:** platform  
- **Plain-language rule:** ROLE_DEFAULT_PERMISSIONS: saas_admin {RESEARCH_DEID_EXPORT, CLINICAL_PHI_EXPORT, ROTATE_STUDY_SALT, FHIR_INGEST}; admin {RESEARCH_DEID_EXPORT, CLINICAL_PHI_EXPORT, FHIR_INGEST}; clinician {RESEARCH_DEID_EXPORT}; patient {}; fhir_partner {FHIR_INGEST}. Header auth (x-opes-actor-*) allowed unless production/STRICT.  
- **Known issues / gaps:** A hard-coded fallback step-up MFA secret 'OPES-SERVER-KMS-SECRET-2026' exists in this file (secret in source). Header-in-production hole fixed in Task 0 / PR 26. clinician has RESEARCH_DEID_EXPORT by default which conflicts with the decision 'research role required for cross-facility exports'.

`src/middleware/auth.ts:27-34`
```ts
const ROLE_DEFAULT_PERMISSIONS: Record<string, string[]> = {
  saas_admin: ['RESEARCH_DEID_EXPORT', 'CLINICAL_PHI_EXPORT', 'ROTATE_STUDY_SALT', 'FHIR_INGEST'],
  admin: ['RESEARCH_DEID_EXPORT', 'CLINICAL_PHI_EXPORT', 'FHIR_INGEST'],
  clinician: ['RESEARCH_DEID_EXPORT'],
  patient: [],
  fhir_partner: ['FHIR_INGEST'],
};

```

## BR-024 - Safe Harbor age band + salted tokens (de-identification)
- **Class:** PRIVACY  
- **Module:** research_ctms  
- **Plain-language rule:** Age -> band per Safe Harbor (ages >89 aggregated); HMAC-style salted token per study protocol.  
- **Known issues / gaps:** The 3,975-line clinicalDeidentifierService.ts (k-anonymity default k=5 at lines ~3225/3703, equivalence classes, NER scrubbing, FHIR/SQL/CSV exporters) is inventoried by function in WORKFLOWS.md WF-12 but its per-line rules must be re-read module-by-module in Pass 3 (research_ctms).

`src/db/pharmacyDataEngine.ts:929-953`
```ts
export function calculateSafeHarborAgeBand(dobString: string): string {
  try {
    const birthDate = new Date(dobString);
    const now = new Date('2026-11-12T00:00:00Z'); // Fixed baseline or current
    let age = now.getFullYear() - birthDate.getFullYear();
    const monthDiff = now.getMonth() - birthDate.getMonth();
    if (monthDiff < 0 || (monthDiff === 0 && now.getDate() < birthDate.getDate())) {
      age--;
    }

    // HIPAA SAFE HARBOR RULE 18:
    // "All ages over 89 and all elements of dates indicative of such age, except that
    // such ages and elements may be aggregated into a single category of age 90 or older."
    if (age >= 90) {
      return '90+';
    }

    if (age < 0) return '0-4';
    const lower = Math.floor(age / 5) * 5;
    const upper = lower + 4;
    return `${lower}-${upper}`;
  } catch {
    return '30-34';
  }
}
```
