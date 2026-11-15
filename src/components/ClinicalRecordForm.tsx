/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Create / edit forms of the clinical form screen (D800-D819). A record is a form kind, a patient (or a facility for a facility-level log), an
 * optional reference / notes and a free key/value ANSWERS editor: the blueprint lists no fields for these forms and the server checks the
 * answers for shape only, so nothing here scores, totals or validates clinical content. Creates reuse their Idempotency-Key while the same
 * input is retried; edits send the version the user saw (If-Match).
 */
import React, { useEffect, useState } from 'react';
import { Plus, Trash2 } from 'lucide-react';
import { useIdempotentWrite } from '../api/moduleSource';
import { getActiveFacility } from '../api/activeFacility';
import {
  type ClinicalApi, type ClinicalCollectionDef, type ClinicalRow, type Regimen, humanise, kindNeedsPatient,
} from '../api/clinicalApi';
import { type KvRow, dataToRows, rowsToData } from '../api/registerApi';
import { ClinicalPatientPicker, type PickedPatient } from './ClinicalPatientPicker.tsx';

interface FormProps {
  api: ClinicalApi; coll: ClinicalCollectionDef; patient: PickedPatient | null; editing: ClinicalRow | null; regimens: Regimen[]; t: (s: string) => string;
  onCancel: () => void; onSaved: (row: ClinicalRow, created: boolean) => void; onError: (e: unknown) => void;
}

const field = 'border rounded-lg px-2 py-1.5 text-sm font-normal';

export const ClinicalRecordForm: React.FC<FormProps> = ({ api, coll, patient, editing, regimens, t, onCancel, onSaved, onError }) => {
  const write = useIdempotentWrite();
  const pid = (s: string) => `clin-${api.def.module}-${coll.id}-f-${s}`;
  const [kind, setKind] = useState(editing?.kind ?? (coll.kinds.length === 1 ? coll.kinds[0] : ''));
  const [formPatient, setFormPatient] = useState<PickedPatient | null>(patient);
  const [linked, setLinked] = useState<PickedPatient | null>(null);
  const [facilityId, setFacilityId] = useState(() => { const a = getActiveFacility(); return a && a !== '*' ? a : ''; });
  const [reference, setReference] = useState(editing?.reference ?? '');
  const [formVersion, setFormVersion] = useState(editing?.formVersion ?? '');
  const [regimenId, setRegimenId] = useState(editing?.regimenId ?? '');
  const [notes, setNotes] = useState(editing?.notes ?? '');
  const [kv, setKv] = useState<KvRow[]>(() => dataToRows(editing?.answers));
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  // keep the form's patient in step with the screen's patient while creating (the user may pick one after opening the form)
  useEffect(() => { if (!editing) setFormPatient(patient); }, [patient, editing]);

  const needsPatient = !!kind && kindNeedsPatient(coll, kind);
  const facilityLevel = !editing && !!kind && !needsPatient && !formPatient;

  const submit = async (ev: React.FormEvent) => {
    ev.preventDefault();
    if (!editing && !kind) { setFormError(t('Choose a form kind.')); return; }
    if (!editing && needsPatient && !formPatient) { setFormError(t('Choose a patient first: this form is recorded against one patient.')); return; }
    if (!editing && facilityLevel && !facilityId.trim()) { setFormError(t('A facility ID is required for a log without a patient.')); return; }
    if (coll.referenceRequired && !reference.trim()) { setFormError(t('A reference (for example the unit number) is required.')); return; }
    const r = rowsToData(kv);
    if (r.errors.includes('empty_key')) { setFormError(t('A field has a value but no name.')); return; }
    if (r.errors.includes('duplicate_key')) { setFormError(t('Two fields have the same name.')); return; }
    setFormError(null); setBusy(true);
    try {
      if (editing) {
        const row = await api.update(coll.id, editing, { reference: reference.trim(), regimenId: regimenId || undefined, notes: notes.trim(), answers: r.data });
        onSaved(row, false);
      } else {
        const input = {
          kind, patientId: formPatient?.id, facilityId: formPatient ? undefined : facilityId.trim() || undefined, linkedPatientId: linked?.id,
          reference: reference.trim() || undefined, formVersion: formVersion.trim() || undefined, regimenId: regimenId || undefined, notes: notes.trim() || undefined, answers: r.data,
        };
        const row = await write(input, (key) => api.create(coll.id, input, key));
        onSaved(row, true);
      }
    } catch (e) { onError(e); } finally { setBusy(false); }
  };

  const showReference = coll.shape === 'clinical';
  return (
    <form onSubmit={submit} className="p-3 border rounded-xl space-y-3 bg-white" aria-label={t(editing ? 'Edit' : 'New record')} data-testid="clin-form">
      <div className="grid gap-3 md:grid-cols-2">
        {!editing && (
          <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={pid('kind')}>{t('Form kind')}
            <select id={pid('kind')} value={kind} onChange={(e) => setKind(e.target.value)} required className={field}>
              <option value="">{t('Choose…')}</option>
              {coll.kinds.map((k) => <option key={k} value={k}>{humanise(k)}</option>)}
            </select>
          </label>
        )}
        {showReference && (
          <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={pid('ref')}>{coll.referenceRequired ? t('Unit number (reference)') : t('Reference')}
            <input id={pid('ref')} value={reference} onChange={(e) => setReference(e.target.value)} maxLength={120} required={coll.referenceRequired} className={field} />
          </label>
        )}
        {!editing && coll.formVersion && (
          <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={pid('fv')}>{t('Form version')}
            <input id={pid('fv')} value={formVersion} onChange={(e) => setFormVersion(e.target.value)} maxLength={64} className={field} />
          </label>
        )}
        {coll.regimenLink && (
          <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={pid('regimen')}>{t('Regimen (from the clinic catalogue)')}
            <select id={pid('regimen')} value={regimenId} onChange={(e) => setRegimenId(e.target.value)} className={field}>
              <option value="">{t('None')}</option>
              {regimens.filter((g) => g.active || g.id === regimenId).map((g) => <option key={g.id} value={g.id}>{g.name}</option>)}
            </select>
          </label>
        )}
      </div>

      {!editing && (
        <div className="space-y-3">
          <ClinicalPatientPicker idPrefix={pid('patient')} label={t('Patient')} value={formPatient} onChange={setFormPatient} t={t} />
          {facilityLevel && (
            <label className="text-xs font-semibold flex flex-col gap-1 max-w-sm" htmlFor={pid('facility')}>{t('Facility ID (log without a patient)')}
              <input id={pid('facility')} value={facilityId} onChange={(e) => setFacilityId(e.target.value)} maxLength={64} required className={field} />
            </label>
          )}
          {coll.linkedPatient && <ClinicalPatientPicker idPrefix={pid('linked')} label={t('Linked patient (mother), optional')} value={linked} onChange={setLinked} t={t} />}
        </div>
      )}

      <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={pid('notes')}>{t('Notes')}
        <textarea id={pid('notes')} value={notes} onChange={(e) => setNotes(e.target.value)} maxLength={4000} rows={2} className={field} />
      </label>

      <fieldset className="space-y-2">
        <legend className="text-xs font-bold">{t('Answers')}</legend>
        <p className="text-xs text-slate-500">{t('Answers are free-form: the blueprint lists no fields for this form. Add the keys your clinic needs. Nothing is scored or totalled.')}</p>
        {kv.map((r, i) => (
          <div key={i} className="flex flex-wrap gap-2 items-end" data-testid="clin-kv-row">
            <label className="text-xs font-semibold flex flex-col gap-1 flex-1 min-w-[8rem]">{t('Field name')}
              <input value={r.key} onChange={(e) => setKv((rs) => rs.map((x, j) => (j === i ? { ...x, key: e.target.value } : x)))} className={field} />
            </label>
            <label className="text-xs font-semibold flex flex-col gap-1 flex-[2] min-w-[10rem]">{t('Value')}
              <input value={r.value} onChange={(e) => setKv((rs) => rs.map((x, j) => (j === i ? { ...x, value: e.target.value } : x)))} className={field} />
            </label>
            <button type="button" onClick={() => setKv((rs) => rs.filter((_, j) => j !== i))} aria-label={`${t('Remove field')} ${r.key || i + 1}`} className="p-2 border rounded-lg"><Trash2 className="w-4 h-4" aria-hidden="true" /></button>
          </div>
        ))}
        <button type="button" onClick={() => setKv((rs) => [...rs, { key: '', value: '' }])} className="inline-flex items-center gap-1 px-2 py-1 border rounded-lg text-xs font-semibold"><Plus className="w-3.5 h-3.5" aria-hidden="true" />{t('Add field')}</button>
      </fieldset>

      {formError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-xs">{formError}</div>}
      <div className="flex gap-2">
        <button type="submit" disabled={busy} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold">{t(editing ? 'Save changes' : 'Create record')}</button>
        <button type="button" onClick={onCancel} className="px-3 py-1.5 border rounded-lg text-xs font-semibold">{t('Cancel')}</button>
      </div>
    </form>
  );
};

// ---------------------------------------------------------------- clinician inbox task

export const InboxTaskForm: React.FC<{
  api: ClinicalApi; coll: ClinicalCollectionDef; patient: PickedPatient | null; t: (s: string) => string;
  onCancel: () => void; onSaved: (row: ClinicalRow) => void; onError: (e: unknown) => void;
}> = ({ api, coll, patient, t, onCancel, onSaved, onError }) => {
  const write = useIdempotentWrite();
  const pid = (s: string) => `clin-${api.def.module}-task-${s}`;
  const [formPatient, setFormPatient] = useState<PickedPatient | null>(patient);
  const [taskType, setTaskType] = useState(coll.taskTypes?.[0] ?? '');
  const [priority, setPriority] = useState(coll.priorities?.includes('routine') ? 'routine' : coll.priorities?.[0] ?? '');
  const [assignee, setAssignee] = useState('');
  const [taskCode, setTaskCode] = useState('');
  const [summaryEn, setSummaryEn] = useState('');
  const [summaryFr, setSummaryFr] = useState('');
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  useEffect(() => { setFormPatient(patient); }, [patient]);

  const submit = async (ev: React.FormEvent) => {
    ev.preventDefault();
    if (!formPatient) { setFormError(t('Choose a patient first: this form is recorded against one patient.')); return; }
    if (!assignee.trim() || !summaryEn.trim() || !summaryFr.trim()) { setFormError(t('Assignee and both summaries (English and French) are required.')); return; }
    const input = { patientId: formPatient.id, taskType, priority, assignedClinician: assignee.trim(), taskCode: taskCode.trim() || undefined, summaryEn: summaryEn.trim(), summaryFr: summaryFr.trim() };
    setFormError(null); setBusy(true);
    try { onSaved(await write(input, (key) => api.createInboxTask(input, key))); } catch (e) { onError(e); } finally { setBusy(false); }
  };
  return (
    <form onSubmit={submit} className="p-3 border rounded-xl space-y-3 bg-white" aria-label={t('New record')} data-testid="clin-form">
      <ClinicalPatientPicker idPrefix={pid('patient')} label={t('Patient')} value={formPatient} onChange={setFormPatient} t={t} />
      <div className="grid gap-3 md:grid-cols-2">
        <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={pid('type')}>{t('Task type')}
          <select id={pid('type')} value={taskType} onChange={(e) => setTaskType(e.target.value)} className={field}>{(coll.taskTypes ?? []).map((k) => <option key={k} value={k}>{humanise(k)}</option>)}</select>
        </label>
        <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={pid('prio')}>{t('Priority')}
          <select id={pid('prio')} value={priority} onChange={(e) => setPriority(e.target.value)} className={field}>{(coll.priorities ?? []).map((k) => <option key={k} value={k}>{humanise(k)}</option>)}</select>
        </label>
        <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={pid('assignee')}>{t('Assigned clinician')}
          <input id={pid('assignee')} value={assignee} onChange={(e) => setAssignee(e.target.value)} maxLength={120} aria-required="true" className={field} />
        </label>
        <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={pid('code')}>{t('Task code (optional)')}
          <input id={pid('code')} value={taskCode} onChange={(e) => setTaskCode(e.target.value)} maxLength={64} className={field} />
        </label>
        <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={pid('en')}>{t('Summary (English)')}
          <textarea id={pid('en')} value={summaryEn} onChange={(e) => setSummaryEn(e.target.value)} maxLength={1000} rows={2} aria-required="true" className={field} />
        </label>
        <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={pid('fr')}>{t('Summary (French)')}
          <textarea id={pid('fr')} value={summaryFr} onChange={(e) => setSummaryFr(e.target.value)} maxLength={1000} rows={2} aria-required="true" className={field} />
        </label>
      </div>
      <p className="text-xs text-slate-500">{t('A new task is always pending. Which events create tasks automatically is not decided yet.')}</p>
      {formError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-xs">{formError}</div>}
      <div className="flex gap-2">
        <button type="submit" disabled={busy} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold">{t('Create record')}</button>
        <button type="button" onClick={onCancel} className="px-3 py-1.5 border rounded-lg text-xs font-semibold">{t('Cancel')}</button>
      </div>
    </form>
  );
};
