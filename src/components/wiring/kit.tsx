/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Small shared building blocks for the server-backed panels (labelled fields, polite status region, assertive error banner built from
 * RFC 9457 problem details, a keyboard-friendly result view). No clinical or financial logic lives here.
 */
import React, { useCallback, useId, useState } from 'react';
import { toProblemInfo } from '../../api/apiCommon';
import { registerProblemText } from '../../api/registerProblem';
import { useApiRead, useIdempotentWrite } from '../../api/moduleSource';
import { problemT } from '../../i18n/wiringScreens';

export interface PanelProps { language?: string }

export const Shell: React.FC<{ testId: string; title: string; hint?: string; language?: string; children: React.ReactNode }> = ({ testId, title, hint, language, children }) => {
  const id = useId();
  return (
    <section aria-labelledby={id} data-testid={testId} lang={language === 'fr' ? 'fr' : 'en'} className="p-4 rounded-xl border bg-white dark:bg-slate-900 space-y-3 text-xs">
      <h2 id={id} className="font-bold text-sm">{title}</h2>
      {hint && <p className="text-slate-600 dark:text-slate-300">{hint}</p>}
      {children}
    </section>
  );
};

/** Errors are announced at once (role=alert); confirmations are polite (role=status). The status region is always mounted so screen readers pick up changes. */
export const Feedback: React.FC<{ error?: string | null; notice?: string | null }> = ({ error, notice }) => (
  <>
    <div role="status" aria-live="polite" className="text-emerald-800 dark:text-emerald-300">{notice ?? ''}</div>
    {error && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900">{error}</div>}
  </>
);

export interface FieldProps {
  label: string; value: string; onChange: (v: string) => void;
  type?: 'text' | 'number' | 'date' | 'datetime-local' | 'textarea' | 'checkbox'; options?: string[]; required?: boolean; hint?: string; rows?: number;
}
export const Field: React.FC<FieldProps> = ({ label, value, onChange, type = 'text', options, required, hint, rows = 4 }) => {
  const id = useId();
  const hid = `${id}-h`;
  const cls = 'border rounded px-2 py-1 bg-white dark:bg-slate-800';
  const common = { id, 'aria-required': required || undefined, 'aria-describedby': hint ? hid : undefined };
  return (
    <div className="flex flex-col gap-0.5">
      {type === 'checkbox' ? (
        <label className="inline-flex items-center gap-1">
          <input {...common} type="checkbox" checked={value === 'true'} onChange={(e) => onChange(e.target.checked ? 'true' : 'false')} /> {label}
        </label>
      ) : (
        <>
          <label htmlFor={id} className="font-medium">{label}{required ? ' *' : ''}</label>
          {options ? (
            <select {...common} value={value} onChange={(e) => onChange(e.target.value)} className={cls}>
              <option value=""></option>
              {options.map((o) => <option key={o} value={o}>{o}</option>)}
            </select>
          ) : type === 'textarea' ? (
            <textarea {...common} value={value} rows={rows} onChange={(e) => onChange(e.target.value)} className={`${cls} font-mono`} />
          ) : (
            <input {...common} type={type} step={type === 'number' ? 'any' : undefined} value={value} onChange={(e) => onChange(e.target.value)} className={cls} />
          )}
        </>
      )}
      {hint && <span id={hid} className="text-slate-500">{hint}</span>}
    </div>
  );
};

export const Btn: React.FC<{ onClick: () => void; busy?: boolean; children: React.ReactNode; tone?: 'primary' | 'plain' }> = ({ onClick, busy, children, tone = 'primary' }) => (
  <button type="button" onClick={onClick} disabled={busy} aria-busy={busy || undefined}
    className={`px-3 py-1 rounded disabled:opacity-50 ${tone === 'primary' ? 'bg-teal-700 text-white' : 'border'}`}>{children}</button>
);

/** Renders any JSON result as a labelled definition list (nested values as compact JSON). Focusable so keyboard users can scroll it. */
export const ResultView: React.FC<{ value: unknown; label: string }> = ({ value, label }) => {
  if (value === undefined || value === null) return null;
  const rows = typeof value === 'object' && !Array.isArray(value) ? Object.entries(value as Record<string, unknown>) : [['', value] as [string, unknown]];
  return (
    <dl aria-label={label} tabIndex={0} className="grid grid-cols-[max-content_1fr] gap-x-3 gap-y-0.5 p-2 rounded bg-slate-50 dark:bg-slate-800 overflow-auto max-h-64">
      {rows.map(([k, v]) => (
        <React.Fragment key={k}>
          {k && <dt className="font-medium">{k}</dt>}
          <dd className="break-words">{typeof v === 'object' && v !== null ? JSON.stringify(v) : String(v)}</dd>
        </React.Fragment>
      ))}
    </dl>
  );
};

/** One user action at a time: busy flag, visible problem text, polite confirmation; the same input reuses ONE Idempotency-Key until it succeeds. */
export function useAction(language?: string) {
  const t = problemT(language);
  const write = useIdempotentWrite();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  /** `what` and `ok` are already translated by the caller; fixed problem sentences (403, 409, 412, 422...) are translated here. */
  const run = useCallback(async <R,>(what: string, input: unknown, fn: (key: string) => Promise<R>, ok?: string): Promise<R | undefined> => {
    setBusy(true); setError(null); setNotice(null);
    try {
      const out = await write(input, fn);
      setNotice(ok ?? null);
      return out;
    } catch (e) {
      setError(`${what}: ${registerProblemText(toProblemInfo(e), t)}`);
      return undefined;
    } finally { setBusy(false); }
  }, [write, t]);
  return { busy, error, notice, run, setError, setNotice };
}

export const num = (v: string): number | undefined => (v.trim() === '' || Number.isNaN(Number(v)) ? undefined : Number(v));
export const nonEmpty = (v: string): string | undefined => (v.trim() === '' ? undefined : v.trim());

export interface CalcField { key: string; label: string; type?: 'number' | 'text' | 'date' | 'checkbox' | 'textarea'; options?: string[]; required?: boolean; hint?: string }

/** A stateless calculator: labelled inputs -> one POST -> result list. Empty inputs are omitted; checkboxes always send true/false. */
export const CalcCard: React.FC<{ title: string; fields: CalcField[]; run: (body: Record<string, unknown>) => Promise<unknown>; language?: string; testId: string; submitLabel: string; failLabel: string }> =
  ({ title, fields, run, language, testId, submitLabel, failLabel }) => {
    const [vals, setVals] = useState<Record<string, string>>({});
    const [result, setResult] = useState<unknown>(null);
    const a = useAction(language);
    const go = async () => {
      const body: Record<string, unknown> = {};
      for (const f of fields) {
        const v = vals[f.key] ?? '';
        if (f.type === 'checkbox') body[f.key] = v === 'true';
        else if (f.type === 'number') { const n = num(v); if (n !== undefined) body[f.key] = n; }
        else if (nonEmpty(v) !== undefined) body[f.key] = nonEmpty(v);
      }
      setResult(null);
      const out = await a.run(failLabel, body, () => run(body));
      if (out !== undefined) setResult(out);
    };
    return (
      <details data-testid={testId} className="border rounded p-2">
        <summary className="cursor-pointer font-medium">{title}</summary>
        <div className="mt-2 grid gap-2 sm:grid-cols-2 lg:grid-cols-3">
          {fields.map((f) => (
            <Field key={f.key} label={f.label} type={f.type} options={f.options} required={f.required} hint={f.hint} value={vals[f.key] ?? ''} onChange={(v) => setVals((o) => ({ ...o, [f.key]: v }))} />
          ))}
        </div>
        <div className="mt-2"><Btn onClick={go} busy={a.busy}>{submitLabel}</Btn></div>
        <Feedback error={a.error} notice={a.notice} />
        <ResultView value={result} label={title} />
      </details>
    );
  };

/** useApiRead that tolerates an unexpected body shape (anything but an array reads as an empty list) so a server surprise never crashes a screen. */
export function useList<A, T>(api: A | null, load: (api: A) => Promise<T[] | undefined>) {
  return useApiRead(api, async (a) => { const r = await load(a); return Array.isArray(r) ? r : []; });
}
