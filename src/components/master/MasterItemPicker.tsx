/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * MasterItemPicker: typeahead over the platform master catalogue for ONE type (drug, lab test, imaging, service).
 * ARIA 1.2 combobox (input + listbox): ArrowUp/Down move, Enter picks, Escape closes; results update as the person types (200 ms debounce,
 * 2+ characters). Each option shows the name, distinguishing detail, the synonym that matched, and the match quality.
 * The last option, "Not in list? Propose …", is the only way to keep free text; the caller must flag it as unmatched / pending review.
 */
import React, { useEffect, useId, useRef, useState } from 'react';
import { Plus, Search } from 'lucide-react';
import { Badge, type BadgeTone } from '../ui';
import { useDebouncedValue } from '../ui/list';
import { masterItemDetail, type MasterCandidate, type MasterCatalogueApi, type MasterItemType } from '../../api/masterCatalogueApi';
import { mcT, TYPE_LABEL_PLURAL } from '../../i18n/masterCatalogue';

export interface MasterItemPickerProps {
  api: Pick<MasterCatalogueApi, 'search'>;
  type: MasterItemType;
  onSelect: (c: MasterCandidate) => void;
  /** When given, the free-text "Propose" option is offered. The text is what the person typed. */
  onPropose?: (text: string) => void;
  /** Master item ids the facility already has: shown but not selectable. */
  takenIds?: ReadonlySet<string>;
  language?: string;
  label?: string;
  disabled?: boolean;
  /** Clear the box after a pick (default true). */
  clearOnSelect?: boolean;
  debounceMs?: number;
  /** Show the match score badge (off when results are not ranked, e.g. the platform list). */
  showScore?: boolean;
}

const MATCH_LABEL = { exact: 'Exact', synonym: 'Synonym', fuzzy: 'Close match' } as const;
export const scoreTone = (s: number): BadgeTone => (s >= 0.92 ? 'ok' : s >= 0.6 ? 'info' : 'warn');
export const pct = (s: number) => `${Math.round(Math.max(0, Math.min(1, s)) * 100)}%`;

export const MasterItemPicker: React.FC<MasterItemPickerProps> = ({
  api, type, onSelect, onPropose, takenIds, language = 'en', label, disabled, clearOnSelect = true, debounceMs = 200, showScore = true,
}) => {
  const t = mcT(language);
  const id = useId();
  const listId = `${id}-list`;
  const [text, setText] = useState('');
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(-1);
  const [results, setResults] = useState<MasterCandidate[]>([]);
  const [state, setState] = useState<'idle' | 'loading' | 'done' | 'error'>('idle');
  const q = useDebouncedValue(text.trim(), debounceMs);
  const seq = useRef(0);
  const [nonce, setNonce] = useState(0);
  const boxRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (q.length < 2) { setResults([]); setState('idle'); return; }
    const mine = ++seq.current;
    setState('loading');
    api.search({ type, q, limit: 10 }).then(
      (r) => { if (mine === seq.current) { setResults(r.items); setState('done'); setActive(r.items.length ? 0 : -1); } },
      () => { if (mine === seq.current) { setResults([]); setState('error'); } },
    );
  }, [api, type, q, nonce]);

  // Close when focus/clicks leave the widget.
  useEffect(() => {
    const onDown = (e: MouseEvent) => { if (boxRef.current && !boxRef.current.contains(e.target as Node)) setOpen(false); };
    document.addEventListener('mousedown', onDown);
    return () => document.removeEventListener('mousedown', onDown);
  }, []);

  const canPropose = !!onPropose && q.length >= 2 && (state === 'done' || state === 'error') && !results.some((r) => r.matchedOn === 'exact');
  const options = results.length + (canPropose ? 1 : 0);
  const showList = open && q.length >= 2 && text.trim().length >= 2;

  const pick = (i: number) => {
    if (i < results.length) {
      const c = results[i];
      if (takenIds?.has(c.item.id) || c.item.status !== 'active') return;
      onSelect(c);
    } else if (canPropose) onPropose!(text.trim());
    else return;
    if (clearOnSelect) { setText(''); setNonce((n) => n + 1); }
    setOpen(false); setActive(-1);
  };

  const onKey = (e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'ArrowDown') { e.preventDefault(); setOpen(true); setActive((a) => (options ? (a + 1) % options : -1)); }
    else if (e.key === 'ArrowUp') { e.preventDefault(); setOpen(true); setActive((a) => (options ? (a - 1 + options) % options : -1)); }
    else if (e.key === 'Enter') { if (showList && active >= 0) { e.preventDefault(); pick(active); } }
    else if (e.key === 'Escape') { if (open) { e.preventDefault(); setOpen(false); } else setText(''); }
  };

  const optId = (i: number) => `${id}-opt-${i}`;
  const inputLabel = label ?? `${t('Search the catalogue')}: ${t(TYPE_LABEL_PLURAL[type])}`;

  return (
    <div ref={boxRef} className="relative w-full" data-testid={`master-picker-${type}`}>
      <Search className="w-4 h-4 text-slate-400 absolute left-3 top-5 -translate-y-1/2 pointer-events-none" aria-hidden="true" />
      <input
        type="text" role="combobox" aria-label={inputLabel} aria-expanded={showList} aria-controls={listId} aria-autocomplete="list"
        aria-activedescendant={showList && active >= 0 ? optId(active) : undefined}
        value={text} disabled={disabled} placeholder={t('Type at least 2 letters')} autoComplete="off"
        onChange={(e) => { setText(e.target.value); setOpen(true); }}
        onFocus={() => setOpen(true)} onKeyDown={onKey}
        className="w-full h-10 pl-9 pr-3 rounded-lg border border-slate-300 bg-white text-sm text-slate-900 placeholder:text-slate-400 focus:outline-2 focus:outline-offset-1 focus:outline-teal-700 disabled:opacity-60"
      />
      <span className="sr-only" role="status" aria-live="polite">
        {state === 'loading' ? t('Searching…') : state === 'done' ? t('{n} results', { n: results.length }) : state === 'error' ? t('Search failed. Try again.') : ''}
      </span>
      {showList && (
        <ul id={listId} role="listbox" aria-label={inputLabel}
          className="absolute z-30 left-0 right-0 mt-1 rounded-xl border border-slate-200 bg-white shadow-lg py-1 text-sm">
          {state === 'loading' && results.length === 0 && <li className="px-3 py-2 text-slate-500" aria-disabled="true">{t('Searching…')}</li>}
          {state === 'error' && <li className="px-3 py-2 text-red-700" aria-disabled="true">{t('Search failed. Try again.')}</li>}
          {state === 'done' && results.length === 0 && <li className="px-3 py-2 text-slate-500" aria-disabled="true">{t('No match in the catalogue.')}</li>}
          {results.map((c, i) => {
            const taken = !!takenIds?.has(c.item.id);
            const inactive = c.item.status !== 'active';
            const detail = masterItemDetail(c.item);
            const syn = c.matchedOn === 'synonym' ? c.matchedText : '';
            return (
              <li key={c.item.id} id={optId(i)} role="option" aria-selected={i === active} aria-disabled={taken || inactive || undefined}
                onMouseDown={(e) => e.preventDefault()} onClick={() => pick(i)} onMouseEnter={() => setActive(i)}
                className={`px-3 py-2 min-h-11 flex items-start justify-between gap-3 ${taken || inactive ? 'cursor-not-allowed text-slate-400' : 'cursor-pointer'} ${i === active ? 'bg-slate-100' : ''}`}>
                <span className="min-w-0">
                  <span className={`block font-medium ${taken || inactive ? '' : 'text-slate-900'}`}>{c.item.name}</span>
                  {(detail || syn || c.item.synonyms.length > 0) && (
                    <span className="block text-xs text-slate-500 truncate">
                      {detail}
                      {syn ? `${detail ? ' · ' : ''}${t('Synonym')}: ${syn}` : c.item.synonyms.length ? `${detail ? ' · ' : ''}${t('Also known as')}: ${c.item.synonyms.slice(0, 3).join(', ')}` : ''}
                    </span>
                  )}
                </span>
                <span className="flex shrink-0 items-center gap-1.5">
                  {taken ? <Badge tone="neutral">{t('Already in your list')}</Badge>
                    : inactive ? <Badge tone="neutral">{t('Deprecated')}</Badge>
                    : showScore && <Badge tone={scoreTone(c.score)}><span className="tabular-nums">{pct(c.score)}</span> · {t(MATCH_LABEL[c.matchedOn])}</Badge>}
                </span>
              </li>
            );
          })}
          {canPropose && (
            <li id={optId(results.length)} role="option" aria-selected={active === results.length}
              onMouseDown={(e) => e.preventDefault()} onClick={() => pick(results.length)} onMouseEnter={() => setActive(results.length)}
              data-testid="master-picker-propose"
              className={`px-3 py-2 min-h-11 flex items-center justify-between gap-3 cursor-pointer border-t border-slate-200/70 ${active === results.length ? 'bg-slate-100' : ''}`}>
              <span className="flex items-center gap-2 text-slate-800"><Plus className="w-4 h-4" aria-hidden="true" />{t('Not in list? Propose “{q}”', { q: text.trim() })}</span>
              <Badge tone="warn">{t('Unmatched')}</Badge>
            </li>
          )}
        </ul>
      )}
    </div>
  );
};

/** Badge for a facility item's link to the master catalogue. */
export const MasterStatusBadge: React.FC<{ status?: string | null; language?: string }> = ({ status, language }) => {
  const t = mcT(language);
  if (status === 'linked') return <Badge tone="ok">{t('Linked')}</Badge>;
  if (status === 'pending_review') return <Badge tone="info">{t('Pending review')}</Badge>;
  return <Badge tone="warn">{t('Unmatched')}</Badge>;
};
