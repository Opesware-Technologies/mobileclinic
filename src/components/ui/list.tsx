/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria UI kit, lists: search-as-you-type, client-side pagination and the bar that goes with it.
 * Every screen that renders a list of records uses these instead of an unbounded scroll area:
 *
 *   const [query, setQuery] = useState('');
 *   const q = useDebouncedValue(query);                         // filter with q, not query
 *   const rows = useMemo(() => all.filter(matches(q)), [all, q]);
 *   const pg = usePagination(rows, { pageSize: 20, resetKey: q });
 *   <SearchInput value={query} onChange={setQuery} label="Search patients" />
 *   {pg.pageItems.map(...)}
 *   <Pagination {...pg.bar} language={language} />
 */
import React, { useEffect, useId, useMemo, useState } from 'react';
import { ChevronLeft, ChevronRight, Search, X } from 'lucide-react';

const cx = (...parts: Array<string | false | null | undefined>) => parts.filter(Boolean).join(' ');

/** The value, delayed until typing pauses, so filtering does not run on every keystroke. */
export function useDebouncedValue<T>(value: T, delayMs = 200): T {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const id = setTimeout(() => setDebounced(value), delayMs);
    return () => clearTimeout(id);
  }, [value, delayMs]);
  return debounced;
}

export const PAGE_SIZES = [10, 20, 50] as const;

export interface PaginationBarProps {
  page: number;
  pageCount: number;
  pageSize: number;
  total: number;
  from: number;
  to: number;
  onPageChange: (page: number) => void;
  onPageSizeChange: (size: number) => void;
}

export interface PaginationState<T> {
  /** The rows of the current page. */
  pageItems: T[];
  page: number;
  pageCount: number;
  setPage: (page: number) => void;
  /** Spread onto <Pagination>. */
  bar: PaginationBarProps;
}

/**
 * Client-side pagination over an already filtered and sorted list.
 * `resetKey`: when it changes (search text, a filter, the sort), the list goes back to page 1.
 */
export function usePagination<T>(items: readonly T[], opts: { pageSize?: number; resetKey?: unknown } = {}): PaginationState<T> {
  const [pageSize, setPageSize] = useState(opts.pageSize ?? 20);
  const [page, setPageRaw] = useState(1);
  const total = items.length;
  const pageCount = Math.max(1, Math.ceil(total / pageSize));
  const current = Math.min(page, pageCount);

  useEffect(() => { setPageRaw(1); }, [opts.resetKey, pageSize]);

  const pageItems = useMemo(() => items.slice((current - 1) * pageSize, current * pageSize), [items, current, pageSize]);
  const setPage = (p: number) => setPageRaw(Math.min(Math.max(1, p), pageCount));
  const from = total === 0 ? 0 : (current - 1) * pageSize + 1;
  const to = Math.min(current * pageSize, total);

  return {
    pageItems,
    page: current,
    pageCount,
    setPage,
    bar: { page: current, pageCount, pageSize, total, from, to, onPageChange: setPage, onPageSizeChange: setPageSize },
  };
}

const BAR_COPY = {
  en: { of: 'of', rows: 'Rows per page', prev: 'Previous page', next: 'Next page', page: 'Page', none: 'No results' },
  fr: { of: 'sur', rows: 'Lignes par page', prev: 'Page précédente', next: 'Page suivante', page: 'Page', none: 'Aucun résultat' },
};

/** "1–20 of 134", rows-per-page and previous/next. Renders nothing when everything fits on one page of the smallest size. */
export const Pagination: React.FC<PaginationBarProps & { language?: string; className?: string }> = ({
  page, pageCount, pageSize, total, from, to, onPageChange, onPageSizeChange, language, className,
}) => {
  const t = BAR_COPY[language === 'fr' ? 'fr' : 'en'];
  const sizeId = useId();
  if (total <= PAGE_SIZES[0]) return null;
  const navBtn =
    'w-10 h-10 inline-flex items-center justify-center rounded-lg border border-slate-300 bg-white text-slate-700 hover:bg-slate-50 ' +
    'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 transition-colors cursor-pointer ' +
    'disabled:opacity-40 disabled:cursor-not-allowed';
  return (
    <nav aria-label="Pagination" data-testid="pagination" className={cx('no-print flex flex-wrap items-center justify-between gap-3 pt-3 text-sm text-slate-600', className)}>
      <span aria-live="polite" data-testid="pagination-range">
        {total === 0 ? t.none : <>{from}–{to} {t.of} {total}</>}
      </span>
      <div className="flex items-center gap-3">
        <label htmlFor={sizeId} className="hidden sm:inline">{t.rows}</label>
        <select
          id={sizeId}
          value={pageSize}
          onChange={(e) => onPageSizeChange(Number(e.target.value))}
          aria-label={t.rows}
          className="h-10 px-2 rounded-lg border border-slate-300 bg-white text-sm text-slate-800 cursor-pointer"
        >
          {PAGE_SIZES.map((n) => <option key={n} value={n}>{n}</option>)}
        </select>
        <div className="flex items-center gap-2">
          <button type="button" className={navBtn} onClick={() => onPageChange(page - 1)} disabled={page <= 1} aria-label={t.prev}>
            <ChevronLeft className="w-4 h-4" aria-hidden="true" />
          </button>
          <span className="whitespace-nowrap">{t.page} {page} / {pageCount}</span>
          <button type="button" className={navBtn} onClick={() => onPageChange(page + 1)} disabled={page >= pageCount} aria-label={t.next}>
            <ChevronRight className="w-4 h-4" aria-hidden="true" />
          </button>
        </div>
      </div>
    </nav>
  );
};

/** Search box with a clear button. Pair with useDebouncedValue so results update as the person types. */
export const SearchInput: React.FC<{
  value: string;
  onChange: (value: string) => void;
  label: string;
  placeholder?: string;
  className?: string;
}> = ({ value, onChange, label, placeholder, className }) => (
  <div className={cx('relative w-full', className)}>
    <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" aria-hidden="true" />
    <input
      type="search"
      value={value}
      onChange={(e) => onChange(e.target.value)}
      aria-label={label}
      placeholder={placeholder ?? label}
      className="w-full h-10 pl-9 pr-9 rounded-lg border border-slate-300 bg-white text-sm text-slate-900 placeholder:text-slate-400 focus:outline-2 focus:outline-offset-1 focus:outline-teal-700 [&::-webkit-search-cancel-button]:hidden"
    />
    {value && (
      <button
        type="button"
        onClick={() => onChange('')}
        aria-label="Clear search"
        className="absolute right-1 top-1/2 -translate-y-1/2 w-8 h-8 inline-flex items-center justify-center rounded-md text-slate-500 hover:bg-slate-100 cursor-pointer"
      >
        <X className="w-4 h-4" aria-hidden="true" />
      </button>
    )}
  </div>
);
