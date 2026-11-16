/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Small accessible building blocks shared by the server-wiring screens (WCAG 2.2 AA): tab list with arrow keys, labelled fields,
 * live-region banners, 24px+ targets and visible focus. No business logic.
 */
import React, { useEffect, useId, useRef, useState } from 'react';
import { getApiRuntime, getApiRuntimeVersion, subscribeApiRuntime } from '../../api/apiRuntime';
import { toProblemInfo, type Client } from '../../api/apiCommon';
import { problemText } from '../DeskQueue.tsx';

export const inputCls = 'w-full border rounded px-2 py-1.5 text-sm min-h-[32px] focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600';
export const btnCls = 'px-3 py-1.5 rounded-lg border text-sm font-medium min-h-[32px] min-w-[32px] bg-white hover:bg-slate-50 disabled:opacity-50 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-600';
export const primaryBtnCls = 'px-3 py-1.5 rounded-lg text-sm font-semibold min-h-[32px] min-w-[32px] bg-indigo-700 text-white hover:bg-indigo-800 disabled:opacity-50 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-indigo-900';

/** The shown text for any thrown value, with the 403/404/network wording the desks use. */
export const errText = (e: unknown, t: (s: string) => string) => problemText(toProblemInfo(e), t);

/** Client once the API runtime is configured (used by screens whose server routes have no per-module tenant flag). */
export function useRuntimeClient(): Client | null {
  const [v, setV] = useState(getApiRuntimeVersion());
  useEffect(() => subscribeApiRuntime(() => setV(getApiRuntimeVersion())), []);
  void v;
  return getApiRuntime()?.client ?? null;
}

export const Banner: React.FC<{ kind: 'error' | 'ok' | 'info'; children: React.ReactNode; testId?: string }> = ({ kind, children, testId }) => (
  <div role={kind === 'error' ? 'alert' : 'status'} data-testid={testId}
    className={`p-3 rounded-xl border text-sm ${kind === 'error' ? 'border-red-400 bg-red-50 text-red-900' : kind === 'ok' ? 'border-emerald-400 bg-emerald-50 text-emerald-900' : 'border-slate-300 bg-slate-50 text-slate-800'}`}>
    {children}
  </div>
);

export const Field: React.FC<{ label: string; children: (id: string) => React.ReactNode; hint?: string }> = ({ label, children, hint }) => {
  const id = useId();
  return (
    <div className="space-y-1">
      <label htmlFor={id} className="block text-xs font-semibold text-slate-700">{label}</label>
      {children(id)}
      {hint && <p className="text-xs text-slate-600">{hint}</p>}
    </div>
  );
};

export function Tabs({ label, tabs, active, onChange }: { label: string; tabs: { id: string; label: string }[]; active: string; onChange: (id: string) => void }) {
  const refs = useRef<Record<string, HTMLButtonElement | null>>({});
  const onKey = (e: React.KeyboardEvent, i: number) => {
    const n = tabs.length;
    const next = e.key === 'ArrowRight' ? (i + 1) % n : e.key === 'ArrowLeft' ? (i - 1 + n) % n : e.key === 'Home' ? 0 : e.key === 'End' ? n - 1 : -1;
    if (next < 0) return;
    e.preventDefault();
    onChange(tabs[next].id);
    refs.current[tabs[next].id]?.focus();
  };
  return (
    <div role="tablist" aria-label={label} className="flex flex-wrap gap-1 border-b">
      {tabs.map((tb, i) => (
        <button key={tb.id} ref={(el) => { refs.current[tb.id] = el; }} role="tab" id={`tab-${tb.id}`} aria-selected={active === tb.id} aria-controls={`panel-${tb.id}`}
          tabIndex={active === tb.id ? 0 : -1} onClick={() => onChange(tb.id)} onKeyDown={(e) => onKey(e, i)}
          className={`px-3 py-2 text-sm font-semibold min-h-[32px] border-b-2 focus-visible:outline focus-visible:outline-2 focus-visible:outline-indigo-600 ${active === tb.id ? 'border-indigo-700 text-indigo-800' : 'border-transparent text-slate-700'}`}>
          {tb.label}
        </button>
      ))}
    </div>
  );
}
export const TabPanel: React.FC<{ id: string; children: React.ReactNode }> = ({ id, children }) => (
  <div role="tabpanel" id={`panel-${id}`} aria-labelledby={`tab-${id}`} tabIndex={0} className="pt-3 space-y-3">{children}</div>
);

/** Result of a write: one message + busy flag, so every action reports success or the exact refusal in a live region. */
export function useAction(t: (s: string) => string) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [ok, setOk] = useState<string | null>(null);
  const run = async (fn: () => Promise<string | void>) => {
    setBusy(true); setError(null); setOk(null);
    try { const m = await fn(); if (m) setOk(m); return true; } catch (e) { setError(errText(e, t)); return false; } finally { setBusy(false); }
  };
  return { busy, error, ok, run, setError, setOk };
}

export const Msgs: React.FC<{ error: string | null; ok: string | null }> = ({ error, ok }) => (
  <>{error && <Banner kind="error">{error}</Banner>}{ok && <Banner kind="ok">{ok}</Banner>}</>
);

export const dash = (v: unknown, t: (s: string) => string) => (v === null || v === undefined || v === '' ? t('Not recorded') : String(v));
