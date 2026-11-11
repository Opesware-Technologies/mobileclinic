/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Mobileclinic Prescription Helper & Weight-Based Dosing Engine
 * Opes Health Systems
 */

import React, { useState, useMemo } from 'react';
import {
  Calculator,
  Sparkles,
  Pill,
  Check,
  Plus,
  AlertCircle,
  Scale,
  User,
  Baby,
  Info,
  ChevronDown,
  ChevronUp,
  CheckCircle2,
  Package,
  Clock,
  ShieldAlert,
} from 'lucide-react';
import { InventoryItem, Language } from '../types/index.ts';
import { translations } from '../i18n/translations.ts';

export interface CalculatedPrescriptionSuggestion {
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

interface PrescriptionHelperProps {
  patientAge: number;
  patientGender?: string;
  initialWeight?: number;
  inventory: InventoryItem[];
  language: Language;
  onApplyPrescription: (data: {
    medicationId: string;
    medicationName: string;
    dosage: string;
    frequency: string;
    durationDays: number;
    quantityDispensed: number;
    instructions: string;
  }) => void;
  onDispenseDirectly: (data: {
    medicationId: string;
    medicationName: string;
    dosage: string;
    frequency: string;
    durationDays: number;
    quantityDispensed: number;
    instructions: string;
  }) => void;
}

export const PrescriptionHelper: React.FC<PrescriptionHelperProps> = ({
  patientAge,
  patientGender = 'female',
  initialWeight,
  inventory,
  language,
  onApplyPrescription,
  onDispenseDirectly,
}) => {
  const t = translations[language];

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
    onApplyPrescription({
      medicationId: sug.item.id,
      medicationName: sug.item.name,
      dosage: sug.dosage,
      frequency: sug.frequency,
      durationDays: sug.durationDays,
      quantityDispensed: sug.quantityDispensed,
      instructions: sug.instructions,
    });
    setAppliedItemIds((prev) => new Set(prev).add(sug.item.id));
    setTimeout(() => {
      setAppliedItemIds((prev) => {
        const next = new Set(prev);
        next.delete(sug.item.id);
        return next;
      });
    }, 2500);
  };

  const handleDirectDispense = (sug: CalculatedPrescriptionSuggestion) => {
    onDispenseDirectly({
      medicationId: sug.item.id,
      medicationName: sug.item.name,
      dosage: sug.dosage,
      frequency: sug.frequency,
      durationDays: sug.durationDays,
      quantityDispensed: sug.quantityDispensed,
      instructions: sug.instructions,
    });
    setAppliedItemIds((prev) => new Set(prev).add(sug.item.id));
    setTimeout(() => {
      setAppliedItemIds((prev) => {
        const next = new Set(prev);
        next.delete(sug.item.id);
        return next;
      });
    }, 2500);
  };

  return (
    <div className="bg-gradient-to-br from-teal-50/70 via-emerald-50/40 to-slate-50 dark:from-slate-900 dark:via-teal-950/30 dark:to-slate-900 rounded-2xl border border-teal-200/80 dark:border-teal-800/60 p-4 sm:p-5 shadow-xs space-y-4">
      {/* Helper Header Strip */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-3 border-b border-teal-200/60 dark:border-teal-900/60">
        <div className="flex items-center gap-2.5">
          <div className="w-9 h-9 rounded-xl bg-teal-600 text-white flex items-center justify-center shadow-xs shrink-0">
            <Calculator className="w-5 h-5" />
          </div>
          <div>
            <div className="flex items-center gap-2">
              <h3 className="text-sm font-bold text-slate-900 dark:text-white flex items-center gap-1.5">
                <span>{t.prescriptionHelperTitle}</span>
                <span className="inline-flex items-center gap-1 text-[10px] font-semibold uppercase tracking-wider bg-teal-100 dark:bg-teal-950 text-teal-800 dark:text-teal-300 px-2 py-0.5 rounded-full border border-teal-200 dark:border-teal-800">
                  <Sparkles className="w-3 h-3 text-teal-600 dark:text-teal-400" />
                  SQLite Smart Dosing
                </span>
              </h3>
            </div>
            <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
              {t.prescriptionHelperSubtitle}
            </p>
          </div>
        </div>

        {/* Toggle Collapse */}
        <button
          type="button"
          onClick={() => setIsExpanded(!isExpanded)}
          className="self-end sm:self-auto flex items-center gap-1 text-xs text-teal-700 dark:text-teal-300 hover:text-teal-900 font-semibold cursor-pointer px-2.5 py-1 rounded-lg hover:bg-teal-100/50 dark:hover:bg-teal-950/50 transition"
        >
          <span>{isExpanded ? 'Hide Calculations' : 'Expand Suggestions'}</span>
          {isExpanded ? <ChevronUp className="w-4 h-4" /> : <ChevronDown className="w-4 h-4" />}
        </button>
      </div>

      {isExpanded && (
        <>
          {/* Patient Parameters Tuning Strip (Weight & Age Indicator) */}
          <div className="bg-white/80 dark:bg-slate-900/80 rounded-xl p-3 border border-teal-100 dark:border-slate-800 flex flex-wrap items-center justify-between gap-3 shadow-xs">
            <div className="flex flex-wrap items-center gap-3 sm:gap-6">
              {/* Patient Category Badge */}
              <div className="flex items-center gap-2">
                <div
                  className={`w-7 h-7 rounded-lg flex items-center justify-center ${
                    isPediatric
                      ? 'bg-amber-100 text-amber-700 dark:bg-amber-950 dark:text-amber-300'
                      : 'bg-blue-100 text-blue-700 dark:bg-blue-950 dark:text-blue-300'
                  }`}
                >
                  {isPediatric ? <Baby className="w-4 h-4" /> : <User className="w-4 h-4" />}
                </div>
                <div>
                  <span className="text-[10px] font-bold uppercase tracking-wider text-slate-400 block">
                    Patient Cohort
                  </span>
                  <span className="text-xs font-bold text-slate-900 dark:text-white">
                    {patientAge}y · {isPediatric ? t.pediatricDosing : t.adultDosing}
                  </span>
                </div>
              </div>

              {/* Weight Parameter with Quick Stepper */}
              <div className="flex items-center gap-2">
                <div className="w-7 h-7 rounded-lg bg-teal-100 dark:bg-teal-950 text-teal-700 dark:text-teal-300 flex items-center justify-center">
                  <Scale className="w-4 h-4" />
                </div>
                <div>
                  <span className="text-[10px] font-bold uppercase tracking-wider text-slate-400 block">
                    {t.patientWeightLabel}
                  </span>
                  <div className="flex items-center gap-1.5 mt-0.5">
                    <input
                      type="number"
                      step="0.5"
                      min="2"
                      max="200"
                      value={currentWeight}
                      onChange={(e) => setCurrentWeight(Math.max(2, parseFloat(e.target.value) || 10))}
                      className="w-16 px-2 py-0.5 text-xs font-bold font-mono rounded border border-teal-300 dark:border-teal-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white text-center focus:outline-none focus:ring-1 focus:ring-teal-500"
                    />
                    <span className="text-xs text-slate-500 font-medium">kg</span>
                    {initialWeight && initialWeight > 0 && initialWeight !== currentWeight && (
                      <button
                        type="button"
                        onClick={() => setCurrentWeight(initialWeight)}
                        className="text-[10px] text-teal-600 dark:text-teal-400 underline cursor-pointer ml-1"
                        title={`Reset to triage vitals weight (${initialWeight} kg)`}
                      >
                        Reset ({initialWeight}kg)
                      </button>
                    )}
                  </div>
                </div>
              </div>

              {/* Weight Bands Shortcuts for Children */}
              {isPediatric && (
                <div className="hidden lg:flex items-center gap-1 text-[11px]">
                  <span className="text-slate-400 font-semibold mr-1">Presets:</span>
                  {[10, 15, 18.5, 25, 30].map((wt) => (
                    <button
                      key={wt}
                      type="button"
                      onClick={() => setCurrentWeight(wt)}
                      className={`px-1.5 py-0.5 rounded text-[10px] font-mono font-semibold transition cursor-pointer ${
                        currentWeight === wt
                          ? 'bg-teal-600 text-white'
                          : 'bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 hover:bg-slate-200'
                      }`}
                    >
                      {wt}kg
                    </button>
                  ))}
                </div>
              )}
            </div>

            {/* Inventory Category Filter */}
            <div className="flex items-center gap-1.5">
              <span className="text-[11px] text-slate-500 font-medium hidden sm:inline">Category:</span>
              <select
                value={selectedFilterCategory}
                onChange={(e) => setSelectedFilterCategory(e.target.value)}
                className="text-xs px-2.5 py-1 rounded-lg border border-slate-200 dark:border-slate-700 bg-white dark:bg-slate-800 text-slate-900 dark:text-white font-medium focus:ring-1 focus:ring-teal-500"
              >
                <option value="all">All Inventory ({inventory.length})</option>
                {uniqueCategories.map((cat) => (
                  <option key={cat} value={cat}>
                    {cat}
                  </option>
                ))}
              </select>
            </div>
          </div>

          {/* Dosing Suggestion Cards Grid */}
          <div className="grid grid-cols-1 md:grid-cols-2 gap-3 max-h-96 overflow-y-auto pr-1">
            {filteredSuggestions.map((sug) => {
              const isApplied = appliedItemIds.has(sug.item.id);
              const isLowStock = sug.item.stockQuantity <= sug.item.minThreshold;

              return (
                <div
                  key={sug.item.id}
                  className={`p-3.5 rounded-xl border transition-all ${
                    !sug.suitable
                      ? 'bg-slate-100/70 dark:bg-slate-800/40 border-slate-200 dark:border-slate-800 opacity-75'
                      : isApplied
                      ? 'bg-emerald-50 dark:bg-emerald-950/40 border-emerald-300 dark:border-emerald-700 ring-2 ring-emerald-500/30'
                      : 'bg-white dark:bg-slate-900/90 border-slate-200 dark:border-slate-800 hover:border-teal-400 dark:hover:border-teal-700 shadow-xs'
                  }`}
                >
                  {/* Top Medicine & Stock Row */}
                  <div className="flex items-start justify-between gap-2">
                    <div>
                      <div className="flex items-center gap-1.5 flex-wrap">
                        <span className="font-bold text-xs text-slate-900 dark:text-white">
                          {sug.item.name}
                        </span>
                        <span className="text-[10px] font-mono uppercase px-1.5 py-0.2 rounded bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300">
                          {sug.item.category}
                        </span>
                      </div>
                      <span className="text-[11px] text-slate-500 dark:text-slate-400 block mt-0.5">
                        {sug.item.genericName}
                      </span>
                    </div>

                    <div className="text-right shrink-0">
                      <span
                        className={`text-[11px] font-mono font-semibold px-2 py-0.5 rounded-md ${
                          isLowStock
                            ? 'bg-rose-100 text-rose-800 dark:bg-rose-950 dark:text-rose-300 font-bold'
                            : 'bg-teal-50 text-teal-800 dark:bg-teal-950 dark:text-teal-300'
                        }`}
                        title={`Lot #${sug.item.batchNumber} · Exp: ${sug.item.expiryDate}`}
                      >
                        {sug.item.stockQuantity} {sug.item.unit} in van
                      </span>
                    </div>
                  </div>

                  {/* Calculated Dosage Badge & Details */}
                  {sug.suitable ? (
                    <div className="mt-2.5 p-2 rounded-lg bg-slate-50 dark:bg-slate-800/60 border border-slate-100 dark:border-slate-800 space-y-1.5 text-xs">
                      <div className="flex items-center justify-between gap-2">
                        <span className="font-bold text-teal-700 dark:text-teal-300 font-mono text-[13px]">
                          {sug.dosage}
                        </span>
                        <span className="text-[11px] font-semibold text-slate-700 dark:text-slate-300">
                          {sug.frequency}
                        </span>
                      </div>

                      <div className="flex items-center justify-between text-[11px] text-slate-600 dark:text-slate-400 pt-1 border-t border-slate-200/60 dark:border-slate-700/60">
                        <span>Duration: <strong>{sug.durationDays} days</strong></span>
                        <span>Dispense: <strong>{sug.quantityDispensed} {sug.item.unit}</strong></span>
                      </div>

                      <p className="text-[11px] text-slate-500 dark:text-slate-400 italic">
                        "{sug.instructions}"
                      </p>
                    </div>
                  ) : (
                    <div className="mt-2.5 p-2 rounded-lg bg-amber-50 dark:bg-amber-950/30 border border-amber-200 dark:border-amber-800/60 text-xs text-amber-800 dark:text-amber-300 flex items-start gap-1.5">
                      <ShieldAlert className="w-4 h-4 shrink-0 mt-0.5 text-amber-600" />
                      <span>{sug.warningNote}</span>
                    </div>
                  )}

                  {/* Clinical Formula Rationale */}
                  <div className="mt-2 text-[10px] text-slate-500 dark:text-slate-400 flex items-center gap-1 font-mono">
                    <Info className="w-3 h-3 text-teal-600 shrink-0" />
                    <span className="truncate">{sug.formulaReason}</span>
                  </div>

                  {/* Quick Action Buttons */}
                  {sug.suitable && (
                    <div className="mt-3 pt-2.5 border-t border-slate-100 dark:border-slate-800/80 flex items-center justify-end gap-2">
                      <button
                        type="button"
                        onClick={() => handleApply(sug)}
                        className="flex items-center gap-1 px-2.5 py-1.5 rounded-lg border border-teal-300 dark:border-teal-700 bg-teal-50/60 dark:bg-teal-950/40 hover:bg-teal-100 text-teal-800 dark:text-teal-200 text-xs font-semibold transition cursor-pointer"
                        title="Fill dosage, frequency, and instructions into the form below"
                      >
                        {isApplied ? (
                          <>
                            <Check className="w-3.5 h-3.5 text-emerald-600" />
                            <span>Applied!</span>
                          </>
                        ) : (
                          <>
                            <Sparkles className="w-3.5 h-3.5 text-teal-600" />
                            <span>{t.applyToForm}</span>
                          </>
                        )}
                      </button>

                      <button
                        type="button"
                        onClick={() => handleDirectDispense(sug)}
                        className="flex items-center gap-1 px-3 py-1.5 rounded-lg bg-teal-600 hover:bg-teal-700 text-white text-xs font-semibold shadow-xs transition cursor-pointer"
                        title="Immediately add this pre-calculated medicine to patient's prescription list"
                      >
                        <Plus className="w-3.5 h-3.5" />
                        <span>{t.dispenseDirectly}</span>
                      </button>
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </>
      )}
    </div>
  );
};
