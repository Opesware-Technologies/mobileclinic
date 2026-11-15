/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * API-mode only panels of the pharmacy screen: server prescription-order lifecycle and FEFO stock (recommendation, dispense, lot status).
 * State, quantities, shortfalls and billing flags are shown exactly as the server returns them; failed writes are shown and never fall
 * back to the offline engine. Retrying the same action reuses its Idempotency-Key. Missing values read "Not recorded".
 */
import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { newIdempotencyKey, toProblemInfo, type Client } from '../api/apiCommon';
import { createPrescriptionOrdersApi, type PrescriptionOrder, type StockFefoRecommendation } from '../api/prescriptionOrdersApi';
import type { StockViewItem } from '../api/pharmacyStockSource';
import { rxT } from '../i18n/pharmacyRx';

interface Props { client: Client; items: StockViewItem[]; language: string; refreshKey: number; onChanged: () => void }
const STATES = ['ordered', 'pharmacist_verified', 'partially_dispensed', 'dispensed', 'cancelled', 'rejected'];
const box = 'bg-white dark:bg-slate-900 rounded-2xl border border-slate-200 dark:border-slate-800 p-5 space-y-3 text-xs';
const inp = 'px-2 py-1 rounded border border-slate-200 text-xs';
const btn = 'px-3 py-1 rounded bg-teal-600 text-white font-semibold';

/** One Idempotency-Key per distinct payload; the same payload retried reuses it. */
function useKeys() {
  const m = useRef(new Map<string, string>());
  return {
    get: (fp: string) => { if (!m.current.has(fp)) m.current.set(fp, newIdempotencyKey()); return m.current.get(fp)!; },
    done: (fp: string) => { m.current.delete(fp); },
  };
}

export const PrescriptionOrdersPanel: React.FC<Props> = ({ client, items, language, refreshKey, onChanged }) => {
  const t = rxT(language);
  const api = useMemo(() => createPrescriptionOrdersApi(client), [client]);
  const keys = useKeys();
  const [state, setState] = useState('');
  const [orders, setOrders] = useState<PrescriptionOrder[]>([]);
  const [readError, setReadError] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [tick, setTick] = useState(0);
  const [reason, setReason] = useState<Record<string, string>>({});
  const [qty, setQty] = useState<Record<string, string>>({});
  const [form, setForm] = useState({ encounterId: '', licence: '', signature: '', medicationId: '', medicationName: '', quantity: '', dosage: '', frequency: '' });
  const [history, setHistory] = useState<{ id: string; text: string[] } | null>(null);

  // FEFO
  const [lotId, setLotId] = useState('');
  const [fefo, setFefo] = useState<StockFefoRecommendation | null>(null);
  const [disp, setDisp] = useState({ facilityId: '', quantity: '', chosenLotId: '', overrideReason: '' });
  const [lotStatus, setLotStatus] = useState({ status: 'quarantined', reason: '', expiryDate: '' });

  useEffect(() => {
    let live = true;
    api.listOrders({ state: state || undefined, limit: 100 }).then(
      (p) => { if (live) { setOrders(p.items); setReadError(null); } },
      (e) => { if (live) setReadError(`${t('Could not load prescription orders from the server')}: ${toProblemInfo(e).message}`); },
    );
    return () => { live = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [api, state, tick, refreshKey]);

  useEffect(() => {
    if (!lotId) { setFefo(null); return; }
    let live = true;
    api.fefoRecommendation(lotId).then((r) => { if (live) { setFefo(r); setReadError(null); } }, (e) => { if (live) setReadError(toProblemInfo(e).message); });
    return () => { live = false; };
  }, [api, lotId, refreshKey]);

  const reload = () => { setTick((n) => n + 1); onChanged(); };
  const fail = (e: unknown) => {
    const p = toProblemInfo(e);
    setNotice(null);
    setError(`${t('Nothing was saved')}: ${p.kind === 'precondition_failed' ? t('Someone else changed this order. The list was reloaded; check it and try again.') : p.message}`);
    if (p.kind === 'precondition_failed') setTick((n) => n + 1);
  };
  const run = async (fn: () => Promise<void>) => { setError(null); setNotice(null); try { await fn(); } catch (e) { fail(e); } };

  const create = () => run(async () => {
    const q = Number(form.quantity);
    if (!form.encounterId.trim() || !form.licence.trim() || !form.signature.trim() || !form.medicationId.trim() || !form.medicationName.trim() || !Number.isInteger(q) || q < 1) {
      throw new Error(t('Encounter, licence, signature, medication and a quantity of at least 1 are required.'));
    }
    const body = {
      encounterId: form.encounterId.trim(), prescriberLicenceNumber: form.licence.trim(), signatureRef: form.signature.trim(),
      lines: [{ medicationId: form.medicationId.trim(), medicationName: form.medicationName.trim(), quantity: q, dosage: form.dosage.trim() || null, frequency: form.frequency.trim() || null }],
    };
    const fp = `create:${JSON.stringify(body)}`;
    await api.createOrder(body, keys.get(fp));
    keys.done(fp);
    setNotice(t('Order created.'));
    reload();
  });

  const withReason = (id: string): string => {
    const r = (reason[id] ?? '').trim();
    if (!r) throw new Error(t('A reason is required.'));
    return r;
  };

  const dispense = (o: PrescriptionOrder) => run(async () => {
    const lines = o.lines.map((l) => ({ lineNo: l.lineNo, quantity: Number(qty[`${o.id}:${l.lineNo}`] ?? '') })).filter((l) => Number.isInteger(l.quantity) && l.quantity >= 1);
    if (!lines.length) throw new Error(t('Enter a quantity of at least 1 on at least one line.'));
    const fp = `dispense:${o.id}:${o.version}:${JSON.stringify(lines)}`;
    const out = await api.dispense(o, { items: lines }, keys.get(fp));
    keys.done(fp);
    setNotice([out.replay ? t('Already applied earlier: nothing was supplied or billed again.') : t('Dispensed. Stock was deducted by the server.'),
      out.missing > 0 ? t('Short of stock: {n} unit(s) could not be supplied and are recorded as a shortfall.').replace('{n}', String(out.missing)) : '',
      out.unpriced ? t('No clinic tariff for a billed line: it is flagged unpriced for the cashier.') : ''].filter(Boolean).join(' '));
    reload();
  });

  const giveBack = (o: PrescriptionOrder) => run(async () => {
    const r = withReason(o.id);
    const lines = o.lines.map((l) => ({ lineNo: l.lineNo, quantity: Number(qty[`${o.id}:${l.lineNo}:ret`] ?? ''), reason: r })).filter((l) => Number.isInteger(l.quantity) && l.quantity >= 1);
    if (!lines.length) throw new Error(t('Enter a quantity of at least 1 on at least one line.'));
    const fp = `return:${o.id}:${o.version}:${JSON.stringify(lines)}`;
    await api.returnItems(o, { items: lines }, keys.get(fp));
    keys.done(fp);
    setNotice(t('Return recorded.'));
    reload();
  });

  const showHistory = (o: PrescriptionOrder) => run(async () => {
    const p = await api.listDispensings(o.id, { limit: 100 });
    setHistory({ id: o.id, text: p.items.map((d) => `${new Date(d.occurredAt).toLocaleString()} · #${d.lineNo} · ${d.kind} ${d.quantity}/${d.requested} · ${d.actor}${d.reason ? ` · ${d.reason}` : ''}`) });
  });

  const dispenseStock = () => run(async () => {
    const q = Number(disp.quantity);
    if (!disp.facilityId.trim() || !lotId || !Number.isInteger(q) || q < 1) throw new Error(t('Facility and a quantity of at least 1 are required.'));
    const body = { facilityId: disp.facilityId.trim(), medicationRef: lotId, quantity: q, chosenLotId: disp.chosenLotId || null, overrideReason: disp.overrideReason.trim() || null };
    const fp = `stock:${JSON.stringify(body)}`;
    const out = await api.dispenseStock(body, keys.get(fp));
    keys.done(fp);
    setNotice([t('Stock deducted: {n} unit(s).').replace('{n}', String(out.deducted)),
      out.missing > 0 ? t('Short of stock: {n} unit(s) could not be supplied and are recorded as a shortfall.').replace('{n}', String(out.missing)) : ''].filter(Boolean).join(' '));
    reload();
  });

  const changeStatus = () => run(async () => {
    const lot = items.find((i) => i.id === lotId) as (StockViewItem & { version?: number }) | undefined;
    if (!lot) throw new Error(t('Select a lot'));
    const r = lotStatus.reason.trim();
    if (!r) throw new Error(t('A reason is required.'));
    const current = await client.call<{ version: number }>('GET', `/api/v1/orders-medication/stock-lots/${encodeURIComponent(lot.id)}`);
    const body = { status: lotStatus.status as 'available', reason: r, expectedVersion: current.version, expiryDate: lotStatus.expiryDate || null };
    const fp = `status:${lot.id}:${JSON.stringify(body)}`;
    await api.changeLotStatus(lot.id, body, keys.get(fp));
    keys.done(fp);
    setNotice(t('Lot status changed.'));
    reload();
  });

  const set = (k: keyof typeof form) => (e: React.ChangeEvent<HTMLInputElement>) => setForm({ ...form, [k]: e.target.value });
  const nr = (v?: string | null) => (v && v.trim() ? v : t('Not recorded'));
  const lbl = (s: string) => <span className="block text-slate-500">{t(s)}</span>;

  return (
    <>
      <section aria-label={t('Prescription orders (server)')} className={box}>
        <div className="flex items-center gap-2">
          <h3 className="font-bold text-sm flex-1">{t('Prescription orders (server)')}</h3>
          <label>{lbl('State')}
            <select aria-label={t('State')} value={state} onChange={(e) => setState(e.target.value)} className={inp}>
              <option value="">{t('All')}</option>{STATES.map((s) => <option key={s} value={s}>{t(s)}</option>)}
            </select>
          </label>
          <button type="button" className={btn} onClick={() => setTick((n) => n + 1)}>{t('Refresh')}</button>
        </div>
        {readError && <div role="alert" className="p-3 rounded-lg bg-amber-50 text-amber-800 border border-amber-200 font-semibold">{readError}</div>}
        {error && <div role="alert" className="p-3 rounded-lg bg-rose-50 text-rose-800 border border-rose-200 font-semibold">{error}</div>}
        {notice && <div role="status" className="p-3 rounded-lg bg-emerald-50 text-emerald-800 border border-emerald-200 font-semibold">{notice}</div>}

        <div className="grid grid-cols-2 md:grid-cols-4 gap-2">
          {([['encounterId', 'Encounter ID'], ['licence', 'Prescriber licence number'], ['signature', 'Signature reference'], ['medicationId', 'Medication (stock item id)'],
            ['medicationName', 'Medication name'], ['quantity', 'Quantity'], ['dosage', 'Dosage'], ['frequency', 'Frequency']] as const).map(([k, l]) => (
            <label key={k}>{lbl(l)}<input aria-label={t(l)} value={form[k]} onChange={set(k)} className={`${inp} w-full`} /></label>
          ))}
        </div>
        <button type="button" className={btn} onClick={create}>{t('Create order')}</button>

        {orders.length === 0 ? <p className="text-slate-400">{t('No prescription orders.')}</p> : (
          <ul className="space-y-3">
            {orders.map((o) => (
              <li key={o.id} className="p-3 rounded-lg border border-slate-200 space-y-2" data-testid={`rx-${o.id}`}>
                <div><b>{o.id}</b> · {t('Patient')} {o.patientId} · <span data-testid={`rx-state-${o.id}`}>{t(o.state)}</span>
                  {o.rejectReason ? ` · ${t('Rejected')}: ${o.rejectReason}` : ''}{o.cancelReason ? ` · ${t('Cancelled')}: ${o.cancelReason}` : ''}</div>
                <table className="w-full text-left"><thead><tr className="text-slate-500"><th>#</th><th>{t('Medication name')}</th><th>{t('Dosage')}</th><th>{t('Ordered')}</th><th>{t('Dispensed')}</th><th>{t('Returned')}</th><th>{t('Dispense')}</th><th>{t('Return')}</th></tr></thead>
                  <tbody>{o.lines.map((l) => (
                    <tr key={l.lineNo}><td>{l.lineNo}</td><td>{l.medicationName}</td><td>{nr(l.dosage)}</td><td>{l.quantityOrdered}</td><td>{l.quantityDispensed}</td><td>{l.quantityReturned}</td>
                      <td><input aria-label={`${t('Dispense')} ${o.id} #${l.lineNo}`} size={3} value={qty[`${o.id}:${l.lineNo}`] ?? ''} onChange={(e) => setQty({ ...qty, [`${o.id}:${l.lineNo}`]: e.target.value })} className={inp} /></td>
                      <td><input aria-label={`${t('Return')} ${o.id} #${l.lineNo}`} size={3} value={qty[`${o.id}:${l.lineNo}:ret`] ?? ''} onChange={(e) => setQty({ ...qty, [`${o.id}:${l.lineNo}:ret`]: e.target.value })} className={inp} /></td></tr>
                  ))}</tbody></table>
                <div className="flex flex-wrap gap-2 items-center">
                  <input aria-label={`${t('Reason')} ${o.id}`} placeholder={t('Reason')} value={reason[o.id] ?? ''} onChange={(e) => setReason({ ...reason, [o.id]: e.target.value })} className={`${inp} flex-1`} />
                  {o.state === 'ordered' && <button type="button" className={btn} onClick={() => run(async () => { await api.verify(o); reload(); })}>{t('Verify')}</button>}
                  {(o.state === 'ordered' || o.state === 'pharmacist_verified') && <button type="button" className={btn} onClick={() => run(async () => { await api.reject(o, withReason(o.id)); reload(); })}>{t('Reject')}</button>}
                  {(o.state === 'ordered' || o.state === 'pharmacist_verified') && <button type="button" className={btn} onClick={() => run(async () => { await api.cancel(o, withReason(o.id)); reload(); })}>{t('Cancel order')}</button>}
                  {(o.state === 'pharmacist_verified' || o.state === 'partially_dispensed') && <button type="button" className={btn} onClick={() => dispense(o)}>{t('Dispense')}</button>}
                  {(o.state === 'partially_dispensed' || o.state === 'dispensed') && <button type="button" className={btn} onClick={() => giveBack(o)}>{t('Return')}</button>}
                  <button type="button" className={btn} onClick={() => showHistory(o)}>{t('Dispensing history')}</button>
                </div>
                {history?.id === o.id && <ul className="text-slate-600">{history.text.map((x, i) => <li key={i}>{x}</li>)}</ul>}
              </li>
            ))}
          </ul>
        )}
      </section>

      <section aria-label={t('FEFO stock (server)')} className={box}>
        <h3 className="font-bold text-sm">{t('FEFO stock (server)')}</h3>
        <select aria-label={t('Lot')} value={lotId} onChange={(e) => setLotId(e.target.value)} className={inp}>
          <option value="">{t('Select a lot')}</option>{items.map((i) => <option key={i.id} value={i.id}>{i.name} / {i.batchNumber}</option>)}
        </select>
        {fefo && (
          <p data-testid="fefo-reco">{fefo.recommended
            ? <>{t('Recommended lot (first to expire)')}: <b>{fefo.recommended.name} / {fefo.recommended.batchNumber}</b> · {t('Expiry')} {nr(fefo.recommended.expiryDate)} · {t('Usable lots')}: {fefo.usableLots}</>
            : t('No usable lot for this medication.')}</p>
        )}
        <div className="grid grid-cols-2 md:grid-cols-4 gap-2">
          <label>{lbl('Dispensing facility ID')}<input aria-label={t('Dispensing facility ID')} value={disp.facilityId} onChange={(e) => setDisp({ ...disp, facilityId: e.target.value })} className={`${inp} w-full`} /></label>
          <label>{lbl('Quantity')}<input aria-label={`${t('Quantity')} (stock)`} value={disp.quantity} onChange={(e) => setDisp({ ...disp, quantity: e.target.value })} className={`${inp} w-full`} /></label>
          <label>{lbl('Chosen lot (optional)')}
            <select aria-label={t('Chosen lot (optional)')} value={disp.chosenLotId} onChange={(e) => setDisp({ ...disp, chosenLotId: e.target.value })} className={`${inp} w-full`}>
              <option value="">FEFO</option>{items.map((i) => <option key={i.id} value={i.id}>{i.name} / {i.batchNumber}</option>)}
            </select></label>
          <label>{lbl('Override reason (needed when not the recommended lot)')}<input aria-label={t('Override reason (needed when not the recommended lot)')} value={disp.overrideReason} onChange={(e) => setDisp({ ...disp, overrideReason: e.target.value })} className={`${inp} w-full`} /></label>
        </div>
        <button type="button" className={btn} onClick={dispenseStock}>{t('Dispense from stock')}</button>
        <div className="flex flex-wrap gap-2 items-end">
          <label>{lbl('Status')}
            <select aria-label={t('Status')} value={lotStatus.status} onChange={(e) => setLotStatus({ ...lotStatus, status: e.target.value })} className={inp}>
              {['available', 'quarantined', 'recalled', 'expired'].map((s) => <option key={s} value={s}>{t(s)}</option>)}</select></label>
          <label>{lbl('Reason')}<input aria-label={`${t('Reason')} (lot)`} value={lotStatus.reason} onChange={(e) => setLotStatus({ ...lotStatus, reason: e.target.value })} className={inp} /></label>
          <label>{lbl('Expiry date (only if the lot has none)')}<input aria-label={t('Expiry date (only if the lot has none)')} type="date" value={lotStatus.expiryDate} onChange={(e) => setLotStatus({ ...lotStatus, expiryDate: e.target.value })} className={inp} /></label>
          <button type="button" className={btn} onClick={changeStatus}>{t('Change lot status')}</button>
        </div>
      </section>
    </>
  );
};
