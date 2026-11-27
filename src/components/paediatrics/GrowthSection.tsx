/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Growth: today's measured weight / length-or-height / MUAC / head circumference, the server z-scores (POST /inpatient-acute/paediatrics/
 * growth-zscores, from the clinic's imported WHO LMS tables) and the saved history (neonatal form records, kind "growth_curve") plotted
 * by GrowthCharts. There is no separate anthropometry route on the server, so the measurement is saved as that form-record kind.
 * Device mode (api.neonatal OFF): the entered weight is still used for dosing, but nothing is saved or scored ("needs server mode").
 */
import React, { useCallback, useEffect, useMemo, useState } from 'react';
import type { Patient } from '../../types/index.ts';
import { toProblemInfo } from '../../api/apiCommon';
import type { createPaediatricsApi, PaedGrowthRequest } from '../../api/clinicalWiringApi';
import { type createPaediatricFormsApi, type GrowthAnswers, type GrowthIndicator, ageInMonths, toGrowthAnswers } from '../../api/paediatricsApi';
import { validateMeasuredWeight, weightProblemText } from '../../lib/dosing.ts';
import { useSubmitGuard, formatDate, todayIso } from '../../hooks';
import { Badge, Button, FormField, Table, controlCls } from '../ui/index.tsx';
import { Panel } from '../ui/page.tsx';
import { tr } from '../../i18n/wiringScreens';
import { indicatorLabel, zBand, zText } from './labels.ts';
import { GrowthCharts } from './GrowthCharts.tsx';

export interface MeasuredWeight { kg: number; measuredOn: string; source: 'entered' | 'growth' | 'vitals' | 'device' }

type Form = { measuredOn: string; weightKg: string; heightCm: string; heightMethod: 'length' | 'height' | ''; muacMm: string; headCm: string };
const emptyForm = (): Form => ({ measuredOn: todayIso(), weightKg: '', heightCm: '', heightMethod: '', muacMm: '', headCm: '' });

const RANGES = { heightCm: [30, 220], muacMm: [60, 350], headCm: [20, 70] } as const;
const parse = (s: string) => (s.trim() === '' ? undefined : Number(s.replace(',', '.')));

/** Field errors for the measurement (EN/FR); empty when it can be saved. At least one value is required. */
export function growthFormErrors(f: Form, dob: string, ageYears: number | undefined, language?: string): Record<string, string> {
  const t = tr(language);
  const e: Record<string, string> = {};
  const today = todayIso();
  if (!dob) e.dob = t('Date of birth is required for growth z-scores.', 'La date de naissance est requise pour les z-scores.');
  else if (dob > today) e.dob = t('Cannot be in the future.', 'Ne peut pas être dans le futur.');
  if (!f.measuredOn) e.measuredOn = t('Required.', 'Obligatoire.');
  else if (f.measuredOn > today) e.measuredOn = t('Cannot be in the future.', 'Ne peut pas être dans le futur.');
  else if (dob && f.measuredOn < dob) e.measuredOn = t('Before the date of birth.', 'Avant la date de naissance.');
  if (f.weightKg.trim()) { const w = validateMeasuredWeight(f.weightKg, ageYears); if (!w.ok) e.weightKg = weightProblemText(w, language)!; }
  const chk = (k: 'heightCm' | 'muacMm' | 'headCm', unit: string) => {
    const v = parse(f[k]);
    if (v === undefined) return;
    const [lo, hi] = RANGES[k];
    if (!Number.isFinite(v) || v < lo || v > hi) e[k] = t(`Outside the plausible range (${lo}–${hi} ${unit}).`, `Hors de la plage plausible (${lo}–${hi} ${unit}).`);
  };
  chk('heightCm', 'cm'); chk('muacMm', 'mm'); chk('headCm', 'cm');
  if (f.heightCm.trim() && !f.heightMethod) e.heightMethod = t('Choose length (lying) or height (standing).', 'Choisissez couchée ou debout.');
  if (!f.weightKg.trim() && !f.heightCm.trim() && !f.muacMm.trim() && !f.headCm.trim()) e.weightKg = e.weightKg ?? t('Enter at least one measurement.', 'Saisissez au moins une mesure.');
  return e;
}

export const GrowthSection: React.FC<{
  language: 'en' | 'fr';
  patient: Patient;
  dob: string;
  setDob: (v: string) => void;
  formsApi: ReturnType<typeof createPaediatricFormsApi> | null;
  zApi: ReturnType<typeof createPaediatricsApi> | null;
  canWrite: boolean;
  /** The weight to use for dosing: the valid one being entered, else the latest saved one. */
  onWeight: (w: MeasuredWeight | null) => void;
}> = ({ language, patient, dob, setDob, formsApi, zApi, canWrite, onWeight }) => {
  const t = tr(language);
  const [f, setF] = useState<Form>(emptyForm);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [history, setHistory] = useState<GrowthAnswers[] | null>(null);
  const [historyError, setHistoryError] = useState<string | null>(null);
  const [tick, setTick] = useState(0);
  const [zProblems, setZProblems] = useState<string[]>([]);
  const [saved, setSaved] = useState<string | null>(null);
  const [saveError, setSaveError] = useState<string | null>(null);
  const guard = useSubmitGuard();
  const sex = patient.gender === 'male' || patient.gender === 'female' ? patient.gender : null;
  const ageYears = typeof patient.age === 'number' ? patient.age : undefined;

  useEffect(() => { setF(emptyForm()); setErrors({}); setSaved(null); setSaveError(null); setZProblems([]); }, [patient.id]);

  // Saved history (server).
  useEffect(() => {
    if (!formsApi) { setHistory(null); setHistoryError(null); return undefined; }
    let live = true;
    (async () => {
      const out: GrowthAnswers[] = [];
      let cursor: string | undefined;
      for (let i = 0; i < 10; i++) {
        const page = await formsApi.list('growth_curve', patient.id, cursor);
        for (const r of page.items ?? []) { const g = toGrowthAnswers(r); if (g) out.push(g); }
        if (!page.nextCursor) break;
        cursor = page.nextCursor;
      }
      return out;
    })().then((rows) => { if (live) { setHistory(rows); setHistoryError(null); } }, (e) => { if (live) { setHistory(null); setHistoryError(toProblemInfo(e).message); } });
    return () => { live = false; };
  }, [formsApi, patient.id, tick]);

  // Date of birth from the latest saved measurement when the screen has none.
  useEffect(() => {
    if (dob || !history?.length) return;
    const latest = [...history].sort((a, b) => b.measuredOn.localeCompare(a.measuredOn))[0];
    if (latest?.dateOfBirth) setDob(latest.dateOfBirth);
  }, [history, dob, setDob]);

  // Length (lying) under 2 years, height (standing) from 2 years: suggested from the DOB, the clinician can change it.
  useEffect(() => {
    if (f.heightMethod || !dob || !f.measuredOn) return;
    const m = ageInMonths(dob, f.measuredOn);
    if (m !== null && f.heightCm.trim()) setF((o) => ({ ...o, heightMethod: m < 24 ? 'length' : 'height' }));
  }, [dob, f.measuredOn, f.heightCm, f.heightMethod]);

  // Weight for dosing.
  const latestSaved = useMemo(() => (history ?? []).filter((h) => h.weightKg !== undefined).sort((a, b) => b.measuredOn.localeCompare(a.measuredOn))[0], [history]);
  const enteredCheck = f.weightKg.trim() ? validateMeasuredWeight(f.weightKg, ageYears) : null;
  const enteredKg = enteredCheck?.ok ? enteredCheck.kg : null;
  useEffect(() => {
    if (enteredKg !== null && f.measuredOn) onWeight({ kg: enteredKg, measuredOn: f.measuredOn, source: 'entered' });
    else if (latestSaved?.weightKg !== undefined) onWeight({ kg: latestSaved.weightKg, measuredOn: latestSaved.measuredOn, source: 'growth' });
    else onWeight(null);
  }, [enteredKg, f.measuredOn, latestSaved, onWeight]);

  const set = (k: keyof Form) => (v: string) => { setF((o) => ({ ...o, [k]: v })); setErrors((e) => { const n = { ...e }; delete n[k]; return n; }); setSaved(null); };

  const computeZ = useCallback(async (): Promise<{ z: Partial<Record<GrowthIndicator, number>>; problems: string[]; reference?: string }> => {
    const z: Partial<Record<GrowthIndicator, number>> = {};
    const problems: string[] = [];
    let reference: string | undefined;
    if (!zApi || !sex) return { z, problems: sex ? [] : [t('Sex not recorded as female/male: z-scores cannot be calculated.', 'Sexe non renseigné (féminin/masculin) : z-scores impossibles.')] };
    const w = parse(f.weightKg); const h = parse(f.heightCm); const hc = parse(f.headCm);
    const jobs: Array<[GrowthIndicator, number]> = [];
    if (w !== undefined) jobs.push(['weight_for_age', w]);
    if (h !== undefined) jobs.push([f.heightMethod === 'length' ? 'length_for_age' : 'height_for_age', h]);
    if (w !== undefined && h !== undefined) jobs.push(['bmi_for_age', Math.round((w / ((h / 100) ** 2)) * 10) / 10]);
    if (hc !== undefined) jobs.push(['head_circumference_for_age', hc]);
    for (const [indicator, value] of jobs) {
      try {
        const r = await zApi.growthZScore({ indicator, sex, dateOfBirth: dob, measuredOn: f.measuredOn, value } as PaedGrowthRequest);
        if (typeof r?.zScore === 'number') { z[indicator] = r.zScore; reference = reference ?? `${r.source} ${r.version}`; }
      } catch (e) { problems.push(`${indicatorLabel(indicator, language)}: ${toProblemInfo(e).message}`); }
    }
    return { z, problems, reference };
  }, [zApi, sex, f, dob, t, language]);

  const save = async () => {
    setSaved(null); setSaveError(null); setZProblems([]);
    const e = growthFormErrors(f, dob, ageYears, language);
    setErrors(e);
    if (Object.keys(e).length || !formsApi || !sex) { if (!sex) setSaveError(t('Sex not recorded as female/male on the patient record.', 'Sexe non renseigné (féminin/masculin) dans le dossier.')); return; }
    try {
      const out = await guard.run({ patient: patient.id, f, dob }, async (key) => {
        const { z, problems, reference } = await computeZ();
        setZProblems(problems);
        const answers: GrowthAnswers = {
          measuredOn: f.measuredOn, dateOfBirth: dob, sex,
          ...(parse(f.weightKg) !== undefined ? { weightKg: parse(f.weightKg) } : {}),
          ...(parse(f.heightCm) !== undefined ? { heightCm: parse(f.heightCm), heightMethod: f.heightMethod || undefined } : {}),
          ...(parse(f.muacMm) !== undefined ? { muacMm: parse(f.muacMm) } : {}),
          ...(parse(f.headCm) !== undefined ? { headCircumferenceCm: parse(f.headCm) } : {}),
          ...(Object.keys(z).length ? { zScores: z as Record<string, number> } : {}),
          ...(reference ? { reference } : {}),
        };
        return formsApi.create({ kind: 'growth_curve', patientId: patient.id, answers: answers as unknown as Record<string, unknown> }, key);
      });
      if (out === undefined) return;
      setSaved(t(`Measurement of ${formatDate(f.measuredOn, language)} saved.`, `Mesure du ${formatDate(f.measuredOn, language)} enregistrée.`));
      setF(emptyForm());
      setTick((n) => n + 1);
    } catch (err) { setSaveError(toProblemInfo(err).message); }
  };

  const sorted = useMemo(() => [...(history ?? [])].sort((a, b) => b.measuredOn.localeCompare(a.measuredOn)), [history]);
  const err = (k: string) => errors[k] ?? null;

  return (
    <Panel title={t('Growth', 'Croissance')} data-testid="paed-growth">
      <div className="space-y-4">
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <FormField label={t('Date of birth', 'Date de naissance')} required error={err('dob')} hint={t('Needed for z-scores and due vaccines.', 'Nécessaire pour les z-scores et les vaccins dus.')}>
            {(p) => <input {...p} type="date" max={todayIso()} className={controlCls} value={dob} onChange={(e) => { setDob(e.target.value); setErrors((o) => { const n = { ...o }; delete n.dob; return n; }); }} />}
          </FormField>
          <FormField label={t('Measured on', 'Mesuré le')} required error={err('measuredOn')}>
            {(p) => <input {...p} type="date" max={todayIso()} className={controlCls} value={f.measuredOn} onChange={(e) => set('measuredOn')(e.target.value)} />}
          </FormField>
          <FormField label={t('Weight (kg)', 'Poids (kg)')} error={err('weightKg')} hint={t('Measured on a scale; used for dosing.', 'Mesuré sur une balance ; utilisé pour les doses.')}>
            {(p) => <input {...p} inputMode="decimal" className={controlCls} value={f.weightKg} onChange={(e) => set('weightKg')(e.target.value)} />}
          </FormField>
          <FormField label={t('Length / height (cm)', 'Taille (cm)')} error={err('heightCm')}>
            {(p) => <input {...p} inputMode="decimal" className={controlCls} value={f.heightCm} onChange={(e) => set('heightCm')(e.target.value)} />}
          </FormField>
          <FormField label={t('Measured lying or standing', 'Mesure couchée ou debout')} error={err('heightMethod')}>
            {(p) => (
              <select {...p} className={controlCls} value={f.heightMethod} onChange={(e) => set('heightMethod')(e.target.value)}>
                <option value=""></option>
                <option value="length">{t('Length (lying, under 2 years)', 'Couchée (moins de 2 ans)')}</option>
                <option value="height">{t('Height (standing)', 'Debout')}</option>
              </select>
            )}
          </FormField>
          <FormField label={t('MUAC (mm)', 'PB (mm)')} error={err('muacMm')} hint={t('Mid-upper arm circumference', 'Périmètre brachial')}>
            {(p) => <input {...p} inputMode="numeric" className={controlCls} value={f.muacMm} onChange={(e) => set('muacMm')(e.target.value)} />}
          </FormField>
          <FormField label={t('Head circumference (cm)', 'Périmètre crânien (cm)')} error={err('headCm')}>
            {(p) => <input {...p} inputMode="decimal" className={controlCls} value={f.headCm} onChange={(e) => set('headCm')(e.target.value)} />}
          </FormField>
        </div>

        {formsApi ? (
          canWrite ? (
            <div className="flex flex-wrap items-center gap-2">
              <Button onClick={save} busy={guard.busy}>{t('Calculate z-scores and save', 'Calculer les z-scores et enregistrer')}</Button>
              {!zApi && <span className="text-xs text-slate-600">{t('z-scores are not available on this server; the measurement is saved without them.', 'Les z-scores ne sont pas disponibles sur ce serveur ; la mesure est enregistrée sans eux.')}</span>}
            </div>
          ) : <p className="text-sm text-slate-600">{t('Read-only: only a clinician can save measurements.', 'Lecture seule : seul un clinicien peut enregistrer des mesures.')}</p>
        ) : (
          <p className="p-2 rounded border border-slate-200 bg-slate-50 text-sm text-slate-700" data-testid="paed-growth-device">
            {t('Needs server mode: growth z-scores and the saved growth chart use the server (neonatal module). The weight entered here is still used for dosing on this screen.',
              'Nécessite le mode serveur : les z-scores et la courbe de croissance enregistrée utilisent le serveur (module néonatal). Le poids saisi ici reste utilisé pour les doses sur cet écran.')}
          </p>
        )}
        {saved && <div role="status" className="p-2 rounded border border-emerald-200 bg-emerald-50 text-emerald-900 text-sm">{saved}</div>}
        {saveError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-sm">{t('Measurement not saved', 'Mesure non enregistrée')}: {saveError}</div>}
        {zProblems.length > 0 && (
          <div role="alert" className="p-2 rounded border border-amber-300 bg-amber-50 text-amber-900 text-sm">
            <div className="font-medium">{t('Some z-scores could not be calculated (the measurement is saved):', 'Certains z-scores n’ont pas pu être calculés (la mesure est enregistrée) :')}</div>
            <ul className="list-disc pl-5">{zProblems.map((p) => <li key={p}>{p}</li>)}</ul>
          </div>
        )}

        {formsApi && (
          <>
            {historyError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-sm">{t('Growth history could not be loaded', 'L’historique de croissance n’a pas pu être chargé')}: {historyError}</div>}
            <GrowthCharts language={language} rows={history ?? []} dob={dob} />
            {sorted.length > 0 && (
              <Table label={t('Saved measurements', 'Mesures enregistrées')}>
                <thead><tr>
                  <th>{t('Date', 'Date')}</th><th>{t('Weight', 'Poids')}</th><th>{t('Length / height', 'Taille')}</th><th>{t('MUAC', 'PB')}</th><th>{t('z-scores (server)', 'z-scores (serveur)')}</th>
                </tr></thead>
                <tbody>
                  {sorted.map((h) => (
                    <tr key={`${h.measuredOn}-${(h as { id?: string }).id ?? ''}`}>
                      <td>{formatDate(h.measuredOn, language)}</td>
                      <td>{h.weightKg !== undefined ? `${h.weightKg} kg` : '—'}</td>
                      <td>{h.heightCm !== undefined ? `${h.heightCm} cm${h.heightMethod ? ` (${h.heightMethod === 'length' ? t('lying', 'couchée') : t('standing', 'debout')})` : ''}` : '—'}</td>
                      <td>{h.muacMm !== undefined ? `${h.muacMm} mm` : '—'}</td>
                      <td>
                        <div className="flex flex-wrap gap-1">
                          {Object.entries(h.zScores ?? {}).map(([k, z]) => <Badge key={k} tone={zBand(z)}>{indicatorLabel(k, language)} {zText(z, language)}</Badge>)}
                          {Object.keys(h.zScores ?? {}).length === 0 && <span className="text-xs text-slate-500">{t('none', 'aucun')}</span>}
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </Table>
            )}
          </>
        )}
      </div>
    </Panel>
  );
};
