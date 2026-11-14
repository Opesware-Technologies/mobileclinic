/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * API-mode only panel of the pharmacy stock screen: server summary, open shortfalls (resolve) and per-lot movements.
 * Server-owned numbers are shown as returned; nothing is recomputed or written to the offline store here.
 */
import React, { useEffect, useState } from 'react';
import { toProblemInfo } from '../api/apiCommon';
import type { PharmacyStockApi, StockViewItem } from '../api/pharmacyStockSource';
import type { StockMovementPage, StockShortfall, StockSummary } from '../api/pharmacyStockApi';

interface Props { api: PharmacyStockApi; items: StockViewItem[]; refreshKey: number; onChanged: () => void }

export const PharmacyStockApiPanel: React.FC<Props> = ({ api, items, refreshKey, onChanged }) => {
  const [summary, setSummary] = useState<StockSummary | null>(null);
  const [shortfalls, setShortfalls] = useState<StockShortfall[]>([]);
  const [readError, setReadError] = useState<string | null>(null);
  const [writeError, setWriteError] = useState<string | null>(null);
  const [resolution, setResolution] = useState<Record<string, string>>({});
  const [lotId, setLotId] = useState('');
  const [movements, setMovements] = useState<StockMovementPage | null>(null);

  useEffect(() => {
    let live = true;
    Promise.all([api.getStockSummary('current'), api.listStockShortfalls({ status: 'open', limit: 100 })]).then(
      ([s, sf]) => { if (live) { setSummary(s); setShortfalls(sf.items); setReadError(null); } },
      (e) => { if (live) setReadError(`Could not load the stock summary or shortfalls from the server: ${toProblemInfo(e).message}`); },
    );
    return () => { live = false; };
  }, [api, refreshKey]);

  useEffect(() => {
    if (!lotId) { setMovements(null); return; }
    let live = true;
    api.listStockMovements(lotId, { limit: 50 }).then(
      (m) => { if (live) { setMovements(m); setReadError(null); } },
      (e) => { if (live) setReadError(`Could not load movements from the server: ${toProblemInfo(e).message}`); },
    );
    return () => { live = false; };
  }, [api, lotId, refreshKey]);

  const resolve = async (id: string) => {
    const text = (resolution[id] ?? '').trim();
    if (!text) { setWriteError('Enter how the shortfall was resolved before saving.'); return; }
    try {
      await api.resolveStockShortfall(id, { resolution: text });
      setWriteError(null);
      onChanged();
    } catch (e) {
      setWriteError(`Shortfall not resolved: ${toProblemInfo(e).message}`);
    }
  };

  return (
    <section aria-label="Server stock summary" className="bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 space-y-4 text-xs">
      <p className="text-[11px] text-slate-500">
        Server mode: stock is deducted by the server when the encounter dispensing event is processed, not from this screen.
      </p>
      {readError && <div role="alert" className="p-3 rounded-lg bg-amber-50 text-amber-800 border border-amber-200 font-semibold">{readError}</div>}
      {writeError && <div role="alert" className="p-3 rounded-lg bg-rose-50 text-rose-800 border border-rose-200 font-semibold">{writeError}</div>}
      {summary && (
        <div className="grid grid-cols-3 gap-3" data-testid="stock-summary">
          <div><span className="block text-slate-500">Lots</span><b className="text-lg">{summary.lots}</b></div>
          <div><span className="block text-slate-500">Total units</span><b className="text-lg">{summary.totalUnits}</b></div>
          <div><span className="block text-slate-500">Low-stock lots</span><b className="text-lg">{summary.lowStockLots}</b></div>
        </div>
      )}
      <div>
        <h3 className="font-bold text-sm mb-2">Open stock shortfalls ({shortfalls.length})</h3>
        {shortfalls.length === 0 ? <p className="text-slate-400">No open shortfalls.</p> : (
          <ul className="space-y-2">
            {shortfalls.map((s) => (
              <li key={s.id} className="p-3 rounded-lg border border-rose-200 bg-rose-50/40 space-y-1">
                <div><b>{s.medicationRef}</b> (ref {s.reference}): requested {s.requested}, deducted {s.deducted}, missing {s.missing}</div>
                <div className="text-slate-500">{s.reason}</div>
                <div className="flex gap-2">
                  <input aria-label={`Resolution for ${s.id}`} value={resolution[s.id] ?? ''} onChange={(e) => setResolution({ ...resolution, [s.id]: e.target.value })}
                    placeholder="How was it resolved?" className="flex-1 px-2 py-1 rounded border border-slate-200 text-xs" />
                  <button type="button" onClick={() => resolve(s.id)} className="px-3 py-1 rounded bg-teal-600 text-white font-semibold">Resolve</button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </div>
      <div>
        <h3 className="font-bold text-sm mb-2">Lot movements</h3>
        <select aria-label="Lot for movements" value={lotId} onChange={(e) => setLotId(e.target.value)} className="px-2 py-1 rounded border border-slate-200 text-xs">
          <option value="">Select a lot</option>
          {items.map((i) => <option key={i.id} value={i.id}>{i.name} / {i.batchNumber}</option>)}
        </select>
        {movements && (
          <table className="w-full mt-2 text-left">
            <thead><tr className="text-slate-500"><th>When</th><th>Kind</th><th>Qty</th><th>Balance</th><th>Reference</th><th>Actor</th></tr></thead>
            <tbody>
              {movements.items.map((m) => (
                <tr key={m.id} className={m.expiredLot ? 'text-rose-600' : ''}>
                  <td>{new Date(m.occurredAt).toLocaleString()}</td><td>{m.kind}{m.expiredLot ? ' (expired lot)' : ''}</td><td>{m.quantity}</td><td>{m.balanceAfter}</td><td>{m.reference ?? ''}</td><td>{m.actor}</td>
                </tr>
              ))}
              {movements.items.length === 0 && <tr><td colSpan={6} className="text-slate-400">No movements.</td></tr>}
            </tbody>
          </table>
        )}
      </div>
    </section>
  );
};
