/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Lab validate/release and the critical-result call log for ONE lab order (server mode, api.diagnostics ON).
 * The server decides who may release (authorised lab verifier, not the person who entered the results) and what is critical;
 * the order version for If-Match is read fresh just before the release; this component only shows the state, sends If-Match + Idempotency-Key, and shows refusals as readable messages.
 */
import React, { useEffect, useRef, useState } from 'react';
import { useModuleApi } from '../api/moduleSource';
import { toProblemInfo, newIdempotencyKey } from '../api/apiCommon';
import { createLabWorkflowApi, type CriticalEscalation, type CriticalEscalationRequest, type LabWorkflowState } from '../api/labWorkflowApi';

const FR: Record<string, string> = {
  'Validate & release': 'Valider et diffuser',
  'Released to the ordering clinician.': 'Diffusé au prescripteur.',
  'Awaiting validation': 'En attente de validation',
  'Released': 'Diffusé',
  'Critical result': 'Résultat critique',
  'call not yet logged': 'appel pas encore consigné',
  'call logged': 'appel consigné',
  'Log critical call': 'Consigner l’appel critique',
  'Person called': 'Personne appelée',
  'Their role': 'Sa fonction',
  'Method': 'Moyen',
  'telephone': 'téléphone',
  'in_person': 'en personne',
  'secure_message': 'message sécurisé',
  'Called at': 'Appelé à',
  'Result read back and confirmed': 'Résultat relu et confirmé',
  'Note': 'Note',
  'Save call': 'Enregistrer l’appel',
  'Cancel': 'Annuler',
  'Working…': 'En cours…',
  'Name and role are required.': 'Le nom et la fonction sont obligatoires.',
  'Refused (403): only an authorised lab verifier who did not enter the results can do this. Nothing was changed.':
    'Refusé (403) : seul un valideur de laboratoire autorisé, autre que la personne qui a saisi les résultats, peut le faire. Rien n’a été modifié.',
  'Call log': 'Journal des appels',
};
export const LAB_RELEASE_FR_KEYS = Object.keys(FR);

export const LabReleaseActions: React.FC<{
  orderId: string;
  language?: string;
  onChanged?: () => void;
  /** Called with the order after a successful release, so the caller can raise a critical-result broadcast. */
  onCriticalReleased?: (order: Awaited<ReturnType<ReturnType<typeof createLabWorkflowApi>['getLabOrder']>>) => void;
}> = ({ orderId, language = 'en', onChanged, onCriticalReleased }) => {
  const t = (s: string) => (language === 'fr' ? FR[s] ?? s : s);
  const api = useModuleApi('diagnostics', createLabWorkflowApi);
  const [state, setState] = useState<LabWorkflowState | null>(null);
  const [calls, setCalls] = useState<CriticalEscalation[]>([]);
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState<{ ok: boolean; text: string } | null>(null);
  const [form, setForm] = useState(false);
  const [tick, setTick] = useState(0);
  const releaseKey = useRef<string | null>(null);

  useEffect(() => {
    if (!api) return;
    let live = true;
    api.workflow(orderId).then((s) => {
      if (!live) return;
      setState(s);
      if (s.hasCriticalResult) api.escalations(orderId).then((l) => { if (live) setCalls(l.items); }, () => undefined);
    }, () => { if (live) setState(null); });
    return () => { live = false; };
  }, [api, orderId, tick]);

  if (!api || !state || state.releaseState === 'no_results') return null;

  const fail = (e: unknown) => {
    const p = toProblemInfo(e);
    setMsg({ ok: false, text: p.kind === 'forbidden' ? t('Refused (403): only an authorised lab verifier who did not enter the results can do this. Nothing was changed.') : p.message });
  };

  const release = async () => {
    setBusy(true); setMsg(null);
    releaseKey.current ??= newIdempotencyKey();
    try { const current = await api.getLabOrder(orderId); await api.release(orderId, current.version, releaseKey.current); releaseKey.current = null; setMsg({ ok: true, text: t('Released to the ordering clinician.') }); setTick((n) => n + 1); onChanged?.(); onCriticalReleased?.(current); }
    catch (e) { fail(e); } finally { setBusy(false); }
  };

  return (
    <div className="mt-2 space-y-2 text-sm text-left" data-testid="lab-release">
      <div className="flex flex-wrap items-center gap-2">
        <span className="text-xs font-semibold border border-slate-300 rounded px-1.5 py-0.5">
          {state.releaseState === 'awaiting_release' ? t('Awaiting validation') : t('Released')}
        </span>
        {state.hasCriticalResult && (
          <span className="text-xs font-bold text-red-700 border border-red-300 rounded px-1.5 py-0.5" data-testid="critical-flag">
            {t('Critical result')} · {state.criticalAcknowledged || calls.length > 0 ? t('call logged') : t('call not yet logged')}
          </span>
        )}
        {state.releaseState === 'awaiting_release' && (
          <button type="button" disabled={busy} onClick={release} className="px-2.5 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-bold disabled:opacity-60">
            {busy ? t('Working…') : t('Validate & release')}
          </button>
        )}
        {state.hasCriticalResult && !form && (
          <button type="button" onClick={() => setForm(true)} className="px-2.5 py-1.5 rounded-lg border border-red-300 text-red-800 text-xs font-bold">{t('Log critical call')}</button>
        )}
      </div>
      {msg && <p role={msg.ok ? 'status' : 'alert'} className={msg.ok ? 'text-emerald-800' : 'text-red-800'}>{msg.text}</p>}
      {form && (
        <CriticalCallForm t={t} onCancel={() => setForm(false)} onSubmit={async (input, key) => {
          setBusy(true); setMsg(null);
          try { await api.recordEscalation(orderId, input, key); setForm(false); setTick((n) => n + 1); onChanged?.(); return true; }
          catch (e) { fail(e); return false; } finally { setBusy(false); }
        }} busy={busy} />
      )}
      {calls.length > 0 && (
        <div>
          <p className="text-xs font-semibold text-slate-700">{t('Call log')}</p>
          <ul className="text-xs text-slate-700 list-disc pl-4">
            {calls.map((c) => <li key={c.id}>{new Date(c.calledAt).toLocaleString()} · {c.calledPersonName} ({c.calledPersonRole}) · {t(c.method)}{c.readBackConfirmed ? ' · ✓' : ''}</li>)}
          </ul>
        </div>
      )}
    </div>
  );
};

export const CriticalCallForm: React.FC<{
  t: (s: string) => string; busy: boolean; onCancel: () => void;
  onSubmit: (input: CriticalEscalationRequest, key: string) => Promise<boolean>;
}> = ({ t, busy, onCancel, onSubmit }) => {
  const [name, setName] = useState('');
  const [role, setRole] = useState('');
  const [method, setMethod] = useState<CriticalEscalationRequest['method']>('telephone');
  const [calledAt, setCalledAt] = useState(() => new Date().toISOString().slice(0, 16));
  const [readBack, setReadBack] = useState(false);
  const [note, setNote] = useState('');
  const [err, setErr] = useState<string | null>(null);
  const key = useRef<{ fp: string; key: string } | null>(null);
  const field = 'mt-1 block w-full border border-slate-300 rounded-lg px-2 py-1.5 text-sm';
  return (
    <form className="grid gap-2 sm:grid-cols-2 border border-slate-200 rounded-lg p-3" data-testid="critical-call-form"
      onSubmit={async (e) => {
        e.preventDefault();
        if (!name.trim() || !role.trim()) { setErr(t('Name and role are required.')); return; }
        setErr(null);
        const input: CriticalEscalationRequest = { calledPersonName: name.trim(), calledPersonRole: role.trim(), method, calledAt: new Date(calledAt).toISOString(), readBackConfirmed: readBack, note: note.trim() || null };
        const fp = JSON.stringify(input);
        if (!key.current || key.current.fp !== fp) key.current = { fp, key: newIdempotencyKey() };
        if (await onSubmit(input, key.current.key)) key.current = null;
      }}>
      <label className="text-sm font-semibold">{t('Person called')}<input value={name} onChange={(e) => setName(e.target.value)} className={field} /></label>
      <label className="text-sm font-semibold">{t('Their role')}<input value={role} onChange={(e) => setRole(e.target.value)} className={field} /></label>
      <label className="text-sm font-semibold">{t('Method')}
        <select value={method} onChange={(e) => setMethod(e.target.value as CriticalEscalationRequest['method'])} className={field}>
          <option value="telephone">{t('telephone')}</option><option value="in_person">{t('in_person')}</option><option value="secure_message">{t('secure_message')}</option>
        </select>
      </label>
      <label className="text-sm font-semibold">{t('Called at')}<input type="datetime-local" value={calledAt} onChange={(e) => setCalledAt(e.target.value)} className={field} /></label>
      <label className="text-sm font-semibold sm:col-span-2 flex items-center gap-2"><input type="checkbox" checked={readBack} onChange={(e) => setReadBack(e.target.checked)} />{t('Result read back and confirmed')}</label>
      <label className="text-sm font-semibold sm:col-span-2">{t('Note')}<input value={note} onChange={(e) => setNote(e.target.value)} className={field} /></label>
      {err && <p role="alert" className="text-sm text-red-800 sm:col-span-2">{err}</p>}
      <div className="flex gap-2 sm:col-span-2">
        <button type="submit" disabled={busy} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-sm font-semibold disabled:opacity-60">{busy ? t('Working…') : t('Save call')}</button>
        <button type="button" onClick={onCancel} className="px-3 py-1.5 rounded-lg border border-slate-300 text-sm">{t('Cancel')}</button>
      </div>
    </form>
  );
};
