/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Patient-bound clinical forms screen (D800-D819): ONE screen for the 17 clinical form modules (the "Clinical modules" section of the sidebar).
 * Flag api.<module> OFF: nothing is read or written. Flag ON: pick / search a patient (existing typed patient client), list that patient's
 * records (cursor pagination, filter by form kind and status), create / edit with a free key/value answers editor, status-step buttons ONLY
 * where the server has a flow (theatre case, ED visit, staged registers, inbox sign) and only the next step, the server's counts / activity
 * report, the blood-bank unit register and the oncology regimen catalogue. Roles mirror the server (hidden = refused); refusals
 * (403/409/412/422) are shown readably; creates reuse their Idempotency-Key; edits send the version the user saw; no offline fallback.
 */
import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { RefreshCw, AlertTriangle, CheckCircle2, Plus, Stethoscope, Trash2 } from 'lucide-react';
import type { AppRole } from '../types/index.ts';
import { useModuleApi } from '../api/moduleSource';
import { useApiFlag } from '../api/apiFlags';
import { toProblemInfo } from '../api/apiCommon';
import {
  type ClinicalApi, type ClinicalCollectionDef, type ClinicalModuleDef, type ClinicalRow, type Regimen, type Signatory,
  canReadClinical, canReadCollection, canStepCollection, canWithdraw, canWriteCollection, canWriteRegimens, createClinicalApi, humanise, offeredStep,
  rowIsLocked, stepNeedsOutcome, stepNeedsSignatories,
} from '../api/clinicalApi';
import { registerProblemText } from '../api/registerProblem';
import { clinicalCollectionLabel, clinicalModuleName, clinT, type ClinLanguage } from '../i18n/clinicalScreens';
import { ClinicalPatientPicker, type PickedPatient } from './ClinicalPatientPicker.tsx';
import { ClinicalRecordForm, InboxTaskForm } from './ClinicalRecordForm.tsx';
import { ClinicalReportPanel, RegimenCatalogue } from './ClinicalReports.tsx';
import { anyRole, effectiveRoles } from '../auth/effectiveRoles';
import { Dialog } from './ui/dialog';

type Outcome = { tone: 'ok'; text: string } | null;

export const ClinicalFormsScreen: React.FC<{ def: ClinicalModuleDef; role: AppRole; roles?: readonly AppRole[]; language?: ClinLanguage }> = ({ def, role, roles, language = 'en' }) => {
  const rs = effectiveRoles(role, roles);
  const t = useMemo(() => clinT(language), [language]); // stable identity: it is a dependency of the load callbacks
  const flagOn = useApiFlag(def.module);
  const api = useModuleApi(def.module, (c) => createClinicalApi(c, def));
  const mayRead = anyRole(rs, (r) => canReadClinical(r, def));
  const name = clinicalModuleName(def.module, language);
  const headingId = `clin-${def.module}-title`;
  const active = api !== null && mayRead;
  const readable = def.collections.filter((c) => anyRole(rs, (r) => canReadCollection(r, c)));

  const [tab, setTab] = useState<string>(readable[0]?.id ?? 'report');
  const [patient, setPatient] = useState<PickedPatient | null>(null);
  const [outcome, setOutcome] = useState<Outcome>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [regimens, setRegimens] = useState<Regimen[]>([]);

  const fail = useCallback((e: unknown) => { setOutcome(null); setActionError(registerProblemText(toProblemInfo(e), t)); }, [t]);
  const done = useCallback((text: string) => { setActionError(null); setOutcome({ tone: 'ok', text }); }, []);
  const clear = useCallback(() => { setOutcome(null); setActionError(null); }, []);

  const loadRegimens = useCallback(async () => {
    if (!api || !def.regimens) return;
    try { setRegimens((await api.listRegimens({ limit: 200 })).items); } catch { setRegimens([]); }
  }, [api, def.regimens]);
  useEffect(() => { if (active) void loadRegimens(); }, [active, loadRegimens]);

  const tabs: Array<[string, string]> = [
    ...readable.map((c): [string, string] => [c.id, clinicalCollectionLabel(def.module, c.id, language)]),
    ...(def.report ? [['report', t('Counts')] as [string, string]] : []),
    ...(def.regimens ? [['regimens', t('Regimen catalogue')] as [string, string]] : []),
  ];
  const coll = readable.find((c) => c.id === tab);

  return (
    <section className="max-w-6xl mx-auto p-4 md:p-6 space-y-4 text-sm" lang={language} aria-labelledby={headingId} data-testid={`clin-${def.module}`}>
      <header className="flex flex-wrap items-center gap-3">
        <h1 id={headingId} className="text-lg font-bold flex items-center gap-2"><Stethoscope className="w-5 h-5 text-teal-700" aria-hidden="true" />{name}</h1>
      </header>

      {!flagOn && <div role="status" className="p-3 rounded-xl border bg-slate-50">{t('This module is not enabled for your clinic. Nothing is read or written here.')}</div>}
      {flagOn && !mayRead && <div role="status" className="p-3 rounded-xl border bg-slate-50">{t('Your role cannot open this module.')}</div>}

      {active && api && (
        <>
          <ClinicalPatientPicker idPrefix={`clin-${def.module}-screen`} label={t('Patient filter')} value={patient} onChange={(p) => { setPatient(p); clear(); }} t={t} />
          {actionError && <div role="alert" className="p-3 rounded-xl border border-red-300 bg-red-50 text-red-900" data-testid="clin-error">{actionError}</div>}
          {outcome && (
            <div role="status" className="p-3 rounded-xl border flex gap-2 border-emerald-300 bg-emerald-50 text-emerald-900">
              <CheckCircle2 className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" /><span>{outcome.text}</span>
            </div>
          )}

          <div role="tablist" aria-label={name} className="flex flex-wrap gap-1 border-b">
            {tabs.map(([id, label]) => (
              <button key={id} type="button" role="tab" id={`clin-${def.module}-tab-${id}`} aria-selected={tab === id} aria-controls={`clin-${def.module}-panel-${id}`}
                onClick={() => { setTab(id); clear(); }}
                className={`px-3 py-2 text-xs font-semibold border-b-2 ${tab === id ? 'border-teal-700 text-teal-800' : 'border-transparent text-slate-500'}`}>{label}</button>
            ))}
          </div>

          {coll && (
            <div role="tabpanel" id={`clin-${def.module}-panel-${coll.id}`} aria-labelledby={`clin-${def.module}-tab-${coll.id}`}>
              <CollectionPanel key={coll.id} api={api} coll={coll} roles={rs} language={language} patient={patient} regimens={regimens} t={t} onOutcome={done} onError={fail} onClear={clear} />
            </div>
          )}
          {tab === 'report' && def.report && (
            <div role="tabpanel" id={`clin-${def.module}-panel-report`} aria-labelledby={`clin-${def.module}-tab-report`}><ClinicalReportPanel api={api} t={t} /></div>
          )}
          {tab === 'regimens' && def.regimens && (
            <div role="tabpanel" id={`clin-${def.module}-panel-regimens`} aria-labelledby={`clin-${def.module}-tab-regimens`}>
              <RegimenCatalogue api={api} mayWrite={anyRole(rs, canWriteRegimens)} t={t} onOutcome={done} onError={fail} onChanged={loadRegimens} />
            </div>
          )}
        </>
      )}
    </section>
  );
};

// ---------------------------------------------------------------- one collection: list, steps, edit

interface PanelProps {
  api: ClinicalApi; coll: ClinicalCollectionDef; roles: readonly AppRole[]; language: ClinLanguage; patient: PickedPatient | null; regimens: Regimen[]; t: (s: string) => string;
  onOutcome: (text: string) => void; onError: (e: unknown) => void; onClear: () => void;
}
type Editor = { mode: 'create' } | { mode: 'edit'; row: ClinicalRow } | null;

const CollectionPanel: React.FC<PanelProps> = ({ api, coll, roles, language, patient, regimens, t, onOutcome, onError, onClear }) => {
  const mayWrite = anyRole(roles, (r) => canWriteCollection(r, coll));
  const maySteps = anyRole(roles, (r) => canStepCollection(r, coll));
  const inbox = coll.shape === 'inbox';
  const [kind, setKind] = useState('');
  const [status, setStatus] = useState('');
  const [rows, setRows] = useState<ClinicalRow[]>([]);
  const [next, setNext] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [editor, setEditor] = useState<Editor>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [stepping, setStepping] = useState<{ row: ClinicalRow; to: string } | null>(null);
  const [withdrawing, setWithdrawing] = useState<ClinicalRow | null>(null);
  const seq = useRef(0);
  const patientId = patient?.id;

  const load = useCallback(async (cursor?: string) => {
    const my = ++seq.current;
    setLoading(true);
    try {
      const p = await api.list(coll.id, { patientId, kind: kind || undefined, status: status || undefined, cursor, limit: 25 });
      if (my !== seq.current) return;
      setRows((prev) => (cursor ? [...prev, ...p.items] : p.items));
      setNext(p.nextCursor ?? null); setLoadError(null);
    } catch (e) {
      if (my !== seq.current) return;
      setLoadError(registerProblemText(toProblemInfo(e), t));
    } finally { if (my === seq.current) setLoading(false); }
  }, [api, coll.id, patientId, kind, status, t]);
  useEffect(() => { setRows([]); setNext(null); void load(); }, [load]);

  const replace = (row: ClinicalRow) => setRows((rs) => rs.map((r) => (r.id === row.id ? row : r)));

  const runStep = async (row: ClinicalRow, to: string, extra: { outcome?: string; signatories?: Signatory[] } = {}) => {
    setBusyId(row.id); onClear();
    try {
      const updated = await api.step(coll.id, row, to, extra);
      replace(updated); setStepping(null);
      onOutcome(t('Moved to {status}.').replace('{status}', humanise(updated.status ?? to)));
    } catch (e) { onError(e); } finally { setBusyId(null); }
  };
  const startStep = (row: ClinicalRow, to: string) => {
    if (stepNeedsOutcome(coll, to) || stepNeedsSignatories(coll, to)) { onClear(); setStepping({ row, to }); } else void runStep(row, to);
  };
  const runWithdraw = async (row: ClinicalRow, reason: string) => {
    setBusyId(row.id); onClear();
    try { replace(await api.withdraw(coll.id, row, reason.trim())); setWithdrawing(null); onOutcome(t('Record withdrawn. It is kept with who withdrew it and when.')); }
    catch (e) { onError(e); } finally { setBusyId(null); }
  };

  const colSpan = 7;
  const title = (r: ClinicalRow) => (r.inbox ? (language === 'fr' ? r.inbox.summaryFr : r.inbox.summaryEn) : humanise(r.kind));
  const statusLabel = (r: ClinicalRow) => [r.status ? humanise(r.status) : '', r.outcome ? `(${humanise(r.outcome)})` : ''].filter(Boolean).join(' ');
  const kinds = inbox ? coll.taskTypes ?? [] : coll.kinds;

  return (
    <div className="space-y-3 pt-3">
      {!mayWrite && <p role="note" className="text-xs p-2 rounded border bg-slate-50">{t('Read-only: your role can view these records but cannot change them.')}</p>}
      <div className="flex flex-wrap items-end gap-3">
        {kinds.length > 1 && (
          <label className="text-xs font-semibold flex flex-col gap-1">{t('Form kind')}
            <select value={kind} onChange={(e) => setKind(e.target.value)} aria-label={t('Filter by form kind')} className="border rounded-lg px-2 py-1.5 text-sm font-normal">
              <option value="">{t('All')}</option>
              {kinds.map((k) => <option key={k} value={k}>{humanise(k)}</option>)}
            </select>
          </label>
        )}
        {coll.statusParam && (
          <label className="text-xs font-semibold flex flex-col gap-1">{t('Status')}
            <select value={status} onChange={(e) => setStatus(e.target.value)} aria-label={t('Filter by status')} className="border rounded-lg px-2 py-1.5 text-sm font-normal">
              <option value="">{t('All')}</option>
              {coll.statuses.map((s) => <option key={s} value={s}>{humanise(s)}</option>)}
            </select>
          </label>
        )}
        <button type="button" onClick={() => void load()} className="inline-flex items-center gap-1 px-3 py-1.5 border rounded-lg text-xs font-semibold">
          <RefreshCw className="w-3.5 h-3.5" aria-hidden="true" />{t('Refresh')}
        </button>
        {mayWrite && !editor && (
          <button type="button" onClick={() => { onClear(); setEditor({ mode: 'create' }); }} className="ml-auto inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold">
            <Plus className="w-3.5 h-3.5" aria-hidden="true" />{t('New record')}
          </button>
        )}
      </div>

      {loadError && (
        <div role="alert" className="p-3 rounded-xl border border-amber-300 bg-amber-50 text-amber-900 flex gap-2">
          <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" /><span>{loadError}{rows.length ? ` ${t('The list below may be out of date.')}` : ''}</span>
        </div>
      )}

      {mayWrite && editor && (
        <Dialog
          title={editor.mode === 'create' ? `${t('New record')} — ${clinicalCollectionLabel(api.def.module, coll.id, language)}` : `${t('Edit')} ${title(editor.row)}`}
          subtitle={patient ? `${patient.fullName} (${patient.clinicNumber})` : undefined}
          onClose={() => setEditor(null)}
          size="2xl"
          testId="clin-editor-dialog"
        >
          {inbox ? (
            <InboxTaskForm api={api} coll={coll} patient={patient} t={t} onCancel={() => setEditor(null)} onError={onError}
              onSaved={(row) => { setEditor(null); setRows((rs) => [row, ...rs]); onOutcome(t('Record created.')); }} />
          ) : (
            <ClinicalRecordForm key={editor.mode === 'edit' ? editor.row.id : 'create'} api={api} coll={coll} patient={patient} regimens={regimens} t={t}
              editing={editor.mode === 'edit' ? editor.row : null} onCancel={() => setEditor(null)} onError={onError}
              onSaved={(row, created) => { setEditor(null); setRows((rs) => (created ? [row, ...rs] : rs.map((r) => (r.id === row.id ? row : r)))); onOutcome(t(created ? 'Record created.' : 'Record saved.')); }} />
          )}
        </Dialog>
      )}

      {stepping && (
        <Dialog
          title={inbox ? t('Sign') : t('Move to {status}').replace('{status}', humanise(stepping.to))}
          subtitle={`${title(stepping.row)}${stepping.row.reference ? ` · Ref: ${stepping.row.reference}` : ''}`}
          onClose={() => setStepping(null)}
          size="md"
          testId="clin-step-dialog"
        >
          <StepForm coll={coll} to={stepping.to} busy={busyId === stepping.row.id} t={t} onCancel={() => setStepping(null)} onConfirm={(extra) => void runStep(stepping.row, stepping.to, extra)} />
        </Dialog>
      )}

      {withdrawing && (
        <Dialog
          title={t('Withdraw')}
          subtitle={`${title(withdrawing)}${withdrawing.reference ? ` · Ref: ${withdrawing.reference}` : ''}`}
          onClose={() => setWithdrawing(null)}
          size="md"
          testId="clin-withdraw-dialog"
        >
          <WithdrawForm busy={busyId === withdrawing.id} t={t} onCancel={() => setWithdrawing(null)} onConfirm={(reason) => void runWithdraw(withdrawing, reason)} />
        </Dialog>
      )}

      <div className="overflow-x-auto">
        <table className="w-full border text-left" aria-label={t('Records')}>
          <caption className="sr-only">{t('Records')}</caption>
          <thead><tr className="bg-slate-50 text-xs">
            <th scope="col" className="p-2">{inbox ? t('Summary') : t('Form kind')}</th>
            <th scope="col" className="p-2">{inbox ? t('Task type') : coll.shape === 'clinical' ? t('Reference') : t('Notes')}</th>
            <th scope="col" className="p-2">{t('Status')}</th>
            <th scope="col" className="p-2">{inbox ? t('Assigned clinician') : t('Patient')}</th>
            <th scope="col" className="p-2">{t('Updated')}</th>
            <th scope="col" className="p-2">{t('Version')}</th>
            <th scope="col" className="p-2">{t('Actions')}</th>
          </tr></thead>
          <tbody>
            {rows.length === 0 && !loading && !loadError && <tr><td colSpan={colSpan} className="p-3 text-slate-500">{t('No records yet.')}</td></tr>}
            {loading && rows.length === 0 && <tr><td colSpan={colSpan} className="p-3 text-slate-500">{t('Loading…')}</td></tr>}
            {rows.map((r) => {
              const to = maySteps ? offeredStep(coll, r) : null;
              const label = title(r);
              return (
                <tr key={r.id} className="border-t align-top" data-testid="clin-row">
                  <td className="p-2 font-semibold">{label}{r.inbox && <span className="ml-2 text-xs font-bold">{humanise(r.inbox.priority)}</span>}</td>
                  <td className="p-2">{inbox ? humanise(r.kind) : coll.shape === 'clinical' ? r.reference ?? '' : (r.notes ?? '').slice(0, 60)}</td>
                  <td className="p-2"><span className="font-semibold">{statusLabel(r)}</span>{r.signedAt && <span className="ml-1 text-xs">{t('Signed')}</span>}{r.withdrawnAt && <span className="ml-1 text-xs text-red-700 font-bold">{t('Withdrawn')}</span>}</td>
                  <td className="p-2 text-xs">{inbox ? r.inbox?.assignedClinician : r.patientId && r.patientId === patient?.id && patient.fullName ? patient.fullName : r.patientId ?? t('Facility log')}</td>
                  <td className="p-2 text-xs">{r.updatedAt ? new Date(r.updatedAt).toLocaleString() : ''}</td>
                  <td className="p-2 text-xs">{r.version}</td>
                  <td className="p-2 space-x-2 whitespace-nowrap">
                    {mayWrite && coll.update && !rowIsLocked(r) && (
                      <button type="button" onClick={() => { onClear(); setEditor({ mode: 'edit', row: r }); }} className="px-2 py-1 rounded border text-xs font-semibold" aria-label={`${t('Edit')} ${label}`}>{t('Edit')}</button>
                    )}
                    {to && (
                      <button type="button" disabled={busyId === r.id} onClick={() => startStep(r, to)} className="px-2 py-1 rounded border text-xs font-semibold bg-teal-50"
                        aria-label={`${inbox ? t('Sign') : t('Move to {status}').replace('{status}', humanise(to))}: ${label}`}>
                        {inbox ? t('Sign') : t('Move to {status}').replace('{status}', humanise(to))}
                      </button>
                    )}
                    {maySteps && canWithdraw(coll, r) && (
                      <button type="button" disabled={busyId === r.id} onClick={() => { onClear(); setWithdrawing(r); }} className="px-2 py-1 rounded border text-xs font-semibold" aria-label={`${t('Withdraw')}: ${label}`}>{t('Withdraw')}</button>
                    )}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
      {maySteps && coll.step && !inbox && <p className="text-xs text-slate-500">{t('Only the next status of the flow is offered. The server decides what is allowed.')}</p>}
      {next && <button type="button" disabled={loading} onClick={() => void load(next)} className="px-3 py-1.5 border rounded-lg text-xs font-semibold">{t('Load more')}</button>}
      <p className="text-xs text-slate-500">{t('Records are read from the server only. Nothing is stored offline for this module.')}</p>
    </div>
  );
};

// ---------------------------------------------------------------- step with an outcome or signatories

const StepForm: React.FC<{
  coll: ClinicalCollectionDef; to: string; busy: boolean; t: (s: string) => string; onCancel: () => void; onConfirm: (extra: { outcome?: string; signatories?: Signatory[] }) => void;
}> = ({ coll, to, busy, t, onCancel, onConfirm }) => {
  const needsOutcome = stepNeedsOutcome(coll, to);
  const needsSig = stepNeedsSignatories(coll, to);
  const [outcome, setOutcome] = useState('');
  const [sigs, setSigs] = useState<Signatory[]>([{ role: coll.signatoryRoles[0] ?? '', name: '' }]);
  const [error, setError] = useState<string | null>(null);
  const submit = (ev: React.FormEvent) => {
    ev.preventDefault();
    if (needsOutcome && !outcome) { setError(t('Choose an outcome: the server requires it on the last status.')); return; }
    const named = sigs.filter((s) => s.name.trim()).map((s) => ({ role: s.role, name: s.name.trim() }));
    if (needsSig && named.length === 0) { setError(t('Name at least one signatory to sign.')); return; }
    setError(null);
    onConfirm({ ...(needsOutcome ? { outcome } : {}), ...(needsSig ? { signatories: named } : {}) });
  };
  return (
    <form onSubmit={submit} className="space-y-2" aria-label={t('Move to {status}').replace('{status}', humanise(to))} data-testid="clin-step-form">
      {needsOutcome && (
        <label className="text-xs font-semibold flex flex-col gap-1 max-w-xs">{t('Outcome')}
          <select value={outcome} onChange={(e) => setOutcome(e.target.value)} className="border rounded-lg px-2 py-1.5 text-sm font-normal" aria-required="true">
            <option value="">{t('Choose…')}</option>{coll.outcomes.map((o) => <option key={o} value={o}>{humanise(o)}</option>)}
          </select>
        </label>
      )}
      {needsSig && (
        <fieldset className="space-y-2">
          <legend className="text-xs font-bold">{t('Signatories')}</legend>
          {sigs.map((s, i) => (
            <div key={i} className="flex flex-wrap gap-2 items-end" data-testid="clin-sig-row">
              <label className="text-xs font-semibold flex flex-col gap-1">{t('Signatory role')}
                <select value={s.role} onChange={(e) => setSigs((x) => x.map((y, j) => (j === i ? { ...y, role: e.target.value } : y)))} className="border rounded-lg px-2 py-1.5 text-sm font-normal">
                  {coll.signatoryRoles.map((r) => <option key={r} value={r}>{t(humanise(r))}</option>)}
                </select>
              </label>
              <label className="text-xs font-semibold flex flex-col gap-1">{t('Signatory name')}
                <input value={s.name} maxLength={200} onChange={(e) => setSigs((x) => x.map((y, j) => (j === i ? { ...y, name: e.target.value } : y)))} className="border rounded-lg px-2 py-1.5 text-sm font-normal" />
              </label>
              {sigs.length > 1 && <button type="button" onClick={() => setSigs((x) => x.filter((_, j) => j !== i))} aria-label={`${t('Remove signatory')} ${i + 1}`} className="p-2 border rounded-lg"><Trash2 className="w-4 h-4" aria-hidden="true" /></button>}
            </div>
          ))}
          <button type="button" onClick={() => setSigs((x) => [...x, { role: coll.signatoryRoles[0] ?? '', name: '' }])} className="inline-flex items-center gap-1 px-2 py-1 border rounded-lg text-xs font-semibold"><Plus className="w-3.5 h-3.5" aria-hidden="true" />{t('Add signatory')}</button>
        </fieldset>
      )}
      {error && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-xs">{error}</div>}
      <div className="flex gap-2">
        <button type="submit" disabled={busy} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold">{t('Confirm')}</button>
        <button type="button" onClick={onCancel} className="px-3 py-1.5 border rounded-lg text-xs font-semibold">{t('Cancel')}</button>
      </div>
    </form>
  );
};

const WithdrawForm: React.FC<{ busy: boolean; t: (s: string) => string; onCancel: () => void; onConfirm: (reason: string) => void }> = ({ busy, t, onCancel, onConfirm }) => {
  const [reason, setReason] = useState('');
  return (
    <form onSubmit={(e) => { e.preventDefault(); onConfirm(reason); }} className="space-y-2" aria-label={t('Withdraw')} data-testid="clin-withdraw-form">
      <label className="text-xs font-semibold flex flex-col gap-1">{t('Reason (optional)')}
        <textarea value={reason} onChange={(e) => setReason(e.target.value)} maxLength={4000} rows={2} className="border rounded-lg px-2 py-1.5 text-sm font-normal" />
      </label>
      <p className="text-xs text-slate-500">{t('A withdrawn record is kept with who withdrew it and when. This cannot be undone.')}</p>
      <div className="flex gap-2">
        <button type="submit" disabled={busy} className="px-3 py-1.5 rounded-lg bg-red-700 text-white text-xs font-semibold">{t('Confirm withdrawal')}</button>
        <button type="button" onClick={onCancel} className="px-3 py-1.5 border rounded-lg text-xs font-semibold">{t('Cancel')}</button>
      </div>
    </form>
  );
};
