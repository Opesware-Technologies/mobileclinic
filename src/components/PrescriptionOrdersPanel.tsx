/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Pharmacy dispensing from prescription orders (server mode only, flag api.orders_medication ON):
 * verify -> dispense (partial allowed, FEFO lot shown as the server's recommendation) -> returns. Stock is deducted by the server only.
 * Every change sends If-Match (order version); dispense/return reuse one Idempotency-Key while the same form is retried.
 * Only the pharmacist role may verify/dispense (the server enforces it; a 403 is shown as a readable message).
 * Flag OFF: renders nothing, the offline screens keep working.
 */
import React, { useCallback, useEffect, useRef, useState } from 'react';
import { useModuleApi } from '../api/moduleSource';
import { toProblemInfo, collectAll, newIdempotencyKey } from '../api/apiCommon';
import {
  createDispensingApi, remainingOf, returnableOf, canVerify, canDispense,
  type DispensingApi, type PrescriptionOrder, type PrescriptionDispenseOutcome, type StockFefoRecommendation,
} from '../api/dispensingApi';

const FR: Record<string, string> = {
  'Prescriptions to dispense': 'Ordonnances à dispenser',
  'Refresh': 'Actualiser',
  'Loading…': 'Chargement…',
  'No prescription waiting.': 'Aucune ordonnance en attente.',
  'Patient': 'Patient',
  'State': 'État',
  'Verify': 'Valider',
  'Reject': 'Refuser',
  'Dispense': 'Dispenser',
  'Return': 'Retour',
  'Reason': 'Motif',
  'Quantity': 'Quantité',
  'Left': 'Reste',
  'Dispensed': 'Dispensé',
  'Returned': 'Retourné',
  'Recommended lot (FEFO)': 'Lot recommandé (FEFO)',
  'no valid lot in stock': 'aucun lot valide en stock',
  'expires': 'expire',
  'Confirm dispense': 'Confirmer la dispensation',
  'Confirm return': 'Confirmer le retour',
  'Cancel': 'Annuler',
  'Working…': 'En cours…',
  'Only a pharmacist can verify or dispense. The server refused (403); nothing was changed.': 'Seul un pharmacien peut valider ou dispenser. Le serveur a refusé (403) ; rien n’a été modifié.',
  'Someone else changed this prescription. It was reloaded; check it and try again.': 'Quelqu’un d’autre a modifié cette ordonnance. Elle a été rechargée ; vérifiez puis réessayez.',
  'Already done earlier: nothing changed.': 'Déjà fait auparavant : rien n’a changé.',
  'Supplied {n} unit(s); stock deducted by the server.': '{n} unité(s) délivrée(s) ; stock déduit par le serveur.',
  'Supplied {n} unit(s); {m} could not be supplied (stock shortfall recorded).': '{n} unité(s) délivrée(s) ; {m} non délivrée(s) (rupture enregistrée).',
  'Returned {n} unit(s) to stock.': '{n} unité(s) remise(s) en stock.',
  'Verified.': 'Validée.',
  'Rejected.': 'Refusée.',
  'A reason is required.': 'Un motif est obligatoire.',
  'ordered': 'prescrite',
  'pharmacist_verified': 'validée',
  'partially_dispensed': 'partiellement dispensée',
  'dispensed': 'dispensée',
  'cancelled': 'annulée',
  'rejected': 'refusée',
};
export const PRESCRIPTION_PANEL_FR_KEYS = Object.keys(FR);

type Mode = { kind: 'dispense' | 'return' | 'reject'; orderId: string } | null;

export const PrescriptionOrdersPanel: React.FC<{ language?: string }> = ({ language = 'en' }) => {
  const t = useCallback((s: string) => (language === 'fr' ? FR[s] ?? s : s), [language]);
  const api = useModuleApi('orders_medication', createDispensingApi);
  const [orders, setOrders] = useState<PrescriptionOrder[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const [tick, setTick] = useState(0);
  const [mode, setMode] = useState<Mode>(null);

  useEffect(() => {
    if (!api) return;
    let live = true;
    const states = ['ordered', 'pharmacist_verified', 'partially_dispensed', 'dispensed'] as const;
    Promise.all(states.map((state) => collectAll((cursor) => api.listOrders({ state, cursor, limit: 100 }), 5)))
      .then((lists) => { if (live) { setOrders(lists.flat()); } }, (e) => { if (live) setError(toProblemInfo(e).message); });
    return () => { live = false; };
  }, [api, tick]);

  const reload = () => setTick((n) => n + 1);

  const act = async (id: string, fn: () => Promise<string>) => {
    setBusy(id); setError(null); setNotice(null);
    try { setNotice(await fn()); setMode(null); reload(); }
    catch (e) {
      const p = toProblemInfo(e);
      if (p.kind === 'forbidden') setError(t('Only a pharmacist can verify or dispense. The server refused (403); nothing was changed.'));
      else if (p.status === 412 || p.kind === 'conflict') { setError(t('Someone else changed this prescription. It was reloaded; check it and try again.')); reload(); }
      else setError(p.message);
    } finally { setBusy(null); }
  };

  if (!api) return null;

  return (
    <section className="space-y-3 text-sm" aria-labelledby="rx-orders-title" data-testid="prescription-orders">
      <header className="flex flex-wrap items-center gap-2">
        <h2 id="rx-orders-title" className="text-base font-bold text-slate-900">{t('Prescriptions to dispense')}</h2>
        <button type="button" onClick={reload} className="ml-auto px-3 py-1.5 border border-slate-300 rounded-lg text-sm font-semibold">{t('Refresh')}</button>
      </header>
      {error && <div role="alert" className="p-3 rounded-lg border border-red-300 text-red-800">{error}</div>}
      {notice && <div role="status" className="p-3 rounded-lg border border-emerald-300 text-emerald-800">{notice}</div>}
      {orders === null && !error && <p className="text-slate-600">{t('Loading…')}</p>}
      {orders && orders.length === 0 && <p className="text-slate-600">{t('No prescription waiting.')}</p>}
      <ul className="space-y-3">
        {(orders ?? []).map((o) => (
          <li key={o.id} className="border border-slate-200 rounded-xl p-3 bg-white space-y-2" data-testid="rx-order">
            <div className="flex flex-wrap items-center gap-2">
              <span className="font-semibold">{t('Patient')}: {o.patientId}</span>
              <span className="text-xs font-semibold text-slate-700 border border-slate-300 rounded px-1.5 py-0.5">{t(o.state)}</span>
              <span className="ml-auto flex flex-wrap gap-2">
                {canVerify(o) && (
                  <>
                    <button type="button" disabled={busy === o.id} onClick={() => act(o.id, async () => { await api.verify(o.id, o.version); return t('Verified.'); })}
                      className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-sm font-semibold disabled:opacity-60">{busy === o.id ? t('Working…') : t('Verify')}</button>
                    <button type="button" onClick={() => setMode({ kind: 'reject', orderId: o.id })} className="px-3 py-1.5 rounded-lg border border-slate-300 text-sm">{t('Reject')}</button>
                  </>
                )}
                {canDispense(o) && (
                  <button type="button" onClick={() => setMode({ kind: 'dispense', orderId: o.id })} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-sm font-semibold">{t('Dispense')}</button>
                )}
                {o.lines.some((l) => returnableOf(l) > 0) && (
                  <button type="button" onClick={() => setMode({ kind: 'return', orderId: o.id })} className="px-3 py-1.5 rounded-lg border border-slate-300 text-sm">{t('Return')}</button>
                )}
              </span>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead><tr className="text-xs text-slate-600">
                  <th scope="col" className="p-1">#</th><th scope="col" className="p-1">Medication</th>
                  <th scope="col" className="p-1">{t('Left')}</th><th scope="col" className="p-1">{t('Dispensed')}</th><th scope="col" className="p-1">{t('Returned')}</th>
                </tr></thead>
                <tbody>{o.lines.map((l) => (
                  <tr key={l.lineNo} className="border-t border-slate-100">
                    <td className="p-1">{l.lineNo}</td>
                    <td className="p-1">{l.medicationName}{l.dosage ? ` · ${l.dosage}` : ''}{l.frequency ? ` · ${l.frequency}` : ''}</td>
                    <td className="p-1 tabular-nums">{remainingOf(l)}</td><td className="p-1 tabular-nums">{l.quantityDispensed}</td><td className="p-1 tabular-nums">{l.quantityReturned}</td>
                  </tr>
                ))}</tbody>
              </table>
            </div>
            {mode?.orderId === o.id && mode.kind === 'reject' && (
              <RejectForm t={t} busy={busy === o.id} onCancel={() => setMode(null)}
                onSubmit={(reason) => act(o.id, async () => { await api.reject(o.id, o.version, reason); return t('Rejected.'); })} />
            )}
            {mode?.orderId === o.id && mode.kind !== 'reject' && (
              <QuantityForm api={api} order={o} kind={mode.kind} t={t} busy={busy === o.id} onCancel={() => setMode(null)}
                onSubmit={(fn) => act(o.id, fn)} />
            )}
          </li>
        ))}
      </ul>
    </section>
  );
};

const RejectForm: React.FC<{ t: (s: string) => string; busy: boolean; onCancel: () => void; onSubmit: (reason: string) => void }> = ({ t, busy, onCancel, onSubmit }) => {
  const [reason, setReason] = useState('');
  const [err, setErr] = useState<string | null>(null);
  return (
    <form className="space-y-2" onSubmit={(e) => { e.preventDefault(); if (!reason.trim()) { setErr(t('A reason is required.')); return; } onSubmit(reason.trim()); }}>
      <label className="block text-sm font-semibold">{t('Reason')}
        <input value={reason} onChange={(e) => setReason(e.target.value)} className="mt-1 w-full border border-slate-300 rounded-lg px-2 py-1.5 text-sm" />
      </label>
      {err && <p role="alert" className="text-sm text-red-800">{err}</p>}
      <div className="flex gap-2">
        <button type="submit" disabled={busy} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-sm font-semibold disabled:opacity-60">{busy ? t('Working…') : t('Reject')}</button>
        <button type="button" onClick={onCancel} className="px-3 py-1.5 rounded-lg border border-slate-300 text-sm">{t('Cancel')}</button>
      </div>
    </form>
  );
};

export function outcomeText(r: PrescriptionDispenseOutcome, kind: 'dispense' | 'return', t: (s: string) => string): string {
  if (r.replay) return t('Already done earlier: nothing changed.');
  const n = r.dispensings.reduce((a, d) => a + d.quantity, 0);
  if (kind === 'return') return t('Returned {n} unit(s) to stock.').replace('{n}', String(n));
  return r.missing > 0
    ? t('Supplied {n} unit(s); {m} could not be supplied (stock shortfall recorded).').replace('{n}', String(n)).replace('{m}', String(r.missing))
    : t('Supplied {n} unit(s); stock deducted by the server.').replace('{n}', String(n));
}

const QuantityForm: React.FC<{
  api: DispensingApi; order: PrescriptionOrder; kind: 'dispense' | 'return'; t: (s: string) => string; busy: boolean;
  onCancel: () => void; onSubmit: (fn: () => Promise<string>) => void;
}> = ({ api, order, kind, t, busy, onCancel, onSubmit }) => {
  const lines = order.lines.filter((l) => (kind === 'dispense' ? remainingOf(l) : returnableOf(l)) > 0);
  const [qty, setQty] = useState<Record<number, number>>(() => Object.fromEntries(lines.map((l) => [l.lineNo, kind === 'dispense' ? remainingOf(l) : 0])));
  const [reason, setReason] = useState('');
  const [err, setErr] = useState<string | null>(null);
  const [fefo, setFefo] = useState<Record<number, StockFefoRecommendation | null>>({});
  const key = useRef<{ fp: string; key: string } | null>(null);

  useEffect(() => {
    if (kind !== 'dispense') return;
    let live = true;
    for (const l of lines) {
      api.fefoRecommendation(l.medicationId).then((r) => { if (live) setFefo((f) => ({ ...f, [l.lineNo]: r })); }, () => { if (live) setFefo((f) => ({ ...f, [l.lineNo]: null })); });
    }
    return () => { live = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [api, order.id, kind]);

  const submit = (e: React.FormEvent) => {
    e.preventDefault();
    const items = lines.map((l) => ({ lineNo: l.lineNo, quantity: Math.floor(qty[l.lineNo] || 0) })).filter((i) => i.quantity > 0);
    if (items.length === 0) return;
    if (kind === 'return' && !reason.trim()) { setErr(t('A reason is required.')); return; }
    const body = kind === 'dispense' ? { items } : { items: items.map((i) => ({ ...i, reason: reason.trim() })) };
    const fp = JSON.stringify([order.id, order.version, body]);
    if (!key.current || key.current.fp !== fp) key.current = { fp, key: newIdempotencyKey() };
    const k = key.current.key;
    onSubmit(async () => {
      const r = kind === 'dispense' ? await api.dispense(order.id, order.version, body, k) : await api.returns(order.id, order.version, body as never, k);
      return outcomeText(r, kind, t);
    });
  };

  return (
    <form className="space-y-2 border-t border-slate-200 pt-2" onSubmit={submit} data-testid={`rx-${kind}-form`}>
      {lines.map((l) => {
        const max = kind === 'dispense' ? remainingOf(l) : returnableOf(l);
        const rec = fefo[l.lineNo];
        return (
          <div key={l.lineNo} className="flex flex-wrap items-end gap-3">
            <label className="text-sm font-semibold">{l.medicationName} — {t('Quantity')} (≤ {max})
              <input type="number" min={0} max={max} value={qty[l.lineNo] ?? 0} aria-label={`${t('Quantity')} ${l.medicationName}`}
                onChange={(e) => setQty((q) => ({ ...q, [l.lineNo]: Math.min(max, Math.max(0, Number(e.target.value))) }))}
                className="mt-1 block w-28 border border-slate-300 rounded-lg px-2 py-1.5 text-sm" />
            </label>
            {kind === 'dispense' && rec !== undefined && (
              <span className="text-sm text-slate-700" data-testid="fefo-lot">
                {t('Recommended lot (FEFO)')}: {rec?.recommended ? `${rec.recommended.batchNumber}${rec.recommended.expiryDate ? ` · ${t('expires')} ${rec.recommended.expiryDate}` : ''}` : t('no valid lot in stock')}
              </span>
            )}
          </div>
        );
      })}
      {kind === 'return' && (
        <label className="block text-sm font-semibold">{t('Reason')}
          <input value={reason} onChange={(e) => setReason(e.target.value)} className="mt-1 w-full border border-slate-300 rounded-lg px-2 py-1.5 text-sm" />
        </label>
      )}
      {err && <p role="alert" className="text-sm text-red-800">{err}</p>}
      <div className="flex gap-2">
        <button type="submit" disabled={busy} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-sm font-semibold disabled:opacity-60">
          {busy ? t('Working…') : kind === 'dispense' ? t('Confirm dispense') : t('Confirm return')}
        </button>
        <button type="button" onClick={onCancel} className="px-3 py-1.5 rounded-lg border border-slate-300 text-sm">{t('Cancel')}</button>
      </div>
    </form>
  );
};
