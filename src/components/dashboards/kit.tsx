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

const TONE: Record<Tone, string> = { normal: 'text-slate-900', warn: 'text-amber-800', critical: 'text-red-700' };

export const Widget: React.FC<{ title: string; spec: WidgetSpec; tab?: string; language?: string; onNavigate?: (tab: string) => void; testId: string }> =
  ({ title, spec, tab, language, onNavigate, testId }) => {
    const id = useId();
    const { state, reload } = useWidget(spec);
    const t = (s: string, n?: number | string) => dt(language, s, n);
    return (
      <section aria-labelledby={id} data-testid={testId} className="min-w-0 rounded-lg border border-slate-200 bg-white p-4 flex flex-col gap-2 text-sm text-slate-800">
        <div className="flex items-start justify-between gap-2">
          <h3 id={id} className="font-semibold text-sm text-slate-900">{title}</h3>
          {state.kind === 'ready' && <span className="text-xs text-slate-600">{t(state.source === 'server' ? 'Server data' : 'Offline data')}</span>}
        </div>
        {state.kind === 'loading' && <p role="status" className="text-slate-600">{t('Loading…')}</p>}
        {state.kind === 'unavailable' && <p className="text-slate-600" data-state="unavailable">{t('Not available yet')}</p>}
        {state.kind === 'error' && (
          <div role="alert" className="text-red-700">
            <p>{t('Could not load this item.')} {state.message}</p>
            <button type="button" onClick={reload} className="mt-1 underline font-medium">{t('Retry')}</button>
          </div>
        )}
        {state.kind === 'ready' && <WidgetBody value={state.value} language={language} />}
        {tab && onNavigate && (
          <button type="button" onClick={() => onNavigate(tab)} className="self-start mt-auto px-3 py-1.5 rounded border border-slate-300 text-slate-800 font-medium hover:bg-slate-50 active:bg-slate-100">
            {t('Open')}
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
      <p className={`text-3xl font-bold tabular-nums ${TONE[value.tone ?? 'normal']}`} data-testid="widget-value">
        {value.display ?? `${value.count ?? 0}${value.more ? '+' : ''}`}
      </p>
      {value.sub && <p className="text-slate-600">{value.sub}</p>}
      {empty && <p className="text-slate-600">{dt(language, 'Nothing waiting.')}</p>}
      {shown.length > 0 && (
        <ul className="divide-y divide-slate-100">
          {shown.map((i) => (
            <li key={i.id} className="py-1 flex justify-between gap-2 min-w-0">
              <span className={`truncate ${TONE[i.tone ?? 'normal']}`}>{i.label || '—'}</span>
              {i.detail && <span className="shrink-0 text-slate-600">{i.detail}</span>}
            </li>
          ))}
        </ul>
      )}
      {extra > 0 && <p className="text-slate-600">{dt(language, 'and {n} more', extra)}</p>}
    </>
  );
};

export const DashboardShell: React.FC<{ title: string; language?: string; testId: string; children: React.ReactNode }> = ({ title, language, testId, children }) => {
  const id = useId();
  return (
    <section aria-labelledby={id} data-testid={testId} lang={language === 'fr' ? 'fr' : 'en'} className="w-full max-w-full overflow-x-hidden bg-slate-50 p-4 space-y-4">
      <header>
        <h2 id={id} className="text-lg font-bold text-slate-900">{title}</h2>
        <p className="text-sm text-slate-600">{dt(language, 'What needs your attention now.')}</p>
      </header>
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 2xl:grid-cols-4 gap-4">{children}</div>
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
