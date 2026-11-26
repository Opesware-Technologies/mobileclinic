/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria UI kit: neutral, light-only building blocks that follow the owner design rules
 * (no glow, no gradients, neutral surfaces with a 1px border, colour only for status, body text >= 14px, nothing < 12px,
 * visible focus, instant busy feedback). Screens should compose these instead of hand-rolling card/button classes.
 */
import React, { useId } from 'react';

const cx = (...parts: Array<string | false | null | undefined>) => parts.filter(Boolean).join(' ');

/** Neutral white surface with a 1px border. */
export const Card: React.FC<React.HTMLAttributes<HTMLElement> & { as?: 'section' | 'div' | 'article'; padded?: boolean }> = ({ as = 'div', padded = true, className, children, ...rest }) => {
  const Tag = as as 'div';
  return <Tag {...rest} className={cx('glass rounded-2xl', padded && 'p-4 sm:p-5', className)}>{children}</Tag>;
};

/** Page/section title with optional back action and right-hand actions; wraps on narrow screens. */
export const PageHeader: React.FC<{ title: string; subtitle?: string; onBack?: () => void; backLabel?: string; actions?: React.ReactNode; level?: 1 | 2 }> = ({ title, subtitle, onBack, backLabel = 'Back', actions, level = 1 }) => {
  const H = (level === 1 ? 'h1' : 'h2') as 'h1';
  return (
    <header className="flex flex-wrap items-start justify-between gap-3 mb-4">
      <div className="flex items-start gap-3 min-w-0">
        {onBack && (
          <Button tone="plain" size="sm" onClick={onBack} aria-label={backLabel}>
            <span aria-hidden="true">&larr;</span> <span className="hidden sm:inline">{backLabel}</span>
          </Button>
        )}
        <div className="min-w-0">
          <H className={cx('text-slate-900 break-words', level === 1 ? 'text-2xl font-semibold tracking-tight' : 'text-base font-semibold')}>{title}</H>
          {subtitle && <p className="text-sm text-slate-600 mt-0.5">{subtitle}</p>}
        </div>
      </div>
      {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
    </header>
  );
};

type Tone = 'primary' | 'plain' | 'danger' | 'ghost';
const toneCls: Record<Tone, string> = {
  primary: 'bg-teal-700 text-white border border-teal-700 hover:bg-teal-800',
  plain: 'bg-white text-slate-800 border border-slate-300 hover:bg-slate-50',
  danger: 'bg-white text-red-700 border border-red-300 hover:bg-red-50',
  ghost: 'bg-transparent text-slate-700 border border-transparent hover:bg-slate-100',
};

export interface ButtonProps extends React.ButtonHTMLAttributes<HTMLButtonElement> { tone?: Tone; size?: 'sm' | 'md'; busy?: boolean }

/** Button with immediate busy state (aria-busy + disabled) and a visible focus ring. */
export const Button: React.FC<ButtonProps> = ({ tone = 'primary', size = 'md', busy, disabled, className, children, type = 'button', ...rest }) => (
  <button {...rest} type={type} disabled={disabled || busy} aria-busy={busy || undefined}
    className={cx('inline-flex items-center justify-center gap-1.5 rounded-lg font-medium transition-colors disabled:opacity-60 disabled:cursor-not-allowed',
      size === 'sm' ? 'px-2.5 py-1.5 text-xs min-h-8' : 'px-3.5 py-2 text-sm min-h-10', toneCls[tone], className)}>
    {busy && <span aria-hidden="true" className="inline-block w-3 h-3 rounded-full border-2 border-current border-r-transparent animate-spin" />}
    {children}
  </button>
);

export type BadgeTone = 'neutral' | 'ok' | 'warn' | 'danger' | 'info';
const badgeCls: Record<BadgeTone, string> = {
  neutral: 'bg-slate-100 text-slate-700 border-slate-200',
  ok: 'bg-emerald-50 text-emerald-800 border-emerald-200',
  warn: 'bg-amber-50 text-amber-800 border-amber-200',
  danger: 'bg-red-50 text-red-800 border-red-200',
  info: 'bg-blue-50 text-blue-800 border-blue-200',
};
/** Status badge: the only place colour fills are allowed. */
export const Badge: React.FC<{ tone?: BadgeTone; children: React.ReactNode; className?: string }> = ({ tone = 'neutral', children, className }) => (
  <span className={cx('inline-flex items-center px-2 py-0.5 rounded-md border text-xs font-medium whitespace-nowrap', badgeCls[tone], className)}>{children}</span>
);

/** Table that scrolls horizontally inside its own box, never the page. */
export const Table: React.FC<React.TableHTMLAttributes<HTMLTableElement> & { label?: string }> = ({ label, className, children, ...rest }) => (
  <div className="ui-table-wrap border border-slate-200/70 rounded-xl bg-white/60" role="region" aria-label={label} tabIndex={label ? 0 : undefined}>
    <table {...rest} className={cx('w-full text-sm text-left [&_th]:px-3 [&_th]:py-2 [&_th]:font-semibold [&_th]:text-slate-700 [&_th]:bg-slate-50 [&_th]:border-b [&_th]:border-slate-200 [&_td]:px-3 [&_td]:py-2 [&_td]:border-b [&_td]:border-slate-100', className)}>
      {children}
    </table>
  </div>
);

export const EmptyState: React.FC<{ title: string; body?: string; action?: React.ReactNode; icon?: React.ReactNode }> = ({ title, body, action, icon }) => (
  <div className="flex flex-col items-center text-center gap-2 py-10 px-4 border border-dashed border-slate-300 rounded-xl bg-white">
    {icon && <div aria-hidden="true" className="text-slate-500">{icon}</div>}
    <p className="text-sm font-semibold text-slate-800">{title}</p>
    {body && <p className="text-sm text-slate-600 max-w-prose">{body}</p>}
    {action}
  </div>
);

/** Label + control + hint + error, wired with ids for screen readers. The child receives id/aria props via render function. */
export const FormField: React.FC<{ label: string; hint?: string; error?: string | null; required?: boolean; children: (p: { id: string; 'aria-describedby'?: string; 'aria-invalid'?: boolean; 'aria-required'?: boolean }) => React.ReactNode }> = ({ label, hint, error, required, children }) => {
  const id = useId();
  const hid = `${id}-h`; const eid = `${id}-e`;
  const describedBy = [hint ? hid : '', error ? eid : ''].filter(Boolean).join(' ') || undefined;
  return (
    <div className="flex flex-col gap-1 min-w-0">
      <label htmlFor={id} className="text-sm font-medium text-slate-800">{label}{required ? <span aria-hidden="true"> *</span> : null}</label>
      {children({ id, 'aria-describedby': describedBy, 'aria-invalid': error ? true : undefined, 'aria-required': required || undefined })}
      {hint && <span id={hid} className="text-xs text-slate-600">{hint}</span>}
      {error && <span id={eid} className="text-xs text-red-700">{error}</span>}
    </div>
  );
};

/** Shared control classes for raw inputs/selects/textareas. */
export const controlCls = 'w-full min-w-0 border border-slate-300 rounded-lg px-3 py-2 text-sm bg-white text-slate-900';

/** Neutral icon holder (replaces coloured icon tiles). */
export const IconTile: React.FC<{ children: React.ReactNode; className?: string }> = ({ children, className }) => (
  <span aria-hidden="true" className={cx('inline-flex items-center justify-center w-9 h-9 rounded-lg border border-slate-200 bg-white text-slate-700 shrink-0', className)}>{children}</span>
);

export { StatGrid, StatTile, type StatGridItem, type StatGridProps, type StatTone } from './StatGrid';
export { SyncStatusIndicator, type SyncStatusIndicatorProps, type SyncConnectionState } from './SyncStatusIndicator';
export { PatientVitalsTrend, type PatientVitalsTrendProps, type TimeRangeKey } from './PatientVitalsTrend';
export { Dialog, DialogActions, Field, FormModal, Modal, type DialogProps, type DialogSize } from './dialog';
