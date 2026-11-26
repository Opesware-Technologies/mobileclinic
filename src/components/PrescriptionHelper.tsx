/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Prescription Helper & Weight-Based Dosing Engine
 * Opes Health Systems
 */

import React, { useState, useMemo, useEffect } from 'react';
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
import { isPediatricPatient, suggestRegimen, localiseSuggestion, validateMeasuredWeight, weightProblemText, type DosingSuggestion } from '../lib/dosing.ts';
import { useModuleApi } from '../api/moduleSource';
import { createPaediatricDosingApi } from '../api/paediatricsApi';
import { ServerDoseCalculator } from './paediatrics/ServerDoseCalculator.tsx';
import { formatDate } from '../hooks';

export type CalculatedPrescriptionSuggestion = DosingSuggestion;

export interface PrescriptionHelperApplyData {
  medicationId: string;
  medicationName: string;
  dosage: string;
  frequency: string;
  durationDays: number;
  quantityDispensed: number;
  instructions: string;
}

interface PrescriptionHelperProps {
  patientAge: number;
  patientGender?: string;
  /** The MEASURED weight (kg) from vitals, when there is one. Never an estimate: without it the prescriber must enter a weight. */
  initialWeight?: number;
  /** ISO date/time the initialWeight was measured, shown as "weight measured on <date>". */
  weightMeasuredOn?: string;
  inventory: InventoryItem[];
  language: Language;
  /** Optional: without it the suggestion cards are read-only (e.g. the paediatrics screen's calculator). */
  onApplyPrescription?: (data: PrescriptionHelperApplyData) => void;
  onDispenseDirectly?: (data: PrescriptionHelperApplyData) => void;
}

export const PrescriptionHelper: React.FC<PrescriptionHelperProps> = ({
  patientAge,
  initialWeight,
  weightMeasuredOn,
  inventory,
  language,
  onApplyPrescription,
  onDispenseDirectly,
}) => {
  const t = translations[language];
  const fr = language === 'fr';
  const L = (en: string, frText: string) => (fr ? frText : en);
  const measured = initialWeight !== undefined && initialWeight !== null && Number.isFinite(initialWeight) && initialWeight > 0 ? initialWeight : undefined;

  // The weight is the measured one or what the prescriber types. It is NEVER estimated from age/sex, and clearing it blocks dosing.
  const [weightText, setWeightText] = useState<string>(measured !== undefined ? String(measured) : '');
  useEffect(() => { setWeightText(measured !== undefined ? String(measured) : ''); }, [measured]);
  const weightCheck = useMemo(() => validateMeasuredWeight(weightText, patientAge), [weightText, patientAge]);
  const currentWeight = weightCheck.ok ? weightCheck.kg : null;
  const weightError = weightProblemText(weightCheck, language);
  const usingMeasured = measured !== undefined && currentWeight === measured;

  const [selectedFilterCategory, setSelectedFilterCategory] = useState<string>('all');
  const [appliedItemIds, setAppliedItemIds] = useState<Set<string>>(new Set());
  const [isExpanded, setIsExpanded] = useState<boolean>(true);

  // Children are paediatric by age even before a weight is entered (the dose table itself stays blocked until then).
  const isPediatric = currentWeight === null ? patientAge < 12 : isPediatricPatient(patientAge, currentWeight);
  const dosingApi = useModuleApi('orders_medication', createPaediatricDosingApi);

  // Device dose table (local rules, labelled as such), only with a valid measured weight.
  const suggestions: CalculatedPrescriptionSuggestion[] = useMemo(() => {
    if (currentWeight === null) return [];
    return inventory.map((item) => localiseSuggestion(suggestRegimen(item, { currentWeight, patientAge, isPediatric, t }), language));
  }, [inventory, currentWeight, patientAge, isPediatric, t, language]);

  const filteredSuggestions = useMemo(() => {
    if (selectedFilterCategory === 'all') return suggestions;
    return suggestions.filter((s) => s.item.category.toLowerCase() === selectedFilterCategory.toLowerCase());
  }, [suggestions, selectedFilterCategory]);

  const uniqueCategories = useMemo(() => {
    const set = new Set<string>();
    inventory.forEach((i) => set.add(i.category));
    return Array.from(set);
  }, [inventory]);

  const toData = (sug: CalculatedPrescriptionSuggestion): PrescriptionHelperApplyData => ({
    medicationId: sug.item.id,
    medicationName: sug.item.name,
    dosage: sug.dosage,
    frequency: sug.frequency,
    durationDays: sug.durationDays,
    quantityDispensed: sug.quantityDispensed,
    instructions: sug.instructions,
  });

  const markApplied = (id: string) => {
    setAppliedItemIds((prev) => new Set(prev).add(id));
    setTimeout(() => {
      setAppliedItemIds((prev) => {
        const next = new Set(prev);
        next.delete(id);
        return next;
      });
    }, 2500);
  };

  const handleApply = (sug: CalculatedPrescriptionSuggestion) => {
    if (!onApplyPrescription || currentWeight === null) return;
    onApplyPrescription(toData(sug));
    markApplied(sug.item.id);
  };

  const handleDirectDispense = (sug: CalculatedPrescriptionSuggestion) => {
    if (!onDispenseDirectly || currentWeight === null) return;
    onDispenseDirectly(toData(sug));
    markApplied(sug.item.id);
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
                  {L('Device dose table', 'Table de doses de l’appareil')}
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
          <span>{isExpanded ? L('Hide calculations', 'Masquer les calculs') : L('Show suggestions', 'Afficher les suggestions')}</span>
          {isExpanded ? <ChevronUp className="w-4 h-4" /> : <ChevronDown className="w-4 h-4" />}
        </button>
      </div>

      {isExpanded && (
        <>
          {/* Patient Parameters Tuning Strip (Weight & Age Indicator) */}
          <p className="text-xs text-slate-600" data-testid="dose-table-label">
            {L('Device dose table: local reference rules on this device, not clinically validated. Check every dose against your formulary.',
              'Table de doses de l’appareil : règles de référence locales, non validées cliniquement. Vérifiez chaque dose dans votre formulaire.')}
          </p>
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
                    {L('Patient group', 'Groupe de patient')}
                  </span>
                  <span className="text-xs font-bold text-slate-900">
                    {L(`${patientAge} y`, `${patientAge} ans`)} · {isPediatric ? t.pediatricDosing : t.adultDosing}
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
                      inputMode="decimal"
                      step="0.1"
                      min="0.3"
                      max="300"
                      aria-label={t.patientWeightLabel}
                      aria-invalid={weightError ? true : undefined}
                      value={weightText}
                      onChange={(e) => setWeightText(e.target.value)}
                      className={`w-20 px-2 py-0.5 text-xs font-bold font-mono rounded border bg-white text-slate-900 text-center focus:outline-none focus:ring-1 focus:ring-teal-500 ${weightError ? 'border-red-400' : 'border-teal-300'}`}
                    />
                    <span className="text-xs text-slate-500 font-medium">kg</span>
                    {measured !== undefined && !usingMeasured && (
                      <button
                        type="button"
                        onClick={() => setWeightText(String(measured))}
                        className="text-xs text-teal-700 underline cursor-pointer ml-1"
                      >
                        {L(`Use measured weight (${measured} kg)`, `Utiliser le poids mesuré (${measured} kg)`)}
                      </button>
                    )}
                  </div>
                  {usingMeasured && (
                    <span className="text-xs text-slate-600 block mt-0.5" data-testid="weight-measured-on">
                      {weightMeasuredOn
                        ? L(`Weight measured on ${formatDate(weightMeasuredOn, language)} (vitals)`, `Poids mesuré le ${formatDate(weightMeasuredOn, language)} (constantes)`)
                        : L('Weight from the vitals of this visit', 'Poids issu des constantes de cette visite')}
                    </span>
                  )}
                </div>
              </div>
            </div>

            {/* Inventory Category Filter */}
            <div className="flex items-center gap-1.5">
              <span className="text-xs text-slate-500 font-medium hidden sm:inline">{L('Category', 'Catégorie')}:</span>
              <select
                value={selectedFilterCategory}
                onChange={(e) => setSelectedFilterCategory(e.target.value)}
                className="text-xs px-2.5 py-1 rounded-lg border border-slate-200 bg-white text-slate-900 font-medium focus:ring-1 focus:ring-teal-500"
              >
                <option value="all">{L('All stock', 'Tout le stock')} ({inventory.length})</option>
                {uniqueCategories.map((cat) => (
                  <option key={cat} value={cat}>
                    {cat}
                  </option>
                ))}
              </select>
            </div>
          </div>

          {weightError && (
            <div role="alert" data-testid="weight-required" className="p-2.5 rounded-lg border border-amber-300 bg-amber-50 text-amber-900 text-xs flex items-start gap-1.5">
              <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
              <span>{weightError}</span>
            </div>
          )}

          {/* Server mode: the server's mg/kg calculation (BR-009) with its guard/notice, for children. */}
          {dosingApi && isPediatric && <ServerDoseCalculator language={language} api={dosingApi} weightKg={currentWeight} />}

          {/* Dosing Suggestion Cards Grid (device dose table) */}
          {currentWeight !== null && (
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
                        title={`${L('Lot', 'Lot')} ${sug.item.batchNumber} · ${L('Exp.', 'Pér.')} ${sug.item.expiryDate}`}
                      >
                        {sug.item.stockQuantity} {sug.item.unit} {language === 'fr' ? 'en stock' : 'in stock'}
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
                        <span>{L('Duration', 'Durée')}: <strong>{L(`${sug.durationDays} days`, `${sug.durationDays} jours`)}</strong></span>
                        <span>{L('Dispense', 'Délivrer')}: <strong>{sug.quantityDispensed} {sug.item.unit}</strong></span>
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
                  {sug.suitable && (onApplyPrescription || onDispenseDirectly) && (
                    <div className="mt-3 pt-2.5 border-t border-slate-100 flex items-center justify-end gap-2">
                      <button
                        type="button"
                        onClick={() => handleApply(sug)}
                        className="flex items-center gap-1 px-2.5 py-1.5 rounded-lg border border-teal-300 bg-teal-50/60 hover:bg-teal-100 text-teal-800 text-xs font-semibold transition cursor-pointer"
                        title={L('Fill dosage, frequency and instructions into the form below', 'Remplir dose, fréquence et consignes dans le formulaire ci-dessous')}
                      >
                        {isApplied ? (
                          <>
                            <Check className="w-3.5 h-3.5 text-emerald-600" />
                            <span>{L('Applied', 'Appliqué')}</span>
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
                        title={L('Add this medicine to the prescription list', 'Ajouter ce médicament à la prescription')}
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
          )}
        </>
      )}
    </div>
  );
};
