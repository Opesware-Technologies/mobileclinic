/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Counts / activity report and the oncology regimen catalogue of the clinical form screen (D800-D819).
 * Report: the figures are the SERVER'S (counts only, no patient data); the client only sends the date range. Regimen catalogue: the clinic's own
 * list, EMPTY until an administrator adds entries; a regimen is a reference only, nothing (dose, cycle, BSA) is computed from it.
 */
import React, { useCallback, useEffect, useState } from 'react';
import { RefreshCw } from 'lucide-react';
import { useIdempotentWrite } from '../api/moduleSource';
import { toProblemInfo } from '../api/apiCommon';
import { registerProblemText } from '../api/registerProblem';
import { type ClinicalApi, type Regimen, type ReportResult, humanise } from '../api/clinicalApi';

const field = 'border rounded-lg px-2 py-1.5 text-sm font-normal';
const day = (d: Date) => d.toISOString().slice(0, 10);

export const ClinicalReportPanel: React.FC<{ api: ClinicalApi; t: (s: string) => string }> = ({ api, t }) => {
  const rep = api.def.report!;
  const ranged = rep.kind !== 'summary';
  const [from, setFrom] = useState(() => { const d = new Date(); d.setUTCDate(d.getUTCDate() - 30); return day(d); });
  const [to, setTo] = useState(() => day(new Date()));
  const [result, setResult] = useState<ReportResult | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [rangeError, setRangeError] = useState<string | null>(null);

  const run = useCallback(() => {
    if (ranged && (!from || !to || from > to)) { setRangeError(t('Choose a start date that is not after the end date.')); return; }
    setRangeError(null);
    api.report(ranged ? { from, to } : undefined).then((r) => { setResult(r); setError(null); }, (e) => setError(registerProblemText(toProblemInfo(e), t)));
  }, [api, ranged, from, to, t]);
  // summary reports load at once; ranged ones wait for the button
  // eslint-disable-next-line react-hooks/exhaustive-deps
  useEffect(() => { if (!ranged) run(); }, []);

  const hasStatus = result?.rows.some((r) => r.status) ?? false;
  return (
    <div className="space-y-3 pt-3">
      <p className="text-xs text-slate-500">{t('Counts only, as computed by the server. No patient details are shown here.')}</p>
      <div className="flex flex-wrap items-end gap-3">
        {ranged && (
          <>
            <label className="text-xs font-semibold flex flex-col gap-1">{t('From')}
              <input type="date" value={from} onChange={(e) => setFrom(e.target.value)} className={field} />
            </label>
            <label className="text-xs font-semibold flex flex-col gap-1">{t('To')}
              <input type="date" value={to} onChange={(e) => setTo(e.target.value)} className={field} />
            </label>
          </>
        )}
        <button type="button" onClick={run} className="inline-flex items-center gap-1 px-3 py-1.5 border rounded-lg text-xs font-semibold"><RefreshCw className="w-3.5 h-3.5" aria-hidden="true" />{t(ranged ? 'Run report' : 'Refresh')}</button>
      </div>
      {rangeError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-xs">{rangeError}</div>}
      {error && <div role="alert" className="p-3 rounded-xl border border-amber-300 bg-amber-50 text-amber-900">{error}</div>}
      {result && (
        <div className="overflow-x-auto">
          <table className="w-full border text-left" aria-label={t('Counts')}>
            <caption className="sr-only">{t('Counts')}</caption>
            <thead><tr className="bg-slate-50 text-xs">
              <th scope="col" className="p-2">{t('Form kind')}</th>{hasStatus && <th scope="col" className="p-2">{t('Status')}</th>}<th scope="col" className="p-2">{t('Count')}</th>
            </tr></thead>
            <tbody>
              {result.rows.length === 0 && <tr><td colSpan={hasStatus ? 3 : 2} className="p-3 text-slate-500">{t('No counts yet.')}</td></tr>}
              {result.rows.map((r, i) => (
                <tr key={i} className="border-t" data-testid="clin-count-row">
                  <td className="p-2">{humanise(r.kind)}</td>{hasStatus && <td className="p-2">{r.status ? humanise(r.status) : ''}</td>}<td className="p-2 font-semibold">{r.count}</td>
                </tr>
              ))}
            </tbody>
          </table>
          {result.distinctPatients != null && <p className="text-xs mt-2" data-testid="clin-distinct">{t('Distinct patients')}: <strong>{result.distinctPatients}</strong></p>}
        </div>
      )}
    </div>
  );
};

// ---------------------------------------------------------------- oncology regimen catalogue

export const RegimenCatalogue: React.FC<{
  api: ClinicalApi; mayWrite: boolean; t: (s: string) => string; onOutcome: (s: string) => void; onError: (e: unknown) => void; onChanged: () => void;
}> = ({ api, mayWrite, t, onOutcome, onError, onChanged }) => {
  const write = useIdempotentWrite();
  const [rows, setRows] = useState<Regimen[]>([]);
  const [next, setNext] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [editing, setEditing] = useState<Regimen | 'new' | null>(null);
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [active, setActive] = useState(true);
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const load = useCallback(async (cursor?: string) => {
    setLoading(true);
    try {
      const p = await api.listRegimens({ cursor, limit: 50 });
      setRows((prev) => (cursor ? [...prev, ...p.items] : p.items)); setNext(p.nextCursor ?? null); setLoadError(null);
    } catch (e) { setLoadError(registerProblemText(toProblemInfo(e), t)); } finally { setLoading(false); }
  }, [api, t]);
  useEffect(() => { void load(); }, [load]);

  const open = (r: Regimen | 'new') => {
    setEditing(r); setFormError(null);
    setName(r === 'new' ? '' : r.name); setDescription(r === 'new' ? '' : r.description ?? ''); setActive(r === 'new' ? true : r.active);
  };
  const submit = async (ev: React.FormEvent) => {
    ev.preventDefault();
    if (!name.trim()) { setFormError(t('A name is required.')); return; }
    const input = { name: name.trim(), description: description.trim(), active };
    setBusy(true); setFormError(null);
    try {
      if (editing && editing !== 'new') {
        const r = await api.updateRegimen(editing, input);
        setRows((rs) => rs.map((x) => (x.id === r.id ? r : x)));
      } else {
        const r = await write(input, (key) => api.createRegimen(input, key));
        setRows((rs) => [r, ...rs]);
      }
      setEditing(null); onOutcome(t('Regimen saved.')); onChanged();
    } catch (e) { onError(e); } finally { setBusy(false); }
  };

  return (
    <div className="space-y-3 pt-3" data-testid="clin-regimens">
      <p className="text-xs p-2 rounded border bg-amber-50" role="note">{t('The regimen catalogue is the clinic’s own list and is empty until an administrator adds entries. A regimen is a reference only: no dose, cycle or body-surface figure is computed from it.')}</p>
      {!mayWrite && <p role="note" className="text-xs p-2 rounded border bg-slate-50">{t('Read-only: only an administrator can change the regimen catalogue.')}</p>}
      {mayWrite && !editing && <button type="button" onClick={() => open('new')} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold">{t('Add regimen')}</button>}
      {mayWrite && editing && (
        <form onSubmit={submit} className="p-3 border rounded-xl space-y-3 bg-white" aria-label={t('Regimen')} data-testid="clin-regimen-form">
          <label className="text-xs font-semibold flex flex-col gap-1">{t('Regimen name')}
            <input value={name} onChange={(e) => setName(e.target.value)} maxLength={200} required className={field} />
          </label>
          <label className="text-xs font-semibold flex flex-col gap-1">{t('Description')}
            <textarea value={description} onChange={(e) => setDescription(e.target.value)} maxLength={4000} rows={2} className={field} />
          </label>
          <label className="text-xs font-semibold flex items-center gap-2"><input type="checkbox" checked={active} onChange={(e) => setActive(e.target.checked)} />{t('Active')}</label>
          {formError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-xs">{formError}</div>}
          <div className="flex gap-2">
            <button type="submit" disabled={busy} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold">{t('Save regimen')}</button>
            <button type="button" onClick={() => setEditing(null)} className="px-3 py-1.5 border rounded-lg text-xs font-semibold">{t('Cancel')}</button>
          </div>
        </form>
      )}
      {loadError && <div role="alert" className="p-3 rounded-xl border border-amber-300 bg-amber-50 text-amber-900">{loadError}</div>}
      <div className="overflow-x-auto">
        <table className="w-full border text-left" aria-label={t('Regimen catalogue')}>
          <caption className="sr-only">{t('Regimen catalogue')}</caption>
          <thead><tr className="bg-slate-50 text-xs">
            <th scope="col" className="p-2">{t('Regimen name')}</th><th scope="col" className="p-2">{t('Description')}</th><th scope="col" className="p-2">{t('Active')}</th>
            <th scope="col" className="p-2">{t('Version')}</th>{mayWrite && <th scope="col" className="p-2">{t('Actions')}</th>}
          </tr></thead>
          <tbody>
            {rows.length === 0 && !loading && !loadError && <tr><td colSpan={mayWrite ? 5 : 4} className="p-3 text-slate-500">{t('No regimens defined yet.')}</td></tr>}
            {loading && rows.length === 0 && <tr><td colSpan={mayWrite ? 5 : 4} className="p-3 text-slate-500">{t('Loading…')}</td></tr>}
            {rows.map((r) => (
              <tr key={r.id} className="border-t" data-testid="clin-regimen-row">
                <td className="p-2 font-semibold">{r.name}</td><td className="p-2">{r.description ?? ''}</td><td className="p-2">{r.active ? t('yes') : t('no')}</td><td className="p-2 text-xs">{r.version}</td>
                {mayWrite && <td className="p-2"><button type="button" onClick={() => open(r)} aria-label={`${t('Edit')} ${r.name}`} className="px-2 py-1 rounded border text-xs font-semibold">{t('Edit')}</button></td>}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {next && <button type="button" disabled={loading} onClick={() => void load(next)} className="px-3 py-1.5 border rounded-lg text-xs font-semibold">{t('Load more')}</button>}
    </div>
  );
};
