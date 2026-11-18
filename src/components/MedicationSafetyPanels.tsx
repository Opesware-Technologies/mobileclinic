/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medication safety (flag api.orders_medication; both panels render nothing and send nothing when OFF):
 *  - MedicationSafetyCheckPanel: order-entry check of proposed drugs against current medicines, allergies, eGFR and age group;
 *  - MedicationSafetyDatasetsPanel: admin import of the clinic's own licensed interaction dataset (no dataset is bundled) and its history.
 * CLINICAL-RISK: findings are decision support; the server's review notice is always shown and a check never blocks an order here.
 */
import React, { useState } from 'react';
import { useModuleApi } from '../api/moduleSource';
import { createMedicationSafetyApi, type SafetyCheckRequest, type SafetyCheckView, type SafetyCodeRef, type SafetyLine } from '../api/clinicalWiringApi';
import { tr } from '../i18n/wiringScreens';
import { Btn, Feedback, Field, Shell, num, useAction, type PanelProps, useList } from './wiring/kit.tsx';

/** One code per line as `system|code` (for example `RxNorm|198211`); a drug line may add `|dailyDose|unit`. Returns the first bad line number. */
export function parseCodeLines(text: string, withDose: boolean): { lines: SafetyLine[]; bad?: number } {
  const lines: SafetyLine[] = [];
  const rows = text.split('\n').map((l) => l.trim()).filter(Boolean);
  for (let i = 0; i < rows.length; i++) {
    const [system, code, dose, unit] = rows[i].split('|').map((s) => s.trim());
    if (!system || !code) return { lines, bad: i + 1 };
    const line: SafetyLine = { drug: { system, code } };
    if (withDose && dose) { const d = num(dose); if (d === undefined) return { lines, bad: i + 1 }; line.dailyDose = d; if (unit) line.unit = unit; }
    lines.push(line);
  }
  return { lines };
}

export const MedicationSafetyCheckPanel: React.FC<PanelProps> = ({ language }) => {
  const api = useModuleApi('orders_medication', createMedicationSafetyApi);
  const [proposed, setProposed] = useState('');
  const [current, setCurrent] = useState('');
  const [allergies, setAllergies] = useState('');
  const [egfr, setEgfr] = useState('');
  const [ageGroup, setAgeGroup] = useState('');
  const [result, setResult] = useState<SafetyCheckView | null>(null);
  const a = useAction(language);
  if (!api) return null;
  const t = tr(language);
  const hint = t('One per line: system|code (for example RxNorm|198211). Add |daily dose|unit for medicines.', 'Un par ligne : système|code (par exemple RxNorm|198211). Ajoutez |dose quotidienne|unité pour les médicaments.');

  const run = async () => {
    const p = parseCodeLines(proposed, true); const c = parseCodeLines(current, true); const al = parseCodeLines(allergies, false);
    const bad = p.bad ?? c.bad ?? al.bad;
    if (bad || p.lines.length === 0) { a.setNotice(null); a.setError(bad ? t(`Line ${bad} is not system|code.`, `La ligne ${bad} n’est pas au format système|code.`) : t('List at least one proposed drug.', 'Indiquez au moins un médicament proposé.')); return; }
    const body: SafetyCheckRequest = { proposed: p.lines, current: c.lines, allergies: al.lines.map((l): SafetyCodeRef => l.drug) };
    const e = num(egfr); if (e !== undefined) body.egfr = e;
    if (ageGroup === 'adult' || ageGroup === 'paediatric') body.ageGroup = ageGroup;
    setResult(null);
    const out = await a.run(t('Check not completed', 'Vérification non effectuée'), body, () => api.check(body));
    if (out) setResult(out);
  };

  return (
    <Shell testId="med-safety-check-panel" language={language} title={t('Medication safety check', 'Vérification de la sécurité médicamenteuse')}
      hint={t('Checks interactions, duplicates, allergy and renal/age limits against the clinic’s imported dataset. Decision support: clinician review required.', 'Vérifie interactions, doublons, allergies et limites rénales/âge selon le jeu de données importé par la clinique. Aide à la décision : validation par un clinicien requise.')}>
      <div className="grid gap-2 sm:grid-cols-2">
        <Field type="textarea" label={t('Proposed drugs', 'Médicaments proposés')} value={proposed} onChange={setProposed} required hint={hint} />
        <Field type="textarea" label={t('Current medicines', 'Médicaments en cours')} value={current} onChange={setCurrent} hint={hint} />
        <Field type="textarea" label={t('Allergies (system|code)', 'Allergies (système|code)')} value={allergies} onChange={setAllergies} />
        <div className="space-y-2">
          <Field type="number" label={t('eGFR (mL/min, optional)', 'DFGe (mL/min, facultatif)')} value={egfr} onChange={setEgfr} />
          <Field label={t('Age group', 'Groupe d’âge')} value={ageGroup} onChange={setAgeGroup} options={['adult', 'paediatric']} />
        </div>
      </div>
      <Btn onClick={run} busy={a.busy}>{t('Check', 'Vérifier')}</Btn>
      <Feedback error={a.error} notice={a.notice} />
      {result && (
        <div data-testid="med-safety-result" className="space-y-1">
          <p className="font-medium">{result.findings.length === 0 ? t('No findings from the imported dataset.', 'Aucun constat selon le jeu de données importé.') : t(`${result.findings.length} finding(s)`, `${result.findings.length} constat(s)`)}</p>
          <ul className="list-disc pl-5">
            {result.findings.map((f, i) => <li key={i}><strong>{f.severity}</strong> {f.type}: {f.message}</li>)}
          </ul>
          {result.notChecked.length > 0 && <p>{t('Not checked', 'Non vérifié')}: {result.notChecked.join(', ')}</p>}
          <p>{result.review}</p>
          <p className="text-slate-500">{t('Dataset', 'Jeu de données')}: {result.dataset.source} {result.dataset.sourceVersion} (v{result.dataset.version})</p>
        </div>
      )}
    </Shell>
  );
};

export const MedicationSafetyDatasetsPanel: React.FC<PanelProps> = ({ language }) => {
  const api = useModuleApi('orders_medication', createMedicationSafetyApi);
  const sets = useList(api, async (x) => (await x.listDatasets(20)).items);
  const [json, setJson] = useState('');
  const a = useAction(language);
  if (!api) return null;
  const t = tr(language);

  const send = async () => {
    let parsed: unknown;
    try { parsed = JSON.parse(json); } catch { a.setNotice(null); a.setError(t('The dataset is not valid JSON.', 'Le jeu de données n’est pas un JSON valide.')); return; }
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) { a.setNotice(null); a.setError(t('The dataset must be a JSON object.', 'Le jeu de données doit être un objet JSON.')); return; }
    const out = await a.run(t('Dataset not imported', 'Jeu de données non importé'), parsed, (key) => api.importDataset(parsed as Record<string, unknown>, key),
      t('Dataset imported.', 'Jeu de données importé.'));
    if (out) { setJson(''); sets.reload(); }
  };

  return (
    <Shell testId="med-safety-datasets-panel" language={language} title={t('Medication safety datasets (admin)', 'Jeux de données de sécurité médicamenteuse (admin)')}
      hint={t('Import the clinic’s own licensed interaction dataset. No dataset is bundled with the application. The newest import becomes active.', 'Importez le jeu de données d’interactions sous licence de la clinique. Aucun jeu n’est fourni avec l’application. Le plus récent devient actif.')}>
      {sets.loadError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900">{t('Could not load datasets', 'Impossible de charger les jeux de données')}: {sets.loadError}</div>}
      <ul aria-label={t('Imported datasets', 'Jeux de données importés')}>
        {(sets.items ?? []).map((d) => (
          <li key={d.id}>v{d.version} · {d.source} {d.sourceVersion} · {d.licence} · {d.entryCount} {t('entries', 'entrées')} · {d.active ? t('active', 'actif') : t('inactive', 'inactif')}</li>
        ))}
      </ul>
      <Field type="textarea" rows={8} label={t('Dataset JSON', 'JSON du jeu de données')} value={json} onChange={setJson} required />
      <Btn onClick={send} busy={a.busy}>{t('Import dataset', 'Importer le jeu de données')}</Btn>
      <Feedback error={a.error} notice={a.notice} />
    </Shell>
  );
};
