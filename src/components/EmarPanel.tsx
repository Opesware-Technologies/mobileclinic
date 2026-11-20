/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * eMAR medication administration (flag api.emar; renders nothing and sends nothing when OFF): due doses, give with an optional second check,
 * record not given with a reason, and the high-alert drug list. Orders are created with an Idempotency-Key; the timing window is the clinic's setting.
 * CLINICAL-RISK: the server enforces the window and the second check on high-alert drugs; its refusals are shown, never bypassed.
 */
import React, { useState } from 'react';
import { useModuleApi } from '../api/moduleSource';
import { createEmarApi, type EmarTask, type EmarNotGivenRequest, type EmarAdministerRequest } from '../api/clinicalWiringApi';
import { tr } from '../i18n/wiringScreens';
import { Btn, Feedback, Field, Shell, nonEmpty, num, useAction, type PanelProps, useList } from './wiring/kit.tsx';

const REASONS: EmarNotGivenRequest['reasonCode'][] = ['clinical_hold', 'patient_npo', 'adverse_reaction_suspected', 'patient_refused', 'drug_unavailable', 'patient_off_unit', 'other'];

export const EmarPanel: React.FC<PanelProps & { patientId?: string }> = ({ language, patientId }) => {
  const api = useModuleApi('emar', createEmarApi);
  const tasks = useList(api, async (x) => await x.listAdministrations({ patientId: patientId || undefined, status: 'scheduled', limit: 100 }));
  const orders = useList(api, async (x) => await x.listOrders(patientId || undefined, 100));
  const alerts = useList(api, async (x) => await x.listHighAlert());
  const [second, setSecond] = useState('');
  const [late, setLate] = useState('');
  const [reasonCode, setReasonCode] = useState('');
  const [note, setNote] = useState('');
  // Bedside checks (C-02, server-enforced): wristband scan or an audited reason; two identifiers confirmed; product barcode or an audited reason.
  const [wristband, setWristband] = useState('');
  const [idOverride, setIdOverride] = useState('');
  const [idConfirmed, setIdConfirmed] = useState('false');
  const [productBarcode, setProductBarcode] = useState('');
  const [productOverride, setProductOverride] = useState('');
  const [o, setO] = useState<Record<string, string>>({ patientId: patientId ?? '' });
  const a = useAction(language);
  if (!api) return null;
  const t = tr(language);
  const set = (k: string) => (x: string) => setO((p) => ({ ...p, [k]: x }));
  const orderOf = (id: string) => (orders.items ?? []).find((x) => x.id === id);

  const give = (task: EmarTask) => async () => {
    const ord = orderOf(task.orderId);
    if (!ord) { a.setNotice(null); a.setError(t('The order for this dose is not loaded; reload and try again.', 'La prescription de cette dose n’est pas chargée ; actualisez et réessayez.')); return; }
    const scanned = nonEmpty(wristband);
    const fail = (en: string, fr: string) => { a.setNotice(null); a.setError(t(en, fr)); };
    if (!scanned && !nonEmpty(idOverride)) { fail('Scan the wristband, or give the reason it cannot be scanned.', 'Scannez le bracelet, ou indiquez pourquoi il ne peut pas l’être.'); return; }
    if (idConfirmed !== 'true') { fail('Confirm two patient identifiers (name and date of birth or MRN) first.', 'Confirmez d’abord deux identifiants du patient (nom et date de naissance ou numéro de dossier).'); return; }
    if (!nonEmpty(productBarcode) && !nonEmpty(productOverride)) { fail('Scan the medication barcode, or give the reason it cannot be scanned.', 'Scannez le code-barres du médicament, ou indiquez pourquoi il ne peut pas l’être.'); return; }
    const body: EmarAdministerRequest = {
      identificationMethod: scanned ? 'wristband_scan' : 'manual_override',
      wristbandCode: scanned ?? null,
      patientId: task.patientId,
      identificationOverrideReason: scanned ? null : nonEmpty(idOverride) ?? null,
      identityConfirmed: true,
      productBarcode: nonEmpty(productBarcode) ?? null,
      productOverrideReason: nonEmpty(productBarcode) ? null : nonEmpty(productOverride) ?? null,
      drugCode: ord.drugCode, doseValue: ord.doseValue, doseUnit: ord.doseUnit, route: ord.route,
      secondCheckerId: nonEmpty(second) ?? null, lateReason: nonEmpty(late) ?? null,
    };
    const out = await a.run(t('Dose not recorded', 'Dose non enregistrée'), { id: task.id, body }, (key) => api.administer(task.id, body, key), t('Dose recorded as given.', 'Dose enregistrée comme administrée.'));
    if (out) { tasks.reload(); setWristband(''); setIdOverride(''); setIdConfirmed('false'); setProductBarcode(''); setProductOverride(''); }
  };
  const hold = (task: EmarTask, status: EmarNotGivenRequest['status']) => async () => {
    if (!reasonCode) { a.setNotice(null); a.setError(t('Choose a reason first.', 'Choisissez d’abord un motif.')); return; }
    const body: EmarNotGivenRequest = { status, reasonCode: reasonCode as EmarNotGivenRequest['reasonCode'], note: nonEmpty(note) ?? null };
    const out = await a.run(t('Not-given not recorded', 'Non-administration non enregistrée'), { id: task.id, body }, (key) => api.notGiven(task.id, body, key), t('Recorded as not given.', 'Enregistré comme non administré.'));
    if (out) tasks.reload();
  };
  const place = async () => {
    const dose = num(o.doseValue ?? ''); const when = o.scheduledAt ? new Date(o.scheduledAt) : null;
    if (!nonEmpty(o.patientId ?? '') || !nonEmpty(o.drugCode ?? '') || !nonEmpty(o.drugName ?? '') || dose === undefined || !nonEmpty(o.doseUnit ?? '') || !nonEmpty(o.route ?? '') || !when || Number.isNaN(when.getTime())) {
      a.setNotice(null); a.setError(t('Patient, drug code and name, dose, unit, route and first time are required.', 'Patient, code et nom du médicament, dose, unité, voie et première heure sont obligatoires.')); return;
    }
    const body = { patientId: o.patientId.trim(), drugCode: o.drugCode.trim(), drugName: o.drugName.trim(), doseValue: dose, doseUnit: o.doseUnit.trim(), route: o.route.trim(), timeCritical: o.timeCritical === 'true', scheduledTimes: [when.toISOString()] };
    const out = await a.run(t('Order not saved', 'Prescription non enregistrée'), body, (key) => api.createOrder(body, key), t('Order saved with its dose schedule.', 'Prescription enregistrée avec son calendrier de doses.'));
    if (out) { orders.reload(); tasks.reload(); }
  };

  return (
    <Shell testId="emar-panel" language={language} title={t('eMAR: medication administration (server)', 'eMAR : administration des médicaments (serveur)')}
      hint={t('Doses outside the clinic’s time window or high-alert drugs without a second checker are refused by the server.', 'Les doses hors de la fenêtre de la clinique ou les médicaments à haut risque sans second contrôleur sont refusés par le serveur.')}>
      {(tasks.loadError || orders.loadError) && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900">{t('Could not load eMAR data', 'Impossible de charger les données eMAR')}: {tasks.loadError ?? orders.loadError}</div>}
      <div className="grid gap-2 sm:grid-cols-3" data-testid="emar-bedside-checks">
        <Field label={t('Wristband code (scan)', 'Code du bracelet (scan)')} value={wristband} onChange={setWristband} />
        <Field label={t('Reason wristband not scanned', 'Motif si bracelet non scanné')} value={idOverride} onChange={setIdOverride} />
        <Field type="checkbox" label={t('Two identifiers confirmed with the patient', 'Deux identifiants confirmés avec le patient')} value={idConfirmed} onChange={setIdConfirmed} />
        <Field label={t('Medication barcode (scan)', 'Code-barres du médicament (scan)')} value={productBarcode} onChange={setProductBarcode} />
        <Field label={t('Reason medication not scanned', 'Motif si médicament non scanné')} value={productOverride} onChange={setProductOverride} />
      </div>
      <div className="grid gap-2 sm:grid-cols-4">
        <Field label={t('Second checker ID (high-alert)', 'ID du second contrôleur (haut risque)')} value={second} onChange={setSecond} />
        <Field label={t('Late reason (if outside window)', 'Motif de retard (hors fenêtre)')} value={late} onChange={setLate} />
        <Field label={t('Not-given reason', 'Motif de non-administration')} value={reasonCode} onChange={setReasonCode} options={REASONS} />
        <Field label={t('Not-given note', 'Note de non-administration')} value={note} onChange={setNote} />
      </div>
      <table className="w-full text-left">
        <caption className="sr-only">{t('Scheduled doses', 'Doses prévues')}</caption>
        <thead><tr><th scope="col">{t('Patient', 'Patient')}</th><th scope="col">{t('Drug', 'Médicament')}</th><th scope="col">{t('Due', 'Échéance')}</th><th scope="col">{t('Actions', 'Actions')}</th></tr></thead>
        <tbody>
          {(tasks.items ?? []).map((k) => (
            <tr key={k.id}>
              <td>{k.patientId}</td><td>{orderOf(k.orderId)?.drugName ?? k.orderId}</td><td>{k.scheduledAt}</td>
              <td className="space-x-1">
                <Btn tone="plain" busy={a.busy} onClick={give(k)}>{t('Give', 'Administrer')}<span className="sr-only"> {k.id}</span></Btn>
                <Btn tone="plain" busy={a.busy} onClick={hold(k, 'held')}>{t('Hold', 'Suspendre')}<span className="sr-only"> {k.id}</span></Btn>
                <Btn tone="plain" busy={a.busy} onClick={hold(k, 'refused')}>{t('Refused', 'Refusé')}<span className="sr-only"> {k.id}</span></Btn>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>{t('High-alert drugs', 'Médicaments à haut risque')}: {(alerts.items ?? []).map((d) => d.label || d.drugKey).join(', ') || t('none listed', 'aucun')}</p>
      <fieldset className="border rounded p-2 grid gap-2 sm:grid-cols-4">
        <legend className="font-medium">{t('New medication order', 'Nouvelle prescription')}</legend>
        <Field label={t('Patient ID', 'ID du patient')} value={o.patientId ?? ''} onChange={set('patientId')} required />
        <Field label={t('Drug code', 'Code du médicament')} value={o.drugCode ?? ''} onChange={set('drugCode')} required />
        <Field label={t('Drug name', 'Nom du médicament')} value={o.drugName ?? ''} onChange={set('drugName')} required />
        <Field type="number" label={t('Dose', 'Dose')} value={o.doseValue ?? ''} onChange={set('doseValue')} required />
        <Field label={t('Unit', 'Unité')} value={o.doseUnit ?? ''} onChange={set('doseUnit')} required />
        <Field label={t('Route', 'Voie')} value={o.route ?? ''} onChange={set('route')} required />
        <Field type="datetime-local" label={t('First dose time', 'Heure de la première dose')} value={o.scheduledAt ?? ''} onChange={set('scheduledAt')} required />
        <Field type="checkbox" label={t('Time-critical', 'Horaire critique')} value={o.timeCritical ?? 'false'} onChange={set('timeCritical')} />
        <div className="self-end"><Btn onClick={place} busy={a.busy}>{t('Save order', 'Enregistrer la prescription')}</Btn></div>
      </fieldset>
      <Feedback error={a.error} notice={a.notice} />
    </Shell>
  );
};
