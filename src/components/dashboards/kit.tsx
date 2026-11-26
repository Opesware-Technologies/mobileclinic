/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Shared pieces of the role landing dashboards. A widget reads from the typed client when its api.<module> flag is ON (and the runtime
 * is configured), otherwise from the offline engine. A widget with no source in the current mode says "Not available yet": numbers are
 * never invented. Clinical-blue frosted-glass surfaces; colour reserved for semantic status.
 */
import React, { useCallback, useEffect, useId, useRef, useState } from 'react';
import type { LucideIcon } from 'lucide-react';
import { ArrowRight, ChevronRight } from 'lucide-react';
import type { ApiModule } from '../../api/opesClient';
import type { Client } from '../../api/apiCommon';
import { toProblemInfo } from '../../api/apiCommon';
import { useModuleApi } from '../../api/moduleSource';
import { dt } from '../../i18n/dashboards';
import { useAuth } from '../../context/AuthContext';
import { canSeeTab, isKnownTab } from '../../navigation/permissions';
import type { AppRole } from '../../types/index';
import type { QuickViewKind, QuickViewPayload } from '../ui/QuickViewDrawer';
import { BRAND_EMBLEM_WHITE } from '../../brand';

export interface DashboardProps {
  language?: string;
  onNavigate?: (tab: string) => void;
  onQuickView?: (item: QuickViewPayload) => void;
}
export interface WidgetItem {
  id: string;
  label?: string | null;
  detail?: string;
  tone?: Tone;
  quickViewKind?: QuickViewKind;
}
export type Tone = 'normal' | 'warn' | 'critical';
export interface WidgetValue {
  count: number | null;
  more?: boolean;
  display?: string;
  sub?: string;
  items?: WidgetItem[];
  tone?: Tone;
}
export interface WidgetSpec {
  /** Module whose flag selects server vs offline; omit for offline-only data. */
  module?: ApiModule;
  server?: (c: Client) => Promise<WidgetValue>;
  offline?: () => WidgetValue;
}
export type WidgetState =
  | { kind: 'loading' }
  | { kind: 'unavailable' }
  | { kind: 'error'; message: string }
  | { kind: 'ready'; value: WidgetValue; source: 'server' | 'offline' };

const identity = (c: Client) => c;

export function useWidget(spec: WidgetSpec): { state: WidgetState; reload: () => void } {
  const client = useModuleApi(spec.module ?? 'platform_admin', identity);
  const live = spec.module ? client : null;
  const specRef = useRef(spec);
  specRef.current = spec;
  const [tick, setTick] = useState(0);
  const [state, setState] = useState<WidgetState>({ kind: 'loading' });
  useEffect(() => {
    const s = specRef.current;
    if (live) {
      if (!s.server) {
        setState({ kind: 'unavailable' });
        return;
      }
      let on = true;
      setState({ kind: 'loading' });
      s.server(live).then(
        (value) => {
          if (on) setState({ kind: 'ready', value, source: 'server' });
        },
        (e) => {
          if (on) setState({ kind: 'error', message: toProblemInfo(e).message });
        },
      );
      return () => {
        on = false;
      };
    }
    if (!s.offline) {
      setState({ kind: 'unavailable' });
      return;
    }
    try {
      setState({ kind: 'ready', value: s.offline(), source: 'offline' });
    } catch (e) {
      setState({ kind: 'error', message: e instanceof Error ? e.message : String(e) });
    }
  }, [live, tick]);
  return { state, reload: useCallback(() => setTick((n) => n + 1), []) };
}

const TONE: Record<Tone, string> = {
  normal: 'text-slate-900',
  warn: 'text-amber-700',
  critical: 'text-red-700',
};
const ICON_TONE: Record<Tone, string> = {
  normal: 'bg-[#1d4f91]/8 text-[#1d4f91]',
  warn: 'bg-amber-50 text-amber-700',
  critical: 'bg-red-50 text-red-700',
};

/**
 * One dashboard card: clean frosted glass, domain medical icon, hero tabular metric,
 * interactive quick-view rows, and one crisp navigation action.
 */
export const Widget: React.FC<{
  title: string;
  spec: WidgetSpec;
  tab?: string;
  icon?: LucideIcon;
  quickViewKind?: QuickViewKind;
  language?: string;
  onNavigate?: (tab: string) => void;
  onQuickView?: (item: QuickViewPayload) => void;
  testId: string;
  className?: string;
}> = ({ title, spec, tab, icon: Icon, quickViewKind = 'generic', language, onNavigate, onQuickView, testId, className }) => {
  const id = useId();
  const { state, reload } = useWidget(spec);
  const t = (s: string, n?: number | string) => dt(language, s, n);
  const tone: Tone = state.kind === 'ready' ? state.value.tone ?? 'normal' : 'normal';
  const quiet = state.kind === 'unavailable';
  let roles: readonly AppRole[] | null = null;
  try {
    roles = useAuth().roles;
  } catch {
    roles = null;
  }
  const canOpen = !!tab && isKnownTab(tab) && (!roles || canSeeTab(roles, tab));

  return (
    <section
      aria-labelledby={id}
      data-testid={testId}
      data-widget-state={state.kind}
      className={`min-w-0 rounded-2xl p-5 flex flex-col gap-3 text-sm text-slate-700 transition-colors ${
        quiet ? 'order-last border border-dashed border-slate-300 bg-white/40' : 'glass hover:border-[#1d4f91]/35'
      } ${className ?? ''}`}
    >
      <div className="flex items-start justify-between gap-3">
        <div className="flex items-start gap-2.5 min-w-0">
          {Icon && !quiet && (
            <span
              aria-hidden="true"
              className={`w-8 h-8 rounded-lg inline-flex items-center justify-center shrink-0 ${ICON_TONE[tone]}`}
            >
              <Icon className="w-4 h-4" strokeWidth={1.75} />
            </span>
          )}
          <div className="min-w-0">
            <h3 id={id} className={`text-sm font-semibold leading-snug ${quiet ? 'text-slate-500' : 'text-slate-800'}`}>
              {title}
            </h3>
            {state.kind === 'ready' && (
              <span className="block text-xs text-slate-400 mt-0.5">
                {t(state.source === 'server' ? 'Server data' : 'Offline data')}
              </span>
            )}
          </div>
        </div>
      </div>

      {state.kind === 'loading' && (
        <p role="status" className="text-slate-500">
          {t('Loading…')}
        </p>
      )}
      {state.kind === 'unavailable' && (
        <p className="text-slate-500" data-state="unavailable">
          {t('Not available yet')}
        </p>
      )}
      {state.kind === 'error' && (
        <div role="alert" className="text-red-700">
          <p>
            {t('Could not load this item.')} {state.message}
          </p>
          <button type="button" onClick={reload} className="mt-1 underline font-medium cursor-pointer">
            {t('Retry')}
          </button>
        </div>
      )}
      {state.kind === 'ready' && (
        <WidgetBody
          value={state.value}
          language={language}
          widgetTitle={title}
          targetTab={canOpen ? tab : undefined}
          quickViewKind={quickViewKind}
          onQuickView={onQuickView}
        />
      )}
      {tab && canOpen && onNavigate && !quiet && (
        <button
          type="button"
          onClick={() => onNavigate(tab)}
          className="self-start mt-auto inline-flex items-center gap-1.5 min-h-9 px-3 rounded-lg border border-slate-200/90 bg-white/75 text-xs font-semibold text-[#1d4f91] hover:bg-[#1d4f91] hover:text-white hover:border-[#1d4f91] transition-colors whitespace-nowrap cursor-pointer"
        >
          {t('Open')}
          <ArrowRight className="w-3.5 h-3.5" aria-hidden="true" strokeWidth={2} />
        </button>
      )}
    </section>
  );
};

const WidgetBody: React.FC<{
  value: WidgetValue;
  language?: string;
  widgetTitle: string;
  targetTab?: string;
  quickViewKind: QuickViewKind;
  onQuickView?: (item: QuickViewPayload) => void;
}> = ({ value, language, widgetTitle, targetTab, quickViewKind, onQuickView }) => {
  const shown = value.items?.slice(0, 5) ?? [];
  const extra = (value.items?.length ?? 0) - shown.length;
  const empty = value.count === 0 && !value.display;

  return (
    <>
      <p
        className={`text-4xl leading-none font-semibold tracking-tight tabular-nums ${TONE[value.tone ?? 'normal']}`}
        data-testid="widget-value"
      >
        {value.display ?? `${value.count ?? 0}${value.more ? '+' : ''}`}
      </p>
      {value.sub && <p className="text-xs text-slate-500">{value.sub}</p>}
      {empty && <p className="text-slate-500">{dt(language, 'Nothing waiting.')}</p>}
      {shown.length > 0 && (
        <ul className="rounded-xl border border-slate-200/70 bg-white/60 divide-y divide-slate-200/60 overflow-hidden">
          {shown.map((i) => {
            const label = i.label || '—';
            const openQuick = () =>
              onQuickView?.({
                kind: i.quickViewKind ?? quickViewKind,
                id: i.id,
                title: label,
                subtitle: widgetTitle,
                badge: i.detail
                  ? {
                      label: i.detail,
                      tone: i.tone === 'critical' ? 'danger' : i.tone === 'warn' ? 'warn' : 'info',
                    }
                  : undefined,
                targetTab,
                meta: i.detail ? [{ label: dt(language, 'Detail'), value: i.detail }] : undefined,
              });

            return (
              <li key={i.id}>
                {onQuickView ? (
                  <button
                    type="button"
                    onClick={openQuick}
                    className="w-full px-3 py-2 flex items-center justify-between gap-2.5 min-w-0 text-left hover:bg-[#1d4f91]/[0.05] transition-colors cursor-pointer group"
                  >
                    <span className={`truncate text-sm font-medium ${TONE[i.tone ?? 'normal']}`}>{label}</span>
                    <span className="shrink-0 inline-flex items-center gap-1 text-xs text-slate-500 tabular-nums">
                      {i.detail && <span>{i.detail}</span>}
                      <ChevronRight
                        className="w-3.5 h-3.5 text-slate-300 group-hover:text-[#1d4f91] transition-colors"
                        aria-hidden="true"
                      />
                    </span>
                  </button>
                ) : (
                  <div className="px-3 py-2 flex items-center justify-between gap-3 min-w-0">
                    <span className={`truncate text-sm ${TONE[i.tone ?? 'normal']}`}>{label}</span>
                    {i.detail && <span className="shrink-0 text-xs text-slate-500 tabular-nums">{i.detail}</span>}
                  </div>
                )}
              </li>
            );
          })}
        </ul>
      )}
      {extra > 0 && <p className="text-xs text-slate-500">{dt(language, 'and {n} more', extra)}</p>}
    </>
  );
};

export const DashboardShell: React.FC<{
  title: string;
  subtitle?: string;
  badge?: string;
  language?: string;
  testId: string;
  kpiBar?: React.ReactNode;
  quickActions?: React.ReactNode;
  analytics?: React.ReactNode;
  children: React.ReactNode;
}> = ({ title, subtitle, badge, language, testId, kpiBar, quickActions, analytics, children }) => {
  const id = useId();
  const today = new Date().toLocaleDateString(language === 'fr' ? 'fr-FR' : 'en-GB', {
    weekday: 'long',
    day: 'numeric',
    month: 'long',
    year: 'numeric',
  });
  return (
    <section
      aria-labelledby={id}
      data-testid={testId}
      lang={language === 'fr' ? 'fr' : 'en'}
      className="relative isolate w-full max-w-[1600px] mx-auto overflow-x-hidden p-4 sm:p-6 lg:p-8"
    >
      {/* Subtle institutional emblem watermark layered strictly behind dashboard cards */}
      <div
        aria-hidden="true"
        data-testid="dashboard-emblem-watermark"
        className="pointer-events-none select-none absolute inset-0 z-0 flex items-center justify-center overflow-hidden"
      >
        <img
          src={BRAND_EMBLEM_WHITE}
          alt=""
          referrerPolicy="no-referrer"
          className="w-[460px] h-[460px] sm:w-[560px] sm:h-[560px] max-w-[82vw] object-contain brightness-0 opacity-[0.045]"
        />
      </div>

      <div className="relative z-10 space-y-6">
        <header className="flex flex-wrap items-end justify-between gap-3">
          <div className="min-w-0">
            <div className="flex items-center gap-2.5 flex-wrap">
              <h2 id={id} className="text-2xl font-semibold tracking-tight text-slate-900">
                {title}
              </h2>
              {badge && (
                <span className="inline-flex items-center px-2.5 py-0.5 rounded-md border border-[#1d4f91]/20 bg-[#1d4f91]/8 text-[#1d4f91] text-xs font-semibold whitespace-nowrap">
                  {badge}
                </span>
              )}
            </div>
            <p className="text-sm text-slate-600 mt-1">{subtitle ?? dt(language, 'What needs your attention now.')}</p>
          </div>
          <p className="text-sm text-slate-500 first-letter:uppercase whitespace-nowrap">{today}</p>
        </header>

        {kpiBar}
        {quickActions}
        {analytics}

        <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-4 lg:gap-5 items-start">{children}</div>
      </div>
    </section>
  );
};

// ---- small data helpers (pure) ----
export interface Page<T> {
  items: T[];
  nextCursor?: string | null;
}
export const PAGE = 200;
export const pageCount = <T,>(p: Page<T>, label?: (x: T) => WidgetItem, tone?: Tone): WidgetValue => ({
  count: p.items.length,
  more: !!p.nextCursor,
  items: label ? p.items.map(label) : undefined,
  tone: p.items.length ? tone : undefined,
});
export const listCount = <T,>(xs: T[], label?: (x: T) => WidgetItem, tone?: Tone): WidgetValue => ({
  count: xs.length,
  items: label ? xs.map(label) : undefined,
  tone: xs.length ? tone : undefined,
});
export const todayIso = (): string => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
};
export const isToday = (iso: string | null | undefined): boolean => {
  if (!iso) return false;
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return false;
  const n = new Date();
  return d.getFullYear() === n.getFullYear() && d.getMonth() === n.getMonth() && d.getDate() === n.getDate();
};
export const daysUntil = (iso: string | null | undefined): number | null => {
  if (!iso) return null;
  const d = new Date(iso).getTime();
  if (Number.isNaN(d)) return null;
  return Math.floor((d - Date.now()) / 86_400_000);
};
export const xaf = (n: number): string => Math.round(n).toLocaleString('en-US').replace(/,/g, ' ');
