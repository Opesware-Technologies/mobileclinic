/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Structured IMCI assessment (sick child, 2 months to 5 years) with the WHO chart-booklet colours (see imci.ts). Saved on the server as a
 * neonatal form record of kind "imci_sick_child" (answers + the classifications shown, exactly as displayed). The app has no generic offline
 * store for these forms, so device mode classifies on screen but cannot save ("needs server mode"). No paediatric early-warning score is
 * calculated here: PEWS is not available yet.
 */
import React, { useEffect, useMemo, useState } from 'react';
import type { Patient } from '../../types/index.ts';
import { toProblemInfo } from '../../api/apiCommon';
import type { createPaediatricFormsApi } from '../../api/paediatricsApi';
import { ageInMonths } from '../../api/paediatricsApi';
import { useSubmitGuard, formatDateTime, todayIso } from '../../hooks';
import { Badge, Button, Table, controlCls } from '../ui/index.tsx';
import { Panel } from '../ui/page.tsx';
import { tr } from '../../i18n/wiringScreens';
import { type ImciAnswers, type ImciClassification, type ImciColour, classifyImci, emptyImci, fastBreathingThreshold, imciProblems, overallColour } from './imci.ts';

const COLOUR_CLS: Record<ImciColour, string> = {
  pink: 'bg-pink-100 border-pink-300 text-pink-900',
  yellow: 'bg-yellow-100 border-yellow-300 text-yellow-900',
  green: 'bg-green-100 border-green-300 text-green-900',
};
const colourLabel = (c: ImciColour, language: string) => tr(language)(
  c === 'pink' ? 'Pink: urgent referral' : c === 'yellow' ? 'Yellow: specific treatment' : 'Green: home care',
  c === 'pink' ? 'Rose : référence urgente' : c === 'yellow' ? 'Jaune : traitement spécifique' : 'Vert : soins à domicile');

interface SavedImci { id: string; recordedAt: string; recordedBy: string; overall?: ImciColour; classifications: Array<{ code: string; colour: ImciColour; en: string; fr: string }> }

export const ImciSection: React.FC<{
  language: 'en' | 'fr'; patient: Patient; dob: string; formsApi: ReturnType<typeof createPaediatricFormsApi> | null; canWrite: boolean;
}> = ({ language, patient, dob, formsApi, canWrite }) => {
  const t = tr(language);
  const ageMonths = dob ? ageInMonths(dob, todayIso()) : null;
  const [a, setA] = useState<ImciAnswers>(() => emptyImci(ageMonths));
  const [notes, setNotes] = useState('');
  const [shown, setShown] = useState<ImciClassification[] | null>(null);
  const [problems, setProblems] = useState<string[]>([]);
  const [saved, setSaved] = useState<string | null>(null);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [history, setHistory] = useState<SavedImci[] | null>(null);
  const [historyError, setHistoryError] = useState<string | null>(null);
  const [tick, setTick] = useState(0);
  const guard = useSubmitGuard();

  useEffect(() => { setA(emptyImci(ageMonths)); setShown(null); setProblems([]); setSaved(null); setSaveError(null); setNotes(''); }, [patient.id]); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { setA((o) => ({ ...o, ageMonths })); setShown(null); }, [ageMonths]);

  useEffect(() => {
    if (!formsApi) { setHistory(null); return undefined; }
    let live = true;
    formsApi.list('imci_sick_child', patient.id).then((p) => {
      if (!live) return;
      setHistory((p.items ?? []).map((r) => {
        const ans = (r.answers ?? {}) as Record<string, unknown>;
        const cls = Array.isArray(ans.classifications) ? (ans.classifications as SavedImci['classifications']) : [];
        return { id: r.id, recordedAt: r.recordedAt, recordedBy: r.recordedBy, overall: ans.overall as ImciColour | undefined, classifications: cls };
      }));
      setHistoryError(null);
    }, (e) => { if (live) setHistoryError(toProblemInfo(e).message); });
    return () => { live = false; };
  }, [formsApi, patient.id, tick]);

  const upd = <K extends keyof ImciAnswers>(k: K, v: ImciAnswers[K]) => { setA((o) => ({ ...o, [k]: v })); setShown(null); setSaved(null); };
  const box = (k: keyof ImciAnswers, label: string) => (
    <label className="flex items-start gap-2 text-sm text-slate-800"><input type="checkbox" className="mt-1" checked={a[k] as boolean} onChange={(e) => upd(k, e.target.checked as never)} />{label}</label>
  );
  const yesNo = (k: 'cough' | 'diarrhoea' | 'fever', label: string) => (
    <fieldset className="flex flex-wrap items-center gap-3 text-sm">
      <legend className="font-medium text-slate-900">{label}</legend>
      {(['yes', 'no'] as const).map((v) => (
        <label key={v} className="flex items-center gap-1"><input type="radio" name={`imci-${k}`} checked={a[k] === v} onChange={() => upd(k, v)} />{v === 'yes' ? t('Yes', 'Oui') : t('No', 'Non')}</label>
      ))}
    </fieldset>
  );
  const numIn = (k: 'coughDays' | 'respiratoryRate' | 'spo2' | 'diarrhoeaDays' | 'feverDays' | 'muacMm', label: string) => (
    <label className="flex flex-col gap-1 text-sm font-medium text-slate-800">{label}<input inputMode="numeric" className={controlCls} value={a[k]} onChange={(e) => upd(k, e.target.value)} /></label>
  );
  const sel = <K extends 'drinking' | 'skinPinch' | 'malariaTest' | 'pallor'>(k: K, label: string, opts: Array<[ImciAnswers[K], string]>) => (
    <label className="flex flex-col gap-1 text-sm font-medium text-slate-800">{label}
      <select className={controlCls} value={a[k] as string} onChange={(e) => upd(k, e.target.value as ImciAnswers[K])}>
        <option value=""></option>
        {opts.map(([v, l]) => <option key={v as string} value={v as string}>{l}</option>)}
      </select>
    </label>
  );

  const classify = () => {
    setSaved(null); setSaveError(null);
    const p = imciProblems(a, language);
    setProblems(p);
    setShown(p.length ? null : classifyImci(a));
  };
  const overall = useMemo(() => (shown ? overallColour(shown) : null), [shown]);

  const save = async () => {
    if (!formsApi || !shown || !overall) return;
    setSaveError(null);
    const answers = { assessedOn: todayIso(), dateOfBirth: dob, ageMonths: a.ageMonths, answers: a, classifications: shown.map(({ section, code, colour, en, fr }) => ({ section, code, colour, en, fr })), overall, chart: 'WHO IMCI Chart Booklet 2014' };
    try {
      const out = await guard.run({ patient: patient.id, answers, notes }, (key) => formsApi.create({ kind: 'imci_sick_child', patientId: patient.id, answers, ...(notes.trim() ? { notes: notes.trim() } : {}) }, key));
      if (out === undefined) return;
      setSaved(t('IMCI assessment saved.', 'Évaluation PCIME enregistrée.'));
      setTick((n) => n + 1);
    } catch (e) { setSaveError(toProblemInfo(e).message); }
  };

  const rrHint = ageMonths !== null && ageMonths >= 2 && ageMonths < 60 ? t(`Fast breathing: ${fastBreathingThreshold(ageMonths)}/min or more`, `Respiration rapide : ${fastBreathingThreshold(ageMonths)}/min ou plus`) : '';

  return (
    <Panel title={t('IMCI assessment (sick child 2 months – 5 years)', 'Évaluation PCIME (enfant malade de 2 mois à 5 ans)')} data-testid="paed-imci">
      <div className="space-y-4">
        <p className="text-xs text-slate-600">
          {t('Classifications follow the WHO IMCI chart booklet colours. Decision support only: the clinician confirms each classification and the treatment. Not covered here: young infant under 2 months, measles, ear problem, HIV.',
            'Les classifications suivent les couleurs du tableau PCIME de l’OMS. Aide à la décision uniquement : le clinicien confirme chaque classification et le traitement. Non couvert ici : nourrisson de moins de 2 mois, rougeole, problème d’oreille, VIH.')}
          {' '}{ageMonths !== null ? t(`Age: ${ageMonths} months.`, `Âge : ${ageMonths} mois.`) : t('Enter the date of birth (Growth) for the age in months.', 'Saisissez la date de naissance (Croissance) pour l’âge en mois.')}
        </p>

        <fieldset className="space-y-1 border border-slate-200 rounded-xl p-3">
          <legend className="text-sm font-semibold px-1">{t('General danger signs', 'Signes généraux de danger')}</legend>
          <div className="grid gap-1 sm:grid-cols-2">
            {box('unableToDrink', t('Not able to drink or breastfeed', 'Incapable de boire ou de téter'))}
            {box('vomitsEverything', t('Vomits everything', 'Vomit tout'))}
            {box('convulsionsHistory', t('Convulsions during this illness', 'Convulsions pendant cette maladie'))}
            {box('lethargicOrUnconscious', t('Lethargic or unconscious', 'Léthargique ou inconscient'))}
            {box('convulsingNow', t('Convulsing now', 'Convulse actuellement'))}
          </div>
        </fieldset>

        <fieldset className="space-y-2 border border-slate-200 rounded-xl p-3">
          <legend className="text-sm font-semibold px-1">{t('Cough or difficult breathing', 'Toux ou difficultés respiratoires')}</legend>
          {yesNo('cough', t('Cough or difficult breathing?', 'Toux ou difficultés respiratoires ?'))}
          {a.cough === 'yes' && (
            <div className="grid gap-2 sm:grid-cols-3">
              {numIn('coughDays', t('For how many days', 'Depuis combien de jours'))}
              <div>{numIn('respiratoryRate', t('Breaths per minute (counted) *', 'Respirations par minute (comptées) *'))}{rrHint && <span className="text-xs text-slate-600">{rrHint}</span>}</div>
              {numIn('spo2', t('SpO₂ % (if oximeter)', 'SpO₂ % (si oxymètre)'))}
              {box('chestIndrawing', t('Chest indrawing', 'Tirage sous-costal'))}
              {box('stridorCalm', t('Stridor in a calm child', 'Stridor chez un enfant calme'))}
            </div>
          )}
        </fieldset>

        <fieldset className="space-y-2 border border-slate-200 rounded-xl p-3">
          <legend className="text-sm font-semibold px-1">{t('Diarrhoea', 'Diarrhée')}</legend>
          {yesNo('diarrhoea', t('Diarrhoea?', 'Diarrhée ?'))}
          {a.diarrhoea === 'yes' && (
            <div className="grid gap-2 sm:grid-cols-3">
              {numIn('diarrhoeaDays', t('For how many days *', 'Depuis combien de jours *'))}
              {sel('drinking', t('Drinking *', 'Boit *'), [['not_able_or_poorly', t('Not able to drink or drinks poorly', 'Incapable de boire ou boit difficilement')], ['eagerly_thirsty', t('Drinks eagerly, thirsty', 'Boit avidement, assoiffé')], ['normally', t('Drinks normally', 'Boit normalement')]])}
              {sel('skinPinch', t('Skin pinch goes back *', 'Pli cutané s’efface *'), [['very_slowly', t('Very slowly (more than 2 seconds)', 'Très lentement (plus de 2 secondes)')], ['slowly', t('Slowly', 'Lentement')], ['immediately', t('Immediately', 'Immédiatement')]])}
              {box('sunkenEyes', t('Sunken eyes', 'Yeux enfoncés'))}
              {box('restlessIrritable', t('Restless, irritable', 'Agité, irritable'))}
              {box('bloodInStool', t('Blood in the stool', 'Sang dans les selles'))}
            </div>
          )}
        </fieldset>

        <fieldset className="space-y-2 border border-slate-200 rounded-xl p-3">
          <legend className="text-sm font-semibold px-1">{t('Fever', 'Fièvre')}</legend>
          {yesNo('fever', t('Fever (history, hot, or 37.5 °C or above)?', 'Fièvre (antécédent, chaud au toucher, ou 37,5 °C ou plus) ?'))}
          {a.fever === 'yes' && (
            <div className="grid gap-2 sm:grid-cols-3">
              {numIn('feverDays', t('For how many days', 'Depuis combien de jours'))}
              {sel('malariaTest', t('Malaria test (RDT/microscopy) *', 'Test du paludisme (TDR/microscopie) *'), [['positive', t('Positive', 'Positif')], ['negative', t('Negative', 'Négatif')], ['not_done', t('Not done', 'Non fait')]])}
              {box('stiffNeck', t('Stiff neck', 'Raideur de la nuque'))}
            </div>
          )}
        </fieldset>

        <fieldset className="space-y-2 border border-slate-200 rounded-xl p-3">
          <legend className="text-sm font-semibold px-1">{t('Acute malnutrition', 'Malnutrition aiguë')}</legend>
          <div className="grid gap-2 sm:grid-cols-3">
            {box('oedemaBothFeet', t('Oedema of both feet', 'Œdème des deux pieds'))}
            {box('whzBelowMinus3', t('Weight-for-height/length below −3 z', 'Poids pour la taille inférieur à −3 z'))}
            {box('whzMinus3ToMinus2', t('Weight-for-height/length −3 to −2 z', 'Poids pour la taille entre −3 et −2 z'))}
            {numIn('muacMm', t('MUAC (mm)', 'PB (mm)'))}
            {box('appetiteTestFailed', t('Appetite test failed (6 months and over)', 'Test d’appétit échoué (6 mois et plus)'))}
          </div>
        </fieldset>

        <fieldset className="space-y-2 border border-slate-200 rounded-xl p-3">
          <legend className="text-sm font-semibold px-1">{t('Anaemia', 'Anémie')}</legend>
          {sel('pallor', t('Palmar pallor *', 'Pâleur palmaire *'), [['severe', t('Severe pallor', 'Pâleur sévère')], ['some', t('Some pallor', 'Pâleur légère')], ['none', t('No pallor', 'Pas de pâleur')]])}
        </fieldset>

        <label className="flex flex-col gap-1 text-sm font-medium text-slate-800">{t('Notes', 'Notes')}
          <textarea className={controlCls} rows={2} value={notes} onChange={(e) => setNotes(e.target.value)} />
        </label>

        <div className="flex flex-wrap gap-2">
          <Button onClick={classify}>{t('Classify', 'Classer')}</Button>
          {shown && formsApi && canWrite && <Button tone="plain" onClick={save} busy={guard.busy}>{t('Save assessment', 'Enregistrer l’évaluation')}</Button>}
        </div>
        {problems.length > 0 && (
          <div role="alert" className="p-2 rounded border border-amber-300 bg-amber-50 text-amber-900 text-sm"><ul className="list-disc pl-5">{problems.map((p) => <li key={p}>{p}</li>)}</ul></div>
        )}
        {shown && overall && (
          <div className="space-y-2" data-testid="imci-result">
            <div className={`p-2 rounded-lg border font-semibold text-sm ${COLOUR_CLS[overall]}`} data-testid="imci-overall">{t('Overall', 'Global')}: {colourLabel(overall, language)}</div>
            <ul className="space-y-1">
              {shown.map((c) => (
                <li key={c.code} className={`p-2 rounded-lg border text-sm ${COLOUR_CLS[c.colour]}`} data-colour={c.colour}>{language === 'fr' ? c.fr : c.en}</li>
              ))}
            </ul>
            {!formsApi && <p className="text-sm text-slate-700" data-testid="imci-device">{t('Needs server mode: IMCI assessments are saved on the server (neonatal module). This device cannot store them.', 'Nécessite le mode serveur : les évaluations PCIME sont enregistrées sur le serveur (module néonatal). Cet appareil ne peut pas les stocker.')}</p>}
            {formsApi && !canWrite && <p className="text-sm text-slate-600">{t('Read-only: only a clinician can save the assessment.', 'Lecture seule : seul un clinicien peut enregistrer l’évaluation.')}</p>}
          </div>
        )}
        {saved && <div role="status" className="p-2 rounded border border-emerald-200 bg-emerald-50 text-emerald-900 text-sm">{saved}</div>}
        {saveError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-sm">{t('Assessment not saved', 'Évaluation non enregistrée')}: {saveError}</div>}

        {formsApi && (
          historyError ? <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-sm">{t('Previous assessments could not be loaded', 'Les évaluations précédentes n’ont pas pu être chargées')}: {historyError}</div>
          : history && history.length > 0 ? (
            <Table label={t('Previous IMCI assessments', 'Évaluations PCIME précédentes')}>
              <thead><tr><th>{t('Date', 'Date')}</th><th>{t('Overall', 'Global')}</th><th>{t('Classifications', 'Classifications')}</th><th>{t('By', 'Par')}</th></tr></thead>
              <tbody>
                {history.map((h) => (
                  <tr key={h.id}>
                    <td>{formatDateTime(h.recordedAt, language)}</td>
                    <td>{h.overall ? <Badge tone={h.overall === 'pink' ? 'danger' : h.overall === 'yellow' ? 'warn' : 'ok'}>{colourLabel(h.overall, language)}</Badge> : '—'}</td>
                    <td>{h.classifications.map((c) => (language === 'fr' ? c.fr : c.en)).join(' · ') || '—'}</td>
                    <td>{h.recordedBy}</td>
                  </tr>
                ))}
              </tbody>
            </Table>
          ) : null
        )}
        <p className="text-xs text-slate-500">{t('Paediatric early-warning score (PEWS): not available yet.', 'Score d’alerte précoce pédiatrique (PEWS) : pas encore disponible.')}</p>
      </div>
    </Panel>
  );
};
