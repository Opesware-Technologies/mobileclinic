/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Cold chain and clinical calculators (tab 'cold-chain-calculators'): clinicians, pharmacists, triage nurses and administrators.
 *  - Cold chain: fridge / freezer temperature log for vaccines and refrigerated medicines; every reading outside +2 to +8 °C is flagged.
 *    Readings use the server register immunisation_cold_chain (form fridge_temperature_log) when the tenant flag is ON and the role is
 *    one the server admits (admin, clinician, triage_nurse); otherwise they are kept on this device (src/lib/opsRecords.ts).
 *    Each reading stores who recorded it (the signed-in user) and the log shows it.
 *  - Calculators: paediatric weight-based dose, BMI, creatinine clearance (Cockcroft-Gault), IV drip rate and body surface area
 *    (pure functions in src/lib/clinicalCalculators.ts) with units and safe-range warnings. Nothing calculated here is saved.
 * Developed by Opes Health Systems
 */
import React, { useMemo, useState } from 'react';
import { Thermometer, ThermometerSnowflake, AlertTriangle, Refrigerator } from 'lucide-react';
import type { AppRole } from '../types/index.ts';
import { useAuth } from '../context/AuthContext.tsx';
import { Page, Panel, StatGrid, Segmented, Dialog, DialogActions, Field } from './ui/page';
import { PageHeader, Button, Badge, Table, EmptyState, controlCls } from './ui/index';
import { useOpsRecords, fridgeState, latestByFridge, dataText, FRIDGE_MIN_C, FRIDGE_MAX_C, type FridgeReading } from '../lib/opsRecords';
import {
  paediatricDose, bodyMassIndex, creatinineClearance, ivDripRate, bodySurfaceArea, DROP_FACTORS,
  type CalcResult, type CalcWarning, type CreatinineUnit, type Sex,
} from '../lib/clinicalCalculators';

type Lang = 'en' | 'fr';
/** Server roles of GET/POST /api/v1/immunisation-cold-chain/records. */
export const COLD_CHAIN_SERVER_ROLES: readonly AppRole[] = ['admin', 'clinician', 'triage_nurse'];
type View = 'cold-chain' | 'calculators';
type Calc = 'dose' | 'bmi' | 'crcl' | 'drip' | 'bsa';

const WARNING_TEXT: Record<CalcWarning, [string, string]> = {
  weight_out_of_range: ['Weight is outside 0.5–250 kg: check the value.', 'Le poids est hors de 0,5–250 kg : vérifiez la valeur.'],
  adult_weight: ['Weight is 40 kg or more: the adult dose may apply.', 'Poids de 40 kg ou plus : la dose adulte peut s’appliquer.'],
  dose_capped: ['The weight-based dose was above the maximum single dose and has been capped.', 'La dose calculée dépassait la dose unitaire maximale et a été plafonnée.'],
  height_out_of_range: ['Height is outside 30–250 cm: check the value.', 'La taille est hors de 30–250 cm : vérifiez la valeur.'],
  bmi_extreme: ['BMI is below 12 or above 60: check weight and height.', 'IMC inférieur à 12 ou supérieur à 60 : vérifiez le poids et la taille.'],
  paediatric_bmi: ['Under 18 years: use BMI-for-age charts, not the adult bands.', 'Moins de 18 ans : utilisez les courbes IMC pour l’âge, pas les seuils adultes.'],
  age_out_of_range: ['Cockcroft-Gault is validated for adults (18–120 years).', 'Cockcroft-Gault est validé chez l’adulte (18–120 ans).'],
  creatinine_out_of_range: ['Serum creatinine is outside 20–1500 µmol/L: check the value and unit.', 'Créatinine hors de 20–1500 µmol/L : vérifiez la valeur et l’unité.'],
  crcl_severe: ['Clearance below 30 mL/min: renal dose adjustment is likely needed.', 'Clairance inférieure à 30 mL/min : un ajustement rénal est probablement nécessaire.'],
  crcl_kidney_failure: ['Clearance below 15 mL/min: kidney failure range. Seek specialist advice.', 'Clairance inférieure à 15 mL/min : insuffisance rénale. Demandez un avis spécialisé.'],
  rate_high: ['More than 500 mL/h: confirm the order and the patient’s fluid status.', 'Plus de 500 mL/h : confirmez la prescription et l’état hydrique.'],
  drops_uncountable: ['More than 120 drops/min cannot be counted by hand: use an infusion pump.', 'Plus de 120 gouttes/min ne se comptent pas à la main : utilisez une pompe.'],
  duration_short: ['Under 5 minutes is not a drip: check the order.', 'Moins de 5 minutes n’est pas une perfusion : vérifiez la prescription.'],
};

const n = (s: string): number => (s.trim() === '' ? NaN : Number(s.replace(',', '.')));
const nowLocal = () => { const d = new Date(); d.setMinutes(d.getMinutes() - d.getTimezoneOffset()); return d.toISOString().slice(0, 16); };

export const ColdChainCalculatorsHub: React.FC<{ roles: readonly AppRole[]; language?: Lang }> = ({ roles, language = 'en' }) => {
  const fr = language === 'fr';
  const t = (en: string, frText: string) => (fr ? frText : en);
  const [view, setView] = useState<View>('cold-chain');
  // GET/POST /immunisation-cold-chain/records admit admin, clinician and triage_nurse (pharmacists keep readings on the device).
  const serverAllowed = COLD_CHAIN_SERVER_ROLES.some((r) => roles.includes(r));
  const log = useOpsRecords('immunisation_cold_chain', serverAllowed);
  let me: { name: string; id: string } | null = null;
  try {
    const u = useAuth().currentUser;
    me = u ? { name: u.fullName || u.email || u.id, id: u.id } : null;
  } catch { me = null; }

  const readings: (FridgeReading & { id: string; by: string; note: string })[] = useMemo(() => log.rows
    .filter((r) => r.kind === 'fridge_temperature_log')
    .map((r) => ({ id: r.id, fridge: dataText(r, 'fridge') || r.title, tempC: Number(r.data?.tempC), at: dataText(r, 'readingAt') || r.createdAt || '', by: dataText(r, 'recordedBy'), note: dataText(r, 'note') }))
    .filter((r) => Number.isFinite(r.tempC))
    .sort((a, b) => (a.at < b.at ? 1 : -1)), [log.rows]);

  const latest = latestByFridge(readings);
  const weekAgo = new Date(Date.now() - 7 * 86_400_000).toISOString();
  const excursions7d = readings.filter((r) => r.at >= weekAgo && fridgeState(r.tempC) !== 'ok').length;
  const outNow = latest.filter((r) => fridgeState(r.tempC) !== 'ok');

  const [adding, setAdding] = useState(false);
  const [entry, setEntry] = useState({ fridge: '', tempC: '', at: nowLocal(), note: '' });
  const [entryError, setEntryError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const saveReading = async (e: React.FormEvent) => {
    e.preventDefault();
    const temp = n(entry.tempC);
    if (!entry.fridge.trim()) { setEntryError(t('Fridge is required.', 'Le réfrigérateur est obligatoire.')); return; }
    if (!Number.isFinite(temp) || temp < -40 || temp > 50) { setEntryError(t('Enter a temperature between −40 and 50 °C.', 'Saisissez une température entre −40 et 50 °C.')); return; }
    setBusy(true);
    try {
      const at = entry.at ? new Date(entry.at).toISOString() : new Date().toISOString();
      await log.create('fridge_temperature_log', entry.fridge.trim(), {
        fridge: entry.fridge.trim(), tempC: temp, readingAt: at, excursion: fridgeState(temp) !== 'ok', note: entry.note.trim(),
        ...(me ? { recordedBy: me.name, recordedById: me.id } : {}),
      });
      setAdding(false);
      setEntry({ fridge: entry.fridge, tempC: '', at: nowLocal(), note: '' });
    } catch (err) {
      setEntryError(err instanceof Error ? err.message : String(err));
    } finally { setBusy(false); }
  };

  const tempBadge = (c: number) => {
    const s = fridgeState(c);
    if (s === 'ok') return <Badge tone="ok">{t('In range', 'Conforme')}</Badge>;
    return <Badge tone="danger">{s === 'low' ? t('Too cold — freezing risk', 'Trop froid — risque de gel') : t('Too warm', 'Trop chaud')}</Badge>;
  };

  const coldChainView = () => (
    <div className="space-y-6">
      {log.mode === 'local' && (
        <p role="status" className="text-sm text-slate-600 border border-slate-200 rounded-xl bg-white/60 px-3 py-2">
          {t('Readings are kept on this device for this facility. The server register is used when the cold-chain module is switched on (for nurses, clinicians and administrators).',
            'Les relevés sont conservés sur cet appareil pour cet établissement. Le registre du serveur est utilisé lorsque le module chaîne du froid est activé (pour les infirmiers, cliniciens et administrateurs).')}
        </p>
      )}
      {log.loadError && <p role="alert" className="text-sm text-red-700">{t('The server register could not be read:', 'Le registre du serveur n’a pas pu être lu :')} {log.loadError}</p>}
      {outNow.length > 0 && (
        <div role="alert" className="border border-red-200 bg-red-50 text-red-800 rounded-xl px-3 py-2 text-sm" data-testid="cold-chain-alert">
          <strong>{t('Temperature excursion', 'Écart de température')}:</strong>{' '}
          {outNow.map((r) => `${r.fridge} ${r.tempC} °C`).join(', ')}.{' '}
          {t('Quarantine the stock, do not use it until checked, and report it as the cold-chain procedure requires.',
            'Mettez le stock en quarantaine, ne l’utilisez pas avant vérification et signalez-le selon la procédure de la chaîne du froid.')}
        </div>
      )}
      <StatGrid ariaLabel={t('Cold-chain summary', 'Synthèse de la chaîne du froid')} items={[
        { id: 'fridges', label: t('Fridges monitored', 'Réfrigérateurs suivis'), value: latest.length, icon: Refrigerator },
        { id: 'out', label: t('Out of range now', 'Hors plage actuellement'), value: outNow.length, icon: AlertTriangle, tone: outNow.length ? 'danger' : 'ok' },
        { id: 'exc', label: t('Excursions, last 7 days', 'Écarts, 7 derniers jours'), value: excursions7d, icon: Thermometer, tone: excursions7d ? 'warn' : 'ok' },
        { id: 'range', label: t('Safe range', 'Plage sûre'), value: `${FRIDGE_MIN_C}–${FRIDGE_MAX_C} °C`, icon: ThermometerSnowflake },
      ]} />
      <Panel title={t('Temperature log', 'Relevé des températures')} actions={<Button size="sm" onClick={() => { setEntryError(null); setAdding(true); }}>{t('Record reading', 'Saisir un relevé')}</Button>}>
        {log.loading ? <p className="text-sm text-slate-600">{t('Loading…', 'Chargement…')}</p> : readings.length === 0 ? (
          <EmptyState title={t('No reading recorded yet', 'Aucun relevé enregistré')} body={t('Record each fridge at least twice a day (morning and afternoon).', 'Relevez chaque réfrigérateur au moins deux fois par jour (matin et après-midi).')} />
        ) : (
          <Table label={t('Temperature log', 'Relevé des températures')} data-testid="fridge-log">
            <thead><tr><th scope="col">{t('Time', 'Heure')}</th><th scope="col">{t('Fridge', 'Réfrigérateur')}</th><th scope="col">{t('Temperature', 'Température')}</th><th scope="col">{t('State', 'État')}</th><th scope="col">{t('Recorded by', 'Relevé par')}</th><th scope="col">{t('Note', 'Note')}</th></tr></thead>
            <tbody>
              {readings.slice(0, 100).map((r) => (
                <tr key={r.id}>
                  <td className="whitespace-nowrap">{r.at ? new Date(r.at).toLocaleString(fr ? 'fr-FR' : 'en-GB') : '—'}</td>
                  <td>{r.fridge}</td>
                  <td className="tabular-nums font-semibold">{r.tempC} °C</td>
                  <td>{tempBadge(r.tempC)}</td>
                  <td data-testid="fridge-recorded-by">{r.by || '—'}</td>
                  <td>{r.note || '—'}</td>
                </tr>
              ))}
            </tbody>
          </Table>
        )}
      </Panel>
    </div>
  );

  return (
    <Page lang={language} data-testid="cold-chain-calculators">
      <PageHeader
        title={t('Cold chain and calculators', 'Chaîne du froid et calculateurs')}
        subtitle={t('Fridge temperature monitoring and bedside dose and fluid calculators.', 'Suivi des températures des réfrigérateurs et calculateurs de doses et de perfusions.')}
      />
      <Segmented value={view} onChange={setView} label={t('Section', 'Section')} options={[
        { value: 'cold-chain', label: t('Cold chain', 'Chaîne du froid'), count: outNow.length || undefined },
        { value: 'calculators', label: t('Clinical calculators', 'Calculateurs cliniques') },
      ]} />
      {view === 'cold-chain' ? coldChainView() : <Calculators t={t} />}

      {adding && (
        <Dialog title={t('Record a fridge reading', 'Saisir un relevé de température')} onClose={() => setAdding(false)} onSubmit={saveReading} size="md" closeLabel={t('Close', 'Fermer')}>
          <div className="grid gap-3">
            <Field label={t('Fridge', 'Réfrigérateur')} required>
              <input aria-label={t('Fridge', 'Réfrigérateur')} className={controlCls} list="cc-fridges" value={entry.fridge} onChange={(e) => setEntry({ ...entry, fridge: e.target.value })} />
            </Field>
            <Field label={t('Temperature (°C)', 'Température (°C)')} required hint={t(`Safe range ${FRIDGE_MIN_C} to ${FRIDGE_MAX_C} °C`, `Plage sûre ${FRIDGE_MIN_C} à ${FRIDGE_MAX_C} °C`)}>
              <input aria-label={t('Temperature (°C)', 'Température (°C)')} className={controlCls} inputMode="decimal" value={entry.tempC} onChange={(e) => setEntry({ ...entry, tempC: e.target.value })} />
            </Field>
            {Number.isFinite(n(entry.tempC)) && <div>{tempBadge(n(entry.tempC))}</div>}
            <Field label={t('Reading time', 'Heure du relevé')}>
              <input aria-label={t('Reading time', 'Heure du relevé')} className={controlCls} type="datetime-local" value={entry.at} onChange={(e) => setEntry({ ...entry, at: e.target.value })} />
            </Field>
            <Field label={t('Note / action taken', 'Note / mesure prise')}>
              <input aria-label={t('Note / action taken', 'Note / mesure prise')} className={controlCls} value={entry.note} onChange={(e) => setEntry({ ...entry, note: e.target.value })} />
            </Field>
            {entryError && <p role="alert" className="text-sm text-red-700">{entryError}</p>}
          </div>
          <datalist id="cc-fridges">{latest.map((r) => <option key={r.fridge} value={r.fridge} />)}</datalist>
          <DialogActions>
            <Button tone="plain" onClick={() => setAdding(false)}>{t('Cancel', 'Annuler')}</Button>
            <Button type="submit" busy={busy}>{t('Save reading', 'Enregistrer le relevé')}</Button>
          </DialogActions>
        </Dialog>
      )}
    </Page>
  );
};

// --- Calculators ----------------------------------------------------------------------------------------------------------------

type T = (en: string, fr: string) => string;

const NumInput: React.FC<{ label: string; unit: string; value: string; onChange: (v: string) => void }> = ({ label, unit, value, onChange }) => (
  <Field label={`${label} (${unit})`}>
    <input aria-label={`${label} (${unit})`} className={controlCls} inputMode="decimal" value={value} onChange={(e) => onChange(e.target.value)} />
  </Field>
);

function Result<V>({ t, result, render }: { t: T; result: CalcResult<V>; render: (v: V) => React.ReactNode }) {
  if (!result.ok) {
    return <p className="text-sm text-slate-600" role="status">{result.error === 'missing_input' ? t('Enter every value to see the result.', 'Saisissez toutes les valeurs pour voir le résultat.') : t('Values must be above zero.', 'Les valeurs doivent être supérieures à zéro.')}</p>;
  }
  return (
    <div className="space-y-2" data-testid="calc-result">
      <div className="text-lg text-slate-900" role="status">{render(result.value)}</div>
      {result.warnings.length > 0 && (
        <ul className="space-y-1">
          {result.warnings.map((w) => (
            <li key={w} className="text-sm text-amber-800 border border-amber-200 bg-amber-50 rounded-lg px-2 py-1">{t(WARNING_TEXT[w][0], WARNING_TEXT[w][1])}</li>
          ))}
        </ul>
      )}
    </div>
  );
}

const Calculators: React.FC<{ t: T }> = ({ t }) => {
  const [calc, setCalc] = useState<Calc>('dose');
  const [v, setV] = useState<Record<string, string>>({});
  const [unit, setUnit] = useState<CreatinineUnit>('umol/L');
  const [sex, setSex] = useState<Sex>('female');
  const [dropFactor, setDropFactor] = useState<number>(20);
  const f = (k: string) => v[k] ?? '';
  const set = (k: string) => (x: string) => setV((p) => ({ ...p, [k]: x }));
  const optional = (k: string) => (f(k).trim() === '' ? null : n(f(k)));

  let body: React.ReactNode;
  if (calc === 'dose') {
    const r = paediatricDose({ weightKg: n(f('w')), mgPerKg: n(f('mgkg')), dosesPerDay: n(f('freq')), maxSingleDoseMg: optional('max'), concentrationMgPerMl: optional('conc') });
    body = (
      <>
        <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-3">
          <NumInput label={t('Weight', 'Poids')} unit="kg" value={f('w')} onChange={set('w')} />
          <NumInput label={t('Dose', 'Dose')} unit="mg/kg" value={f('mgkg')} onChange={set('mgkg')} />
          <NumInput label={t('Doses per day', 'Prises par jour')} unit={t('per 24 h', 'par 24 h')} value={f('freq')} onChange={set('freq')} />
          <NumInput label={t('Maximum single dose, optional', 'Dose unitaire maximale, facultatif')} unit="mg" value={f('max')} onChange={set('max')} />
          <NumInput label={t('Concentration, optional', 'Concentration, facultatif')} unit="mg/mL" value={f('conc')} onChange={set('conc')} />
        </div>
        <Result t={t} result={r} render={(x) => (
          <>
            <strong>{x.singleDoseMg} mg</strong> {t('per dose', 'par prise')}{x.volumeMl !== null && <> = <strong>{x.volumeMl} mL</strong></>} · {x.dailyDoseMg} mg {t('per 24 h', 'par 24 h')}
          </>
        )} />
      </>
    );
  } else if (calc === 'bmi') {
    const r = bodyMassIndex(n(f('w')), n(f('h')), optional('age'));
    const band = { underweight: t('Underweight', 'Insuffisance pondérale'), normal: t('Normal', 'Normal'), overweight: t('Overweight', 'Surpoids'), obese: t('Obesity', 'Obésité') };
    body = (
      <>
        <div className="grid sm:grid-cols-3 gap-3">
          <NumInput label={t('Weight', 'Poids')} unit="kg" value={f('w')} onChange={set('w')} />
          <NumInput label={t('Height', 'Taille')} unit="cm" value={f('h')} onChange={set('h')} />
          <NumInput label={t('Age, optional', 'Âge, facultatif')} unit={t('years', 'ans')} value={f('age')} onChange={set('age')} />
        </div>
        <Result t={t} result={r} render={(x) => <><strong>{x.bmi} kg/m²</strong> · {band[x.band]}</>} />
      </>
    );
  } else if (calc === 'crcl') {
    const r = creatinineClearance({ ageYears: n(f('age')), weightKg: n(f('w')), serumCreatinine: n(f('scr')), unit, sex });
    body = (
      <>
        <div className="grid sm:grid-cols-2 lg:grid-cols-3 gap-3">
          <NumInput label={t('Age', 'Âge')} unit={t('years', 'ans')} value={f('age')} onChange={set('age')} />
          <NumInput label={t('Weight', 'Poids')} unit="kg" value={f('w')} onChange={set('w')} />
          <NumInput label={t('Serum creatinine', 'Créatinine sérique')} unit={unit === 'umol/L' ? 'µmol/L' : 'mg/dL'} value={f('scr')} onChange={set('scr')} />
          <Field label={t('Creatinine unit', 'Unité de créatinine')}>
            <select aria-label={t('Creatinine unit', 'Unité de créatinine')} className={controlCls} value={unit} onChange={(e) => setUnit(e.target.value as CreatinineUnit)}>
              <option value="umol/L">µmol/L</option><option value="mg/dL">mg/dL</option>
            </select>
          </Field>
          <Field label={t('Sex', 'Sexe')}>
            <select aria-label={t('Sex', 'Sexe')} className={controlCls} value={sex} onChange={(e) => setSex(e.target.value as Sex)}>
              <option value="female">{t('Female', 'Femme')}</option><option value="male">{t('Male', 'Homme')}</option>
            </select>
          </Field>
        </div>
        <Result t={t} result={r} render={(x) => <><strong>{x.mlPerMin} mL/min</strong> · {t('creatinine', 'créatinine')} {x.creatinineMgDl} mg/dL</>} />
      </>
    );
  } else if (calc === 'drip') {
    const hours = n(f('hours'));
    const r = ivDripRate({ volumeMl: n(f('vol')), durationMin: hours * 60, dropFactor });
    body = (
      <>
        <div className="grid sm:grid-cols-3 gap-3">
          <NumInput label={t('Volume', 'Volume')} unit="mL" value={f('vol')} onChange={set('vol')} />
          <NumInput label={t('Duration', 'Durée')} unit="h" value={f('hours')} onChange={set('hours')} />
          <Field label={t('Giving set (drop factor)', 'Perfuseur (facteur de gouttes)')}>
            <select aria-label={t('Giving set (drop factor)', 'Perfuseur (facteur de gouttes)')} className={controlCls} value={dropFactor} onChange={(e) => setDropFactor(Number(e.target.value))}>
              {DROP_FACTORS.map((d) => <option key={d} value={d}>{d} {t('drops/mL', 'gouttes/mL')}</option>)}
            </select>
          </Field>
        </div>
        <Result t={t} result={r} render={(x) => <><strong>{x.dropsPerMin} {t('drops/min', 'gouttes/min')}</strong> · {x.mlPerHour} mL/h</>} />
      </>
    );
  } else {
    const r = bodySurfaceArea(n(f('h')), n(f('w')));
    body = (
      <>
        <div className="grid sm:grid-cols-2 gap-3">
          <NumInput label={t('Height', 'Taille')} unit="cm" value={f('h')} onChange={set('h')} />
          <NumInput label={t('Weight', 'Poids')} unit="kg" value={f('w')} onChange={set('w')} />
        </div>
        <Result t={t} result={r} render={(x) => <><strong>{x.m2} m²</strong> (Mosteller)</>} />
      </>
    );
  }

  return (
    <div className="space-y-4">
      <Segmented value={calc} onChange={setCalc} label={t('Calculator', 'Calculateur')} options={[
        { value: 'dose', label: t('Paediatric dose', 'Dose pédiatrique') },
        { value: 'bmi', label: t('BMI', 'IMC') },
        { value: 'crcl', label: t('Creatinine clearance', 'Clairance de la créatinine') },
        { value: 'drip', label: t('IV drip rate', 'Débit de perfusion') },
        { value: 'bsa', label: t('Body surface area', 'Surface corporelle') },
      ]} />
      <Panel title={t('Calculator', 'Calculateur')}>
        <div className="space-y-4">{body}</div>
        <p className="mt-4 text-xs text-slate-500">
          {t('Decision support only: confirm every dose against the facility protocol and the product information. Nothing calculated here is saved to the record.',
            'Aide à la décision uniquement : vérifiez chaque dose avec le protocole de l’établissement et la notice du produit. Aucun calcul n’est enregistré dans le dossier.')}
        </p>
      </Panel>
    </div>
  );
};

export default ColdChainCalculatorsHub;
