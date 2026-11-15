/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Catalogue tab of the generic register screen (admin only, D780-D799): the options (engine 'generic': catalogueKey + code + English/French
 * label) or record types (engine 'register': code, name, status flow, typed fields, quantity limits) a clinic defines for one module.
 * The server owns validation (duplicate codes, flow states, field names); its refusal is shown as is. Creates reuse their Idempotency-Key
 * while the same input is retried; a record-type edit sends the version the admin saw.
 */
import React, { useState } from 'react';
import { Plus, Trash2 } from 'lucide-react';
import { useIdempotentWrite } from '../api/moduleSource';
import type { CatalogueInput, CatalogueRow, RegisterApi, RegisterFieldDef, RegisterFieldType, RegisterModuleDef } from '../api/registerApi';

const FIELD_TYPES: RegisterFieldType[] = ['text', 'number', 'date', 'boolean', 'choice'];
const csv = (s: string) => s.split(',').map((x) => x.trim()).filter(Boolean);

interface Props {
  api: RegisterApi; def: RegisterModuleDef; rows: CatalogueRow[]; error: string | null; t: (s: string) => string;
  onChanged: () => Promise<void> | void; onOutcome: (text: string) => void; onError: (e: unknown) => void;
}

export const RegisterCatalogue: React.FC<Props> = ({ api, def, rows, error, t, onChanged, onOutcome, onError }) => {
  const gen = def.engine === 'generic';
  const write = useIdempotentWrite();
  const [editing, setEditing] = useState<CatalogueRow | 'new' | null>(null);
  const [busy, setBusy] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const cur = editing && editing !== 'new' ? editing : null;

  const [catalogueKey, setCatalogueKey] = useState('');
  const [code, setCode] = useState('');
  const [labelEn, setLabelEn] = useState('');
  const [labelFr, setLabelFr] = useState('');
  const [active, setActive] = useState(true);
  const [flow, setFlow] = useState('');
  const [fields, setFields] = useState<RegisterFieldDef[]>([]);
  const [minValue, setMinValue] = useState('');
  const [maxValue, setMaxValue] = useState('');
  const [release, setRelease] = useState(false);

  const open = (row: CatalogueRow | 'new') => {
    setEditing(row); setFormError(null);
    const r = row === 'new' ? null : row;
    setCatalogueKey(r?.catalogueKey ?? ''); setCode(r?.code ?? ''); setLabelEn(r?.labelEn ?? ''); setLabelFr(r?.labelFr ?? ''); setActive(r?.active ?? true);
    setFlow((r?.flow ?? []).join(', ')); setFields(r?.fields ?? []);
    setMinValue(r?.minValue != null ? String(r.minValue) : ''); setMaxValue(r?.maxValue != null ? String(r.maxValue) : ''); setRelease(!!r?.requiresReleaseCheck);
  };

  const submit = async (ev: React.FormEvent) => {
    ev.preventDefault();
    if (!code.trim() || !labelEn.trim() || (gen && !catalogueKey.trim())) { setFormError(t('Code') + ' / ' + t(gen ? 'Label (English)' : 'Record type name') + ' / ' + t('Catalogue key')); return; }
    const input: CatalogueInput = gen
      ? { catalogueKey: catalogueKey.trim(), code: code.trim(), labelEn: labelEn.trim(), labelFr: labelFr.trim() }
      : { code: code.trim(), labelEn: labelEn.trim(), active, flow: csv(flow), fields: fields.filter((f) => f.name.trim()), minValue: minValue === '' ? null : Number(minValue), maxValue: maxValue === '' ? null : Number(maxValue), requiresReleaseCheck: release };
    setFormError(null); setBusy(true);
    try {
      if (cur) await api.updateCatalogueEntry(cur, input);
      else await write(input, (key) => api.createCatalogueEntry(input, key));
      setEditing(null);
      await onChanged();
      onOutcome(t('Entry saved.'));
    } catch (e) { onError(e); } finally { setBusy(false); }
  };

  const inp = 'border rounded-lg px-2 py-1.5 text-sm font-normal';
  const id = (s: string) => `reg-${def.module}-c-${s}`;
  return (
    <div className="space-y-3 pt-3">
      <p className="text-xs text-slate-500">{t('Catalogue entries are the options and record types your clinic defines for this module. Only an administrator can change them.')}</p>
      {gen && <p className="text-xs text-slate-500">{t('Field suggestions use catalogue entries with the key fields.<form kind>.')}</p>}
      {error && <div role="alert" className="p-3 rounded-xl border border-amber-300 bg-amber-50 text-amber-900">{error}</div>}
      {!editing && <button type="button" onClick={() => open('new')} className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold"><Plus className="w-3.5 h-3.5" aria-hidden="true" />{t('Add entry')}</button>}

      {editing && (
        <form onSubmit={submit} className="p-3 border rounded-xl space-y-3 bg-white" aria-label={t('Add entry')} data-testid="reg-catalogue-form">
          <div className="grid gap-3 md:grid-cols-2">
            {gen && <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={id('key')}>{t('Catalogue key')}<input id={id('key')} value={catalogueKey} onChange={(e) => setCatalogueKey(e.target.value)} required maxLength={60} className={inp} /></label>}
            <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={id('code')}>{t('Code')}<input id={id('code')} value={code} onChange={(e) => setCode(e.target.value)} required maxLength={60} disabled={!!cur} className={inp} /></label>
            <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={id('en')}>{t(gen ? 'Label (English)' : 'Record type name')}<input id={id('en')} value={labelEn} onChange={(e) => setLabelEn(e.target.value)} required className={inp} /></label>
            {gen && <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={id('fr')}>{t('Label (French)')}<input id={id('fr')} value={labelFr} onChange={(e) => setLabelFr(e.target.value)} className={inp} /></label>}
            {!gen && <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={id('flow')}>{t('Status flow (comma separated, in order)')}<input id={id('flow')} value={flow} onChange={(e) => setFlow(e.target.value)} className={inp} /></label>}
            {!gen && <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={id('min')}>{t('Minimum quantity')}<input id={id('min')} type="number" step="any" value={minValue} onChange={(e) => setMinValue(e.target.value)} className={inp} /></label>}
            {!gen && <label className="text-xs font-semibold flex flex-col gap-1" htmlFor={id('max')}>{t('Maximum quantity')}<input id={id('max')} type="number" step="any" value={maxValue} onChange={(e) => setMaxValue(e.target.value)} className={inp} /></label>}
          </div>
          {!gen && (
            <>
              <label className="text-xs font-semibold flex items-center gap-2"><input type="checkbox" checked={active} onChange={(e) => setActive(e.target.checked)} />{t('Active')}</label>
              <label className="text-xs font-semibold flex items-center gap-2"><input type="checkbox" checked={release} onChange={(e) => setRelease(e.target.checked)} />{t('Requires a release check')}</label>
              <fieldset className="space-y-2">
                <legend className="text-xs font-bold">{t('Typed fields')}</legend>
                {fields.map((f, i) => (
                  <div key={i} className="flex flex-wrap gap-2 items-end" data-testid="reg-type-field">
                    <label className="text-xs font-semibold flex flex-col gap-1">{t('Field name')}<input value={f.name} onChange={(e) => setFields((fs) => fs.map((x, j) => (j === i ? { ...x, name: e.target.value } : x)))} className={inp} /></label>
                    <label className="text-xs font-semibold flex flex-col gap-1">{t('Type')}
                      <select value={f.type} onChange={(e) => setFields((fs) => fs.map((x, j) => (j === i ? { ...x, type: e.target.value as RegisterFieldType } : x)))} className={inp}>{FIELD_TYPES.map((ft) => <option key={ft} value={ft}>{t(ft)}</option>)}</select>
                    </label>
                    {f.type === 'choice' && <label className="text-xs font-semibold flex flex-col gap-1">{t('Choices (comma separated)')}<input value={(f.choices ?? []).join(', ')} onChange={(e) => setFields((fs) => fs.map((x, j) => (j === i ? { ...x, choices: csv(e.target.value) } : x)))} className={inp} /></label>}
                    <label className="text-xs font-semibold flex items-center gap-1"><input type="checkbox" checked={!!f.required} onChange={(e) => setFields((fs) => fs.map((x, j) => (j === i ? { ...x, required: e.target.checked } : x)))} />{t('Required')}</label>
                    <button type="button" onClick={() => setFields((fs) => fs.filter((_, j) => j !== i))} aria-label={`${t('Remove field')} ${f.name || i + 1}`} className="p-2 border rounded-lg"><Trash2 className="w-4 h-4" aria-hidden="true" /></button>
                  </div>
                ))}
                <button type="button" onClick={() => setFields((fs) => [...fs, { name: '', type: 'text' }])} className="inline-flex items-center gap-1 px-2 py-1 border rounded-lg text-xs font-semibold"><Plus className="w-3.5 h-3.5" aria-hidden="true" />{t('Add field')}</button>
              </fieldset>
            </>
          )}
          {formError && <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-xs">{formError}</div>}
          <div className="flex gap-2">
            <button type="submit" disabled={busy} className="px-3 py-1.5 rounded-lg bg-teal-700 text-white text-xs font-semibold">{t('Save entry')}</button>
            <button type="button" onClick={() => setEditing(null)} className="px-3 py-1.5 border rounded-lg text-xs font-semibold">{t('Cancel')}</button>
          </div>
        </form>
      )}

      <div className="overflow-x-auto">
        <table className="w-full border text-left" aria-label={t('Catalogue')}>
          <caption className="sr-only">{t('Catalogue')}</caption>
          <thead><tr className="bg-slate-50 text-xs">
            {gen && <th scope="col" className="p-2">{t('Catalogue key')}</th>}
            <th scope="col" className="p-2">{t('Code')}</th><th scope="col" className="p-2">{t(gen ? 'Label (English)' : 'Record type name')}</th>
            {gen ? <th scope="col" className="p-2">{t('Label (French)')}</th> : <th scope="col" className="p-2">{t('Status flow (comma separated, in order)')}</th>}
            <th scope="col" className="p-2">{t('Status')}</th>{api.supportsCatalogueEdit && <th scope="col" className="p-2">{t('Actions')}</th>}
          </tr></thead>
          <tbody>
            {rows.length === 0 && <tr><td colSpan={6} className="p-3 text-slate-500">{t('No catalogue entries yet.')}</td></tr>}
            {rows.map((r) => (
              <tr key={r.id} className="border-t" data-testid="reg-catalogue-row">
                {gen && <td className="p-2">{r.catalogueKey}</td>}
                <td className="p-2 font-semibold">{r.code}</td><td className="p-2">{r.labelEn}</td>
                <td className="p-2">{gen ? r.labelFr ?? '' : (r.flow ?? []).join(' → ')}</td>
                <td className="p-2">{t(r.active ? 'Active' : 'Inactive')}</td>
                {api.supportsCatalogueEdit && <td className="p-2"><button type="button" onClick={() => open(r)} aria-label={`${t('Edit')} ${r.code}`} className="px-2 py-1 rounded border text-xs font-semibold">{t('Edit')}</button></td>}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
};
