/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * CPOE order entry, verbal-order co-signature and medication reconciliation (server mode only, flag api.orders_medication).
 * Flag OFF: a note and NO request. CLINICAL-RISK: the platform runs no dose/allergy/interaction check on an order and suggests
 * nothing on a reconciliation; the screen says so and never fills a clinical value. The server decides who may sign or co-sign.
 */
import React, { useCallback, useEffect, useState } from 'react';
import { useModuleApi, useIdempotentWrite } from '../api/moduleSource';
import { createOrderingApi, type MedicationReconciliation, type PrescriptionOrder, type ReconciliationLine, type VerbalOrder } from '../api/orderingApi';
import { wpT, type WpLanguage } from '../i18n/wiringScreens';
import { ClinicalPatientPicker, type PickedPatient } from './ClinicalPatientPicker.tsx';
import { useAuth } from '../context/AuthContext.tsx';
import { useStaffDirectory } from '../api/schedulingApi';
import { useOutpatientApi } from '../api/outpatientDataSource';
import type { Encounter } from '../api/outpatientApi';
import { createPharmacyStockApi, type StockLot } from '../api/pharmacyStockApi';
import { createPatientAccessApi } from '../api/patientAccessApi';
import { checkMedicationSafety, buildSafetyCheckRequest, localAllergyConflicts, type LocalAllergyConflict, type SafetyCheckView } from '../api/medicationSafetyApi';
import { getActiveFacility } from '../api/activeFacility';

/** French text of the strings added with the CPOE review screen (the rest comes from wiringScreens). */
const FR_ORD: Record<string, string> = {
  'Patient': 'Patient',
  'Prescription orders are written in the consultation and linked to its encounter. This screen reviews them, records verbal orders and reconciles medication.':
    "Les ordonnances sont rédigées pendant la consultation et liées à celle-ci. Cet écran les passe en revue, enregistre les ordres verbaux et réconcilie les médicaments.",
  'Prescription orders': 'Ordonnances',
  'Pick a patient to see their prescription orders.': 'Choisissez un patient pour voir ses ordonnances.',
  'Patient, order text and prescriber are required.': "Le patient, le texte de l'ordre et le prescripteur sont requis.",
  'Pick a patient first.': "Choisissez d'abord un patient.",
  'Facility': 'Établissement',
  'Amend or add an order for an existing encounter': 'Ajouter une ordonnance à une consultation existante',
  'The medication safety check is decision support: it checks only what is coded against the clinic’s own dataset. The prescriber stays responsible.':
    "La vérification de sécurité est une aide à la décision : elle ne vérifie que ce qui est codé, avec le référentiel de la clinique. Le prescripteur reste responsable.",
  'Prescriber': 'Prescripteur', 'No signed-in user': 'Aucun utilisateur connecté', 'Encounter': 'Consultation', 'No encounter for this patient': 'Aucune consultation pour ce patient',
  'Choose…': 'Choisir…', 'From stock': 'Depuis le stock', 'Check medication safety': 'Vérifier la sécurité', 'Medication safety check': 'Vérification de sécurité des médicaments',
  'Add at least one medication before the safety check.': 'Ajoutez au moins un médicament avant la vérification.',
  'The patient’s allergies could not be read: allergies were not checked.': "Les allergies du patient n'ont pas pu être lues : elles n'ont pas été vérifiées.",
  'Allergy': 'Allergie', 'The server safety check did not run': "La vérification du serveur n'a pas eu lieu", 'No finding in the clinic dataset': 'Aucune alerte dans le référentiel de la clinique',
  'Not checked': 'Non vérifié', 'Not coded, so not checked by the server': 'Non codé, donc non vérifié par le serveur', 'Allergies not coded': 'Allergies non codées',
  'No hit does not mean the medication is safe.': "L'absence d'alerte ne signifie pas que le médicament est sûr.",
  'ordered': 'prescrite', 'pharmacist_verified': 'validée par le pharmacien', 'partially_dispensed': 'partiellement délivrée', 'dispensed': 'délivrée', 'cancelled': 'annulée', 'rejected': 'refusée',
};
const ordT = (language: string | undefined) => { const base = wpT(language); return (s: string) => (language === 'fr' && FR_ORD[s] ? FR_ORD[s] : base(s)); };
import { Banner, Field, Msgs, TabPanel, Tabs, btnCls, dash, errText, inputCls, primaryBtnCls, useAction } from './wiring/wiringUi.tsx';
import { anyRole, effectiveRoles } from '../auth/effectiveRoles';

type Tab = 'order' | 'verbal' | 'reconcile';
type Api = NonNullable<ReturnType<typeof createOrderingApi>>;
type T = (s: string) => string;

export const OrderingDeskPanel: React.FC<{ role?: string; roles?: readonly string[]; facilityId?: string; language?: WpLanguage }> = ({ role = 'clinician', roles, facilityId = '', language = 'en' }) => {
  const t = ordT(language);
  const api = useModuleApi('orders_medication', createOrderingApi);
  const [tab, setTab] = useState<Tab>('order');
  // One patient for every tab: the CPOE review, verbal orders and reconciliation all work on the same picked patient.
  const [patient, setPatient] = useState<PickedPatient | null>(null);
  const clinician = anyRole(effectiveRoles(role, roles), ['clinician']);
  // Facility: the patient's facility, else the one passed in, else the facility chosen in the facility selector ('*' = whole tenant is not a facility).
  const active = getActiveFacility();
  const facility = patient?.facilityId || facilityId || (active && active !== '*' ? active : '');
  if (!api) return <Banner kind="info">{t('This server screen is not enabled for your clinic. The existing screens of the app keep working.')}</Banner>;
  return (
    <section aria-labelledby="ord-h" className="space-y-3">
      <h2 id="ord-h" className="text-lg font-bold">{t('Orders and medication reconciliation')}</h2>
      <p className="text-sm">{t('Prescription orders are written in the consultation and linked to its encounter. This screen reviews them, records verbal orders and reconciles medication.')}</p>
      <ClinicalPatientPicker idPrefix="ord-patient" label={t('Patient')} value={patient} onChange={setPatient} t={t} />
      {!clinician && <Banner kind="info">{t('Read-only: your role can view this screen but cannot act on it.')}</Banner>}
      <Tabs label={t('Orders and medication reconciliation')} active={tab} onChange={(i) => setTab(i as Tab)}
        tabs={[{ id: 'order', label: t('Order entry') }, { id: 'verbal', label: t('Verbal orders') }, { id: 'reconcile', label: t('Medication reconciliation') }]} />
      <TabPanel id={tab}>
        {tab === 'order' && <OrderEntry api={api} t={t} mayAct={clinician} patient={patient} />}
        {tab === 'verbal' && <VerbalOrders api={api} t={t} mayAct={clinician} facilityId={facility} patient={patient} />}
        {tab === 'reconcile' && <Reconciliation api={api} t={t} mayAct={clinician} facilityId={facility} patient={patient} />}
      </TabPanel>
    </section>
  );
};

const emptyLine = { medicationId: '', medicationName: '', genericName: '', dosage: '', frequency: '', durationDays: '', quantity: '', instructions: '' };
type SafetyResult = { local: LocalAllergyConflict[]; server: SafetyCheckView | null; serverError: string | null; uncodedDrugs: string[]; uncodedAllergies: string[]; allergiesKnown: boolean };

function OrderEntry({ api, t, mayAct, patient }: { api: Api; t: T; mayAct: boolean; patient: PickedPatient | null }) {
  // Prescriber = the signed-in user; the licence number comes from their staff profile (HR) or account, else they type it.
  let auth: ReturnType<typeof useAuth> | null = null;
  try { auth = useAuth(); } catch { auth = null; }
  const staffDir = useStaffDirectory();
  const signedInName = auth?.currentUser?.fullName ?? '';
  const [hdr, setHdr] = useState({ encounterId: '', prescriberLicenceNumber: auth?.currentUser?.minSanteId ?? '', signatureRef: '' });
  useEffect(() => { const lic = staffDir.me?.licenseNumber?.trim(); if (lic) setHdr((h) => (h.prescriberLicenceNumber ? h : { ...h, prescriberLicenceNumber: lic })); }, [staffDir.me]);
  const [lines, setLines] = useState([{ ...emptyLine }]);
  const [orders, setOrders] = useState<PrescriptionOrder[]>([]);
  const [loadErr, setLoadErr] = useState<string | null>(null);
  const act = useAction(t);
  const write = useIdempotentWrite();
  const pid = patient?.id;
  // The patient's encounters (server, api.outpatient_clinical) for the encounter picker; without that module the ID is typed.
  const outpatient = useOutpatientApi();
  const [encounters, setEncounters] = useState<Encounter[] | null>(null);
  useEffect(() => {
    setEncounters(null); setHdr((h) => ({ ...h, encounterId: '' }));
    if (!outpatient || !pid) return;
    let live = true;
    outpatient.listPatientEncounters({ patientId: pid, limit: 50 }).then((r) => { if (live) setEncounters(r.items); }, (e) => { if (live) { setEncounters([]); setLoadErr(errText(e, t)); } });
    return () => { live = false; };
  }, [outpatient, pid, t]);
  // Medication picker from the clinic's stock (same module flag as ordering); free entry stays possible.
  const stockApi = useModuleApi('orders_medication', createPharmacyStockApi);
  const [stock, setStock] = useState<StockLot[]>([]);
  useEffect(() => {
    if (!stockApi) return;
    let live = true;
    stockApi.listStockLots({ limit: 200 }).then((r) => { if (live) setStock(r.items ?? []); }, () => { if (live) setStock([]); });
    return () => { live = false; };
  }, [stockApi]);
  // Patient allergies for the safety check (server registry, api.patient_access).
  const patientApi = useModuleApi('patient_access', createPatientAccessApi);
  const [allergies, setAllergies] = useState<string[] | null>(null);
  useEffect(() => {
    setAllergies(null);
    if (!patientApi || !pid) return;
    let live = true;
    patientApi.getPatient(pid).then((p) => { if (live) setAllergies(p.knownAllergies ?? []); }, () => { if (live) setAllergies(null); });
    return () => { live = false; };
  }, [patientApi, pid]);
  const rawClient = useModuleApi('orders_medication', (c) => c);
  const [safety, setSafety] = useState<SafetyResult | null>(null);
  const [checking, setChecking] = useState(false);

  const load = useCallback(async () => {
    if (!pid) { setOrders([]); return; }
    try { setOrders((await api.listPrescriptionOrders({ patientId: pid, limit: 50 })).items); setLoadErr(null); } catch (e) { setLoadErr(errText(e, t)); }
  }, [api, t, pid]);
  useEffect(() => { void load(); }, [load]);
  const setLine = (i: number, k: keyof typeof emptyLine, v: string) => { setSafety(null); setLines((ls) => ls.map((l, j) => (j === i ? { ...l, [k]: v } : l))); };
  const pickStock = (i: number, lotId: string) => {
    const lot = stock.find((x) => x.id === lotId);
    setSafety(null);
    setLines((ls) => ls.map((l, j) => (j === i ? { ...l, medicationId: lot?.id ?? '', medicationName: lot?.name ?? '', genericName: lot?.genericName ?? '' } : l)));
  };
  const runSafety = async () => {
    const rx = lines.filter((l) => l.medicationName.trim()).map((l) => ({ medicationName: l.medicationName.trim(), genericName: l.genericName || null }));
    if (rx.length === 0) return act.setError(t('Add at least one medication before the safety check.'));
    setChecking(true);
    const local = localAllergyConflicts(rx, allergies);
    const built = buildSafetyCheckRequest({ lines: rx, allergies });
    let server: SafetyCheckView | null = null; let serverError: string | null = null;
    if (rawClient && built.body) {
      try { server = await checkMedicationSafety(rawClient, built.body); } catch (e) { serverError = errText(e, t); }
    }
    setSafety({ local, server, serverError, uncodedDrugs: built.uncodedDrugs, uncodedAllergies: built.uncodedAllergies, allergiesKnown: allergies !== null });
    setChecking(false);
  };
  const submit = (e: React.FormEvent) => {
    e.preventDefault();
    const complete = lines.every((l) => l.medicationId.trim() && l.medicationName.trim() && /^[1-9]\d*$/.test(l.quantity.trim()));
    if (!hdr.encounterId.trim() || !hdr.prescriberLicenceNumber.trim() || !hdr.signatureRef.trim() || !complete) return act.setError(t('Encounter, licence number, signature reference and at least one complete line are required.'));
    void act.run(async () => {
      const input = {
        encounterId: hdr.encounterId.trim(), prescriberLicenceNumber: hdr.prescriberLicenceNumber.trim(), signatureRef: hdr.signatureRef.trim(),
        lines: lines.map((l) => ({
          medicationId: l.medicationId.trim(), medicationName: l.medicationName.trim(), quantity: Number(l.quantity),
          ...(l.dosage.trim() ? { dosage: l.dosage.trim() } : {}), ...(l.frequency.trim() ? { frequency: l.frequency.trim() } : {}),
          ...(/^[1-9]\d*$/.test(l.durationDays.trim()) ? { durationDays: Number(l.durationDays) } : {}), ...(l.instructions.trim() ? { instructions: l.instructions.trim() } : {}),
        })),
      };
      await write(input, (key) => api.createPrescriptionOrder(input, key));
      setLines([{ ...emptyLine }]); setSafety(null); await load(); return t('Order sent.');
    });
  };
  const encounterLabel = (id: string) => {
    const enc = encounters?.find((x) => x.id === id);
    return enc ? `${enc.date} · ${enc.primaryDiagnosis}` : id;
  };
  const patientLabel = (id: string) => (patient && patient.id === id && patient.fullName ? patient.fullName : id);
  return (
    <div className="space-y-4">
      <Banner kind="info">{t('The medication safety check is decision support: it checks only what is coded against the clinic’s own dataset. The prescriber stays responsible.')}</Banner>
      {mayAct && (
        <form onSubmit={submit} className="space-y-3" aria-label={t('Order entry')}>
          <p className="text-sm font-semibold">{t('Amend or add an order for an existing encounter')}</p>
          <p className="text-sm">{t('Prescriber')}: {signedInName || t('No signed-in user')}</p>
          <div className="grid sm:grid-cols-3 gap-3">
            {encounters !== null ? (
              <Field label={t('Encounter')}>{(id) => (
                <select id={id} className={inputCls} value={hdr.encounterId} onChange={(e) => setHdr({ ...hdr, encounterId: e.target.value })}>
                  <option value="">{encounters.length === 0 ? t('No encounter for this patient') : t('Choose…')}</option>
                  {encounters.map((enc) => <option key={enc.id} value={enc.id}>{enc.date} · {enc.primaryDiagnosis}</option>)}
                </select>
              )}</Field>
            ) : (
              <Field label={t('Encounter ID')}>{(id) => <input id={id} className={inputCls} value={hdr.encounterId} onChange={(e) => setHdr({ ...hdr, encounterId: e.target.value })} />}</Field>
            )}
            <Field label={t('Prescriber licence number')}>{(id) => <input id={id} className={inputCls} value={hdr.prescriberLicenceNumber} onChange={(e) => setHdr({ ...hdr, prescriberLicenceNumber: e.target.value })} />}</Field>
            <Field label={t('Signature reference')}>{(id) => <input id={id} className={inputCls} value={hdr.signatureRef} onChange={(e) => setHdr({ ...hdr, signatureRef: e.target.value })} />}</Field>
          </div>
          {lines.map((l, i) => (
            <fieldset key={i} className="border rounded-xl p-3 grid sm:grid-cols-4 gap-3" data-testid="order-line">
              <legend className="text-xs font-bold px-1">{t('Line {n}').replace('{n}', String(i + 1))}</legend>
              {stock.length > 0 && (
                <Field label={t('From stock')}>{(id) => (
                  <select id={id} className={inputCls} value={stock.some((x) => x.id === l.medicationId) ? l.medicationId : ''} onChange={(e) => pickStock(i, e.target.value)}>
                    <option value="">{t('Choose…')}</option>
                    {stock.map((x) => <option key={x.id} value={x.id}>{x.name}{x.genericName ? ` (${x.genericName})` : ''}</option>)}
                  </select>
                )}</Field>
              )}
              <Field label={t('Medication ID')}>{(id) => <input id={id} className={inputCls} value={l.medicationId} onChange={(e) => setLine(i, 'medicationId', e.target.value)} />}</Field>
              <Field label={t('Medication name')}>{(id) => <input id={id} className={inputCls} value={l.medicationName} onChange={(e) => setLine(i, 'medicationName', e.target.value)} />}</Field>
              <Field label={t('Dosage')}>{(id) => <input id={id} className={inputCls} value={l.dosage} onChange={(e) => setLine(i, 'dosage', e.target.value)} />}</Field>
              <Field label={t('Frequency')}>{(id) => <input id={id} className={inputCls} value={l.frequency} onChange={(e) => setLine(i, 'frequency', e.target.value)} />}</Field>
              <Field label={t('Duration (days)')}>{(id) => <input id={id} inputMode="numeric" className={inputCls} value={l.durationDays} onChange={(e) => setLine(i, 'durationDays', e.target.value)} />}</Field>
              <Field label={t('Quantity')}>{(id) => <input id={id} inputMode="numeric" className={inputCls} value={l.quantity} onChange={(e) => setLine(i, 'quantity', e.target.value)} />}</Field>
              <Field label={t('Instructions')}>{(id) => <input id={id} className={inputCls} value={l.instructions} onChange={(e) => setLine(i, 'instructions', e.target.value)} />}</Field>
              {lines.length > 1 && <button type="button" className={btnCls + ' self-end'} onClick={() => setLines((ls) => ls.filter((_, j) => j !== i))}>{t('Remove line')}</button>}
            </fieldset>
          ))}
          <div className="flex flex-wrap gap-2">
            <button type="button" className={btnCls} onClick={() => setLines((ls) => [...ls, { ...emptyLine }])}>{t('Add line')}</button>
            <button type="button" className={btnCls} disabled={checking} onClick={() => void runSafety()}>{t('Check medication safety')}</button>
            <button type="submit" className={primaryBtnCls} disabled={act.busy}>{t('Sign and send order')}</button>
          </div>
          {safety && <SafetyReport r={safety} t={t} />}
        </form>
      )}
      <Msgs error={act.error} ok={act.ok} />
      <h3 className="font-semibold text-sm">{t('Prescription orders')}</h3>
      {loadErr && <Banner kind="error">{loadErr}</Banner>}
      {!pid ? <p className="text-sm">{t('Pick a patient to see their prescription orders.')}</p> : orders.length === 0 && !loadErr ? <p className="text-sm">{t('None.')}</p> : (
        <div className="overflow-x-auto"><table className="w-full text-sm"><caption className="sr-only">{t('Prescription orders')}</caption>
          <thead><tr className="text-left"><th scope="col">{t('Patient')}</th><th scope="col">{t('Encounter')}</th><th scope="col">{t('State')}</th><th scope="col">{t('Medication name')}</th></tr></thead>
          <tbody>{orders.map((o) => <tr key={o.id} className="border-t" data-testid="order-row"><td>{patientLabel(o.patientId)}</td><td>{encounterLabel(o.encounterId)}</td><td>{t(o.state)}</td><td>{o.lines.map((l) => `${l.medicationName} x${l.quantityOrdered}`).join(', ')}</td></tr>)}</tbody></table></div>
      )}
    </div>
  );
}

/** Result of the safety check: device allergy hits, the server findings, and everything that was NOT checked. */
function SafetyReport({ r, t }: { r: SafetyResult; t: T }) {
  const findings = r.server?.findings ?? [];
  return (
    <section aria-label={t('Medication safety check')} className="border rounded-xl p-3 space-y-2 text-sm" data-testid="safety-report">
      <p className="font-semibold">{t('Medication safety check')}</p>
      {!r.allergiesKnown && <p>{t('The patient’s allergies could not be read: allergies were not checked.')}</p>}
      {r.local.map((c, i) => <Banner key={`l${i}`} kind="error">{t('Allergy')}: {c.medicationName} ↔ {c.allergy}{c.drugClass ? ` (${c.drugClass})` : ''}</Banner>)}
      {r.serverError && <Banner kind="error">{t('The server safety check did not run')}: {r.serverError}</Banner>}
      {r.server && (findings.length === 0
        ? <p>{t('No finding in the clinic dataset')} ({r.server.dataset.source} {r.server.dataset.sourceVersion}).</p>
        : findings.map((f, i) => <Banner key={`s${i}`} kind={f.severity === 'high' || f.severity === 'contraindicated' ? 'error' : 'info'}>{f.severity}: {f.message}</Banner>))}
      {r.server && r.server.notChecked.length > 0 && <p>{t('Not checked')}: {r.server.notChecked.join(', ')}</p>}
      {r.uncodedDrugs.length > 0 && <p>{t('Not coded, so not checked by the server')}: {r.uncodedDrugs.join(', ')}</p>}
      {r.uncodedAllergies.length > 0 && <p>{t('Allergies not coded')}: {r.uncodedAllergies.join(', ')}</p>}
      {r.local.length === 0 && !r.serverError && findings.length === 0 && <p className="text-slate-600">{t('No hit does not mean the medication is safe.')}</p>}
    </section>
  );
}

function VerbalOrders({ api, t, mayAct, facilityId, patient }: { api: Api; t: T; mayAct: boolean; facilityId: string; patient: PickedPatient | null }) {
  const [items, setItems] = useState<VerbalOrder[]>([]);
  const [loadErr, setLoadErr] = useState<string | null>(null);
  const [f, setF] = useState({ channel: 'verbal' as 'verbal' | 'telephone', orderText: '', prescriberId: '', readBack: false });
  const [reasons, setReasons] = useState<Record<string, string>>({});
  const act = useAction(t);
  const write = useIdempotentWrite();
  const load = useCallback(async () => { try { setItems((await api.listVerbalOrders({ limit: 50, ...(patient ? { patientId: patient.id } : {}) })).items); setLoadErr(null); } catch (e) { setLoadErr(errText(e, t)); } }, [api, t, patient]);
  useEffect(() => { void load(); }, [load]);
  const record = (e: React.FormEvent) => {
    e.preventDefault();
    if (!f.readBack) return act.setError(t('Read-back must be confirmed.'));
    if (!patient || !facilityId.trim() || !f.orderText.trim() || !f.prescriberId.trim()) return act.setError(t('Patient, order text and prescriber are required.'));
    void act.run(async () => {
      const input = { facilityId: facilityId.trim(), patientId: patient.id, channel: f.channel, orderText: f.orderText.trim(), prescriberId: f.prescriberId.trim(), readBack: true };
      await write(input, (key) => api.recordVerbalOrder(input, key)); setF({ ...f, orderText: '', readBack: false }); await load();
      return t('Verbal order recorded. The named prescriber must co-sign it.');
    });
  };
  const cosign = (o: VerbalOrder) => void act.run(async () => { await api.cosignVerbalOrder(o.id, o.version); await load(); return t('Verbal order co-signed.'); });
  const reject = (o: VerbalOrder) => {
    const r = (reasons[o.id] ?? '').trim();
    if (!r) return act.setError(t('A written reason is required.'));
    void act.run(async () => { await api.rejectVerbalOrder(o.id, r, o.version); await load(); return t('Verbal order rejected.'); });
  };
  return (
    <div className="space-y-4">
      <Banner kind="info">{t('Only the prescriber named on the order can co-sign it, never the person who recorded it.')}</Banner>
      {mayAct && (
        <form onSubmit={record} className="grid sm:grid-cols-3 gap-3 items-end" aria-label={t('Record a verbal order')}>
          <Field label={t('Prescriber ID')}>{(id) => <input id={id} className={inputCls} value={f.prescriberId} onChange={(e) => setF({ ...f, prescriberId: e.target.value })} />}</Field>
          <Field label={t('Channel (verbal or telephone)')}>{(id) => <select id={id} className={inputCls} value={f.channel} onChange={(e) => setF({ ...f, channel: e.target.value as 'verbal' | 'telephone' })}><option value="verbal">{t('verbal')}</option><option value="telephone">{t('telephone')}</option></select>}</Field>
          <div className="sm:col-span-3"><Field label={t('Order text')}>{(id) => <textarea id={id} className={inputCls} value={f.orderText} onChange={(e) => setF({ ...f, orderText: e.target.value })} />}</Field></div>
          <label className="flex items-center gap-2 text-sm min-h-[32px]"><input type="checkbox" className="w-5 h-5" checked={f.readBack} onChange={(e) => setF({ ...f, readBack: e.target.checked })} />{t('Order was read back to the prescriber')}</label>
          <button type="submit" className={primaryBtnCls} disabled={act.busy}>{t('Save')}</button>
        </form>
      )}
      <Msgs error={act.error} ok={act.ok} />
      {loadErr && <Banner kind="error">{loadErr}</Banner>}
      {items.length === 0 && !loadErr ? <p className="text-sm">{t('No verbal orders.')}</p> : (
        <div className="overflow-x-auto"><table className="w-full text-sm"><caption className="sr-only">{t('Verbal orders')}</caption>
          <thead><tr className="text-left"><th scope="col">{t('Patient')}</th><th scope="col">{t('Order')}</th><th scope="col">{t('Prescriber ID')}</th><th scope="col">{t('Status')}</th>{mayAct && <th scope="col">{t('Actions')}</th>}</tr></thead>
          <tbody>{items.map((o) => (
            <tr key={o.id} className="border-t align-top" data-testid="verbal-row">
              <td>{patient && patient.id === o.patientId && patient.fullName ? patient.fullName : o.patientId}</td><td>{o.orderText}</td><td>{o.prescriberId}</td>
              <td>{o.state}{o.overdue ? ` (${t('Overdue')})` : ''}{o.rejectReason ? `: ${o.rejectReason}` : ''}</td>
              {mayAct && <td>{o.state === 'recorded' && <div className="flex flex-wrap gap-2 items-center">
                <button className={btnCls} disabled={act.busy} onClick={() => cosign(o)}>{t('Co-sign')}</button>
                <label className="sr-only" htmlFor={`vr-${o.id}`}>{t('Reason')}</label>
                <input id={`vr-${o.id}`} className={inputCls + ' max-w-[12rem]'} placeholder={t('Reason')} value={reasons[o.id] ?? ''} onChange={(e) => setReasons((x) => ({ ...x, [o.id]: e.target.value }))} />
                <button className={btnCls} disabled={act.busy} onClick={() => reject(o)}>{t('Reject order')}</button>
              </div>}</td>}
            </tr>))}</tbody></table></div>
      )}
    </div>
  );
}

const SOURCES: ReconciliationLine['source'][] = ['patient_reported', 'prescription', 'pharmacy_record', 'other'];
const DECISIONS: NonNullable<ReconciliationLine['decision']>[] = ['unreviewed', 'continue', 'stop', 'change'];
const CONTEXTS = ['outpatient', 'admission', 'transfer', 'discharge'] as const;

function Reconciliation({ api, t, mayAct, facilityId, patient }: { api: Api; t: T; mayAct: boolean; facilityId: string; patient: PickedPatient | null }) {
  const [items, setItems] = useState<MedicationReconciliation[]>([]);
  const [loadErr, setLoadErr] = useState<string | null>(null);
  const [f, setF] = useState({ facilityId, context: 'outpatient' as (typeof CONTEXTS)[number] });
  useEffect(() => { setF((x) => ({ ...x, facilityId })); }, [facilityId]);
  const [open, setOpen] = useState<MedicationReconciliation | null>(null);
  const [lines, setLines] = useState<ReconciliationLine[]>([]);
  const act = useAction(t);
  const write = useIdempotentWrite();
  const load = useCallback(async () => { try { setItems((await api.listReconciliations({ limit: 50, ...(patient ? { patientId: patient.id } : {}) })).items); setLoadErr(null); } catch (e) { setLoadErr(errText(e, t)); } }, [api, t, patient]);
  useEffect(() => { void load(); }, [load]);
  const openIt = (r: MedicationReconciliation) => { setOpen(r); setLines(r.lines.map((l) => ({ ...l, decision: l.decision ?? 'unreviewed' }))); };
  const start = (e: React.FormEvent) => {
    e.preventDefault();
    if (!patient) return act.setError(t('Pick a patient first.'));
    if (!f.facilityId.trim()) return act.setError(t('Patient ID, facility and visit type are required.'));
    void act.run(async () => {
      const input = { facilityId: f.facilityId.trim(), patientId: patient.id, context: f.context };
      openIt(await write(input, (key) => api.startReconciliation(input, key))); await load(); return t('Reconciliation started.');
    });
  };
  const setLine = (i: number, patch: Partial<ReconciliationLine>) => setLines((ls) => ls.map((l, j) => (j === i ? { ...l, ...patch } : l)));
  const save = () => open && void act.run(async () => { const r = await api.saveReconciliationLines(open.id, lines, open.version); setOpen(r); await load(); return t('Lines saved.'); });
  const complete = () => {
    if (!open) return;
    if (lines.length === 0 || lines.some((l) => !l.decision || l.decision === 'unreviewed')) return act.setError(t('Every line needs a decision before completing.'));
    void act.run(async () => {
      const saved = await api.saveReconciliationLines(open.id, lines, open.version);
      setOpen(await api.completeReconciliation(open.id, saved.version)); await load(); return t('Reconciliation completed.');
    });
  };
  const editable = mayAct && open?.state === 'draft';
  return (
    <div className="space-y-4">
      <Banner kind="info">{t('The platform suggests nothing: you decide every line.')}</Banner>
      {mayAct && (
        <form onSubmit={start} className="grid sm:grid-cols-4 gap-3 items-end" aria-label={t('Start a reconciliation')}>
          <Field label={t('Facility ID')}>{(id) => <input id={id} className={inputCls} value={f.facilityId} onChange={(e) => setF({ ...f, facilityId: e.target.value })} />}</Field>
          <Field label={t('Context')}>{(id) => <select id={id} className={inputCls} value={f.context} onChange={(e) => setF({ ...f, context: e.target.value as (typeof CONTEXTS)[number] })}>{CONTEXTS.map((c) => <option key={c} value={c}>{t(c)}</option>)}</select>}</Field>
          <button type="submit" className={primaryBtnCls} disabled={act.busy}>{t('Start')}</button>
        </form>
      )}
      <Msgs error={act.error} ok={act.ok} />
      {open && (
        <section aria-label={t('Medication reconciliation')} className="border rounded-xl p-3 space-y-3" data-testid="recon-open">
          <p className="text-sm font-semibold">{patient && patient.id === open.patientId && patient.fullName ? patient.fullName : open.patientId} · {t(open.context)} · {t(open.state)}</p>
          {lines.map((l, i) => (
            <fieldset key={i} className="grid sm:grid-cols-5 gap-3" disabled={!editable}>
              <legend className="sr-only">{t('Line {n}').replace('{n}', String(i + 1))}</legend>
              <Field label={t('Medication name')}>{(id) => <input id={id} className={inputCls} value={l.medicationName} onChange={(e) => setLine(i, { medicationName: e.target.value })} />}</Field>
              <Field label={t('Dose')}>{(id) => <input id={id} className={inputCls} value={l.dose ?? ''} onChange={(e) => setLine(i, { dose: e.target.value })} />}</Field>
              <Field label={t('Source')}>{(id) => <select id={id} className={inputCls} value={l.source} onChange={(e) => setLine(i, { source: e.target.value as ReconciliationLine['source'] })}>{SOURCES.map((s) => <option key={s} value={s}>{t(s)}</option>)}</select>}</Field>
              <Field label={t('Decision')}>{(id) => <select id={id} className={inputCls} value={l.decision ?? 'unreviewed'} onChange={(e) => setLine(i, { decision: e.target.value as ReconciliationLine['decision'] })}>{DECISIONS.map((s) => <option key={s} value={s}>{t(s)}</option>)}</select>}</Field>
              <Field label={t('Note')}>{(id) => <input id={id} className={inputCls} value={l.note ?? ''} onChange={(e) => setLine(i, { note: e.target.value })} />}</Field>
            </fieldset>
          ))}
          {editable && <div className="flex flex-wrap gap-2">
            <button className={btnCls} onClick={() => setLines((ls) => [...ls, { medicationName: '', source: 'patient_reported', decision: 'unreviewed' }])}>{t('Add line')}</button>
            <button className={btnCls} disabled={act.busy} onClick={save}>{t('Save lines')}</button>
            <button className={primaryBtnCls} disabled={act.busy} onClick={complete}>{t('Complete reconciliation')}</button>
          </div>}
        </section>
      )}
      {loadErr && <Banner kind="error">{loadErr}</Banner>}
      {items.length === 0 && !loadErr ? <p className="text-sm">{t('No reconciliations.')}</p> : (
        <div className="overflow-x-auto"><table className="w-full text-sm"><caption className="sr-only">{t('Medication reconciliation')}</caption>
          <thead><tr className="text-left"><th scope="col">{t('Patient')}</th><th scope="col">{t('Context')}</th><th scope="col">{t('State')}</th><th scope="col">{t('Actions')}</th></tr></thead>
          <tbody>{items.map((r) => <tr key={r.id} className="border-t" data-testid="recon-list-row"><td>{patient && patient.id === r.patientId && patient.fullName ? patient.fullName : r.patientId}</td><td>{t(r.context)}</td><td>{t(r.state)}</td><td><button className={btnCls} onClick={() => openIt(r)}>{t('Open')}</button></td></tr>)}</tbody></table></div>
      )}
    </div>
  );
}
