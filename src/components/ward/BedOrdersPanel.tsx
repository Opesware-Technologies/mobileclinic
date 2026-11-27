/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Ordering from the bed card (clinicians): a lab test or an imaging study for the inpatient. Server mode (flag api.diagnostics): POST /diagnostics/lab-orders and
 * /diagnostics/radiology-studies with an Idempotency-Key reused on retry, and the patient's orders listed below. Device-only: the device lab and imaging lists.
 * Nothing is defaulted: the test, specimen and urgency are chosen by the doctor; the requester is the signed-in user.
 */
import React, { useEffect, useState } from 'react';
import type { InpatientAdmission } from '../../types/index';
import { useModuleApi } from '../../api/moduleSource';
import { createDiagnosticsApi, type LabOrder, type RadiologyStudy } from '../../api/diagnosticsApi';
import { LAB_TEST_CATALOG, LAB_TEST_NAMES, type LabUrgency } from '../../api/diagnosticsLabOrder';
import { errorMessage, useIdempotencyKeys } from '../../api/dataSourceCommon';
import { offlineDb } from '../../db/offlineSqlEngine';
import { Badge, Button, FormField, controlCls } from '../ui/index.tsx';
import { Segmented } from '../ui/page.tsx';

const fieldCls = `${controlCls} min-h-10`;
type Kind = 'lab' | 'imaging';
type Category = LabOrder['testCategory'];
type Specimen = LabOrder['specimenType'];
const CATEGORIES: Category[] = ['hematology', 'parasitology', 'biochemistry', 'microbiology', 'serology', 'urinalysis'];
const SPECIMENS: Specimen[] = ['blood', 'serum', 'urine', 'sputum', 'swab', 'stool', 'csf'];
const STUDIES: RadiologyStudy['studyType'][] = ['xray', 'ultrasound', 'ct', 'mri'];
const OTHER = '__other__';

export const BedOrdersPanel: React.FC<{ admission: InpatientAdmission; clinicNumber?: string; language: string; requestedBy: string }> = ({ admission, clinicNumber, language, requestedBy }) => {
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const api = useModuleApi('diagnostics', createDiagnosticsApi);
  const keys = useIdempotencyKeys();
  const [kind, setKind] = useState<Kind>('lab');
  const [test, setTest] = useState('');
  const [otherName, setOtherName] = useState('');
  const [category, setCategory] = useState<Category | ''>('');
  const [specimen, setSpecimen] = useState<Specimen | ''>('');
  const [urgency, setUrgency] = useState<LabUrgency | ''>('');
  const [indication, setIndication] = useState('');
  const [study, setStudy] = useState<RadiologyStudy['studyType'] | ''>('');
  const [bodyPart, setBodyPart] = useState('');
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [msg, setMsg] = useState<string | null>(null);
  const [labs, setLabs] = useState<LabOrder[] | null>(null);
  const [studies, setStudies] = useState<RadiologyStudy[] | null>(null);
  const [tick, setTick] = useState(0);

  useEffect(() => {
    if (!api) return;
    let live = true;
    Promise.all([api.listLabOrders({ patientId: admission.patientId, limit: 50 }), api.listRadiologyStudies({ patientId: admission.patientId, limit: 50 })]).then(
      ([l, r]) => { if (live) { setLabs(l.items ?? []); setStudies(r.items ?? []); } },
      () => { if (live) { setLabs(null); setStudies(null); } },
    );
    return () => { live = false; };
  }, [api, admission.patientId, tick]);

  const pickTest = (v: string) => {
    setTest(v);
    const meta = LAB_TEST_CATALOG[v];
    if (meta) { setCategory(meta.cat); setSpecimen(meta.spec); } else { setCategory(''); setSpecimen(''); }
  };
  const catLabel = (c: Category) => ({ hematology: tr('Haematology', 'Hématologie'), parasitology: tr('Parasitology', 'Parasitologie'), biochemistry: tr('Biochemistry', 'Biochimie'), microbiology: tr('Microbiology', 'Microbiologie'), serology: tr('Serology', 'Sérologie'), urinalysis: tr('Urinalysis', 'Analyse d’urine') }[c]);
  const specLabel = (s: Specimen) => ({ blood: tr('Blood', 'Sang'), serum: tr('Serum', 'Sérum'), urine: tr('Urine', 'Urine'), sputum: tr('Sputum', 'Crachat'), swab: tr('Swab', 'Écouvillon'), stool: tr('Stool', 'Selles'), csf: tr('CSF', 'LCR') }[s]);
  const studyLabel = (s: RadiologyStudy['studyType']) => ({ xray: tr('X-ray', 'Radiographie'), ultrasound: tr('Ultrasound', 'Échographie'), ct: 'CT', mri: tr('MRI', 'IRM') }[s]);
  const stLabel = (st: string) => ({ pending: tr('Pending', 'En attente'), in_progress: tr('In progress', 'En cours'), completed: tr('Completed', 'Terminé'), cancelled: tr('Cancelled', 'Annulé'), ordered: tr('Ordered', 'Demandé'), performed: tr('Performed', 'Réalisé'), interpreted: tr('Interpreted', 'Interprété'), rejected: tr('Rejected', 'Refusé') } as Record<string, string>)[st] ?? st;
  const urgLabel = (u: LabUrgency) => ({ routine: tr('Routine', 'Routine'), urgent: tr('Urgent', 'Urgent'), stat_emergency: tr('STAT (emergency)', 'STAT (urgence)') }[u]);

  const submitLab = async () => {
    const name = test === OTHER ? otherName.trim() : test;
    if (!name || !category || !specimen || !urgency) { setErr(tr('Choose the test, its category, the specimen and the urgency.', 'Choisissez l’examen, sa catégorie, le prélèvement et l’urgence.')); return; }
    if (!requestedBy.trim()) { setErr(tr('The signed-in user is unknown: sign in again.', 'Utilisateur connecté inconnu : reconnectez-vous.')); return; }
    const input = { patientId: admission.patientId, testName: name, testCategory: category, specimenType: specimen, urgency, clinicalIndication: indication.trim() || null, requestedBy: requestedBy.trim() };
    setBusy(true); setErr(null); setMsg(null);
    try {
      if (api) {
        const o = await api.orderLabTest(input, keys.keyFor(input)); keys.done(input);
        setMsg(tr(`Lab order sent: ${o.testName} (${o.accessionNumber}).`, `Demande envoyée au laboratoire : ${o.testName} (${o.accessionNumber}).`));
        setTick((x) => x + 1);
      } else {
        const o = offlineDb.createLabOrder({ ...input, clinicalIndication: input.clinicalIndication ?? '', patientName: admission.patientName, clinicNumber: clinicNumber ?? '', specimenStatus: 'pending_collection' });
        setMsg(tr(`Lab order saved on this device: ${o.testName} (${o.accessionNumber}).`, `Demande enregistrée sur cet appareil : ${o.testName} (${o.accessionNumber}).`));
      }
      setTest(''); setOtherName(''); setCategory(''); setSpecimen(''); setUrgency(''); setIndication('');
    } catch (e) { setErr(`${tr('Lab order not sent', 'Demande non envoyée')}: ${errorMessage(e)}`); } finally { setBusy(false); }
  };

  const submitImaging = async () => {
    if (!study || !bodyPart.trim()) { setErr(tr('Choose the study and the body part.', 'Choisissez l’examen et la région.')); return; }
    const input = { patientId: admission.patientId, studyType: study, bodyPart: bodyPart.trim() };
    setBusy(true); setErr(null); setMsg(null);
    try {
      if (api) { await api.orderRadiologyStudy(input, keys.keyFor(input)); keys.done(input); setTick((x) => x + 1); }
      else offlineDb.orderRadiology({ patientId: input.patientId, type: input.studyType, bodyPart: input.bodyPart });
      setMsg(api ? tr(`Imaging ordered: ${studyLabel(study)}, ${input.bodyPart}.`, `Imagerie demandée : ${studyLabel(study)}, ${input.bodyPart}.`)
        : tr(`Imaging order saved on this device: ${studyLabel(study)}, ${input.bodyPart}.`, `Demande d’imagerie enregistrée sur cet appareil : ${studyLabel(study)}, ${input.bodyPart}.`));
      setStudy(''); setBodyPart('');
    } catch (e) { setErr(`${tr('Imaging not ordered', 'Imagerie non demandée')}: ${errorMessage(e)}`); } finally { setBusy(false); }
  };

  return (
    <div className="grid grid-cols-1 lg:grid-cols-2 gap-6" data-testid="bed-orders">
      <div className="space-y-4 min-w-0">
        <Segmented label={tr('Order type', 'Type de demande')} value={kind} onChange={(k) => { setKind(k); setErr(null); setMsg(null); }}
          options={[{ value: 'lab', label: tr('Lab test', 'Analyse') }, { value: 'imaging', label: tr('Imaging', 'Imagerie') }]} />
        {kind === 'lab' ? (
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <FormField label={tr('Test', 'Examen')} required>
              {(p) => (
                <select {...p} value={test} onChange={(e) => pickTest(e.target.value)} className={fieldCls}>
                  <option value="">{tr('Choose a test', 'Choisir un examen')}</option>
                  {LAB_TEST_NAMES.map((n) => <option key={n} value={n}>{n}</option>)}
                  <option value={OTHER}>{tr('Other test (type it)', 'Autre examen (à saisir)')}</option>
                </select>
              )}
            </FormField>
            {test === OTHER && (
              <FormField label={tr('Test name', 'Nom de l’examen')} required>
                {(p) => <input {...p} value={otherName} onChange={(e) => setOtherName(e.target.value)} className={fieldCls} />}
              </FormField>
            )}
            <FormField label={tr('Category', 'Catégorie')} required>
              {(p) => (
                <select {...p} value={category} onChange={(e) => setCategory(e.target.value as Category)} className={fieldCls}>
                  <option value="">{tr('Choose', 'Choisir')}</option>
                  {CATEGORIES.map((c) => <option key={c} value={c}>{catLabel(c)}</option>)}
                </select>
              )}
            </FormField>
            <FormField label={tr('Specimen', 'Prélèvement')} required>
              {(p) => (
                <select {...p} value={specimen} onChange={(e) => setSpecimen(e.target.value as Specimen)} className={fieldCls}>
                  <option value="">{tr('Choose', 'Choisir')}</option>
                  {SPECIMENS.map((s) => <option key={s} value={s}>{specLabel(s)}</option>)}
                </select>
              )}
            </FormField>
            <FormField label={tr('Urgency', 'Urgence')} required>
              {(p) => (
                <select {...p} value={urgency} onChange={(e) => setUrgency(e.target.value as LabUrgency)} className={fieldCls}>
                  <option value="">{tr('Choose', 'Choisir')}</option>
                  {(['routine', 'urgent', 'stat_emergency'] as LabUrgency[]).map((u) => <option key={u} value={u}>{urgLabel(u)}</option>)}
                </select>
              )}
            </FormField>
            <div className="sm:col-span-2">
              <FormField label={tr('Clinical indication', 'Indication clinique')}>
                {(p) => <input {...p} value={indication} onChange={(e) => setIndication(e.target.value)} className={fieldCls} />}
              </FormField>
            </div>
            <div className="sm:col-span-2 flex justify-end"><Button busy={busy} onClick={submitLab}>{tr('Send lab order', 'Envoyer la demande')}</Button></div>
          </div>
        ) : (
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <FormField label={tr('Study', 'Examen')} required>
              {(p) => (
                <select {...p} value={study} onChange={(e) => setStudy(e.target.value as RadiologyStudy['studyType'])} className={fieldCls}>
                  <option value="">{tr('Choose', 'Choisir')}</option>
                  {STUDIES.map((s) => <option key={s} value={s}>{studyLabel(s)}</option>)}
                </select>
              )}
            </FormField>
            <FormField label={tr('Body part', 'Région')} required>
              {(p) => <input {...p} value={bodyPart} onChange={(e) => setBodyPart(e.target.value)} className={fieldCls} />}
            </FormField>
            <div className="sm:col-span-2 flex justify-end"><Button busy={busy} onClick={submitImaging}>{tr('Order imaging', 'Demander l’imagerie')}</Button></div>
          </div>
        )}
        <p className="text-xs text-slate-600">{tr('Requested by', 'Demandé par')} {requestedBy || tr('the signed-in user', 'l’utilisateur connecté')}</p>
        {err && <p role="alert" className="text-sm text-red-800">{err}</p>}
        {msg && <p role="status" className="text-sm text-emerald-800">{msg}</p>}
      </div>
      <div className="space-y-3 min-w-0 lg:border-l lg:border-slate-200/70 lg:pl-6 text-sm">
        <h3 className="font-semibold text-slate-900">{tr('Orders for this patient', 'Demandes pour ce patient')}</h3>
        {!api ? <p className="text-slate-500">{tr('The orders are in the laboratory and imaging screens on this device.', 'Les demandes sont dans les écrans laboratoire et imagerie de cet appareil.')}</p>
          : labs === null || studies === null ? <p className="text-slate-500">{tr('Loading…', 'Chargement…')}</p>
            : labs.length + studies.length === 0 ? <p className="text-slate-500">{tr('No lab or imaging order yet.', 'Aucune demande pour le moment.')}</p>
              : (
                <ul className="divide-y divide-slate-200/70">
                  {labs.map((l) => <li key={l.id} className="py-2 flex flex-wrap justify-between gap-2"><span>{l.testName} <span className="text-xs text-slate-500">{l.accessionNumber}</span></span><Badge tone={l.status === 'completed' ? 'ok' : 'neutral'}>{stLabel(l.status)}</Badge></li>)}
                  {studies.map((s) => <li key={s.id} className="py-2 flex flex-wrap justify-between gap-2"><span>{studyLabel(s.studyType)} · {s.bodyPart}</span><Badge tone={s.status === 'completed' ? 'ok' : 'neutral'}>{stLabel(s.status)}</Badge></li>)}
                </ul>
              )}
      </div>
    </div>
  );
};
