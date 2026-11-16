/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Oncology reference tools: TNM staging with stage grouping, CTCAE adverse-event grading and ICD-O validation, all from the clinic's imported
 * reference data (flag api.oncology; renders nothing and sends nothing when OFF). Creates carry an Idempotency-Key. Decision support only.
 */
import React, { useState } from 'react';
import { useModuleApi } from '../api/moduleSource';
import { createOncologyApi, type OncStagingRequest, type OncAdverseEventRequest } from '../api/clinicalWiringApi';
import { tr } from '../i18n/wiringScreens';
import { Btn, CalcCard, Feedback, Field, ResultView, Shell, nonEmpty, num, useAction, type PanelProps, useList } from './wiring/kit.tsx';

export const OncologyPanel: React.FC<PanelProps> = ({ language }) => {
  const api = useModuleApi('oncology', createOncologyApi);
  const refs = useList(api, async (x) => [...(await x.tnmReferences()).items, ...(await x.ctcaeCatalogues()).items]);
  const [v, setV] = useState<Record<string, string>>({ basis: 'clinical' });
  const [saved, setSaved] = useState<unknown>(null);
  const a = useAction(language);
  if (!api) return null;
  const t = tr(language);
  const set = (k: string) => (x: string) => setV((o) => ({ ...o, [k]: x }));
  const tnm = (refs.items ?? []).filter((r) => r.kind === 'tnm_grouping' && r.active);
  const ctcae = (refs.items ?? []).filter((r) => r.kind === 'ctcae_catalogue' && r.active);

  const stage = async () => {
    const need = ['facilityId', 'patientId', 'tnmReferenceId', 't', 'n', 'm', 'stagedOn'].filter((k) => !nonEmpty(v[k] ?? ''));
    if (need.length) { a.setNotice(null); a.setError(t('Facility, patient, TNM reference, T, N, M and date are required.', 'Établissement, patient, référence TNM, T, N, M et date sont obligatoires.')); return; }
    const body: OncStagingRequest = { facilityId: v.facilityId.trim(), patientId: v.patientId.trim(), tnmReferenceId: v.tnmReferenceId, basis: v.basis === 'pathological' ? 'pathological' : 'clinical',
      t: v.t.trim(), n: v.n.trim(), m: v.m.trim(), stagedOn: v.stagedOn, icdoTopography: nonEmpty(v.icdoTopography ?? '') ?? null, icdoMorphology: nonEmpty(v.icdoMorphology ?? '') ?? null };
    setSaved(null);
    const out = await a.run(t('Staging not saved', 'Stadification non enregistrée'), body, (key) => api.createStaging(body, key), t('Staging recorded.', 'Stadification enregistrée.'));
    if (out) setSaved(out);
  };
  const grade = async () => {
    const g = num(v.grade ?? '');
    if (!nonEmpty(v.facilityId ?? '') || !nonEmpty(v.patientId ?? '') || !v.catalogueId || !nonEmpty(v.termCode ?? '') || g === undefined || !v.onsetDate) {
      a.setNotice(null); a.setError(t('Facility, patient, catalogue, term, grade and onset date are required.', 'Établissement, patient, catalogue, terme, grade et date de début sont obligatoires.')); return;
    }
    const body: OncAdverseEventRequest = { facilityId: v.facilityId.trim(), patientId: v.patientId.trim(), catalogueId: v.catalogueId, termCode: v.termCode.trim(), grade: g, onsetDate: v.onsetDate, note: nonEmpty(v.note ?? '') ?? null };
    setSaved(null);
    const out = await a.run(t('Adverse event not saved', 'Événement indésirable non enregistré'), body, (key) => api.createAdverseEvent(body, key), t('Adverse event recorded.', 'Événement indésirable enregistré.'));
    if (out) setSaved(out);
  };

  return (
    <Shell testId="oncology-panel" language={language} title={t('Oncology: TNM, CTCAE and ICD-O (server)', 'Oncologie : TNM, CTCAE et CIM-O (serveur)')}
      hint={t('Uses the reference data this clinic imported; none is bundled. Decision support only: clinician review required.', 'Utilise les données de référence importées par la clinique ; aucune n’est fournie. Aide à la décision uniquement : validation par un clinicien requise.')}>
      {refs.loadError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900">{t('Could not load reference data', 'Impossible de charger les données de référence')}: {refs.loadError}</div>}
      <CalcCard testId="onc-icdo" language={language} title={t('ICD-O validation', 'Validation CIM-O')} submitLabel={t('Validate', 'Valider')} failLabel={t('Validation failed', 'Validation impossible')}
        fields={[{ key: 'topography', label: t('Topography (e.g. C50.9)', 'Topographie (ex. C50.9)') }, { key: 'morphology', label: t('Morphology (e.g. 8500/3)', 'Morphologie (ex. 8500/3)') }]}
        run={(b) => api.validateIcdo(b.topography as string | undefined, b.morphology as string | undefined)} />
      <fieldset className="border rounded p-2 space-y-2">
        <legend className="font-medium">{t('Record staging or adverse event', 'Enregistrer une stadification ou un événement indésirable')}</legend>
        <div className="grid gap-2 sm:grid-cols-3">
          <Field label={t('Facility ID', 'ID de l’établissement')} value={v.facilityId ?? ''} onChange={set('facilityId')} required />
          <Field label={t('Patient ID', 'ID du patient')} value={v.patientId ?? ''} onChange={set('patientId')} required />
          <Field label={t('TNM reference', 'Référence TNM')} value={v.tnmReferenceId ?? ''} onChange={set('tnmReferenceId')} options={tnm.map((r) => r.id)} hint={tnm.map((r) => `${r.id}: ${r.siteCode ?? ''} ${r.stagingSystem ?? ''} ${r.edition}`).join(' · ')} />
          <Field label={t('Basis', 'Base')} value={v.basis ?? ''} onChange={set('basis')} options={['clinical', 'pathological']} />
          <Field label="T" value={v.t ?? ''} onChange={set('t')} required /><Field label="N" value={v.n ?? ''} onChange={set('n')} required /><Field label="M" value={v.m ?? ''} onChange={set('m')} required />
          <Field type="date" label={t('Staged on', 'Stadifié le')} value={v.stagedOn ?? ''} onChange={set('stagedOn')} required />
          <Field label={t('ICD-O topography', 'Topographie CIM-O')} value={v.icdoTopography ?? ''} onChange={set('icdoTopography')} />
          <Field label={t('ICD-O morphology', 'Morphologie CIM-O')} value={v.icdoMorphology ?? ''} onChange={set('icdoMorphology')} />
        </div>
        <Btn onClick={stage} busy={a.busy}>{t('Record staging', 'Enregistrer la stadification')}</Btn>
        <div className="grid gap-2 sm:grid-cols-3">
          <Field label={t('CTCAE catalogue', 'Catalogue CTCAE')} value={v.catalogueId ?? ''} onChange={set('catalogueId')} options={ctcae.map((r) => r.id)} hint={ctcae.map((r) => `${r.id}: ${r.edition}`).join(' · ')} />
          <Field label={t('Term code', 'Code du terme')} value={v.termCode ?? ''} onChange={set('termCode')} required />
          <Field type="number" label={t('Grade (1-5)', 'Grade (1-5)')} value={v.grade ?? ''} onChange={set('grade')} required />
          <Field type="date" label={t('Onset date', 'Date de début')} value={v.onsetDate ?? ''} onChange={set('onsetDate')} required />
          <Field label={t('Note', 'Note')} value={v.note ?? ''} onChange={set('note')} />
        </div>
        <Btn onClick={grade} busy={a.busy}>{t('Record adverse event', 'Enregistrer l’événement indésirable')}</Btn>
        <Feedback error={a.error} notice={a.notice} />
        <ResultView value={saved} label={t('Saved record', 'Enregistrement')} />
      </fieldset>
    </Shell>
  );
};
