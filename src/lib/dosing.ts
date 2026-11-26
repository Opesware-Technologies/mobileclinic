/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Weight-based dosing suggestions (BR-008), extracted VERBATIM from src/components/PrescriptionHelper.tsx so the rules can be tested
 * and ported to Java with golden vectors. The component now calls these functions; behaviour is unchanged. CLINICAL-RISK: not clinically
 * validated; every regimen, band, quantity and wording below is exactly what the app has always shown.
 */
import type { InventoryItem } from '../types/index.ts';

/** The two translated strings the rules read (translations.ts: freqTDS, contraindicatedChild). */
export interface DosingTexts {
  freqTDS: string;
  contraindicatedChild: string;
}

export interface DosingSuggestion {
  item: InventoryItem;
  suitable: boolean;
  dosage: string;
  frequency: string;
  durationDays: number;
  quantityDispensed: number;
  instructions: string;
  formulaReason: string;
  warningNote?: string;
  isPediatricRegimen: boolean;
}

/**
 * @deprecated NEVER call this from a screen. It estimates a weight from age/sex, which is unsafe for dosing. It is kept ONLY because
 * dosing.golden.test.ts still records its historical output for the Java parity file. The UI requires a measured weight
 * (see validateMeasuredWeight) and blocks dosing without one.
 */
export function defaultWeightKg(initialWeight: number | undefined, patientAge: number, patientGender: string): number {
  if (initialWeight && initialWeight > 0) return initialWeight;
  if (patientAge <= 1) return 8;
  if (patientAge <= 5) return patientAge * 2 + 8;
  if (patientAge < 12) return Math.min(38, patientAge * 3 + 3);
  return patientGender === 'male' ? 70 : 65;
}

/** Paediatric regimen when the patient is under 12 OR weighs under 40 kg. */
export function isPediatricPatient(patientAge: number, currentWeight: number): boolean {
  return patientAge < 12 || currentWeight < 40;
}

export function suggestRegimen(
  item: InventoryItem,
  ctx: { currentWeight: number; patientAge: number; isPediatric: boolean; t: DosingTexts }
): DosingSuggestion {
  const { currentWeight, patientAge, isPediatric, t } = ctx;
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
}


// ---------------------------------------------------------------------------------------------------------------------------------------
// Measured weight (no estimate). A dose is never calculated from an age-based guess: the prescriber enters the weight measured on a scale.
// ---------------------------------------------------------------------------------------------------------------------------------------

export interface WeightRange { min: number; max: number }

/**
 * Plausible-weight bounds for INPUT checking only (catches typing/unit errors such as 185 for 18.5 kg, or grams for kg). Deliberately wide:
 * they are not growth or nutrition thresholds. Unknown age => the widest bounds.
 */
export function plausibleWeightRange(ageYears?: number | null): WeightRange {
  if (ageYears === undefined || ageYears === null || !Number.isFinite(ageYears) || ageYears < 0) return { min: 0.3, max: 300 };
  if (ageYears < 1) return { min: 0.3, max: 20 };
  if (ageYears < 3) return { min: 4, max: 30 };
  if (ageYears < 6) return { min: 6, max: 45 };
  if (ageYears < 12) return { min: 10, max: 100 };
  if (ageYears < 18) return { min: 18, max: 200 };
  return { min: 25, max: 300 };
}

export type WeightCheck =
  | { ok: true; kg: number }
  | { ok: false; reason: 'missing' | 'not_a_number' | 'out_of_range'; range: WeightRange };

/** The measured weight, or why it cannot be used. Empty, zero, non-numeric or implausible => blocked (never a default). */
export function validateMeasuredWeight(raw: string | number | null | undefined, ageYears?: number | null): WeightCheck {
  const range = plausibleWeightRange(ageYears);
  if (raw === null || raw === undefined || (typeof raw === 'string' && raw.trim() === '')) return { ok: false, reason: 'missing', range };
  const n = typeof raw === 'number' ? raw : Number(String(raw).replace(',', '.'));
  if (!Number.isFinite(n) || n <= 0) return { ok: false, reason: raw === 0 || raw === '0' ? 'missing' : 'not_a_number', range };
  if (n < range.min || n > range.max) return { ok: false, reason: 'out_of_range', range };
  return { ok: true, kg: n };
}

/** EN/FR message for a failed weight check (null when the weight can be used). */
export function weightProblemText(check: WeightCheck, language?: string): string | null {
  if (check.ok) return null;
  const fr = language === 'fr';
  const r = `${check.range.min}–${check.range.max} kg`;
  if (check.reason === 'missing') return fr ? 'Saisissez le poids mesuré (kg) : aucune dose n’est calculée sans poids mesuré.' : 'Enter the measured weight (kg): no dose is calculated without a measured weight.';
  if (check.reason === 'not_a_number') return fr ? 'Le poids doit être un nombre supérieur à zéro.' : 'The weight must be a number above zero.';
  return fr ? `Poids hors de la plage plausible pour cet âge (${r}) : vérifiez la mesure et l’unité.` : `Weight outside the plausible range for this age (${r}): check the measurement and the unit.`;
}

// ---------------------------------------------------------------------------------------------------------------------------------------
// French display of the device dose table. suggestRegimen stays VERBATIM (golden vectors + Java parity); the text is translated for display.
// ---------------------------------------------------------------------------------------------------------------------------------------

const FR_TABLE: Record<string, string> = {
  // dosage
  '1 tablet (20/120mg)': '1 comprimé (20/120 mg)', '2 tablets (40/240mg)': '2 comprimés (40/240 mg)', '3 tablets (60/360mg)': '3 comprimés (60/360 mg)',
  '4 tablets (80/480mg)': '4 comprimés (80/480 mg)', '250mg (1/2 tablet)': '250 mg (1/2 comprimé)', '375mg - 500mg (1 tablet)': '375 mg - 500 mg (1 comprimé)',
  '500mg - 1000mg (1-2 tabs)': '500 mg - 1000 mg (1-2 comprimés)', '500mg (1 tablet)': '500 mg (1 comprimé)', '1 sachet / 1 Litre solution': '1 sachet / 1 litre de solution',
  'Contraindicated': 'Contre-indiqué', '5mg (1 tablet)': '5 mg (1 comprimé)', '1 - 2 puffs (100-200mcg)': '1 à 2 bouffées (100-200 µg)', '1/2 tablet': '1/2 comprimé',
  '1 tablet': '1 comprimé', '500mg': '500 mg',
  // frequency
  '2 times a day (BD)': '2 fois par jour (BID)', '3 times a day (TDS)': '3 fois par jour (TID)', 'As needed for hydration': 'Selon les besoins d’hydratation',
  'Once daily (OD)': 'Une fois par jour', 'As needed for wheezing (PRN)': 'Si sifflement (si besoin)',
  // instructions
  'Take after meals with water.': 'Prendre après les repas avec de l’eau.',
  'Take with milk or fatty meal for optimal absorption. Finish full 3-day course.': 'Prendre avec du lait ou un repas gras pour une meilleure absorption. Terminer les 3 jours de traitement.',
  'Dissolve 1/2 tablet in water or crush with food every 8 hours for fever/pain.': 'Dissoudre 1/2 comprimé dans de l’eau ou l’écraser dans la nourriture toutes les 8 heures en cas de fièvre/douleur.',
  'Take 1 tablet every 8 hours with water. Do not exceed 4 tablets in 24 hours.': 'Prendre 1 comprimé toutes les 8 heures avec de l’eau. Ne pas dépasser 4 comprimés par 24 heures.',
  'Take 1-2 tablets every 6-8 hours with water after meals as needed. Max 4000mg/day.': 'Prendre 1 à 2 comprimés toutes les 6 à 8 heures avec de l’eau après les repas si besoin. Maximum 4000 mg/jour.',
  'Take 1/2 tablet every 8 hours with clean water. Complete the entire 5-day course.': 'Prendre 1/2 comprimé toutes les 8 heures avec de l’eau propre. Terminer les 5 jours de traitement.',
  'Take 1 tablet every 8 hours with clean water. Do not stop early.': 'Prendre 1 comprimé toutes les 8 heures avec de l’eau propre. Ne pas arrêter avant la fin.',
  'Take 1 tablet every 8 hours with water. Finish all 21 tablets even if feeling recovered.': 'Prendre 1 comprimé toutes les 8 heures avec de l’eau. Terminer les 21 comprimés même en cas d’amélioration.',
  'Dissolve 1 sachet in exactly 1L clean water. Sip 100-200 mL after each loose stool.': 'Dissoudre 1 sachet dans exactement 1 L d’eau propre. Faire boire 100-200 mL après chaque selle liquide.',
  'Dissolve 1 sachet per 1L drinking water. Drink 200-400 mL after each loose stool.': 'Dissoudre 1 sachet par litre d’eau potable. Boire 200-400 mL après chaque selle liquide.',
  'Specialist referral required for pediatric diabetes.': 'Référence vers un spécialiste nécessaire pour le diabète de l’enfant.',
  'Take with or immediately after morning and evening meals to minimize GI upset.': 'Prendre pendant ou juste après les repas du matin et du soir pour limiter les troubles digestifs.',
  'Specialist referral required for pediatric hypertension.': 'Référence vers un spécialiste nécessaire pour l’hypertension de l’enfant.',
  'Take 1 tablet every morning with water. Monitor blood pressure at next stop.': 'Prendre 1 comprimé chaque matin avec de l’eau. Contrôler la tension à la prochaine visite.',
  'Shake inhaler. Administer 1 puff via pediatric spacer chamber when breathless or wheezing.': 'Agiter l’inhalateur. Donner 1 bouffée via une chambre d’inhalation pédiatrique en cas d’essoufflement ou de sifflement.',
  'Shake inhaler. Inhale 1-2 puffs deeply when short of breath. Repeat after 4 hours if needed.': 'Agiter l’inhalateur. Inhaler profondément 1 à 2 bouffées en cas d’essoufflement. Répéter après 4 heures si besoin.',
  'Take with water after meals as directed.': 'Prendre avec de l’eau après les repas, selon la prescription.',
  // static rationales
  'Standard clinical dose': 'Dose clinique standard',
  'Pediatric Band (<15 kg): 1 tab per dose @ 0h, 8h, 24h, 36h, 48h, 60h (Total 6 tabs)': 'Tranche pédiatrique (<15 kg) : 1 comprimé par prise à 0 h, 8 h, 24 h, 36 h, 48 h, 60 h (6 comprimés au total)',
  'Pediatric Band (15–24 kg): 2 tabs per dose @ 0h, 8h, 24h, 36h, 48h, 60h (Total 12 tabs)': 'Tranche pédiatrique (15–24 kg) : 2 comprimés par prise à 0 h, 8 h, 24 h, 36 h, 48 h, 60 h (12 comprimés au total)',
  'Adolescent Band (25–34 kg): 3 tabs per dose @ 0h, 8h, 24h, 36h, 48h, 60h (Total 18 tabs)': 'Tranche adolescent (25–34 kg) : 3 comprimés par prise à 0 h, 8 h, 24 h, 36 h, 48 h, 60 h (18 comprimés au total)',
  'Adult Band (≥35 kg): 4 tabs per dose @ 0h, 8h, 24h, 36h, 48h, 60h (Total 24 tabs)': 'Tranche adulte (≥35 kg) : 4 comprimés par prise à 0 h, 8 h, 24 h, 36 h, 48 h, 60 h (24 comprimés au total)',
  'Adult Standard: 500–1000mg TDS PRN for acute pain or pyrexia': 'Adulte standard : 500–1000 mg 3 fois par jour si besoin en cas de douleur aiguë ou de fièvre',
  'Adult Standard: 500mg TDS for 7-day therapeutic respiratory/bacterial coverage': 'Adulte standard : 500 mg 3 fois par jour pendant 7 jours (infection respiratoire/bactérienne)',
  'WHO Pediatric ORS Protocol: 50–100 mL/kg over 4h + replace ongoing fluid losses': 'Protocole SRO pédiatrique OMS : 50–100 mL/kg sur 4 h + remplacer les pertes en cours',
  'Adult Rehydration: Maintain volume balance and replace sodium/potassium': 'Réhydratation adulte : maintenir l’équilibre hydrique et remplacer sodium/potassium',
  'Not approved for routine mobile field clinic pediatric use': 'Non autorisé en usage pédiatrique courant en clinique mobile',
  'Adult T2DM Starter: 500mg BD with meals. Titrate based on fasting glucose': 'Début DT2 adulte : 500 mg 2 fois par jour aux repas. Ajuster selon la glycémie à jeun',
  'Not indicated for routine pediatric patients in mobile outreach': 'Non indiqué chez l’enfant en consultation mobile courante',
  'Adult Stage 1-2 HTN: Standard initial monotherapy dose 5mg OD': 'HTA adulte stade 1-2 : monothérapie initiale standard 5 mg une fois par jour',
  'Pediatric Bronchospasm: 100mcg per puff with spacer PRN (max 4-6x daily)': 'Bronchospasme de l’enfant : 100 µg par bouffée avec chambre si besoin (4 à 6 fois par jour max)',
  'Adult Bronchospasm: 1-2 actuations PRN for acute bronchoconstriction': 'Bronchospasme adulte : 1 à 2 bouffées si besoin en cas de bronchoconstriction aiguë',
};

const FR_PATTERNS: Array<[RegExp, (...m: string[]) => string]> = [
  [/^Pediatric Dosing: 10–15 mg\/kg per dose \(~(\S+)mg based on (\S+) kg\)$/, (_, mg, kg) => `Posologie pédiatrique : 10–15 mg/kg par prise (~${mg} mg pour ${kg} kg)`],
  [/^Pediatric: 35 mg\/kg\/day divided in 3 doses \(~(\S+)mg TDS for (\S+) kg\)$/, (_, mg, kg) => `Pédiatrique : 35 mg/kg/jour en 3 prises (~${mg} mg 3 fois par jour pour ${kg} kg)`],
  [/^Estimated from unit stock: (.*) \((.*)\)$/, (_, form, unit) => `Déduit de l’unité en stock : ${form} (${unit})`],
];

/** One device-table string in the display language (unknown strings are returned unchanged, never blanked). */
export function localiseDoseText(text: string | undefined, language?: string): string | undefined {
  if (text === undefined || language !== 'fr') return text;
  if (FR_TABLE[text]) return FR_TABLE[text];
  for (const [re, fn] of FR_PATTERNS) {
    const m = text.match(re);
    if (m) return fn(...m);
  }
  return text;
}

/** The suggestion with its dosage / frequency / instructions / rationale in the display language. */
export function localiseSuggestion(s: DosingSuggestion, language?: string): DosingSuggestion {
  if (language !== 'fr') return s;
  return {
    ...s,
    dosage: localiseDoseText(s.dosage, language) ?? s.dosage,
    frequency: localiseDoseText(s.frequency, language) ?? s.frequency,
    instructions: localiseDoseText(s.instructions, language) ?? s.instructions,
    formulaReason: localiseDoseText(s.formulaReason, language) ?? s.formulaReason,
  };
}
