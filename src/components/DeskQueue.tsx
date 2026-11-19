/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Paperless clinic workflow (D730-D749): one queue screen per desk (triage, doctor, pharmacy, lab, imaging, admission, cashier).
 * Flag api.hospital_operations OFF: nothing is read or written here (the existing screens keep working on the offline engine).
 * Flag ON: the desk list is read from the server (facility scoped by the server), refreshed by polling with backoff (no websockets),
 * actions need the admin or clinician role (hidden otherwise) and a 403 is shown as a readable message. Stock and prices are NEVER
 * computed here and success is never faked: a stock shortfall is shown as returned by the server.
 */
import React, { useCallback, useMemo, useState } from 'react';
import { RefreshCw, AlertTriangle, CheckCircle2, ListChecks } from 'lucide-react';
import type { AppRole } from '../types/index.ts';
import { useModuleApi, useIdempotentWrite } from '../api/moduleSource';
import { useApiFlag } from '../api/apiFlags';
import { toProblemInfo, type ProblemInfo } from '../api/apiCommon';
import { usePolling } from '../api/usePolling';
import { createWorkflowApi, type Desk, type DispenseResult, type Invoice, type WorkItem, type WorkflowApi } from '../api/workflowApi';
import { createPricingMoneyApi } from '../api/pricingMoneyApi';
import { wfT, type WfLanguage } from '../i18n/workflowScreens';
import { PrescriptionOrdersPanel } from './PrescriptionOrdersPanel';
import { anyRole, effectiveRoles } from '../auth/effectiveRoles';
import { Pagination, SearchInput, useDebouncedValue, usePagination } from './ui/list';

/** Mirrors the server (WorkflowService.WORK_ROLES): only these roles may act; saas_admin can read. */
export const WORK_ROLES: ReadonlyArray<AppRole> = ['admin', 'clinician'];
export const canWorkDesk = (role: AppRole) => WORK_ROLES.includes(role);
/** Mirrors the server (WorkflowService.DISPENSE_ROLES / RxService.PHARMACIST_ROLES): only a pharmacist dispenses. */
export const canDispenseDesk = (role: AppRole | string) => role === 'pharmacist';

type FormKind = 'checkin' | 'administration' | 'admission';
interface FormState { kind: FormKind; patientId: string; patientName?: string }
type Outcome = { tone: 'ok' | 'warn'; text: string } | null;

/** Readable text for a failed call; a 403 never shows raw server text alone. */
export function problemText(p: ProblemInfo, t: (s: string) => string): string {
  if (p.kind === 'forbidden') return `${t('Access refused (403): your role is not allowed to do this. Nothing was changed.')} ${p.message}`.trim();
  if (p.kind === 'not_found') return `${t('Not available: the server does not know this item or the module is not enabled for your clinic.')} ${p.message}`.trim();
  if (p.kind === 'network') return t('The server cannot be reached. Nothing was saved. Pressing the button again is safe.');
  return p.message;
}

export const DeskQueue: React.FC<{ desk: Desk; role: AppRole; roles?: readonly AppRole[]; language?: WfLanguage; baseMs?: number }> = ({ desk, role, roles, language = 'en', baseMs }) => {
  const rs = effectiveRoles(role, roles);
  const t = wfT(language);
  const api = useModuleApi('hospital_operations', createWorkflowApi);
  const revenueOn = useApiFlag('revenue_cycle');
  const flagOn = api !== null;
  const mayDispense = anyRole(rs, canDispenseDesk);
  const mayWork = anyRole(rs, canWorkDesk) || (desk === 'pharmacy' && mayDispense);

  const load = useMemo(() => (api ? () => api.listQueue(desk, { limit: 200 }) : null), [api, desk]);
  const poll = usePolling(load, { baseMs });
  const items: WorkItem[] = poll.data?.items ?? [];

  // Search as you type + pagination. The server order (priority / arrival) is kept: filtering and paging never reorder.
  const [searchQuery, setSearchQuery] = useState('');
  const q = useDebouncedValue(searchQuery).trim().toLowerCase();
  const visibleItems = useMemo(() => {
    if (!q) return items;
    return items.filter((it) =>
      [it.patientName, it.patientId, it.title, it.priority, t(it.priority)].some((v) => (v ?? '').toString().toLowerCase().includes(q)));
  }, [items, q, t]);
  const pg = usePagination(visibleItems, { pageSize: 20, resetKey: `${desk}|${q}` });

  const [busyId, setBusyId] = useState<string | null>(null);
  const [outcome, setOutcome] = useState<Outcome>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [form, setForm] = useState<FormState | null>(null);
  const [dispensed, setDispensed] = useState<Record<string, DispenseResult>>({});

  const fail = useCallback((e: unknown) => { setOutcome(null); setActionError(problemText(toProblemInfo(e), t)); }, [t]);
  const run = async (id: string | null, fn: () => Promise<void>) => {
    setBusyId(id); setActionError(null); setOutcome(null);
    try { await fn(); poll.refresh(); } catch (e) { fail(e); } finally { setBusyId(null); }
  };

  const complete = (it: WorkItem) => run(it.id, async () => { await api!.completeItem(it.id); setOutcome({ tone: 'ok', text: t('Marked as done.') }); });
  const dispense = (it: WorkItem) => run(it.id, async () => {
    const r = await api!.dispense(it.id);
    setDispensed((d) => ({ ...d, [it.id]: r }));
    setOutcome(dispenseOutcome(r, t));
  });

  const headingId = `desk-${desk}-title`;
  const title = t(DESK_TITLES[desk]);

  return (
    <section className="max-w-6xl mx-auto p-4 md:p-6 space-y-4 text-sm" lang={language} aria-labelledby={headingId} data-testid={`desk-${desk}`}>
      <header className="flex flex-wrap items-center gap-3">
        <h1 id={headingId} className="text-lg font-bold flex items-center gap-2"><ListChecks className="w-5 h-5 text-teal-700" aria-hidden="true" />{title}</h1>
        {flagOn && (
          <button type="button" onClick={poll.refresh} className="ml-auto inline-flex items-center gap-1 px-3 py-1.5 border rounded-lg text-xs font-semibold">
            <RefreshCw className="w-3.5 h-3.5" aria-hidden="true" />{t('Refresh')}
          </button>
        )}
      </header>

      {!flagOn && (
        <div role="status" className="p-3 rounded-xl border bg-slate-50">
          {t('Server desk queues are not enabled for this clinic. This desk keeps working on the existing screens of the app.')}
        </div>
      )}

      {flagOn && (
        <>
          <p className="text-xs text-slate-500" aria-live="polite" data-testid="desk-live">
            {poll.lastUpdated ? `${t('Updated')} ${new Date(poll.lastUpdated).toLocaleTimeString()}` : t('Loading…')}
            {poll.nextDelayMs !== null ? ` · ${t('refreshes about every {n} s').replace('{n}', String(Math.round(poll.nextDelayMs / 1000)))}` : ` · ${t('automatic refresh stopped')}`}
          </p>
          {!mayWork && <p role="note" className="text-xs p-2 rounded border bg-slate-50">{t('Read-only: your role can view this desk but cannot act on it.')}</p>}
          {poll.error && (
            <div role="alert" className="p-3 rounded-xl border border-amber-300 bg-amber-50 text-amber-900 flex gap-2">
              <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
              <span>{problemText(poll.error, t)}{poll.data ? ` ${t('The list below may be out of date.')}` : ''}</span>
            </div>
          )}
          {actionError && <div role="alert" className="p-3 rounded-xl border border-red-300 bg-red-50 text-red-900">{actionError}</div>}
          {outcome && (
            <div role="status" className={`p-3 rounded-xl border flex gap-2 ${outcome.tone === 'ok' ? 'border-emerald-300 bg-emerald-50 text-emerald-900' : 'border-amber-300 bg-amber-50 text-amber-900'}`}>
              {outcome.tone === 'ok' ? <CheckCircle2 className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" /> : <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />}
              <span>{outcome.text}</span>
            </div>
          )}

          {mayWork && desk === 'triage' && !form && (
            <button type="button" onClick={() => setForm({ kind: 'checkin', patientId: '' })} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold">
              {t('Check in a returning patient')}
            </button>
          )}
          {mayWork && form && api && (
            <ActionForm key={`${form.kind}-${form.patientId}`} api={api} form={form} t={t}
              onCancel={() => setForm(null)}
              onDone={(msg) => { setForm(null); setOutcome(msg); setActionError(null); poll.refresh(); }} />
          )}

          <SearchInput value={searchQuery} onChange={setSearchQuery} className="md:max-w-sm"
            label={language === 'fr' ? 'Rechercher dans la file (patient, élément, priorité)' : 'Search this queue (patient, item, priority)'} />
          <div className="overflow-x-auto">
            <table className="w-full border text-left" aria-label={title}>
              <caption className="sr-only">{title}</caption>
              <thead><tr className="bg-slate-50 text-xs">
                <th scope="col" className="p-2">{t('Patient')}</th>
                <th scope="col" className="p-2">{t('Item')}</th>
                <th scope="col" className="p-2">{t('Priority')}</th>
                <th scope="col" className="p-2">{t('Waiting since')}</th>
                {mayWork && <th scope="col" className="p-2">{t('Actions')}</th>}
              </tr></thead>
              <tbody>
                {items.length === 0 && !poll.loading && !poll.error && (
                  <tr><td colSpan={mayWork ? 5 : 4} className="p-3 text-slate-500">{t('Nobody is waiting at this desk.')}</td></tr>
                )}
                {items.length > 0 && visibleItems.length === 0 && (
                  <tr><td colSpan={mayWork ? 5 : 4} className="p-3 text-slate-500">{language === 'fr' ? 'Aucun résultat pour cette recherche.' : 'No results for this search.'}</td></tr>
                )}
                {pg.pageItems.map((it) => (
                  <React.Fragment key={it.id}>
                    <tr className="border-t align-top" data-testid="desk-row">
                      <td className="p-2 font-semibold">{it.patientName || it.patientId}</td>
                      <td className="p-2">{it.title}{it.quantity != null ? ` × ${it.quantity}` : ''}</td>
                      <td className="p-2"><span className={it.priority === 'stat' ? 'font-bold text-red-700' : it.priority === 'urgent' ? 'font-semibold text-amber-700' : ''}>{t(it.priority)}</span></td>
                      <td className="p-2 text-xs">{it.createdAt ? new Date(it.createdAt).toLocaleString() : ''}</td>
                      {mayWork && (
                        <td className="p-2 space-x-2 whitespace-nowrap">
                          {desk === 'pharmacy' ? (mayDispense ? (
                            <button type="button" disabled={busyId === it.id} onClick={() => dispense(it)} className="px-2 py-1 rounded border text-xs font-semibold" aria-label={`${t('Dispense')} ${it.patientName || it.patientId}`}>{busyId === it.id ? t('Working…') : t('Dispense')}</button>
                          ) : <span className="text-xs text-slate-600">{t('Only a pharmacist dispenses.')}</span>) : (
                            <button type="button" disabled={busyId === it.id} onClick={() => complete(it)} className="px-2 py-1 rounded border text-xs font-semibold" aria-label={`${desk === 'admission' ? t('Mark admitted') : t('Mark done')} ${it.patientName || it.patientId}`}>{desk === 'admission' ? t('Mark admitted') : t('Mark done')}</button>
                          )}
                          {(desk === 'doctor' || desk === 'admission' || desk === 'lab' || desk === 'imaging') && (
                            <button type="button" onClick={() => setForm({ kind: 'administration', patientId: it.patientId, patientName: it.patientName })} className="px-2 py-1 rounded border text-xs">{t('Record treatment / service')}</button>
                          )}
                          {desk === 'doctor' && (
                            <button type="button" onClick={() => setForm({ kind: 'admission', patientId: it.patientId, patientName: it.patientName })} className="px-2 py-1 rounded border text-xs">{t('Request admission')}</button>
                          )}
                        </td>
                      )}
                    </tr>
                    {dispensed[it.id] && (
                      <tr><td colSpan={mayWork ? 5 : 4} className="p-2 bg-slate-50 text-xs" data-testid="dispense-result">{dispenseOutcome(dispensed[it.id], t).text}</td></tr>
                    )}
                    {desk === 'cashier' && <tr><td colSpan={mayWork ? 5 : 4} className="p-2 bg-slate-50"><CashierInvoice api={api!} item={it} revenueOn={revenueOn} t={t} /></td></tr>}
                  </React.Fragment>
                ))}
              </tbody>
            </table>
          </div>
          <Pagination {...pg.bar} language={language} />
          {poll.data?.nextCursor && <p className="text-xs text-slate-500">{t('Only the first 200 entries are shown.')}</p>}
        </>
      )}
      {desk === 'pharmacy' && <PrescriptionOrdersPanel language={language} />}
    </section>
  );
};

const DESK_TITLES: Record<Desk, string> = {
  triage: 'Triage desk', doctor: 'Doctor desk', pharmacy: 'Pharmacy desk', lab: 'Laboratory desk', imaging: 'Imaging desk', admission: 'Admission desk', cashier: 'Cashier desk',
};

/** Honest wording of a dispense result (server numbers only). */
export function dispenseOutcome(r: DispenseResult, t: (s: string) => string): { tone: 'ok' | 'warn'; text: string } {
  const n = (s: string) => t(s).replace('{req}', String(r.requested)).replace('{ded}', String(r.deducted)).replace('{miss}', String(r.missing));
  if (r.replay) return { tone: 'ok', text: t('Already dispensed earlier: nothing changed.') };
  if (r.deducted === 0) return { tone: 'warn', text: `${n('Nothing was dispensed: no stock available for {req} unit(s). The item stays open and a stock shortfall of {miss} is recorded.')}${r.unpriced ? ` ${t('No clinic tariff for this drug.')}` : ''}` };
  const parts = [r.missing > 0
    ? n('Stock shortfall: dispensed {ded} of {req} unit(s); {miss} could not be supplied and is recorded as a shortfall.')
    : n('Dispensed {ded} of {req} unit(s); stock deducted and the charge added to the open invoice.')];
  if (r.unpriced) parts.push(t('No clinic tariff for this drug: the charge is flagged unpriced for the cashier.'));
  return { tone: r.missing > 0 || r.unpriced ? 'warn' : 'ok', text: parts.join(' ') };
}

const ActionForm: React.FC<{ api: WorkflowApi; form: FormState; t: (s: string) => string; onCancel: () => void; onDone: (m: Outcome) => void }> = ({ api, form, t, onCancel, onDone }) => {
  const write = useIdempotentWrite();
  const [patientId, setPatientId] = useState(form.patientId);
  const [diagnosis, setDiagnosis] = useState('');
  const [ward, setWard] = useState('');
  const [kind, setKind] = useState<'treatment' | 'procedure' | 'service' | 'medication'>('treatment');
  const [itemRef, setItemRef] = useState('');
  const [description, setDescription] = useState('');
  const [quantity, setQuantity] = useState('1');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    const pid = patientId.trim();
    if (!pid) return setError(t('Patient ID is required.'));
    setBusy(true);
    try {
      if (form.kind === 'checkin') {
        await write({ pid }, (key) => api.checkIn(pid, key));
        onDone({ tone: 'ok', text: t('Patient checked in: they now appear in the triage queue.') });
      } else if (form.kind === 'admission') {
        if (!diagnosis.trim()) { setBusy(false); return setError(t('Provisional diagnosis is required.')); }
        const input = { patientId: pid, provisionalDiagnosis: diagnosis.trim(), wardCategory: ward.trim() || null };
        await write(input, (key) => api.requestAdmission(input, key));
        onDone({ tone: 'ok', text: t('Admission requested: the admission desk now sees it.') });
      } else {
        const q = Number(quantity);
        if (!itemRef.trim()) { setBusy(false); return setError(t('Catalogue code or name is required.')); }
        if (!Number.isInteger(q) || q < 1) { setBusy(false); return setError(t('Quantity must be a whole number of at least 1.')); }
        const input = { patientId: pid, kind, itemRef: itemRef.trim(), description: description.trim() || null, quantity: q };
        const r = await write(input, (key) => api.recordAdministration(input, key));
        onDone(r.unpriced
          ? { tone: 'warn', text: t('Recorded, but there is no clinic tariff for this item: the charge is flagged unpriced. Ask the clinic to price it in the Catalogue.') }
          : { tone: 'ok', text: t('Recorded and the charge was added to the open invoice.') });
      }
    } catch (err) {
      setError(problemText(toProblemInfo(err), t)); // same form retried => same Idempotency-Key
    } finally { setBusy(false); }
  };

  const heading = form.kind === 'checkin' ? t('Check in a returning patient') : form.kind === 'admission' ? t('Request admission') : t('Record treatment / service');
  const field = 'border rounded px-2 py-1 w-full';
  return (
    <form onSubmit={submit} className="p-3 border rounded-xl space-y-2 bg-white" aria-label={heading}>
      <h2 className="font-bold">{heading}{form.patientName ? ` — ${form.patientName}` : ''}</h2>
      <label className="block text-xs font-semibold">{t('Patient ID')}
        <input className={field} value={patientId} onChange={(e) => setPatientId(e.target.value)} readOnly={!!form.patientId} />
      </label>
      {form.kind === 'admission' && (<>
        <label className="block text-xs font-semibold">{t('Provisional diagnosis')}<input className={field} value={diagnosis} onChange={(e) => setDiagnosis(e.target.value)} /></label>
        <label className="block text-xs font-semibold">{t('Ward category (optional)')}<input className={field} value={ward} onChange={(e) => setWard(e.target.value)} /></label>
      </>)}
      {form.kind === 'administration' && (<>
        <label className="block text-xs font-semibold">{t('Kind')}
          <select className={field} value={kind} onChange={(e) => setKind(e.target.value as typeof kind)}>
            {(['treatment', 'procedure', 'service', 'medication'] as const).map((k) => <option key={k} value={k}>{t(k)}</option>)}
          </select>
        </label>
        <label className="block text-xs font-semibold">{t('Catalogue code or name')}<input className={field} value={itemRef} onChange={(e) => setItemRef(e.target.value)} /></label>
        <label className="block text-xs font-semibold">{t('Description (optional)')}<input className={field} value={description} onChange={(e) => setDescription(e.target.value)} /></label>
        <label className="block text-xs font-semibold">{t('Quantity')}<input className={field} inputMode="numeric" value={quantity} onChange={(e) => setQuantity(e.target.value)} /></label>
      </>)}
      {error && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-xs">{error}</div>}
      <div className="flex gap-2">
        <button type="submit" disabled={busy} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold">{t('Save')}</button>
        <button type="button" onClick={onCancel} className="px-3 py-1.5 rounded-lg border text-xs">{t('Cancel')}</button>
      </div>
    </form>
  );
};

/** Prices ONE unpriced line at the unit price the cashier types (whole XAF). Server flag OFF: never rendered (revenueOn false). */
const LinePricer: React.FC<{ invoiceId: string; position: number; t: (s: string) => string; onDone: () => void }> = ({ invoiceId, position, t, onDone }) => {
  const api = useModuleApi('revenue_cycle', createPricingMoneyApi);
  const [v, setV] = useState('');
  const [msg, setMsg] = useState<string | null>(null);
  if (!api) return null;
  const submit = async (e: React.FormEvent) => {
    e.preventDefault(); setMsg(null);
    if (!/^\d+$/.test(v) || Number(v) <= 0) return setMsg(t('Price must be a whole number of XAF.'));
    try { await api.priceLine(invoiceId, position, Number(v)); setV(''); onDone(); }
    catch (err) { setMsg(problemText(toProblemInfo(err), t)); }
  };
  return (
    <form onSubmit={submit} className="inline-flex gap-1 ml-2 items-center" aria-label={`${t('Price line')} ${position + 1}`}>
      <input aria-label={`${t('Unit price (XAF)')} ${position + 1}`} className="border rounded px-1 w-24" inputMode="numeric" value={v} onChange={(e) => setV(e.target.value)} />
      <button type="submit" className="px-2 border rounded">{t('Set price')}</button>
      {msg && <span role="alert" className="text-red-800">{msg}</span>}
    </form>
  );
};

/** Cashier: the patient's open invoice as the server holds it. Unpriced lines are flagged for the clinic to price (never priced here). */
const CashierInvoice: React.FC<{ api: WorkflowApi; item: WorkItem; revenueOn: boolean; t: (s: string) => string }> = ({ api, item, revenueOn, t }) => {
  const load = useMemo(() => (revenueOn ? () => api.listPatientInvoices(item.patientId) : null), [api, item.patientId, revenueOn]);
  const poll = usePolling(load, { baseMs: 30_000 });
  if (!revenueOn) return <p className="text-xs text-slate-600">{t('The invoice view needs the revenue module to be enabled for this clinic.')}</p>;
  if (poll.error) return <p role="alert" className="text-xs text-red-800">{problemText(poll.error, t)}</p>;
  const open = (poll.data?.items ?? []).filter((i: Invoice) => i.status !== 'paid' && i.status !== 'void');
  if (!poll.data) return <p className="text-xs">{t('Loading…')}</p>;
  if (open.length === 0) return <p className="text-xs text-slate-600">{t('No open invoice for this patient.')}</p>;
  return (
    <div className="space-y-2" data-testid="cashier-invoice">
      {open.map((inv) => {
        const unpriced = inv.lines.filter((l) => l.unpriced);
        return (
          <div key={inv.id} className="text-xs">
            <p className="font-semibold">{inv.invoiceNumber} · {t(inv.status)} · {t('Balance due')}: {inv.balanceDue.toLocaleString()} XAF</p>
            {unpriced.length > 0 && (
              <p role="alert" className="p-2 my-1 rounded border border-amber-300 bg-amber-50 text-amber-900">
                {t('{n} line(s) are UNPRICED (shown at 0 XAF). The clinic must set their tariff in the Catalogue before the invoice is final.').replace('{n}', String(unpriced.length))}
              </p>
            )}
            <ul>
              {inv.lines.map((l, i) => (
                <li key={i} className={l.unpriced ? 'font-semibold text-amber-800' : ''}>
                  {l.description} × {l.quantity} = {l.total.toLocaleString()} XAF{l.unpriced ? ` — ${t('UNPRICED')}` : ''}
                  {l.unpriced && <LinePricer invoiceId={inv.id} position={i} t={t} onDone={poll.refresh} />}
                </li>
              ))}
            </ul>
          </div>
        );
      })}
    </div>
  );
};
