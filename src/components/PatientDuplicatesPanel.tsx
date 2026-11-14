/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Possible duplicate patients + merge-request review (api.patient_access only; renders nothing when the flag is OFF), D220-D221.
 * Server rules: exact-match candidates, one request per pair, admin decision by someone other than the requester.
 * There is NO merge execution: an approval is a recorded decision only, and the screen says so.
 */
import React, { useState } from 'react';
import { adminT, type AdminLanguage } from '../i18n/adminScreens';
import { Users } from 'lucide-react';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createPatientDuplicatesApi, type DuplicateCandidate } from '../api/patientDuplicatesApi';

export const MERGE_NOT_EXECUTED = 'Approving records the decision only. Merging patient records is not implemented: no data is merged or moved.';

export const PatientDuplicatesPanel: React.FC<{ language?: AdminLanguage | string }> = ({ language = 'en' }) => {
  const t = adminT(language);
  const api = useModuleApi('patient_access', createPatientDuplicatesApi);
  const candidates = useApiRead(api, async (a) => (await a.listCandidates({ limit: 200 })).items);
  const requests = useApiRead(api, async (a) => (await a.listMergeRequests({ limit: 200 })).items);
  const write = useIdempotentWrite();
  const [reasons, setReasons] = useState<Record<string, string>>({});
  const [notes, setNotes] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);
  if (!api) return null;

  const pairKey = (c: DuplicateCandidate) => `${c.a.patientId}|${c.b.patientId}`;
  const request = (c: DuplicateCandidate) => {
    const reason = (reasons[pairKey(c)] ?? '').trim();
    if (!reason) { setError('A reason is required for a merge request.'); return; }
    const input = { patientIdA: c.a.patientId, patientIdB: c.b.patientId, reason };
    setError(null);
    write(input, (key) => api.createMergeRequest(input, key)).then(
      () => { setInfo('Merge request recorded for review. No data was merged.'); requests.reload(); },
      (e) => setError(`Merge request not recorded: ${problemMessage(e)}`),
    );
  };
  const decide = (id: string, decision: 'approved' | 'rejected') => {
    const note = (notes[id] ?? '').trim();
    if (!note) { setError('A decision note is required.'); return; }
    setError(null);
    api.decide(id, { decision, note }).then(
      () => { setInfo(decision === 'approved' ? `Decision recorded. ${MERGE_NOT_EXECUTED}` : 'Rejection recorded.'); requests.reload(); },
      (e) => setError(`Decision not recorded: ${problemMessage(e)}`),
    );
  };

  return (
    <section lang={language} aria-label={t('Possible duplicate patients')} data-testid="duplicates-panel" className="mb-4 p-4 rounded-xl border bg-white dark:bg-slate-900 space-y-3 text-xs">
      <h2 className="text-sm font-bold flex items-center gap-2"><Users className="w-4 h-4 text-teal-700" aria-hidden="true" />{t('Possible duplicate patients')}</h2>
      <p className="text-slate-500">{MERGE_NOT_EXECUTED}</p>
      {(candidates.loadError || requests.loadError) && <div role="status" aria-live="polite" className="p-2 rounded bg-amber-50 border border-amber-200">Duplicates could not be loaded: {candidates.loadError || requests.loadError}</div>}
      {error && <div role="alert" aria-live="assertive" className="p-2 rounded bg-rose-50 border border-rose-200 text-rose-900">{error}</div>}
      {info && <div role="status" aria-live="polite" className="p-2 rounded bg-emerald-50 border border-emerald-200">{info}</div>}
      {(candidates.items ?? []).length === 0 && !candidates.loadError && <p>{t('No exact-match duplicates found.')}</p>}
      <ul className="divide-y">
        {(candidates.items ?? []).map((c) => (
          <li key={pairKey(c)} className="py-2 flex flex-wrap items-center gap-2">
            <span><strong>{c.a.fullName}</strong> ({c.a.clinicNumber}) ↔ <strong>{c.b.fullName}</strong> ({c.b.clinicNumber}) · same {c.matchedFields.join(' + ')}</span>
            <input aria-label={`Reason ${c.a.clinicNumber} ${c.b.clinicNumber}`} value={reasons[pairKey(c)] ?? ''} onChange={(e) => setReasons({ ...reasons, [pairKey(c)]: e.target.value })} placeholder={t('Reason')} className="border rounded px-2 py-1" />
            <button type="button" className="px-2 py-1 border rounded" onClick={() => request(c)}>{t('Request merge review')}</button>
          </li>
        ))}
      </ul>
      <h3 className="font-bold">{t('Merge requests')}</h3>
      <ul className="divide-y">
        {(requests.items ?? []).map((r) => (
          <li key={r.id} className="py-2 flex flex-wrap items-center gap-2">
            <span>{r.a.fullName} ↔ {r.b.fullName} · {r.status} · by {r.requestedBy}{r.decisionNote ? ` · note: ${r.decisionNote}` : ''}</span>
            {r.status === 'pending_review' && (
              <>
                <input aria-label={`Decision note ${r.id}`} value={notes[r.id] ?? ''} onChange={(e) => setNotes({ ...notes, [r.id]: e.target.value })} placeholder={t('Decision note')} className="border rounded px-2 py-1" />
                <button type="button" className="px-2 py-1 border rounded" onClick={() => decide(r.id, 'approved')}>{t('Approve (record only)')}</button>
                <button type="button" className="px-2 py-1 border rounded" onClick={() => decide(r.id, 'rejected')}>{t('Reject')}</button>
              </>
            )}
          </li>
        ))}
      </ul>
    </section>
  );
};
