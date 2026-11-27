/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Server paediatric dose calculation: POST /api/v1/orders-medication/dosing/paediatric-doses (BR-009; flag api.orders_medication).
 * The prescriber chooses the mg/kg (no default); the weight is the MEASURED weight passed in (never estimated). The server returns
 * mg (and mL when a concentration is given) plus its guard/notice, shown verbatim. A refusal (e.g. FEATURE_NOT_ENABLED while the clinic's
 * paediatric_auto_dose gate is OFF) is shown as is. CLINICAL-RISK: plain arithmetic, no maximum dose is applied: the prescriber checks it.
 */
import React, { useState } from 'react';
import { toProblemInfo } from '../../api/apiCommon';
import type { createPaediatricDosingApi, PaediatricDoseResult } from '../../api/paediatricsApi';
import { Button, controlCls } from '../ui/index.tsx';
import { tr } from '../../i18n/wiringScreens';
import { formatNumber } from '../../hooks';

export const ServerDoseCalculator: React.FC<{
  language: string;
  api: ReturnType<typeof createPaediatricDosingApi>;
  /** The measured weight, or null when there is none (the calculation is then blocked). */
  weightKg: number | null;
  /** Optional: apply the server result to a prescription form (dose text only; frequency and duration stay the prescriber's). */
  onApplyDose?: (dose: { mg: number; ml?: number | null; mgPerKg: number }) => void;
}> = ({ language, api, weightKg, onApplyDose }) => {
  const t = tr(language);
  const [mgPerKg, setMgPerKg] = useState('');
  const [conc, setConc] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [result, setResult] = useState<(PaediatricDoseResult & { forWeight: number; mgPerKg: number }) | null>(null);

  const go = async () => {
    setError(null); setResult(null);
    if (weightKg === null) { setError(t('Enter the measured weight first.', 'Saisissez d’abord le poids mesuré.')); return; }
    const mk = Number(mgPerKg.replace(',', '.'));
    if (!mgPerKg.trim() || !Number.isFinite(mk) || mk <= 0) { setError(t('Enter the dose in mg/kg chosen by the prescriber.', 'Saisissez la dose en mg/kg choisie par le prescripteur.')); return; }
    const c = conc.trim() ? Number(conc.replace(',', '.')) : null;
    if (c !== null && (!Number.isFinite(c) || c <= 0)) { setError(t('The concentration must be a number above zero.', 'La concentration doit être un nombre supérieur à zéro.')); return; }
    setBusy(true);
    try {
      const r = await api.paediatricDose({ weightKg, mgPerKg: mk, ...(c !== null ? { concentrationMgPerMl: c } : {}) });
      setResult({ ...r, forWeight: weightKg, mgPerKg: mk });
    } catch (e) { setError(toProblemInfo(e).message); } finally { setBusy(false); }
  };

  return (
    <div className="space-y-2 border border-slate-200 rounded-xl p-3 bg-white" data-testid="server-dose-calculator">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h4 className="text-sm font-semibold text-slate-900">{t('Server dose calculation (mg/kg)', 'Calcul de dose serveur (mg/kg)')}</h4>
        <span className="text-xs text-slate-600">{weightKg === null ? t('No measured weight', 'Pas de poids mesuré') : t(`Weight used: ${formatNumber(weightKg, language)} kg`, `Poids utilisé : ${formatNumber(weightKg, language)} kg`)}</span>
      </div>
      <div className="grid gap-2 sm:grid-cols-3 items-end">
        <label className="flex flex-col gap-1 text-xs font-medium text-slate-800">{t('Dose (mg/kg) *', 'Dose (mg/kg) *')}
          <input aria-label={t('Dose (mg/kg)', 'Dose (mg/kg)')} inputMode="decimal" className={controlCls} value={mgPerKg} onChange={(e) => setMgPerKg(e.target.value)} />
        </label>
        <label className="flex flex-col gap-1 text-xs font-medium text-slate-800">{t('Concentration (mg/mL, optional)', 'Concentration (mg/mL, facultatif)')}
          <input aria-label={t('Concentration (mg/mL)', 'Concentration (mg/mL)')} inputMode="decimal" className={controlCls} value={conc} onChange={(e) => setConc(e.target.value)} />
        </label>
        <Button onClick={go} busy={busy} disabled={weightKg === null}>{t('Calculate on the server', 'Calculer sur le serveur')}</Button>
      </div>
      {error && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-xs">{error}</div>}
      {result && (
        <div role="status" className="p-2 rounded border border-teal-200 bg-teal-50 text-sm text-slate-900 space-y-1" data-testid="server-dose-result">
          <div className="font-semibold">
            {formatNumber(result.mg, language)} mg{typeof result.ml === 'number' ? ` · ${formatNumber(result.ml, language)} mL` : ''}
            <span className="font-normal text-xs text-slate-600"> ({formatNumber(result.mgPerKg, language)} mg/kg × {formatNumber(result.forWeight, language)} kg)</span>
          </div>
          {result.guard && <div className="text-xs text-amber-900">{t('Server guard', 'Garde-fou serveur')}: {result.guard}</div>}
          {result.notice && <div className="text-xs text-slate-700">{result.notice}</div>}
          <div className="text-xs text-slate-700">{t('Arithmetic only: no maximum dose is applied. Check the dose against your formulary.', 'Calcul arithmétique uniquement : aucune dose maximale n’est appliquée. Vérifiez la dose dans votre formulaire.')}</div>
          {onApplyDose && <Button size="sm" tone="plain" onClick={() => onApplyDose({ mg: result.mg, ml: result.ml, mgPerKg: result.mgPerKg })}>{t('Use this dose in the prescription', 'Utiliser cette dose dans la prescription')}</Button>}
        </div>
      )}
    </div>
  );
};
