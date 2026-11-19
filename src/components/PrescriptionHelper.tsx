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
import { defaultWeightKg, isPediatricPatient, suggestRegimen, type DosingSuggestion } from '../lib/dosing.ts';

export type CalculatedPrescriptionSuggestion = DosingSuggestion;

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
    return defaultWeightKg(initialWeight, patientAge, patientGender);
  }, [initialWeight, patientAge, patientGender]);

  const [currentWeight, setCurrentWeight] = useState<number>(defaultWeight);
  const [selectedFilterCategory, setSelectedFilterCategory] = useState<string>('all');
  const [appliedItemIds, setAppliedItemIds] = useState<Set<string>>(new Set());
  const [isExpanded, setIsExpanded] = useState<boolean>(true);

  const isPediatric = isPediatricPatient(patientAge, currentWeight);

  // Generate standardized dosage suggestions based on weight, age, and local SQLite stock
  const suggestions: CalculatedPrescriptionSuggestion[] = useMemo(() => {
    return inventory.map((item) => suggestRegimen(item, { currentWeight, patientAge, isPediatric, t }));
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
    <div className="bg-slate-50 rounded-2xl border border-teal-200/80 p-4 sm:p-5 shadow-xs space-y-4">
      {/* Helper Header Strip */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 pb-3 border-b border-teal-200/60">
        <div className="flex items-center gap-2.5">
          <div className="w-9 h-9 rounded-xl bg-teal-600 text-white flex items-center justify-center shadow-xs shrink-0">
            <Calculator className="w-5 h-5" />
          </div>
          <div>
            <div className="flex items-center gap-2">
              <h3 className="text-sm font-bold text-slate-900 flex items-center gap-1.5">
                <span>{t.prescriptionHelperTitle}</span>
                <span className="inline-flex items-center gap-1 text-xs font-semibold uppercase tracking-wider bg-teal-100 text-teal-800 px-2 py-0.5 rounded-full border border-teal-200">
                  <Sparkles className="w-3 h-3 text-teal-600" />
                  SQLite Smart Dosing
                </span>
              </h3>
            </div>
            <p className="text-xs text-slate-500 mt-0.5">
              {t.prescriptionHelperSubtitle}
            </p>
          </div>
        </div>

        {/* Toggle Collapse */}
        <button
          type="button"
          onClick={() => setIsExpanded(!isExpanded)}
          className="self-end sm:self-auto flex items-center gap-1 text-xs text-teal-700 hover:text-teal-900 font-semibold cursor-pointer px-2.5 py-1 rounded-lg hover:bg-teal-100/50 transition"
        >
          <span>{isExpanded ? 'Hide Calculations' : 'Expand Suggestions'}</span>
          {isExpanded ? <ChevronUp className="w-4 h-4" /> : <ChevronDown className="w-4 h-4" />}
        </button>
      </div>

      {isExpanded && (
        <>
          {/* Patient Parameters Tuning Strip (Weight & Age Indicator) */}
          <div className="bg-white/80 rounded-xl p-3 border border-teal-100 flex flex-wrap items-center justify-between gap-3 shadow-xs">
            <div className="flex flex-wrap items-center gap-3 sm:gap-6">
              {/* Patient Category Badge */}
              <div className="flex items-center gap-2">
                <div
                  className={`w-7 h-7 rounded-lg flex items-center justify-center ${
                    isPediatric
                      ? 'bg-amber-100 text-amber-700'
                      : 'bg-blue-100 text-blue-700'
                  }`}
                >
                  {isPediatric ? <Baby className="w-4 h-4" /> : <User className="w-4 h-4" />}
                </div>
                <div>
                  <span className="text-xs font-bold uppercase tracking-wider text-slate-400 block">
                    Patient Cohort
                  </span>
                  <span className="text-xs font-bold text-slate-900">
                    {patientAge}y · {isPediatric ? t.pediatricDosing : t.adultDosing}
                  </span>
                </div>
              </div>

              {/* Weight Parameter with Quick Stepper */}
              <div className="flex items-center gap-2">
                <div className="w-7 h-7 rounded-lg bg-teal-100 text-teal-700 flex items-center justify-center">
                  <Scale className="w-4 h-4" />
                </div>
                <div>
                  <span className="text-xs font-bold uppercase tracking-wider text-slate-400 block">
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
                      className="w-16 px-2 py-0.5 text-xs font-bold font-mono rounded border border-teal-300 bg-white text-slate-900 text-center focus:outline-none focus:ring-1 focus:ring-teal-500"
                    />
                    <span className="text-xs text-slate-500 font-medium">kg</span>
                    {initialWeight && initialWeight > 0 && initialWeight !== currentWeight && (
                      <button
                        type="button"
                        onClick={() => setCurrentWeight(initialWeight)}
                        className="text-xs text-teal-600 underline cursor-pointer ml-1"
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
                <div className="hidden lg:flex items-center gap-1 text-xs">
                  <span className="text-slate-400 font-semibold mr-1">Presets:</span>
                  {[10, 15, 18.5, 25, 30].map((wt) => (
                    <button
                      key={wt}
                      type="button"
                      onClick={() => setCurrentWeight(wt)}
                      className={`px-1.5 py-0.5 rounded text-xs font-mono font-semibold transition cursor-pointer ${
                        currentWeight === wt
                          ? 'bg-teal-600 text-white'
                          : 'bg-slate-100 text-slate-600 hover:bg-slate-200'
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
              <span className="text-xs text-slate-500 font-medium hidden sm:inline">Category:</span>
              <select
                value={selectedFilterCategory}
                onChange={(e) => setSelectedFilterCategory(e.target.value)}
                className="text-xs px-2.5 py-1 rounded-lg border border-slate-200 bg-white text-slate-900 font-medium focus:ring-1 focus:ring-teal-500"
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
                      ? 'bg-slate-100/70 border-slate-200 opacity-75'
                      : isApplied
                      ? 'bg-emerald-50 border-emerald-300 ring-2 ring-slate-200'
                      : 'bg-white border-slate-200 hover:border-teal-400 shadow-xs'
                  }`}
                >
                  {/* Top Medicine & Stock Row */}
                  <div className="flex items-start justify-between gap-2">
                    <div>
                      <div className="flex items-center gap-1.5 flex-wrap">
                        <span className="font-bold text-xs text-slate-900">
                          {sug.item.name}
                        </span>
                        <span className="text-xs font-mono uppercase px-1.5 py-0.2 rounded bg-slate-100 text-slate-600">
                          {sug.item.category}
                        </span>
                      </div>
                      <span className="text-xs text-slate-500 block mt-0.5">
                        {sug.item.genericName}
                      </span>
                    </div>

                    <div className="text-right shrink-0">
                      <span
                        className={`text-xs font-mono font-semibold px-2 py-0.5 rounded-md ${
                          isLowStock
                            ? 'bg-rose-100 text-rose-800 font-bold'
                            : 'bg-teal-50 text-teal-800'
                        }`}
                        title={`Lot #${sug.item.batchNumber} · Exp: ${sug.item.expiryDate}`}
                      >
                        {sug.item.stockQuantity} {sug.item.unit} in van
                      </span>
                    </div>
                  </div>

                  {/* Calculated Dosage Badge & Details */}
                  {sug.suitable ? (
                    <div className="mt-2.5 p-2 rounded-lg bg-slate-50 border border-slate-100 space-y-1.5 text-xs">
                      <div className="flex items-center justify-between gap-2">
                        <span className="font-bold text-teal-700 font-mono text-[13px]">
                          {sug.dosage}
                        </span>
                        <span className="text-xs font-semibold text-slate-700">
                          {sug.frequency}
                        </span>
                      </div>

                      <div className="flex items-center justify-between text-xs text-slate-600 pt-1 border-t border-slate-200/60">
                        <span>Duration: <strong>{sug.durationDays} days</strong></span>
                        <span>Dispense: <strong>{sug.quantityDispensed} {sug.item.unit}</strong></span>
                      </div>

                      <p className="text-xs text-slate-500 italic">
                        "{sug.instructions}"
                      </p>
                    </div>
                  ) : (
                    <div className="mt-2.5 p-2 rounded-lg bg-amber-50 border border-amber-200 text-xs text-amber-800 flex items-start gap-1.5">
                      <ShieldAlert className="w-4 h-4 shrink-0 mt-0.5 text-amber-600" />
                      <span>{sug.warningNote}</span>
                    </div>
                  )}

                  {/* Clinical Formula Rationale */}
                  <div className="mt-2 text-xs text-slate-500 flex items-center gap-1 font-mono">
                    <Info className="w-3 h-3 text-teal-600 shrink-0" />
                    <span className="truncate">{sug.formulaReason}</span>
                  </div>

                  {/* Quick Action Buttons */}
                  {sug.suitable && (
                    <div className="mt-3 pt-2.5 border-t border-slate-100 flex items-center justify-end gap-2">
                      <button
                        type="button"
                        onClick={() => handleApply(sug)}
                        className="flex items-center gap-1 px-2.5 py-1.5 rounded-lg border border-teal-300 bg-teal-50/60 hover:bg-teal-100 text-teal-800 text-xs font-semibold transition cursor-pointer"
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
