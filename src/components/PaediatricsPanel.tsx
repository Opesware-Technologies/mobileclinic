/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Paediatrics: WHO growth z-scores and EPI immunisation assessment from the clinic's imported reference data (flag api.neonatal; renders nothing and
 * sends nothing when OFF). No reference data is bundled: with none imported the server refuses and the refusal is shown. Decision support only.
 */
import React, { useEffect, useState } from 'react';
import { moduleCalls, toProblemInfo, type Client } from '../api/apiCommon';
import { useSubmitGuard, savingLabel, useFieldErrors, requiredMsg, useSaveFeedback, useUnsavedChanges, isDraftDirty, formatDate, todayIso } from '../hooks';
import { useModuleApi } from '../api/moduleSource';
import { createPaediatricsApi, type PaedGrowthRequest, type PaedImmunisationRequest } from '../api/clinicalWiringApi';
import { tr } from '../i18n/wiringScreens';
import { Btn, CalcCard, Feedback, ResultView, Shell, type PanelProps, useAction, useList } from './wiring/kit.tsx';

const INDICATORS = ['weight_for_age', 'length_for_age', 'height_for_age', 'bmi_for_age', 'head_circumference_for_age'];

/**
 * Immunisation administration records (module 43, flag api.immunisation_cold_chain) on the existing Java endpoints:
 * GET /schedule (the clinic's IMPORTED EPI schedule; the server refuses when none is imported) and POST /vaccinations
 * (validated by EpiStandard: vaccine from the schedule, dose 1-20, administeredOn not in the future, optional lotNumber/site).
 * The administering user is the authenticated caller (recorded server-side as createdBy).
 */
export interface EpiScheduleDose { vaccine: string; dose: number; name?: string }
export interface EpiSchedule { source?: string; version?: string; doses: EpiScheduleDose[] }
export interface VaccinationInput { subjectRef: string; facilityId?: string; data: { vaccine: string; dose: number; administeredOn: string; lotNumber?: string; site?: string; dateOfBirth?: string } }
export const VACCINATION_SITES = ['left_thigh', 'right_thigh', 'left_upper_arm', 'right_upper_arm', 'oral', 'other'] as const;
const SITE_LABEL: Record<string, [string, string]> = {
  left_thigh: ['Left thigh', 'Cuisse gauche'], right_thigh: ['Right thigh', 'Cuisse droite'], left_upper_arm: ['Left upper arm', 'Bras gauche'],
  right_upper_arm: ['Right upper arm', 'Bras droit'], oral: ['Oral', 'Voie orale'], other: ['Other', 'Autre'],
};

export function createImmunisationApi(client: Client) {
  const m = moduleCalls(client, '/api/v1/immunisation-cold-chain');
  return {
    schedule: () => m.get<EpiSchedule>('/schedule'),
    recordVaccination: (input: VaccinationInput, key: string) => m.create<{ id: string; status: string }>('/vaccinations', input, key),
  };
}

type DoseRow = { vaccine: string; dose: string; date: string };
const emptyRow = (): DoseRow => ({ vaccine: '', dose: '', date: '' });

/** Structured "doses already given" rows -> the neonatal assessment's `given` list, with per-row errors. */
export function dosesFromRows(rows: DoseRow[], language?: string): { given: NonNullable<PaedImmunisationRequest['given']>; errors: Record<string, string> } {
  const t = tr(language);
  const given: NonNullable<PaedImmunisationRequest['given']> = [];
  const errors: Record<string, string> = {};
  rows.forEach((r, i) => {
    if (!r.vaccine && !r.dose && !r.date) return;
    const n = Number(r.dose);
    if (!r.vaccine) errors[`row${i}-vaccine`] = t('Choose a vaccine.', 'Choisissez un vaccin.');
    if (!Number.isInteger(n) || n < 1 || n > 20) errors[`row${i}-dose`] = t('Dose number 1 to 20.', 'Numéro de dose de 1 à 20.');
    if (!/^\d{4}-\d{2}-\d{2}$/.test(r.date)) errors[`row${i}-date`] = t('Enter the date given.', 'Saisissez la date d’administration.');
    if (!errors[`row${i}-vaccine`] && !errors[`row${i}-dose`] && !errors[`row${i}-date`]) given.push({ vaccineCode: r.vaccine, doseNumber: n, givenOn: r.date });
  });
  return { given, errors };
}

const inputCls = 'border rounded px-2 py-1 bg-white text-sm';

/** Vaccine picker: the imported schedule's vaccines when available; free code entry only when no schedule could be read. */
const VaccinePicker: React.FC<{ value: string; onChange: (v: string) => void; vaccines: string[]; label: string; extra?: Record<string, unknown> }> = ({ value, onChange, vaccines, label, extra }) =>
  vaccines.length ? (
    <select {...extra} aria-label={label} value={value} onChange={(e) => onChange(e.target.value)} className={inputCls}>
      <option value=""></option>
      {vaccines.map((v) => <option key={v} value={v}>{v}</option>)}
    </select>
  ) : <input {...extra} aria-label={label} value={value} onChange={(e) => onChange(e.target.value)} className={inputCls} />;

export const ImmunisationAdministrationForm: React.FC<{ language?: string; api: ReturnType<typeof createImmunisationApi>; schedule: EpiSchedule | null; scheduleError: string | null }> = ({ language, api, schedule, scheduleError }) => {
  const t = tr(language);
  const [v, setV] = useState({ subjectRef: '', facilityId: '', vaccine: '', dose: '', administeredOn: '', lotNumber: '', site: '', dateOfBirth: '' });
  const guard = useSubmitGuard();
  const fe = useFieldErrors();
  const fb = useSaveFeedback(language);
  const dirty = isDraftDirty(v);
  const unsaved = useUnsavedChanges(dirty, { language });
  const set = (k: keyof typeof v) => (val: string) => { setV((o) => ({ ...o, [k]: val })); fe.clearField(k); };
  const vaccines = Array.from(new Set((schedule?.doses ?? []).map((d) => d.vaccine)));
  const dosesFor = (schedule?.doses ?? []).filter((d) => d.vaccine === v.vaccine).map((d) => d.dose).sort((a, b) => a - b);
  const today = todayIso();

  const submit = async () => {
    const n = Number(v.dose);
    const ok = fe.validate({
      subjectRef: v.subjectRef.trim() ? null : requiredMsg(language),
      vaccine: !v.vaccine ? requiredMsg(language) : vaccines.length && !vaccines.includes(v.vaccine) ? t('Not in the imported schedule.', 'Absent du calendrier importé.') : null,
      dose: !v.dose ? requiredMsg(language) : !Number.isInteger(n) || n < 1 || n > 20 ? t('Dose number 1 to 20.', 'Numéro de dose de 1 à 20.') : null,
      administeredOn: !v.administeredOn ? requiredMsg(language) : v.administeredOn > today ? t('Cannot be in the future.', 'Ne peut pas être dans le futur.') : null,
      dateOfBirth: v.dateOfBirth && v.administeredOn && v.dateOfBirth > v.administeredOn ? t('Date of birth is after the administration date.', 'La date de naissance est postérieure à l’administration.') : null,
    });
    if (!ok) return;
    const input: VaccinationInput = {
      subjectRef: v.subjectRef.trim(), ...(v.facilityId.trim() ? { facilityId: v.facilityId.trim() } : {}),
      data: { vaccine: v.vaccine, dose: n, administeredOn: v.administeredOn, ...(v.lotNumber.trim() ? { lotNumber: v.lotNumber.trim() } : {}), ...(v.site ? { site: v.site } : {}), ...(v.dateOfBirth ? { dateOfBirth: v.dateOfBirth } : {}) },
    };
    try {
      const out = await guard.run(input, (key) => api.recordVaccination(input, key));
      if (out === undefined) return;
      fb.success(t(`Recorded: ${v.vaccine} dose ${n} on ${formatDate(v.administeredOn, language)}.`, `Enregistré : ${v.vaccine} dose ${n} le ${formatDate(v.administeredOn, language)}.`));
      setV((o) => ({ ...o, vaccine: '', dose: '', lotNumber: '', site: '' }));
    } catch (e) { fb.fail(t('Vaccination not recorded', 'Vaccination non enregistrée'), e); }
  };

  const L = ({ name, label, children }: { name: string; label: string; children: React.ReactNode }) => (
    <div className="flex flex-col gap-0.5"><span className="font-medium">{label}</span>{children}<fe.ErrorFor name={name} /></div>
  );
  return (
    <form noValidate data-testid="paed-vaccination" aria-label={t('Record a vaccination', 'Enregistrer une vaccination')} className="border rounded p-3 space-y-2" onSubmit={(e) => { e.preventDefault(); void submit(); }}>
      <h3 className="font-semibold text-sm">{t('Record a vaccination', 'Enregistrer une vaccination')}</h3>
      {scheduleError
        ? <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900">{t('No EPI schedule could be read', 'Aucun calendrier PEV lisible')}: {scheduleError}</div>
        : schedule && <p className="text-slate-600">{t('Schedule', 'Calendrier')}: {schedule.source} {schedule.version}</p>}
      <div className="grid gap-2 sm:grid-cols-2 lg:grid-cols-4">
        {L({ name: 'subjectRef', label: t('Patient ID *', 'ID patient *'), children: <input {...fe.fieldProps('subjectRef')} aria-label={t('Patient ID', 'ID patient')} maxLength={120} value={v.subjectRef} onChange={(e) => set('subjectRef')(e.target.value)} className={inputCls} /> })}
        {L({ name: 'vaccine', label: t('Vaccine *', 'Vaccin *'), children: <VaccinePicker extra={fe.fieldProps('vaccine')} label={t('Vaccine', 'Vaccin')} vaccines={vaccines} value={v.vaccine} onChange={(x) => { set('vaccine')(x); set('dose')(''); }} /> })}
        {L({ name: 'dose', label: t('Dose number *', 'Numéro de dose *'), children: dosesFor.length
          ? <select {...fe.fieldProps('dose')} aria-label={t('Dose number', 'Numéro de dose')} value={v.dose} onChange={(e) => set('dose')(e.target.value)} className={inputCls}><option value=""></option>{dosesFor.map((d) => <option key={d} value={String(d)}>{d}</option>)}</select>
          : <input {...fe.fieldProps('dose')} aria-label={t('Dose number', 'Numéro de dose')} type="number" min={1} max={20} step={1} value={v.dose} onChange={(e) => set('dose')(e.target.value)} className={inputCls} /> })}
        {L({ name: 'administeredOn', label: t('Date given *', 'Date d’administration *'), children: <input {...fe.fieldProps('administeredOn')} aria-label={t('Date given', 'Date d’administration')} type="date" max={today} value={v.administeredOn} onChange={(e) => set('administeredOn')(e.target.value)} className={inputCls} /> })}
        {L({ name: 'lotNumber', label: t('Lot number', 'Numéro de lot'), children: <input aria-label={t('Lot number', 'Numéro de lot')} maxLength={60} value={v.lotNumber} onChange={(e) => set('lotNumber')(e.target.value)} className={inputCls} /> })}
        {L({ name: 'site', label: t('Site', 'Site'), children: <select aria-label={t('Site', 'Site')} value={v.site} onChange={(e) => set('site')(e.target.value)} className={inputCls}><option value=""></option>{VACCINATION_SITES.map((x) => <option key={x} value={x}>{t(SITE_LABEL[x][0], SITE_LABEL[x][1])}</option>)}</select> })}
        {L({ name: 'dateOfBirth', label: t('Date of birth', 'Date de naissance'), children: <input {...fe.fieldProps('dateOfBirth')} aria-label={t('Date of birth', 'Date de naissance')} type="date" max={today} value={v.dateOfBirth} onChange={(e) => set('dateOfBirth')(e.target.value)} className={inputCls} /> })}
        {L({ name: 'facilityId', label: t('Facility ID', 'ID établissement'), children: <input aria-label={t('Facility ID', 'ID établissement')} value={v.facilityId} onChange={(e) => set('facilityId')(e.target.value)} className={inputCls} /> })}
      </div>
      <p className="text-slate-600">{t('Administered by: you (the signed-in user is recorded by the server).', 'Administré par : vous (l’utilisateur connecté est enregistré par le serveur).')}</p>
      <div className="flex gap-2">
        <button type="submit" disabled={guard.busy} aria-busy={guard.busy} className="px-3 py-1 rounded bg-teal-700 text-white disabled:opacity-60">{guard.busy ? savingLabel(language) : t('Record vaccination', 'Enregistrer la vaccination')}</button>
        {dirty && <button type="button" className="px-3 py-1 rounded border" onClick={() => { if (unsaved.confirmDiscard()) { setV({ subjectRef: '', facilityId: '', vaccine: '', dose: '', administeredOn: '', lotNumber: '', site: '', dateOfBirth: '' }); fe.clearAll(); guard.reset(); } }}>{t('Clear', 'Effacer')}</button>}
      </div>
      {fb.view}
    </form>
  );
};

/** EPI assessment (neonatal module): date of birth, as-of date and structured rows of doses already given. */
const EpiAssessmentCard: React.FC<{ language?: string; vaccines: string[]; run: (b: PaedImmunisationRequest) => Promise<unknown> }> = ({ language, vaccines, run }) => {
  const t = tr(language);
  const [dob, setDob] = useState(''); const [asOf, setAsOf] = useState('');
  const [rows, setRows] = useState<DoseRow[]>([emptyRow()]);
  const [result, setResult] = useState<unknown>(null);
  const fe = useFieldErrors();
  const a = useAction(language);
  const go = async () => {
    const { given, errors } = dosesFromRows(rows, language);
    if (!fe.validate({ dob: dob ? null : requiredMsg(language), asOf: asOf ? null : requiredMsg(language), ...errors })) return;
    setResult(null);
    const body: PaedImmunisationRequest = { dateOfBirth: dob, asOf, ...(given.length ? { given } : {}) };
    const out = await a.run(t('Assessment not completed', 'Évaluation non effectuée'), body, () => run(body));
    if (out !== undefined) setResult(out);
  };
  const setRow = (i: number, k: keyof DoseRow, val: string) => { setRows((rs) => rs.map((r, j) => (j === i ? { ...r, [k]: val } : r))); fe.clearField(`row${i}-${k}`); };
  return (
    <details data-testid="paed-epi" className="border rounded p-2">
      <summary className="cursor-pointer font-medium">{t('EPI immunisation assessment', 'Évaluation vaccinale PEV')}</summary>
      <div className="mt-2 grid gap-2 sm:grid-cols-2">
        <label className="flex flex-col">{t('Date of birth *', 'Date de naissance *')}<input {...fe.fieldProps('dob')} type="date" value={dob} onChange={(e) => { setDob(e.target.value); fe.clearField('dob'); }} className={inputCls} /><fe.ErrorFor name="dob" /></label>
        <label className="flex flex-col">{t('Assess as of *', 'Évaluer au *')}<input {...fe.fieldProps('asOf')} type="date" value={asOf} onChange={(e) => { setAsOf(e.target.value); fe.clearField('asOf'); }} className={inputCls} /><fe.ErrorFor name="asOf" /></label>
      </div>
      <fieldset className="mt-2 space-y-1">
        <legend className="font-medium">{t('Doses already given', 'Doses déjà administrées')}</legend>
        {rows.map((r, i) => (
          <div key={i} className="grid gap-2 sm:grid-cols-4 items-start" data-testid={`epi-row-${i}`}>
            <div><VaccinePicker extra={fe.fieldProps(`row${i}-vaccine`)} label={`${t('Vaccine', 'Vaccin')} ${i + 1}`} vaccines={vaccines} value={r.vaccine} onChange={(x) => setRow(i, 'vaccine', x)} /><fe.ErrorFor name={`row${i}-vaccine`} /></div>
            <div><input {...fe.fieldProps(`row${i}-dose`)} aria-label={`${t('Dose number', 'Numéro de dose')} ${i + 1}`} type="number" min={1} max={20} step={1} value={r.dose} onChange={(e) => setRow(i, 'dose', e.target.value)} className={inputCls} /><fe.ErrorFor name={`row${i}-dose`} /></div>
            <div><input {...fe.fieldProps(`row${i}-date`)} aria-label={`${t('Date given', 'Date d’administration')} ${i + 1}`} type="date" value={r.date} onChange={(e) => setRow(i, 'date', e.target.value)} className={inputCls} /><fe.ErrorFor name={`row${i}-date`} /></div>
            <button type="button" className="px-2 py-1 rounded border" onClick={() => setRows((rs) => (rs.length > 1 ? rs.filter((_, j) => j !== i) : [emptyRow()]))}>{t('Remove', 'Retirer')}</button>
          </div>
        ))}
        <button type="button" className="px-2 py-1 rounded border" onClick={() => setRows((rs) => [...rs, emptyRow()])}>{t('Add dose', 'Ajouter une dose')}</button>
      </fieldset>
      <div className="mt-2"><Btn onClick={go} busy={a.busy}>{a.busy ? savingLabel(language) : t('Assess', 'Évaluer')}</Btn></div>
      <Feedback error={a.error} notice={a.notice} />
      <ResultView value={result} label={t('EPI immunisation assessment', 'Évaluation vaccinale PEV')} />
    </details>
  );
};

export const PaediatricsPanel: React.FC<PanelProps> = ({ language }) => {
  const api = useModuleApi('neonatal', createPaediatricsApi);
  const imm = useModuleApi('immunisation_cold_chain', createImmunisationApi);
  const sets = useList(api, async (x) => [...(await x.growthReferences()).items, ...(await x.immunisationSchedules()).items]);
  const [schedule, setSchedule] = useState<EpiSchedule | null>(null);
  const [scheduleError, setScheduleError] = useState<string | null>(null);
  useEffect(() => {
    if (!imm) return undefined;
    let live = true;
    imm.schedule().then((s) => { if (live) { setSchedule({ ...s, doses: Array.isArray(s?.doses) ? s.doses : [] }); setScheduleError(null); } }, (e) => { if (live) setScheduleError(toProblemInfo(e).message); });
    return () => { live = false; };
  }, [imm]);
  if (!api && !imm) return null;
  const vaccines = Array.from(new Set((schedule?.doses ?? []).map((d) => d.vaccine)));
  const t = tr(language);
  return (
    <Shell testId="paediatrics-panel" language={language} title={t('Paediatrics: growth and immunisation (server)', 'Pédiatrie : croissance et vaccination (serveur)')}
      hint={t('Uses the reference data this clinic imported. Decision support only: clinician review required.', 'Utilise les données de référence importées par la clinique. Aide à la décision uniquement : validation par un clinicien requise.')}>
      {imm && <ImmunisationAdministrationForm language={language} api={imm} schedule={schedule} scheduleError={scheduleError} />}
      {api && <>
      {sets.loadError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900">{t('Could not load reference data', 'Impossible de charger les données de référence')}: {sets.loadError}</div>}
      <ul aria-label={t('Imported reference data', 'Données de référence importées')}>
        {(sets.items ?? []).map((s) => <li key={s.id}>{s.kind}{s.indicator ? ` · ${s.indicator}` : ''}{s.sex ? ` · ${s.sex}` : ''} · {s.source} {s.version} · {s.rowCount} {t('rows', 'lignes')} · {s.active ? t('active', 'actif') : t('inactive', 'inactif')}</li>)}
      </ul>
      <CalcCard testId="paed-zscore" language={language} title={t('Growth z-score (WHO LMS)', 'Z-score de croissance (LMS OMS)')} submitLabel={t('Calculate', 'Calculer')} failLabel={t('z-score not calculated', 'Z-score non calculé')}
        fields={[
          { key: 'indicator', label: t('Indicator', 'Indicateur'), options: INDICATORS, required: true },
          { key: 'sex', label: t('Sex', 'Sexe'), options: ['female', 'male'], required: true },
          { key: 'dateOfBirth', label: t('Date of birth', 'Date de naissance'), type: 'date', required: true },
          { key: 'measuredOn', label: t('Measured on', 'Mesuré le'), type: 'date', required: true },
          { key: 'value', label: t('Value (kg or cm)', 'Valeur (kg ou cm)'), type: 'number', required: true }]}
        run={(b) => api!.growthZScore(b as unknown as PaedGrowthRequest)} />
      <EpiAssessmentCard language={language} vaccines={vaccines} run={(b) => api!.assessImmunisation(b)} />
      </>}
    </Shell>
  );
};
