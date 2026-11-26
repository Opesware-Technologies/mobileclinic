/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Fluid balance (intake/output for the shift) and a simple nursing care plan for one admission, saved as nursing form records
 * (kinds intake_output_chart and nursing_care_plan, reference = admission id). Server only: there is no device store for these records,
 * so in device-only mode the panels say so instead of pretending to save.
 */
import React, { useCallback, useEffect, useState } from 'react';
import type { InpatientAdmission } from '../../types/index';
import type { ClinicalRecord } from '../../api/inpatientApi';
import type { useInpatientSource } from '../../api/inpatientDataSource';
import { errorMessage } from '../../api/dataSourceCommon';
import { Badge, Button, EmptyState, FormField, Table, controlCls } from '../ui/index.tsx';

type Src = ReturnType<typeof useInpatientSource>;
interface Props { src: Src; admission: InpatientAdmission; language: string; canWrite: boolean }
const fieldCls = `${controlCls} min-h-10`;

export const NeedsServer: React.FC<{ language: string; what: string }> = ({ language, what }) => (
  <EmptyState
    title={language === 'fr' ? `${what} : nécessite le mode serveur` : `${what}: needs server mode`}
    body={language === 'fr'
      ? 'Ce formulaire est enregistré uniquement sur le serveur. Activez le module d’hospitalisation (serveur) pour l’utiliser ; rien n’est enregistré sur cet appareil.'
      : 'This form is saved on the server only. Switch on the inpatient server module to use it; nothing is saved on this device.'}
  />
);

/** Start of the current 12-hour nursing shift (07:00-19:00 / 19:00-07:00, local time). */
export function shiftStart(now: Date = new Date()): Date {
  const d = new Date(now);
  const h = d.getHours();
  if (h >= 7 && h < 19) d.setHours(7, 0, 0, 0);
  else { if (h < 7) d.setDate(d.getDate() - 1); d.setHours(19, 0, 0, 0); }
  return d;
}

export interface FluidEntry { direction: 'in' | 'out'; category: string; volumeMl: number; at: string; recordedBy?: string; id: string }
export function fluidEntries(records: ClinicalRecord[]): FluidEntry[] {
  return records.flatMap((r) => {
    const a = r.answers as Record<string, unknown>;
    const vol = Number(a.volumeMl);
    if ((a.direction !== 'in' && a.direction !== 'out') || !Number.isFinite(vol)) return [];
    return [{ id: r.id, direction: a.direction, category: String(a.category ?? ''), volumeMl: vol, at: String(a.at ?? r.recordedAt), recordedBy: r.recordedBy }];
  });
}
export function fluidTotals(entries: FluidEntry[], since: Date): { intake: number; output: number; balance: number } {
  const inShift = entries.filter((e) => Date.parse(e.at) >= since.getTime());
  const intake = inShift.filter((e) => e.direction === 'in').reduce((s, e) => s + e.volumeMl, 0);
  const output = inShift.filter((e) => e.direction === 'out').reduce((s, e) => s + e.volumeMl, 0);
  return { intake, output, balance: intake - output };
}

const CATEGORIES: Record<'in' | 'out', Array<[string, string, string]>> = {
  in: [['oral', 'Oral', 'Oral'], ['iv', 'IV fluids', 'Perfusion IV'], ['ng_feed', 'Tube feed', 'Alimentation par sonde'], ['blood', 'Blood product', 'Produit sanguin'], ['other', 'Other', 'Autre']],
  out: [['urine', 'Urine', 'Urine'], ['vomit', 'Vomit', 'Vomissements'], ['stool', 'Stool', 'Selles'], ['drain', 'Drain', 'Drain'], ['ng_aspirate', 'NG aspirate', 'Aspiration gastrique'], ['other', 'Other', 'Autre']],
};
const catLabel = (lang: string, dir: 'in' | 'out', c: string) => { const x = CATEGORIES[dir].find((k) => k[0] === c); return x ? (lang === 'fr' ? x[2] : x[1]) : c; };

function useRecords(src: Src, kind: 'intake_output_chart' | 'nursing_care_plan', admission: InpatientAdmission) {
  const [items, setItems] = useState<ClinicalRecord[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const load = useCallback(() => {
    setError(null);
    src.loadForms(kind, admission.patientId, admission.id).then(setItems, (e) => setError(errorMessage(e)));
  }, [src.loadForms, kind, admission.patientId, admission.id]);
  useEffect(() => { load(); }, [load]);
  return { items, error, reload: load };
}

export const FluidBalancePanel: React.FC<Props> = ({ src, admission, language, canWrite }) => {
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const recs = useRecords(src, 'intake_output_chart', admission);
  const [direction, setDirection] = useState<'in' | 'out'>('in');
  const [category, setCategory] = useState('');
  const [volume, setVolume] = useState('');
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [ok, setOk] = useState<string | null>(null);
  if (src.mode !== 'api') return <NeedsServer language={language} what={tr('Fluid balance', 'Bilan hydrique')} />;

  const since = shiftStart();
  const entries = fluidEntries(recs.items ?? []).sort((a, b) => b.at.localeCompare(a.at));
  const shift = entries.filter((e) => Date.parse(e.at) >= since.getTime());
  const totals = fluidTotals(entries, since);
  const save = async (e: React.FormEvent) => {
    e.preventDefault();
    const vol = Number(volume);
    if (!category) { setErr(tr('Choose what was taken in or passed out.', 'Choisissez l’apport ou la perte.')); return; }
    if (!volume.trim() || !Number.isFinite(vol) || vol <= 0 || vol > 5000) { setErr(tr('Enter a volume between 1 and 5000 mL.', 'Saisissez un volume entre 1 et 5000 mL.')); return; }
    setBusy(true); setErr(null); setOk(null);
    try {
      await src.createForm({ kind: 'intake_output_chart', patientId: admission.patientId, admissionId: admission.id, answers: { direction, category, volumeMl: vol, at: new Date().toISOString() } });
      setVolume(''); setCategory('');
      setOk(tr('Entry saved.', 'Entrée enregistrée.'));
      recs.reload();
    } catch (x) { setErr(`${tr('Entry not saved', 'Entrée non enregistrée')}: ${errorMessage(x)}`); } finally { setBusy(false); }
  };

  return (
    <div className="space-y-4" data-testid="fluid-balance">
      <div className="grid grid-cols-3 gap-2 text-center">
        <div className="rounded-xl border border-slate-200 bg-white p-3"><p className="text-xs text-slate-600">{tr('In this shift', 'Entrées (poste)')}</p><p className="text-lg font-semibold tabular-nums">{totals.intake} mL</p></div>
        <div className="rounded-xl border border-slate-200 bg-white p-3"><p className="text-xs text-slate-600">{tr('Out this shift', 'Sorties (poste)')}</p><p className="text-lg font-semibold tabular-nums">{totals.output} mL</p></div>
        <div className="rounded-xl border border-slate-200 bg-white p-3"><p className="text-xs text-slate-600">{tr('Balance', 'Bilan')}</p><p className="text-lg font-semibold tabular-nums" data-testid="fluid-balance-total">{totals.balance > 0 ? '+' : ''}{totals.balance} mL</p></div>
      </div>
      <p className="text-xs text-slate-600">{tr('Shift started', 'Début du poste')} {since.toLocaleString(language === 'fr' ? 'fr-FR' : 'en-GB', { hour: '2-digit', minute: '2-digit', day: 'numeric', month: 'short' })}</p>
      {canWrite && (
        <form noValidate onSubmit={save} className="grid gap-3 sm:grid-cols-4 items-end">
          <FormField label={tr('In or out', 'Entrée ou sortie')} required>
            {(p) => (
              <select {...p} value={direction} onChange={(e) => { setDirection(e.target.value as 'in' | 'out'); setCategory(''); }} className={fieldCls}>
                <option value="in">{tr('Intake', 'Entrée')}</option>
                <option value="out">{tr('Output', 'Sortie')}</option>
              </select>
            )}
          </FormField>
          <FormField label={tr('Type', 'Type')} required>
            {(p) => (
              <select {...p} value={category} onChange={(e) => setCategory(e.target.value)} className={fieldCls}>
                <option value="">{tr('Choose', 'Choisir')}</option>
                {CATEGORIES[direction].map(([k, en, fr]) => <option key={k} value={k}>{language === 'fr' ? fr : en}</option>)}
              </select>
            )}
          </FormField>
          <FormField label={tr('Volume (mL)', 'Volume (mL)')} required>
            {(p) => <input {...p} type="number" inputMode="numeric" min={1} max={5000} value={volume} onChange={(e) => setVolume(e.target.value)} className={`${fieldCls} tabular-nums`} />}
          </FormField>
          <Button type="submit" busy={busy}>{tr('Add entry', 'Ajouter')}</Button>
        </form>
      )}
      {err && <p role="alert" className="text-sm text-red-800">{err}</p>}
      {ok && <p role="status" className="text-sm text-emerald-800">{ok}</p>}
      {recs.error && <p role="alert" className="text-sm text-red-800">{tr('Could not load the fluid chart', 'Impossible de charger le bilan hydrique')}: {recs.error}</p>}
      {recs.items === null && !recs.error ? <p role="status" className="text-sm text-slate-600">{tr('Loading…', 'Chargement…')}</p>
        : shift.length === 0 ? <p className="text-sm text-slate-600">{tr('No entry this shift yet.', 'Aucune entrée pendant ce poste.')}</p>
          : (
            <Table label={tr('Fluid entries this shift', 'Entrées et sorties du poste')}>
              <thead><tr><th scope="col">{tr('Time', 'Heure')}</th><th scope="col">{tr('In / out', 'Entrée / sortie')}</th><th scope="col">{tr('Type', 'Type')}</th><th scope="col">mL</th><th scope="col">{tr('By', 'Par')}</th></tr></thead>
              <tbody>
                {shift.map((e) => (
                  <tr key={e.id}>
                    <td className="tabular-nums whitespace-nowrap">{new Date(e.at).toLocaleTimeString(language === 'fr' ? 'fr-FR' : 'en-GB', { hour: '2-digit', minute: '2-digit' })}</td>
                    <td><Badge tone={e.direction === 'in' ? 'info' : 'neutral'}>{e.direction === 'in' ? tr('In', 'Entrée') : tr('Out', 'Sortie')}</Badge></td>
                    <td>{catLabel(language, e.direction, e.category)}</td>
                    <td className="tabular-nums">{e.volumeMl}</td>
                    <td className="text-slate-600">{e.recordedBy ?? '—'}</td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
    </div>
  );
};

const PLAN_FIELDS: Array<[string, string, string]> = [
  ['problem', 'Nursing problem', 'Problème infirmier'],
  ['goal', 'Goal', 'Objectif'],
  ['interventions', 'Planned care', 'Soins prévus'],
  ['evaluation', 'Evaluation', 'Évaluation'],
];

export const CarePlanPanel: React.FC<Props> = ({ src, admission, language, canWrite }) => {
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const recs = useRecords(src, 'nursing_care_plan', admission);
  const latest = (recs.items ?? []).slice().sort((a, b) => b.updatedAt.localeCompare(a.updatedAt))[0];
  const [draft, setDraft] = useState<Record<string, string> | null>(null);
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [ok, setOk] = useState<string | null>(null);
  if (src.mode !== 'api') return <NeedsServer language={language} what={tr('Care plan', 'Plan de soins')} />;
  const stored = (latest?.answers ?? {}) as Record<string, unknown>;
  const val = (k: string) => draft?.[k] ?? (typeof stored[k] === 'string' ? (stored[k] as string) : '');
  const save = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!val('problem').trim() || !val('interventions').trim()) { setErr(tr('The nursing problem and the planned care are required.', 'Le problème infirmier et les soins prévus sont obligatoires.')); return; }
    const answers = Object.fromEntries(PLAN_FIELDS.map(([k]) => [k, val(k).trim()]));
    setBusy(true); setErr(null); setOk(null);
    try {
      if (latest) await src.updateForm(latest, { ...answers, admissionId: admission.id });
      else await src.createForm({ kind: 'nursing_care_plan', patientId: admission.patientId, admissionId: admission.id, answers });
      setDraft(null); setOk(tr('Care plan saved.', 'Plan de soins enregistré.'));
      recs.reload();
    } catch (x) { setErr(`${tr('Care plan not saved', 'Plan de soins non enregistré')}: ${errorMessage(x)}`); } finally { setBusy(false); }
  };
  return (
    <form noValidate onSubmit={save} className="space-y-3" data-testid="care-plan">
      {recs.error && <p role="alert" className="text-sm text-red-800">{tr('Could not load the care plan', 'Impossible de charger le plan de soins')}: {recs.error}</p>}
      {latest && <p className="text-xs text-slate-600">{tr('Last updated by', 'Dernière mise à jour par')} {latest.updatedBy}, {new Date(latest.updatedAt).toLocaleString(language === 'fr' ? 'fr-FR' : 'en-GB')}</p>}
      {recs.items === null && !recs.error && <p role="status" className="text-sm text-slate-600">{tr('Loading…', 'Chargement…')}</p>}
      {PLAN_FIELDS.map(([k, en, fr]) => (
        <FormField key={k} label={language === 'fr' ? fr : en} required={k === 'problem' || k === 'interventions'}>
          {(p) => <textarea {...p} rows={2} readOnly={!canWrite} value={val(k)} onChange={(e) => setDraft((d) => ({ ...(d ?? {}), [k]: e.target.value }))} className={controlCls} />}
        </FormField>
      ))}
      {err && <p role="alert" className="text-sm text-red-800">{err}</p>}
      {ok && <p role="status" className="text-sm text-emerald-800">{ok}</p>}
      {canWrite && <div className="flex justify-end"><Button type="submit" busy={busy}>{latest ? tr('Update care plan', 'Mettre à jour le plan') : tr('Save care plan', 'Enregistrer le plan')}</Button></div>}
    </form>
  );
};
