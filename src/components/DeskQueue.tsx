/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Paperless clinic workflow (D730-D749): one queue screen per desk (triage, doctor, pharmacy, lab, imaging, admission, cashier).
 * Flag api.hospital_operations OFF: nothing is read or written here (the existing screens keep working on the offline engine).
 * Flag ON: the desk list is read from the server (facility scoped by the server), refreshed by polling with backoff (no websockets),
 * actions follow the server's per-desk role lists (hidden otherwise) and a 403 is shown as a readable message. Stock and prices are NEVER
 * computed here and success is never faked: a stock shortfall is shown as returned by the server.
 */
import React, { useCallback, useMemo, useState } from 'react';
import { RefreshCw, AlertTriangle, CheckCircle2, Users, Clock } from 'lucide-react';
import type { AppRole } from '../types/index.ts';
import { useModuleApi, useIdempotentWrite } from '../api/moduleSource';
import { getApiRuntimeVersion } from '../api/apiRuntime';
import { useApiFlag } from '../api/apiFlags';
import { iterateItems, toProblemInfo, type ProblemInfo } from '../api/apiCommon';
import { PartialPollingError, usePolling } from '../api/usePolling';
import { createWorkflowApi, type Desk, type DispenseResult, type Invoice, type WorkItem, type WorkflowApi } from '../api/workflowApi';
import { createPricingMoneyApi } from '../api/pricingMoneyApi';
import { wfT, type WfLanguage } from '../i18n/workflowScreens';
import { PrescriptionOrdersPanel } from './PrescriptionOrdersPanel';
import { anyRole, effectiveRoles } from '../auth/effectiveRoles';
import { Pagination, SearchInput, useDebouncedValue, usePagination } from './ui/list';
import { Badge, Button, EmptyState, FormField, PageHeader, Table, controlCls, type BadgeTone } from './ui';
import { Page, Panel, StatGrid, StatTile, Toolbar } from './ui/page';
import { Dialog } from './ui/dialog';
import { localeFor } from '../hooks/formatters';

/**
 * Who may act (check in / mark done) on each desk. Mirrors the server WorkflowService: WORK_ROLES (admin, clinician) everywhere,
 * plus the nurse on the TRIAGE queue (CHECK_IN_ROLES and DESK_COMPLETE_ROLES with DESK_QUEUES triage_nurse = TRIAGE).
 * saas_admin can read only. Pharmacy dispensing is separate (canDispenseDesk).
 */
export const DESK_WORK_ROLES: Readonly<Record<Desk, ReadonlyArray<AppRole>>> = {
  triage: ['admin', 'clinician', 'triage_nurse'],
  doctor: ['admin', 'clinician'],
  pharmacy: ['admin', 'clinician'],
  lab: ['admin', 'clinician'],
  imaging: ['admin', 'clinician'],
  admission: ['admin', 'clinician'],
  cashier: ['admin', 'clinician'],
};
export const canWorkDesk = (role: AppRole, desk: Desk) => DESK_WORK_ROLES[desk].includes(role);
/** Mirrors the server (WorkflowService.DISPENSE_ROLES / RxService.PHARMACIST_ROLES): only a pharmacist dispenses. */
export const canDispenseDesk = (role: AppRole | string) => role === 'pharmacist';

type FormKind = 'checkin' | 'administration' | 'admission';
interface FormState { kind: FormKind; patientId: string; patientName?: string }
type Outcome = { tone: 'ok' | 'warn'; text: string } | null;

const ctl = `${controlCls} min-h-10`;
const NOTE = 'p-3 rounded-xl border text-sm flex gap-2';
const NOTE_TONE = {
  ok: 'border-emerald-200 bg-emerald-50 text-emerald-900',
  warn: 'border-amber-200 bg-amber-50 text-amber-900',
  danger: 'border-red-200 bg-red-50 text-red-900',
};
const PRIORITY_TONE: Record<string, BadgeTone> = { stat: 'danger', urgent: 'warn' };

/** Readable text for a failed call; a 403 never shows raw server text alone. */
export function problemText(p: ProblemInfo, t: (s: string) => string): string {
  if (p.kind === 'forbidden') return `${t('Access refused (403): your role is not allowed to do this. Nothing was changed.')} ${p.message}`.trim();
  if (p.kind === 'not_found') return `${t('Not available: the server does not know this item or the module is not enabled for your clinic.')} ${p.message}`.trim();
  if (p.kind === 'network') return t('The server cannot be reached. Nothing was saved. Pressing the button again is safe.');
  return p.message;
}

/** Read each cursor through the same authorized desk endpoint. Publish a complete census only after its last page. */
async function loadQueue(api: WorkflowApi, desk: Desk) {
  const items = new Map<string, WorkItem>();
  const cursors = new Set<string>();
  const runtime = getApiRuntimeVersion();
  try {
    for await (const item of iterateItems<WorkItem>(async (cursor) => {
      if (getApiRuntimeVersion() !== runtime) throw new Error('The active session changed.');
      if (cursor) {
        if (cursors.has(cursor)) throw new Error('Queue pagination did not advance.');
        cursors.add(cursor);
      }
      return api.listQueue(desk, { cursor, limit: 200 });
    })) {
      items.set(item.id, item);
    }
    return { items: [...items.values()], incomplete: false };
  } catch (error) {
    const { status } = toProblemInfo(error);
    if (!items.size || status === 401 || status === 403 || status === 404) throw error;
    // Keep rows already read on a recoverable continuation failure. Refresh restarts from the first cursor.
    throw new PartialPollingError({ items: [...items.values()], incomplete: true }, error);
  }
}

/** How long someone has waited, in the largest sensible unit ("25 min", "3 h 05", "4 d"). Display only. */
function waitText(iso: string | null | undefined, now: number, fr: boolean): string {
  if (!iso) return '';
  const ts = new Date(iso).getTime();
  if (Number.isNaN(ts)) return '';
  const m = Math.max(0, Math.floor((now - ts) / 60_000));
  if (m < 60) return `${m} min`;
  const h = Math.floor(m / 60);
  if (h < 48) return `${h} h ${String(m % 60).padStart(2, '0')}`;
  return `${Math.floor(h / 24)} ${fr ? 'j' : 'd'}`;
}

export interface DeskQueueProps {
  desk: Desk;
  role: AppRole;
  roles?: readonly AppRole[];
  language?: WfLanguage;
  baseMs?: number;
  /** Triage desk: opens the triage screen for the row's patient ("Start triage"). Not shown when absent. */
  onStartTriage?: (patientId: string) => void;
  /** Doctor desk: opens the consultation for the row's patient ("Open consultation"). Not shown when absent. */
  onOpenConsult?: (patientId: string) => void;
}

export const DeskQueue: React.FC<DeskQueueProps> = (props) => {
  const api = useModuleApi('hospital_operations', createWorkflowApi);
  // An earlier reader's pages, actions and in-flight refresh belong to that session only.
  return <DeskQueueContent key={`${getApiRuntimeVersion()}|${props.desk}`} {...props} api={api} />;
};

const DeskQueueContent: React.FC<DeskQueueProps & { api: WorkflowApi | null }> = ({
  desk, role, roles, language = 'en', baseMs, onStartTriage, onOpenConsult, api,
}) => {
  const rs = effectiveRoles(role, roles);
  const t = wfT(language);
  const fr = language === 'fr';
  const L = (en: string, frText: string) => (fr ? frText : en);
  const revenueOn = useApiFlag('revenue_cycle');
  const flagOn = api !== null;
  const mayDispense = anyRole(rs, canDispenseDesk);
  const mayWork = anyRole(rs, (r) => canWorkDesk(r, desk)) || (desk === 'pharmacy' && mayDispense);
  const showStartTriage = desk === 'triage' && !!onStartTriage;
  const showOpenConsult = desk === 'doctor' && !!onOpenConsult && mayWork;
  const showActions = mayWork || showStartTriage;
  const locale = localeFor(language);

  const load = useMemo(() => (api ? () => loadQueue(api, desk) : null), [api, desk]);
  const poll = usePolling(load, { baseMs });
  const accessLost = poll.error != null && [401, 403, 404].includes(poll.error.status);
  const items: WorkItem[] = accessLost ? [] : (poll.data?.items ?? []);
  const censusComplete = poll.data != null && !poll.data.incomplete && !poll.error;

  // Search as you type + pagination. The server order (oldest arrival, then item ID) is kept: filtering and paging never reorder.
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
  const [moreRowId, setMoreRowId] = useState<string | null>(null);
  /** Doctor desk: "Mark done" closes the item WITHOUT an encounter, so it is confirmed first. */
  const [confirmDone, setConfirmDone] = useState<WorkItem | null>(null);

  const fail = useCallback((e: unknown) => { setOutcome(null); setActionError(problemText(toProblemInfo(e), t)); }, [t]);
  const run = async (id: string | null, fn: () => Promise<void>) => {
    setBusyId(id); setActionError(null); setOutcome(null);
    try { await fn(); poll.refresh(); } catch (e) { fail(e); } finally { setBusyId(null); }
  };

  const askComplete = (it: WorkItem) => (desk === 'doctor' ? setConfirmDone(it) : complete(it));
  const complete = (it: WorkItem) => run(it.id, async () => { await api!.completeItem(it.id); setOutcome({ tone: 'ok', text: t('Marked as done.') }); });
  const dispense = (it: WorkItem) => run(it.id, async () => {
    const r = await api!.dispense(it.id);
    setDispensed((d) => ({ ...d, [it.id]: r }));
    setOutcome(dispenseOutcome(r, t));
  });

  const title = t(DESK_TITLES[desk]);
  const now = Date.now();
  // Queue figures come from the whole queue, never from the current page or the search.
  const positions = new Map(items.map((it, i) => [it.id, i + 1] as const));
  const statCount = items.filter((it) => it.priority === 'stat').length;
  const urgentCount = items.filter((it) => it.priority === 'urgent').length;
  const oldest = items.reduce<string | null>((min, it) => (it.createdAt && (!min || it.createdAt < min) ? it.createdAt : min), null);
  const cols = showActions ? 6 : 5;
  const recordsService = desk === 'doctor' || desk === 'admission' || desk === 'lab' || desk === 'imaging';

  return (
    <Page lang={language} data-testid={`desk-${desk}`}>
      <PageHeader
        title={title}
        actions={flagOn ? (
          <>
            <Button tone="plain" onClick={poll.refresh}><RefreshCw className="w-4 h-4" aria-hidden="true" />{t('Refresh')}</Button>
            {mayWork && desk === 'triage' && !form && (
              <Button onClick={() => setForm({ kind: 'checkin', patientId: '' })}>{t('Check in a returning patient')}</Button>
            )}
          </>
        ) : undefined}
      />

      {!flagOn && (
        <Panel role="status">
          <p className="text-sm text-slate-600">{L('Desk queues are not enabled for this clinic.', 'Les files d’attente des postes ne sont pas activées pour cet établissement.')}</p>
        </Panel>
      )}

      {flagOn && (
        <>
          <StatGrid className="xl:grid-cols-4!">
            <StatTile label={L('Waiting', 'En attente')} value={censusComplete ? items.length : '–'} icon={Users} />
            <StatTile label={L('Immediate', 'Immédiat')} value={censusComplete ? statCount : '–'} tone={statCount > 0 ? 'danger' : 'neutral'} />
            <StatTile label={L('Urgent', 'Urgent')} value={censusComplete ? urgentCount : '–'} tone={urgentCount > 0 ? 'warn' : 'neutral'} />
            <StatTile label={L('Longest wait', 'Attente la plus longue')} value={censusComplete ? (waitText(oldest, now, fr) || '–') : '–'} icon={Clock} />
          </StatGrid>

          {poll.data?.incomplete && !accessLost && (
            <div role="alert" className={`${NOTE} ${NOTE_TONE.warn}`}>
              <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
              <span>{L('Part of the queue could not be loaded. The totals are unavailable and the list and search are incomplete.',
                'Une partie de la file n’a pas pu être chargée. Les totaux sont indisponibles et la liste et la recherche sont incomplètes.')}</span>
            </div>
          )}
          {!mayWork && <p role="note" className={`${NOTE} border-slate-200 bg-white/70 text-slate-700`}>{t('Read-only: your role can view this desk but cannot act on it.')}</p>}
          {poll.error && (!poll.data?.incomplete || accessLost) && (
            <div role="alert" className={`${NOTE} ${NOTE_TONE.warn}`}>
              <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
              <span>{problemText(poll.error, t)}{items.length ? ` ${t('The list below may be out of date.')}` : ''}</span>
            </div>
          )}
          {actionError && <div role="alert" className={`${NOTE} ${NOTE_TONE.danger}`}>{actionError}</div>}
          {outcome && (
            <div role="status" className={`${NOTE} ${NOTE_TONE[outcome.tone]}`}>
              {outcome.tone === 'ok' ? <CheckCircle2 className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" /> : <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />}
              <span>{outcome.text}</span>
            </div>
          )}

          {mayWork && form && api && (
            <ActionForm key={`${form.kind}-${form.patientId}`} api={api} form={form} t={t}
              onCancel={() => setForm(null)}
              onDone={(msg) => { setForm(null); setOutcome(msg); setActionError(null); poll.refresh(); }} />
          )}

          <Panel>
            <Toolbar>
              <SearchInput value={searchQuery} onChange={setSearchQuery}
                label={L('Search this queue (patient, item, priority)', 'Rechercher dans la file (patient, élément, priorité)')}
                placeholder={L('Search patient, item or priority', 'Rechercher un patient, un élément ou une priorité')} />
            </Toolbar>

            {items.length === 0 && !poll.loading && !poll.error && (
              <EmptyState title={t('Nobody is waiting at this desk.')} action={<Button tone="plain" size="sm" onClick={poll.refresh}>{t('Refresh')}</Button>} />
            )}
            {items.length > 0 && visibleItems.length === 0 && (
              <EmptyState title={poll.data?.incomplete ? L('No matches in the loaded entries.', 'Aucun résultat dans les entrées chargées.') : L('No results for this search.', 'Aucun résultat pour cette recherche.')}
                action={<Button tone="plain" size="sm" onClick={() => setSearchQuery('')}>{L('Clear search', 'Effacer la recherche')}</Button>} />
            )}
            {visibleItems.length > 0 && (
              <Table label={title}>
                <caption className="sr-only">{title}</caption>
                <thead><tr>
                  <th scope="col" className="w-12">{L('No.', 'N°')}</th>
                  <th scope="col">{t('Patient')}</th>
                  <th scope="col">{t('Item')}</th>
                  <th scope="col">{t('Priority')}</th>
                  <th scope="col">{L('Waiting', 'Attente')}</th>
                  {showActions && <th scope="col" className="text-right">{t('Actions')}</th>}
                </tr></thead>
                <tbody>
                  {pg.pageItems.map((it) => {
                    const who = it.patientName || it.patientId;
                    const extras: Array<{ label: string; open: () => void }> = [];
                    if (recordsService) extras.push({ label: t('Record treatment / service'), open: () => setForm({ kind: 'administration', patientId: it.patientId, patientName: it.patientName }) });
                    if (desk === 'doctor') extras.push({ label: t('Request admission'), open: () => setForm({ kind: 'admission', patientId: it.patientId, patientName: it.patientName }) });
                    const moreOpen = moreRowId === it.id;
                    return (
                      <React.Fragment key={it.id}>
                        <tr className="align-middle h-12" data-testid="desk-row">
                          <td className="tabular-nums text-slate-500">{positions.get(it.id)}</td>
                          <td className="font-medium text-slate-900">{who}</td>
                          <td className="text-slate-700">{it.title}{it.quantity != null ? ` × ${it.quantity}` : ''}</td>
                          <td><Badge tone={PRIORITY_TONE[it.priority] ?? 'neutral'}>{t(it.priority)}</Badge></td>
                          <td className="whitespace-nowrap tabular-nums">
                            <div className="text-slate-900">{waitText(it.createdAt, now, fr)}</div>
                            {it.createdAt && <div className="text-xs text-slate-500">{new Date(it.createdAt).toLocaleString(locale)}</div>}
                          </td>
                          {showActions && (
                            <td className="text-right whitespace-nowrap">
                              <div className="inline-flex items-center justify-end gap-2">
                                {showOpenConsult && (
                                  <Button size="sm" onClick={() => onOpenConsult!(it.patientId)} aria-label={`${L('Open consultation', 'Ouvrir la consultation')} ${who}`}>
                                    {L('Open consultation', 'Ouvrir la consultation')}
                                  </Button>
                                )}
                                {showStartTriage && (
                                  <Button size="sm" onClick={() => onStartTriage!(it.patientId)} aria-label={`${L('Start triage', 'Commencer le triage')} ${who}`}>
                                    {L('Start triage', 'Commencer le triage')}
                                  </Button>
                                )}
                                {!mayWork ? null : desk === 'pharmacy' ? (mayDispense ? (
                                  <Button size="sm" disabled={busyId === it.id} onClick={() => dispense(it)} aria-label={`${t('Dispense')} ${who}`}>{busyId === it.id ? t('Working…') : t('Dispense')}</Button>
                                ) : <span className="text-xs text-slate-600">{t('Only a pharmacist dispenses.')}</span>) : (
                                  <Button size="sm" tone={showStartTriage || showOpenConsult ? 'plain' : undefined} disabled={busyId === it.id} onClick={() => askComplete(it)} aria-label={`${desk === 'admission' ? t('Mark admitted') : t('Mark done')} ${who}`}>{desk === 'admission' ? t('Mark admitted') : t('Mark done')}</Button>
                                )}
                                {mayWork && extras.length === 1 && <Button size="sm" tone="plain" onClick={extras[0].open}>{extras[0].label}</Button>}
                                {mayWork && extras.length > 1 && (
                                  <Button size="sm" tone="plain" aria-expanded={moreOpen} aria-label={`${L('More actions', 'Autres actions')} ${who}`}
                                    onClick={() => setMoreRowId(moreOpen ? null : it.id)}>{L('More', 'Plus')}</Button>
                                )}
                              </div>
                            </td>
                          )}
                        </tr>
                        {mayWork && moreOpen && extras.length > 1 && (
                          <tr><td colSpan={cols} className="bg-slate-50/60">
                            <div className="flex flex-wrap items-center justify-end gap-2">
                              {extras.map((x) => <Button key={x.label} size="sm" tone="plain" onClick={x.open}>{x.label}</Button>)}
                            </div>
                          </td></tr>
                        )}
                        {dispensed[it.id] && (
                          <tr><td colSpan={cols} className="bg-slate-50/60 text-sm text-slate-700" data-testid="dispense-result">{dispenseOutcome(dispensed[it.id], t).text}</td></tr>
                        )}
                        {desk === 'cashier' && <tr><td colSpan={cols} className="bg-slate-50/60"><CashierInvoice api={api!} item={it} revenueOn={revenueOn} t={t} fr={fr} /></td></tr>}
                      </React.Fragment>
                    );
                  })}
                </tbody>
              </Table>
            )}
            <Pagination {...pg.bar} language={language} />
            <p className="text-xs text-slate-500 pt-3" aria-live="polite" data-testid="desk-live">
              {poll.lastUpdated ? `${t('Updated')} ${new Date(poll.lastUpdated).toLocaleTimeString(locale)}` : t('Loading…')}
              {poll.nextDelayMs !== null ? ` · ${t('refreshes about every {n} s').replace('{n}', String(Math.round(poll.nextDelayMs / 1000)))}` : ` · ${t('automatic refresh stopped')}`}
            </p>
          </Panel>
        </>
      )}
      {confirmDone && (
        <Dialog
          role="alertdialog"
          title={L('Close without a consultation?', 'Clôturer sans consultation ?')}
          closeLabel={L('Close', 'Fermer')}
          onClose={() => setConfirmDone(null)}
          size="max-w-md"
          testId="desk-confirm-done"
          footer={(
            <>
              <Button tone="plain" onClick={() => setConfirmDone(null)}>{L('Cancel', 'Annuler')}</Button>
              {onOpenConsult && (
                <Button tone="plain" onClick={() => { const pid = confirmDone.patientId; setConfirmDone(null); onOpenConsult(pid); }}>
                  {L('Open consultation', 'Ouvrir la consultation')}
                </Button>
              )}
              <Button tone="danger" onClick={() => { const it = confirmDone; setConfirmDone(null); void complete(it); }}>
                {L('Mark done without a consultation', 'Clôturer sans consultation')}
              </Button>
            </>
          )}
        >
          <p className="text-sm text-slate-700">
            {L(
              `${confirmDone.patientName || confirmDone.patientId} leaves the doctor queue and no consultation is recorded. To see the patient, open the consultation instead.`,
              `${confirmDone.patientName || confirmDone.patientId} quitte la file du médecin et aucune consultation n’est enregistrée. Pour voir le patient, ouvrez plutôt la consultation.`,
            )}
          </p>
        </Dialog>
      )}
      {desk === 'pharmacy' && <PrescriptionOrdersPanel language={language} />}
    </Page>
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
  return (
    <Panel title={`${heading}${form.patientName ? ` — ${form.patientName}` : ''}`} className="bg-white!">
      <form onSubmit={submit} className="space-y-4" aria-label={heading}>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <FormField label={t('Patient ID')}>{(p) => <input {...p} className={ctl} value={patientId} onChange={(e) => setPatientId(e.target.value)} readOnly={!!form.patientId} />}</FormField>
          {form.kind === 'admission' && (<>
            <FormField label={t('Provisional diagnosis')}>{(p) => <input {...p} className={ctl} value={diagnosis} onChange={(e) => setDiagnosis(e.target.value)} />}</FormField>
            <FormField label={t('Ward category (optional)')}>{(p) => <input {...p} className={ctl} value={ward} onChange={(e) => setWard(e.target.value)} />}</FormField>
          </>)}
          {form.kind === 'administration' && (<>
            <FormField label={t('Kind')}>{(p) => (
              <select {...p} className={ctl} value={kind} onChange={(e) => setKind(e.target.value as typeof kind)}>
                {(['treatment', 'procedure', 'service', 'medication'] as const).map((k) => <option key={k} value={k}>{t(k)}</option>)}
              </select>
            )}</FormField>
            <FormField label={t('Catalogue code or name')}>{(p) => <input {...p} className={ctl} value={itemRef} onChange={(e) => setItemRef(e.target.value)} />}</FormField>
            <FormField label={t('Description (optional)')}>{(p) => <input {...p} className={ctl} value={description} onChange={(e) => setDescription(e.target.value)} />}</FormField>
            <FormField label={t('Quantity')}>{(p) => <input {...p} className={ctl} inputMode="numeric" value={quantity} onChange={(e) => setQuantity(e.target.value)} />}</FormField>
          </>)}
        </div>
        {error && <div role="alert" className={`${NOTE} ${NOTE_TONE.danger}`}>{error}</div>}
        <div className="flex justify-end gap-2">
          <Button tone="plain" onClick={onCancel}>{t('Cancel')}</Button>
          <Button type="submit" disabled={busy}>{t('Save')}</Button>
        </div>
      </form>
    </Panel>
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
    <form onSubmit={submit} className="flex flex-wrap gap-2 items-center mt-2" aria-label={`${t('Price line')} ${position + 1}`}>
      <input aria-label={`${t('Unit price (XAF)')} ${position + 1}`} placeholder={t('Unit price (XAF)')} className={`${ctl} w-36! text-right tabular-nums`} inputMode="numeric" value={v} onChange={(e) => setV(e.target.value)} />
      <Button type="submit" tone="plain">{t('Set price')}</Button>
      {msg && <span role="alert" className="text-xs text-red-700">{msg}</span>}
    </form>
  );
};

/** Cashier: the patient's open invoice as the server holds it. Unpriced lines are flagged for the clinic to price (never priced here). */
const CashierInvoice: React.FC<{ api: WorkflowApi; item: WorkItem; revenueOn: boolean; t: (s: string) => string; fr: boolean }> = ({ api, item, revenueOn, t, fr }) => {
  const load = useMemo(() => (revenueOn ? () => api.listPatientInvoices(item.patientId) : null), [api, item.patientId, revenueOn]);
  const poll = usePolling(load, { baseMs: 30_000 });
  if (!revenueOn) return <p className="text-xs text-slate-600">{fr ? 'La facturation n’est pas activée pour cet établissement.' : 'Billing is not enabled for this clinic.'}</p>;
  if (poll.error) return <p role="alert" className="text-xs text-red-700">{problemText(poll.error, t)}</p>;
  const open = (poll.data?.items ?? []).filter((i: Invoice) => i.status !== 'paid' && i.status !== 'void');
  if (!poll.data) return <p className="text-xs text-slate-600">{t('Loading…')}</p>;
  if (open.length === 0) return <p className="text-xs text-slate-600">{t('No open invoice for this patient.')}</p>;
  return (
    <div className="space-y-4" data-testid="cashier-invoice">
      {open.map((inv) => {
        const unpriced = inv.lines.filter((l) => l.unpriced);
        return (
          <div key={inv.id} className="text-sm">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="flex flex-wrap items-center gap-2 font-medium text-slate-900">
                {inv.invoiceNumber}
                <Badge tone={inv.status === 'partial' ? 'warn' : 'neutral'}>{t(inv.status)}</Badge>
              </span>
              <span className="text-slate-700">{t('Balance due')}: <span className="font-semibold text-slate-900 tabular-nums">{inv.balanceDue.toLocaleString()} XAF</span></span>
            </div>
            {unpriced.length > 0 && (
              <p role="alert" className={`${NOTE} ${NOTE_TONE.warn} my-2`}>
                {t('{n} line(s) are UNPRICED (shown at 0 XAF). The clinic must set their tariff in the Catalogue before the invoice is final.').replace('{n}', String(unpriced.length))}
              </p>
            )}
            <ul className="mt-1 divide-y divide-slate-200/70">
              {inv.lines.map((l, i) => (
                <li key={i} className="py-2">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="flex flex-wrap items-center gap-2 text-slate-700">
                      {l.description} × {l.quantity}
                      {l.unpriced && <Badge tone="warn">{t('UNPRICED')}</Badge>}
                    </span>
                    <span className="tabular-nums text-slate-900">{l.total.toLocaleString()} XAF</span>
                  </div>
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
