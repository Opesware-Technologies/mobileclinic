/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Shared pieces of the role landing dashboards. A widget reads from the typed client when its api.<module> flag is ON (and the runtime
 * is configured), otherwise from the offline engine. A widget with no source in the current mode says "Not available yet": numbers are
 * never invented. Neutral surfaces only; colour is used for status text.
 */
import React, { useCallback, useEffect, useId, useRef, useState } from 'react';
import type { ApiModule } from '../../api/opesClient';
import type { Client } from '../../api/apiCommon';
import { toProblemInfo } from '../../api/apiCommon';
import { useModuleApi } from '../../api/moduleSource';
import { dt } from '../../i18n/dashboards';
import { useAuth } from '../../context/AuthContext';
import { canSeeTab, isKnownTab } from '../../navigation/permissions';
import type { AppRole } from '../../types/index';

export interface DashboardProps { language?: string; onNavigate?: (tab: string) => void }
export interface WidgetItem { id: string; label?: string | null; detail?: string; tone?: Tone }
export type Tone = 'normal' | 'warn' | 'critical';
export interface WidgetValue { count: number | null; more?: boolean; display?: string; sub?: string; items?: WidgetItem[]; tone?: Tone }
export interface WidgetSpec {
  /** Module whose flag selects server vs offline; omit for offline-only data. */
  module?: ApiModule;
  server?: (c: Client) => Promise<WidgetValue>;
  offline?: () => WidgetValue;
}
export type WidgetState =
  | { kind: 'loading' } | { kind: 'unavailable' } | { kind: 'error'; message: string }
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
      if (!s.server) { setState({ kind: 'unavailable' }); return; }
      let on = true;
      setState({ kind: 'loading' });
      s.server(live).then(
        (value) => { if (on) setState({ kind: 'ready', value, source: 'server' }); },
        (e) => { if (on) setState({ kind: 'error', message: toProblemInfo(e).message }); },
      );
      return () => { on = false; };
    }
    if (!s.offline) { setState({ kind: 'unavailable' }); return; }
    try { setState({ kind: 'ready', value: s.offline(), source: 'offline' }); }
    catch (e) { setState({ kind: 'error', message: e instanceof Error ? e.message : String(e) }); }
  }, [live, tick]);
  return { state, reload: useCallback(() => setTick((n) => n + 1), []) };
}

const TONE: Record<Tone, string> = { normal: 'text-slate-900', warn: 'text-amber-700', critical: 'text-red-700' };
const DOT: Record<Tone, string> = { normal: 'bg-slate-300', warn: 'bg-amber-500', critical: 'bg-red-600' };
const EDGE: Record<Tone, string> = { normal: 'bg-teal-600', warn: 'bg-amber-500', critical: 'bg-red-600' };

/**
 * One dashboard card: the number that matters, the first rows behind it, and one action. A card whose data source is not
 * connected is quiet and sinks to the end of the grid (CSS order), so live cards always lead.
 */
export const Widget: React.FC<{ title: string; spec: WidgetSpec; tab?: string; language?: string; onNavigate?: (tab: string) => void; testId: string }> =
  ({ title, spec, tab, language, onNavigate, testId }) => {
    const id = useId();
    const { state, reload } = useWidget(spec);
    const t = (s: string, n?: number | string) => dt(language, s, n);
    const tone: Tone = state.kind === 'ready' ? state.value.tone ?? 'normal' : 'normal';
    const quiet = state.kind === 'unavailable';
    // "Open" is offered only for a screen that exists and that this account may open: a card never leads to "not authorised".
    let roles: readonly AppRole[] | null = null;
    try { roles = useAuth().roles; } catch { roles = null; /* rendered outside the auth provider (tests, embeds) */ }
    const canOpen = !!tab && isKnownTab(tab) && (!roles || canSeeTab(roles, tab));
    return (
      <section
        aria-labelledby={id}
        data-testid={testId}
        data-widget-state={state.kind}
        className={`relative min-w-0 rounded-2xl p-5 flex flex-col gap-3 text-sm text-slate-700 ${quiet ? 'order-last border border-dashed border-slate-300 bg-white/40' : 'glass'}`}
      >
        {!quiet && <span aria-hidden="true" className={`absolute left-0 top-5 h-8 w-1 rounded-r-full ${EDGE[tone]}`} />}
        <div className="flex items-start justify-between gap-3">
          <h3 id={id} className={`text-sm font-medium ${quiet ? 'text-slate-500' : 'text-slate-600'}`}>{title}</h3>
          {state.kind === 'ready' && (
            <span className="shrink-0 inline-flex items-center gap-1.5 rounded-full bg-white/70 border border-slate-200/80 px-2 py-0.5 text-xs text-slate-600">
              <span aria-hidden="true" className={`h-1.5 w-1.5 rounded-full ${state.source === 'server' ? 'bg-emerald-500' : 'bg-slate-400'}`} />
              {t(state.source === 'server' ? 'Server data' : 'Offline data')}
            </span>
          )}
        </div>
        {state.kind === 'loading' && <p role="status" className="text-slate-500">{t('Loading…')}</p>}
        {state.kind === 'unavailable' && <p className="text-slate-500" data-state="unavailable">{t('Not available yet')}</p>}
        {state.kind === 'error' && (
          <div role="alert" className="text-red-700">
            <p>{t('Could not load this item.')} {state.message}</p>
            <button type="button" onClick={reload} className="mt-1 underline font-medium cursor-pointer">{t('Retry')}</button>
          </div>
        )}
        {state.kind === 'ready' && <WidgetBody value={state.value} language={language} />}
        {tab && canOpen && onNavigate && !quiet && (
          <button
            type="button"
            onClick={() => onNavigate(tab)}
            className="self-start mt-auto inline-flex items-center gap-1.5 min-h-9 px-3 rounded-lg border border-slate-300/80 bg-white/70 text-sm font-medium text-slate-800 hover:bg-white hover:border-teal-700 transition-colors cursor-pointer"
          >
            {t('Open')}
            <span aria-hidden="true">→</span>
          </button>
        )}
      </section>
    );
  };

const WidgetBody: React.FC<{ value: WidgetValue; language?: string }> = ({ value, language }) => {
  const shown = value.items?.slice(0, 5) ?? [];
  const extra = (value.items?.length ?? 0) - shown.length;
  const empty = value.count === 0 && !value.display;
  return (
    <>
      <p className={`text-4xl leading-none font-semibold tracking-tight tabular-nums ${TONE[value.tone ?? 'normal']}`} data-testid="widget-value">
        {value.display ?? `${value.count ?? 0}${value.more ? '+' : ''}`}
      </p>
      {value.sub && <p className="text-slate-600">{value.sub}</p>}
      {empty && <p className="text-slate-500">{dt(language, 'Nothing waiting.')}</p>}
      {shown.length > 0 && (
        <ul className="rounded-xl border border-slate-200/70 bg-white/50 divide-y divide-slate-200/60">
          {shown.map((i) => (
            <li key={i.id} className="px-3 py-2 flex items-center justify-between gap-3 min-w-0">
              <span className="flex items-center gap-2 min-w-0">
                <span aria-hidden="true" className={`h-2 w-2 shrink-0 rounded-full ${DOT[i.tone ?? 'normal']}`} />
                <span className={`truncate ${TONE[i.tone ?? 'normal']}`}>{i.label || '—'}</span>
              </span>
              {i.detail && <span className="shrink-0 text-xs text-slate-500">{i.detail}</span>}
            </li>
          ))}
        </ul>
      )}
      {extra > 0 && <p className="text-xs text-slate-500">{dt(language, 'and {n} more', extra)}</p>}
    </>
  );
};

export const DashboardShell: React.FC<{ title: string; language?: string; testId: string; children: React.ReactNode }> = ({ title, language, testId, children }) => {
  const id = useId();
  const today = new Date().toLocaleDateString(language === 'fr' ? 'fr-FR' : 'en-GB', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
  return (
    <section aria-labelledby={id} data-testid={testId} lang={language === 'fr' ? 'fr' : 'en'} className="w-full max-w-[1600px] mx-auto overflow-x-hidden p-4 sm:p-6 lg:p-8 space-y-6">
      <header className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h2 id={id} className="text-2xl font-semibold tracking-tight text-slate-900">{title}</h2>
          <p className="text-sm text-slate-600 mt-1">{dt(language, 'What needs your attention now.')}</p>
        </div>
        <p className="text-sm text-slate-500 first-letter:uppercase">{today}</p>
      </header>
      <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-4 lg:gap-5 items-start">{children}</div>
    </section>
  );
};

// ---- small data helpers (pure) ----
export interface Page<T> { items: T[]; nextCursor?: string | null }
export const PAGE = 200;
export const pageCount = <T,>(p: Page<T>, label?: (x: T) => WidgetItem, tone?: Tone): WidgetValue =>
  ({ count: p.items.length, more: !!p.nextCursor, items: label ? p.items.map(label) : undefined, tone: p.items.length ? tone : undefined });
export const listCount = <T,>(xs: T[], label?: (x: T) => WidgetItem, tone?: Tone): WidgetValue =>
  ({ count: xs.length, items: label ? xs.map(label) : undefined, tone: xs.length ? tone : undefined });
export const todayIso = (): string => { const d = new Date(); return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`; };
export const isToday = (iso: string | null | undefined): boolean => {
  if (!iso) return false; const d = new Date(iso); if (Number.isNaN(d.getTime())) return false;
  const n = new Date(); return d.getFullYear() === n.getFullYear() && d.getMonth() === n.getMonth() && d.getDate() === n.getDate();
};
export const daysUntil = (iso: string | null | undefined): number | null => {
  if (!iso) return null; const d = new Date(iso).getTime(); if (Number.isNaN(d)) return null;
  return Math.floor((d - Date.now()) / 86_400_000);
};
export const xaf = (n: number): string => Math.round(n).toLocaleString('en-US').replace(/,/g, ' ');
