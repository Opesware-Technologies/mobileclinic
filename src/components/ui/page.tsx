/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria UI kit, page layout: the pieces every work screen is built from, in this order:
 *
 *   <Page>
 *     <PageHeader title subtitle actions />          (ui/index)  one title, one primary action
 *     <StatGrid><StatTile .../></StatGrid>           the 3-5 numbers that matter, optional
 *     <Segmented ... />                              sub-views of the screen, optional
 *     <Panel>
 *       <Toolbar><SearchInput/> filters... </Toolbar>
 *       <Table>...</Table>                           (ui/index)
 *       <Pagination />                               (ui/list)
 *     </Panel>
 *   </Page>
 *
 * See docs/UI_STYLE_GUIDE.md for the rules (type scale, colour, spacing, wording).
 */
import React, { useId } from 'react';
import type { LucideIcon } from 'lucide-react';

const cx = (...parts: Array<string | false | null | undefined>) => parts.filter(Boolean).join(' ');

/** Outer wrapper of a screen: consistent width and breathing room at every breakpoint. */
export const Page: React.FC<React.HTMLAttributes<HTMLDivElement> & { narrow?: boolean }> = ({ narrow, className, children, ...rest }) => (
  <div {...rest} className={cx('w-full mx-auto p-4 sm:p-6 lg:p-8 space-y-6', narrow ? 'max-w-4xl' : 'max-w-[1600px]', className)}>{children}</div>
);

/** Frosted surface for a block of content (a table with its toolbar, a form, a detail view). */
export const Panel: React.FC<React.HTMLAttributes<HTMLElement> & { title?: string; actions?: React.ReactNode; padded?: boolean }> = ({
  title, actions, padded = true, className, children, ...rest
}) => {
  const id = useId();
  return (
    <section {...rest} aria-labelledby={title ? id : undefined} className={cx('glass rounded-2xl min-w-0', padded && 'p-4 sm:p-5', className)}>
      {(title || actions) && (
        <div className={cx('flex flex-wrap items-center justify-between gap-3', padded ? 'mb-4' : 'p-4 sm:p-5 pb-0')}>
          {title && <h2 id={id} className="text-base font-semibold text-slate-900">{title}</h2>}
          {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
        </div>
      )}
      {children}
    </section>
  );
};

export type StatTone = 'neutral' | 'ok' | 'warn' | 'danger' | 'info';
const statValue: Record<StatTone, string> = {
  neutral: 'text-slate-900', ok: 'text-emerald-700', warn: 'text-amber-700', danger: 'text-red-700', info: 'text-[#1d4f91]',
};
const statChip: Record<StatTone, string> = {
  neutral: 'bg-slate-100 text-slate-600', ok: 'bg-emerald-50 text-emerald-700', warn: 'bg-amber-50 text-amber-700',
  danger: 'bg-red-50 text-red-700', info: 'bg-[#1d4f91]/10 text-[#1d4f91]',
};

/** One key number: label, value, optional hint and icon. Colour only when the number is a status (overdue, critical, paid). */
export const StatTile: React.FC<{
  label: string; value: React.ReactNode; hint?: string; icon?: LucideIcon; tone?: StatTone; onClick?: () => void; testId?: string;
}> = ({ label, value, hint, icon: Icon, tone = 'neutral', onClick, testId }) => {
  const body = (
    <>
      <div className="flex items-start justify-between gap-3">
        <span className="text-sm font-medium text-slate-600">{label}</span>
        {Icon && (
          <span aria-hidden="true" className={cx('w-9 h-9 shrink-0 rounded-xl inline-flex items-center justify-center', statChip[tone])}>
            <Icon className="w-[18px] h-[18px]" strokeWidth={1.75} />
          </span>
        )}
      </div>
      <div className={cx('mt-2 text-3xl leading-none font-semibold tracking-tight tabular-nums', statValue[tone])}>{value}</div>
      {hint && <div className="mt-2 text-xs text-slate-500">{hint}</div>}
    </>
  );
  const cls = 'glass rounded-2xl p-4 sm:p-5 min-w-0 text-left';
  return onClick
    ? <button type="button" data-testid={testId} onClick={onClick} className={cx(cls, 'w-full cursor-pointer hover:border-[#1d4f91]/50 transition-colors')}>{body}</button>
    : <div data-testid={testId} className={cls}>{body}</div>;
};

/** Row of stat tiles: exported from dedicated StatGrid module (supports declarative items or StatTile children). */
export { StatGrid, type StatGridItem, type StatGridProps } from './StatGrid';

/** Search and filters above a list: search grows, filters keep their width, wraps cleanly on phones. */
export const Toolbar: React.FC<{ children: React.ReactNode; className?: string }> = ({ children, className }) => (
  <div className={cx('flex flex-wrap items-center gap-2 sm:gap-3 mb-4 [&>*:first-child]:flex-1 [&>*:first-child]:min-w-56 [&_select]:h-10 [&_select]:rounded-lg [&_select]:px-2 [&_select]:text-sm', className)}>
    {children}
  </div>
);

/** Sub-views of one screen (not navigation between screens): a segmented control, scrollable sideways on phones. */
export function Segmented<T extends string>({ value, onChange, options, label, className }: {
  value: T; onChange: (v: T) => void; options: ReadonlyArray<{ value: T; label: string; count?: number }>; label: string; className?: string;
}) {
  return (
    <div role="tablist" aria-label={label} className={cx('inline-flex max-w-full overflow-x-auto rounded-xl border border-slate-200/80 bg-white/60 p-1 gap-1', className)}>
      {options.map((o) => {
        const on = o.value === value;
        return (
          <button
            key={o.value}
            type="button"
            role="tab"
            aria-selected={on}
            onClick={() => onChange(o.value)}
            className={cx('min-h-9 px-3 rounded-lg text-sm whitespace-nowrap transition-colors cursor-pointer inline-flex items-center gap-2',
              on ? 'bg-[#1d4f91] text-white font-semibold' : 'text-slate-700 font-medium hover:bg-white')}
          >
            {o.label}
            {typeof o.count === 'number' && (
              <span className={cx('rounded-full px-1.5 text-xs tabular-nums', on ? 'bg-white/20 text-white' : 'bg-slate-100 text-slate-600')}>{o.count}</span>
            )}
          </button>
        );
      })}
    </div>
  );
}

export { Dialog, DialogActions, Field, FormModal, Modal, type DialogProps, type DialogSize } from './dialog';
