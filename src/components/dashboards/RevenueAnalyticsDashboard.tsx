/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Revenue analytics (tab `revenue-analytics`, the Analytics view of Revenue and billing, and a compact block on the admin and
 * accountant dashboards): billed vs collected, by service line and by payer, outstanding balances in ageing buckets and a daily trend.
 *
 * Data: the invoices and payments the billing screen uses (server first through the revenue-cycle client when api.revenue_cycle is ON, else the
 * offline engine; a host screen may pass its own lists). Amounts are the server's / ledger's whole XAF; this screen only adds them up.
 * Service-line collections are the invoice's payments shared pro rata over its lines (labelled as such).
 * Developed by Opes Health Systems
 */
import React, { useMemo, useState } from 'react';
import { ArrowUpRight, Banknote, CalendarClock, HandCoins, Layers, Receipt, TrendingUp, Wallet } from 'lucide-react';
import type { BillingInvoice, InvoiceLine, PatientInsurancePolicy, PaymentTransaction } from '../../types/index';
import { offlineDb } from '../../db/offlineSqlEngine';
import { toUiInvoice, toUiPayment } from '../../api/revenueDataSource';
import { collectAll } from '../../api/apiCommon';
import { createRevenueCycleApi } from '../../api/revenueCycleApi';
import { useApiLoad, useModuleApi } from '../../api/dataSourceCommon';
import { Badge, Button, EmptyState, PageHeader, Table } from '../ui/index';
import { Page, Panel, Segmented, StatGrid, StatTile } from '../ui/page';
import { DistributionBarCard, TrendChartCard, type GaugeTone, type TrendPoint } from './analytics';
import { useAuth } from '../../context/AuthContext';
import { canSeeTab } from '../../navigation/permissions';
import type { AppRole } from '../../types/index';

type Lang = 'en' | 'fr';
const tr = (l: Lang, en: string, fr: string) => (l === 'fr' ? fr : en);
export const xafFmt = (n: number) => Math.round(n).toLocaleString('en-US').replace(/,/g, ' ');

// ---------- computation ----------

export type ServiceLine = InvoiceLine['category'];
export const SERVICE_LINES: ServiceLine[] = ['consultation', 'lab', 'pharmacy', 'procedure', 'ward', 'bed'];
const SERVICE_LABEL: Record<ServiceLine, { en: string; fr: string }> = {
  consultation: { en: 'Consultations', fr: 'Consultations' },
  lab: { en: 'Laboratory', fr: 'Laboratoire' },
  pharmacy: { en: 'Pharmacy', fr: 'Pharmacie' },
  procedure: { en: 'Procedures', fr: 'Actes' },
  ward: { en: 'Ward care', fr: 'Soins en service' },
  bed: { en: 'Bed days', fr: 'Journées d’hospitalisation' },
};

export type AgingKey = 'current' | 'd1_30' | 'd31_60' | 'd61_90' | 'd90_plus';
export const AGING_KEYS: AgingKey[] = ['current', 'd1_30', 'd31_60', 'd61_90', 'd90_plus'];
const AGING_LABEL: Record<AgingKey, { en: string; fr: string; tone: GaugeTone }> = {
  current: { en: 'Not yet due', fr: 'Non échu', tone: 'blue' },
  d1_30: { en: '1–30 days overdue', fr: '1 à 30 jours de retard', tone: 'ok' },
  d31_60: { en: '31–60 days overdue', fr: '31 à 60 jours de retard', tone: 'warn' },
  d61_90: { en: '61–90 days overdue', fr: '61 à 90 jours de retard', tone: 'warn' },
  d90_plus: { en: 'Over 90 days overdue', fr: 'Plus de 90 jours de retard', tone: 'danger' },
};

export interface Row { key: string; label: string; billed: number; collected: number; outstanding: number; invoices: number }
export interface RevenueAnalytics {
  billed: number;
  collected: number;
  outstanding: number;
  collectionRate: number | null;
  invoiceCount: number;
  openCount: number;
  byService: Row[];
  byPayer: Row[];
  aging: Array<{ key: AgingKey; amount: number; invoices: number }>;
  trend: Array<{ day: string; billed: number; collected: number }>;
}

const DAY = 86_400_000;
const dayKey = (iso: string) => (iso || '').slice(0, 10);
const counted = (i: BillingInvoice) => i.status !== 'void' && i.status !== 'draft';

/** Payer of an invoice: the insurer of its policy, else the insurer named on an insurance payment, else self-pay. */
export function payerOf(inv: BillingInvoice, policies: Map<string, PatientInsurancePolicy>, pays: PaymentTransaction[], l: Lang): string {
  if (inv.insurancePolicyId) {
    const p = policies.get(inv.insurancePolicyId);
    if (p?.provider) return p.provider;
  }
  const ins = pays.find((p) => p.method === 'insurance' && p.provider);
  if (ins?.provider) return ins.provider;
  return inv.insurancePolicyId ? tr(l, 'Insurance (insurer not recorded)', 'Assurance (assureur non renseigné)') : tr(l, 'Self-pay', 'Paiement direct');
}

export function agingBucket(inv: BillingInvoice, now: number): AgingKey {
  const ref = Date.parse(inv.dueDate || inv.issuedAt);
  if (!Number.isFinite(ref)) return 'current';
  const days = Math.floor((now - ref) / DAY);
  if (days <= 0) return 'current';
  if (days <= 30) return 'd1_30';
  if (days <= 60) return 'd31_60';
  if (days <= 90) return 'd61_90';
  return 'd90_plus';
}

/**
 * Adds up invoices and payments. `periodDays` limits billed/collected/breakdowns to invoices issued in the last N days (null = all);
 * the ageing always covers every open invoice; the trend covers the last `trendDays` days (billed by issue date, collected by payment date).
 */
export function computeRevenueAnalytics(input: {
  invoices: BillingInvoice[]; payments: PaymentTransaction[]; policies?: PatientInsurancePolicy[]; now: number;
  periodDays: number | null; trendDays: number; language: Lang;
}): RevenueAnalytics {
  const { invoices, payments, now, periodDays, trendDays, language } = input;
  const policies = new Map((input.policies ?? []).map((p) => [p.id, p]));
  const paysByInv = new Map<string, PaymentTransaction[]>();
  for (const p of payments) paysByInv.set(p.invoiceId, [...(paysByInv.get(p.invoiceId) ?? []), p]);
  const from = periodDays === null ? -Infinity : now - periodDays * DAY;
  const inPeriod = invoices.filter(counted).filter((i) => {
    const t = Date.parse(i.issuedAt);
    return periodDays === null || (Number.isFinite(t) && t >= from && t <= now + DAY);
  });

  const service = new Map<ServiceLine, Row>();
  const payer = new Map<string, Row>();
  let billed = 0; let collected = 0; let outstanding = 0; let openCount = 0;
  for (const inv of inPeriod) {
    const pays = paysByInv.get(inv.id) ?? [];
    const paid = pays.reduce((s, p) => s + p.amount, 0);
    const open = inv.status === 'unpaid' || inv.status === 'partial' ? Math.max(0, inv.balanceDue) : 0;
    billed += inv.totalAmount; collected += paid; outstanding += open; if (open > 0) openCount += 1;

    const pk = payerOf(inv, policies, pays, language);
    const pr = payer.get(pk) ?? { key: pk, label: pk, billed: 0, collected: 0, outstanding: 0, invoices: 0 };
    pr.billed += inv.totalAmount; pr.collected += paid; pr.outstanding += open; pr.invoices += 1;
    payer.set(pk, pr);

    const lineTotal = inv.lines.reduce((s, l) => s + l.total, 0);
    for (const line of inv.lines) {
      const share = lineTotal > 0 ? line.total / lineTotal : 0;
      const sr = service.get(line.category) ?? { key: line.category, label: tr(language, SERVICE_LABEL[line.category]?.en ?? line.category, SERVICE_LABEL[line.category]?.fr ?? line.category), billed: 0, collected: 0, outstanding: 0, invoices: 0 };
      sr.billed += line.total; sr.collected += paid * share; sr.outstanding += open * share; sr.invoices += 1;
      service.set(line.category, sr);
    }
  }

  const aging = AGING_KEYS.map((key) => ({ key, amount: 0, invoices: 0 }));
  for (const inv of invoices.filter(counted)) {
    if (!(inv.status === 'unpaid' || inv.status === 'partial') || inv.balanceDue <= 0) continue;
    const b = aging[AGING_KEYS.indexOf(agingBucket(inv, now))];
    b.amount += inv.balanceDue; b.invoices += 1;
  }

  const trend: RevenueAnalytics['trend'] = [];
  const idx = new Map<string, number>();
  for (let d = trendDays - 1; d >= 0; d -= 1) {
    const day = new Date(now - d * DAY).toISOString().slice(0, 10);
    idx.set(day, trend.length);
    trend.push({ day, billed: 0, collected: 0 });
  }
  for (const inv of invoices.filter(counted)) { const i = idx.get(dayKey(inv.issuedAt)); if (i !== undefined) trend[i].billed += inv.totalAmount; }
  const countedIds = new Set(invoices.filter(counted).map((i) => i.id));
  for (const p of payments) { const i = idx.get(dayKey(p.timestamp)); if (i !== undefined && countedIds.has(p.invoiceId)) trend[i].collected += p.amount; }

  const byBilled = (a: Row, b: Row) => b.billed - a.billed;
  return {
    billed, collected, outstanding, collectionRate: billed > 0 ? Math.round((collected / billed) * 100) : null,
    invoiceCount: inPeriod.length, openCount,
    byService: [...service.values()].sort(byBilled), byPayer: [...payer.values()].sort(byBilled), aging, trend,
  };
}

// ---------- screen ----------

/** Whether the signed-in account may open revenue analytics (admin, accountant). Fails closed outside an AuthProvider. */
export function useRevenueAnalyticsAllowed(): boolean {
  let roles: readonly AppRole[] | null = null;
  try {
    roles = useAuth().roles;
  } catch {
    roles = null;
  }
  return !!roles && canSeeTab(roles, 'revenue-analytics');
}

export interface RevenueAnalyticsDashboardProps {
  language?: Lang | string;
  /** Lists the host screen already loaded; when absent the component reads them itself (server first, then offline). */
  invoices?: BillingInvoice[];
  payments?: PaymentTransaction[];
  /** Short block for a dashboard (KPIs, trend, ageing, top payers). */
  compact?: boolean;
  /** Rendered inside another screen's page (no page wrapper, a section heading). */
  embedded?: boolean;
  onNavigate?: (tab: string) => void;
  /** Fixed clock for tests. */
  now?: number;
}

type Period = '30' | '90' | '365' | 'all';

/** Reads invoices/payments only when the host did not pass them. */
function useOwnRevenue(skip: boolean) {
  const api = useModuleApi('revenue_cycle', createRevenueCycleApi);
  const readApi = skip ? null : api;
  const { data, loadError } = useApiLoad<{ invoices: BillingInvoice[]; payments: PaymentTransaction[] }>(readApi, readApi ? async () => {
    const [i, p] = await Promise.all([
      collectAll((cursor) => readApi.listInvoices({ cursor, limit: 200 })),
      collectAll((cursor) => readApi.listPayments({ cursor, limit: 200 })),
    ]);
    return { invoices: i.map(toUiInvoice), payments: p.map(toUiPayment) };
  } : null, 0);
  return useMemo(() => {
    if (skip) return null;
    const server = !!api && !loadError;
    return {
      invoices: server ? (data?.invoices ?? []) : offlineDb.getInvoices(),
      payments: server ? (data?.payments ?? []) : offlineDb.getPayments(),
      loading: server && !data,
      loadError,
    };
  }, [skip, api, loadError, data]);
}

const RowsTable: React.FC<{ rows: Row[]; first: string; language: Lang; label: string; testId: string; proRata?: boolean }> = ({ rows, first, language, label, testId, proRata }) => {
  const L = (en: string, fr: string) => tr(language, en, fr);
  return (
    <Table label={label} data-testid={testId}>
      <thead>
        <tr>
          <th scope="col">{first}</th>
          <th scope="col" className="text-right">{L('Billed (XAF)', 'Facturé (XAF)')}</th>
          <th scope="col" className="text-right">{proRata ? L('Collected, pro rata (XAF)', 'Encaissé, au prorata (XAF)') : L('Collected (XAF)', 'Encaissé (XAF)')}</th>
          <th scope="col" className="text-right">{L('Outstanding (XAF)', 'Reste dû (XAF)')}</th>
          <th scope="col" className="text-right">{L('Collected', 'Recouvré')}</th>
        </tr>
      </thead>
      <tbody>
        {rows.map((r) => {
          const pct = r.billed > 0 ? Math.round((r.collected / r.billed) * 100) : null;
          return (
            <tr key={r.key}>
              <td className="font-medium text-slate-900">{r.label}</td>
              <td className="text-right tabular-nums">{xafFmt(r.billed)}</td>
              <td className="text-right tabular-nums">{xafFmt(r.collected)}</td>
              <td className="text-right tabular-nums">{xafFmt(r.outstanding)}</td>
              <td className="text-right">{pct === null ? '—' : <Badge tone={pct >= 80 ? 'ok' : pct >= 50 ? 'warn' : 'danger'}>{pct}%</Badge>}</td>
            </tr>
          );
        })}
      </tbody>
    </Table>
  );
};

export const RevenueAnalyticsDashboard: React.FC<RevenueAnalyticsDashboardProps> = ({ language: lang, invoices, payments, compact, embedded, onNavigate, now: fixedNow }) => {
  const language: Lang = lang === 'fr' ? 'fr' : 'en';
  const L = (en: string, fr: string) => tr(language, en, fr);
  const provided = !!invoices && !!payments;
  const own = useOwnRevenue(provided);
  const inv = invoices ?? own?.invoices ?? [];
  const pay = payments ?? own?.payments ?? [];
  const [period, setPeriod] = useState<Period>(compact ? 'all' : '90');
  const [now] = useState(() => fixedNow ?? Date.now());
  const policies = useMemo(() => offlineDb.getInsurancePolicies(), []);

  const a = useMemo(() => computeRevenueAnalytics({
    invoices: inv, payments: pay, policies, now, periodDays: period === 'all' ? null : Number(period), trendDays: compact ? 14 : 30, language,
  }), [inv, pay, policies, now, period, compact, language]);

  const trendData: TrendPoint[] = a.trend.map((t) => ({
    label: new Date(`${t.day}T12:00:00Z`).toLocaleDateString(language === 'fr' ? 'fr-FR' : 'en-GB', { day: '2-digit', month: 'short' }),
    primary: Math.round(t.billed / 1000),
    secondary: Math.round(t.collected / 1000),
  }));
  const agingSegments = a.aging.map((b) => ({ label: `${L(AGING_LABEL[b.key].en, AGING_LABEL[b.key].fr)} · ${xafFmt(b.amount)} XAF`, count: b.invoices, tone: AGING_LABEL[b.key].tone }));
  const overdue90 = a.aging.find((b) => b.key === 'd90_plus')!;

  const title = L('Revenue analytics', 'Analyse des recettes');
  const subtitle = L('Billed vs collected, by service line and payer, outstanding balances by age.', 'Facturé et encaissé, par service et par payeur, créances par ancienneté.');

  const kpis = (
    <StatGrid columns={4} ariaLabel={L('Revenue summary', 'Synthèse des recettes')} testId="revenue-analytics-kpis">
      <StatTile testId="ra-billed" label={L('Billed (XAF)', 'Facturé (XAF)')} value={xafFmt(a.billed)} icon={Receipt} hint={L(`${a.invoiceCount} invoices`, `${a.invoiceCount} factures`)} />
      <StatTile testId="ra-collected" label={L('Collected (XAF)', 'Encaissé (XAF)')} value={xafFmt(a.collected)} icon={Banknote} tone="ok"
        hint={a.collectionRate === null ? undefined : L(`${a.collectionRate}% of billed`, `${a.collectionRate} % du facturé`)} />
      <StatTile testId="ra-outstanding" label={L('Outstanding (XAF)', 'Reste dû (XAF)')} value={xafFmt(a.outstanding)} icon={Wallet} tone={a.outstanding > 0 ? 'warn' : 'neutral'}
        hint={L(`${a.openCount} open invoices`, `${a.openCount} factures ouvertes`)} />
      <StatTile testId="ra-overdue90" label={L('Over 90 days overdue (XAF)', 'Retard de plus de 90 jours (XAF)')} value={xafFmt(overdue90.amount)} icon={CalendarClock}
        tone={overdue90.amount > 0 ? 'danger' : 'ok'} hint={L(`${overdue90.invoices} invoices`, `${overdue90.invoices} factures`)} />
    </StatGrid>
  );

  const charts = (
    <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
      <div className="lg:col-span-8 min-w-0">
        <TrendChartCard
          title={L(`Daily billed vs collected, last ${a.trend.length} days (k XAF)`, `Facturé et encaissé par jour, ${a.trend.length} derniers jours (k XAF)`)}
          subtitle={L('Billed by invoice date, collected by payment date', 'Facturé à la date de facture, encaissé à la date de paiement')}
          data={trendData}
          variant="bar"
          primaryName={L('Billed', 'Facturé')}
          secondaryName={L('Collected', 'Encaissé')}
          icon={TrendingUp}
        />
      </div>
      <div className="lg:col-span-4 min-w-0">
        <DistributionBarCard
          title={L('Outstanding by age', 'Créances par ancienneté')}
          subtitle={L('Open invoices by days past due date', 'Factures ouvertes par jours après échéance')}
          segments={agingSegments}
          icon={CalendarClock}
        />
      </div>
    </div>
  );

  const loading = own?.loading;
  const banner = own?.loadError ? (
    <div role="alert" className="p-3 rounded-xl border text-sm bg-amber-50 border-amber-200 text-amber-900">
      {L('Could not load billing data from the server', 'Impossible de charger la facturation depuis le serveur')} ({own.loadError}). {L('Showing the saved copy, which may be out of date.', 'La copie enregistrée est affichée et peut ne pas être à jour.')}
    </div>
  ) : null;
  const empty = !loading && inv.filter(counted).length === 0;

  if (compact) {
    return (
      <section data-testid="revenue-analytics" className="space-y-4" aria-label={title}>
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 className="text-base font-semibold text-slate-900">{title}</h2>
          {onNavigate && (
            <Button tone="plain" size="sm" onClick={() => onNavigate('revenue-analytics')}>
              {L('Open revenue analytics', 'Ouvrir l’analyse des recettes')}<ArrowUpRight className="w-4 h-4" aria-hidden="true" />
            </Button>
          )}
        </div>
        {banner}
        {empty ? <EmptyState title={L('No invoice yet', 'Aucune facture pour l’instant')} /> : (
          <>
            {kpis}
            {charts}
          </>
        )}
      </section>
    );
  }

  const body = (
    <>
      {banner}
      <Segmented
        label={L('Period', 'Période')}
        value={period}
        onChange={setPeriod}
        options={[
          { value: '30', label: L('Last 30 days', '30 derniers jours') },
          { value: '90', label: L('Last 90 days', '90 derniers jours') },
          { value: '365', label: L('Last 12 months', '12 derniers mois') },
          { value: 'all', label: L('All time', 'Depuis le début') },
        ]}
      />
      {loading ? <p className="text-sm text-slate-600" aria-busy="true">{L('Loading billing data…', 'Chargement de la facturation…')}</p> : empty ? (
        <EmptyState icon={<Receipt className="w-6 h-6" />} title={L('No invoice yet', 'Aucune facture pour l’instant')}
          body={L('Figures appear here once invoices are issued.', 'Les chiffres apparaissent ici dès que des factures sont émises.')} />
      ) : (
        <>
          {kpis}
          {charts}
          <div className="grid grid-cols-1 xl:grid-cols-2 gap-4">
            <Panel title={L('By service line', 'Par service')} actions={<Layers className="w-4 h-4 text-[#1d4f91]" aria-hidden="true" />}>
              {a.byService.length ? <RowsTable rows={a.byService} first={L('Service line', 'Service')} language={language} label={L('Revenue by service line', 'Recettes par service')} testId="ra-by-service" proRata />
                : <EmptyState title={L('No invoice line in this period', 'Aucune ligne de facture sur la période')} />}
              <p className="mt-2 text-xs text-slate-500">{L('Payments are recorded per invoice; they are shared over its lines in proportion to each line’s amount.', 'Les paiements sont enregistrés par facture ; ils sont répartis sur ses lignes au prorata de leur montant.')}</p>
            </Panel>
            <Panel title={L('By payer', 'Par payeur')} actions={<HandCoins className="w-4 h-4 text-[#1d4f91]" aria-hidden="true" />}>
              {a.byPayer.length ? <RowsTable rows={a.byPayer} first={L('Payer', 'Payeur')} language={language} label={L('Revenue by payer', 'Recettes par payeur')} testId="ra-by-payer" />
                : <EmptyState title={L('No invoice in this period', 'Aucune facture sur la période')} />}
            </Panel>
          </div>
          <Panel title={L('Outstanding balances by age', 'Créances par ancienneté')}>
            <Table label={L('Outstanding balances by age', 'Créances par ancienneté')} data-testid="ra-aging">
              <thead>
                <tr>
                  <th scope="col">{L('Age', 'Ancienneté')}</th>
                  <th scope="col" className="text-right">{L('Invoices', 'Factures')}</th>
                  <th scope="col" className="text-right">{L('Outstanding (XAF)', 'Reste dû (XAF)')}</th>
                </tr>
              </thead>
              <tbody>
                {a.aging.map((b) => (
                  <tr key={b.key}>
                    <td>{L(AGING_LABEL[b.key].en, AGING_LABEL[b.key].fr)}</td>
                    <td className="text-right tabular-nums">{b.invoices}</td>
                    <td className="text-right tabular-nums">{xafFmt(b.amount)}</td>
                  </tr>
                ))}
              </tbody>
            </Table>
            <p className="mt-2 text-xs text-slate-500">{L('Every open invoice, whatever the period chosen above, by days past its due date.', 'Toutes les factures ouvertes, quelle que soit la période choisie, par jours après échéance.')}</p>
          </Panel>
        </>
      )}
    </>
  );

  if (embedded) {
    return (
      <section data-testid="revenue-analytics" className="space-y-6" aria-label={title}>
        <PageHeader level={2} title={title} subtitle={subtitle} />
        {body}
      </section>
    );
  }
  return (
    <Page data-testid="revenue-analytics">
      <PageHeader title={title} subtitle={subtitle}
        actions={onNavigate ? <Button tone="plain" onClick={() => onNavigate('billing')}><Receipt className="w-4 h-4" aria-hidden="true" />{L('Invoices and payments', 'Factures et paiements')}</Button> : undefined} />
      {body}
    </Page>
  );
};

export default RevenueAnalyticsDashboard;

/** The compact block for the admin and accountant dashboards, rendered only for a role that may open revenue analytics. */
export const RevenueAnalyticsDashboardBlock: React.FC<Omit<RevenueAnalyticsDashboardProps, 'compact' | 'embedded'>> = (p) =>
  useRevenueAnalyticsAllowed() ? <RevenueAnalyticsDashboard {...p} compact /> : null;
