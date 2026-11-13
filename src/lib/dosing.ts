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

/** Default weight when none is recorded (PrescriptionHelper: pediatric 0-1y ~8kg, 1-5y (age*2)+8, 6-12y (age*3)+3 capped at 38, adults female ~65 / male ~70). */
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
