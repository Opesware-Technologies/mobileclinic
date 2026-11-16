/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Research / CTMS operations (api.research_ctms): pharmacy FHIR ingest, study-salt rotation and data-licensing agreements.
 * Flag OFF: nothing rendered, zero requests. Money/finance actions record instructions only; nothing is paid or released.
 */
import React, { useState } from 'react';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import {
  createResearchOpsApi, type PharmacyIngestResult, type LicensingAgreement, type LicensingAgreementRequest, type LicensingLedgerEntry,
} from '../api/researchOpsApi';
import { PanelShell, ErrorBanner, OkBanner, Field, inputCls, btnCls, usePt } from './platformWiringUi';

type Api = NonNullable<ReturnType<typeof useResearchApi>>;
const useResearchApi = () => useModuleApi('research_ctms', createResearchOpsApi);

const LICENSE_TYPES: LicensingAgreementRequest['licenseType'][] = ['Academic & Clinical Research License', 'Public Health & Epidemiological Surveillance License', 'Commercial Life Sciences & AI Training License', 'Enterprise Research & Public Health License', 'Academic Non-Profit Grant', 'Restricted Surveillance Only'];
const STANDARDS: LicensingAgreementRequest['complianceStandard'][] = ['HIPAA_SAFE_HARBOR', 'AU_DATA_CONVENTION_MINSANTE', 'GDPR_HEALTH_COMPLIANT'];
const MODELS: LicensingAgreementRequest['compensationModel'][] = ['cash_xaf', 'medication_shipment', 'hospital_beds', 'diagnostic_equipment', 'hybrid_split'];
const PURPOSES = ['epidemiological_surveillance', 'pharmacovigilance_amr', 'academic_clinical_research', 'supply_chain_logistics', 'commercial_ai_training'] as const;

const PharmacyIngest: React.FC<{ api: Api; t: (s: string) => string; language?: string }> = ({ api, t, language }) => {
  const write = useIdempotentWrite();
  const [text, setText] = useState('');
  const [facilityId, setFacilityId] = useState('');
  const [result, setResult] = useState<PharmacyIngestResult | null>(null);
  const [error, setError] = useState<string | null>(null);
  const run = () => {
    let bundle: Record<string, unknown>;
    try { bundle = JSON.parse(text); if (!bundle || typeof bundle !== 'object' || Array.isArray(bundle)) throw new Error('not an object'); }
    catch { setError(t('Bundle is not valid JSON.')); return; }
    const input = { bundle, ...(facilityId.trim() ? { facilityId: facilityId.trim() } : {}) };
    setError(null); setResult(null);
    write(input, (key) => api.ingestPharmacy(input, key)).then(setResult, (e) => setError(`${t('Ingest failed')}: ${problemMessage(e)}`));
  };
  return (
    <PanelShell title={t('Pharmacy dispensation ingest (FHIR)')} testId="pharmacy-ingest-panel" language={language}>
      <p className="text-slate-500">{t('Replays of the same bundle skip duplicates (idempotent per FHIR external key).')}</p>
      <p className="text-slate-500">{t('Dead-letter listing, replay and dismissal are not available in this server version.')}</p>
      {error && <ErrorBanner>{error}</ErrorBanner>}
      <Field label={t('FHIR Bundle (JSON)')}>{(id) => <textarea id={id} rows={5} value={text} onChange={(e) => setText(e.target.value)} className={`${inputCls} w-full font-mono`} />}</Field>
      <Field label={t('Facility ID (optional)')}>{(id) => <input id={id} value={facilityId} onChange={(e) => setFacilityId(e.target.value)} className={inputCls} />}</Field>
      <button type="button" onClick={run} className={btnCls}>{t('Ingest bundle')}</button>
      {result && (
        <div data-testid="ingest-result" className="space-y-1">
          <OkBanner>{t('Ingested')}: {result.ingestedCount} · {t('Skipped duplicates')}: {result.skippedDuplicatesCount}</OkBanner>
          {result.deadLettered && <ErrorBanner>{t('The bundle was rejected and dead-lettered by the server.')} {t('Errors')}: {result.errors.join('; ')}</ErrorBanner>}
        </div>
      )}
    </PanelShell>
  );
};

const SaltRotation: React.FC<{ api: Api; t: (s: string) => string; language?: string }> = ({ api, t, language }) => {
  const [protocol, setProtocol] = useState('');
  const [sure, setSure] = useState(false);
  const [msg, setMsg] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const rotate = () => {
    if (!protocol.trim() || !sure) { setError(t('Protocol ID and confirmation are required.')); return; }
    setError(null); setMsg(null);
    api.rotateStudySalt(protocol.trim()).then((r) => { setMsg(`${t('Salt rotated: version')} ${r.keyVersion}`); setSure(false); }, (e) => setError(`${t('Rotation failed')}: ${problemMessage(e)}`));
  };
  return (
    <PanelShell title={t('Study salt rotation')} testId="study-salt-panel" language={language}>
      {error && <ErrorBanner>{error}</ErrorBanner>}
      {msg && <OkBanner>{msg}</OkBanner>}
      <Field label={t('Protocol ID')}>{(id) => <input id={id} value={protocol} onChange={(e) => setProtocol(e.target.value)} className={inputCls} />}</Field>
      <label className="flex items-center gap-2"><input type="checkbox" checked={sure} onChange={(e) => setSure(e.target.checked)} />{t('I understand new pseudonyms cannot be linked to earlier versions.')}</label>
      <button type="button" onClick={rotate} className={btnCls}>{t('Rotate salt')}</button>
    </PanelShell>
  );
};

const Licensing: React.FC<{ api: Api; t: (s: string) => string; language?: string }> = ({ api, t, language }) => {
  const list = useApiRead(api, async (a) => (await a.listAgreements({ limit: 100 })).items);
  const write = useIdempotentWrite();
  const [error, setError] = useState<string | null>(null);
  const [ok, setOk] = useState<string | null>(null);
  const [f, setF] = useState({ facilityId: '', facilityName: '', facilityCode: '', cash: '' });
  const [licenseType, setLicenseType] = useState(LICENSE_TYPES[0]);
  const [standard, setStandard] = useState(STANDARDS[0]);
  const [model, setModel] = useState(MODELS[0]);
  const [purposes, setPurposes] = useState<string[]>([]);
  const [sel, setSel] = useState<LicensingAgreement | null>(null);
  const [ledger, setLedger] = useState<LicensingLedgerEntry[] | null>(null);
  const [signName, setSignName] = useState('');
  const [signTitle, setSignTitle] = useState('');
  const [payout, setPayout] = useState({ amount: '', method: '', account: '' });
  const [claim, setClaim] = useState({ productId: '', qty: '1' });
  const fail = (what: string) => (e: unknown) => { setOk(null); setError(`${t(what)}: ${problemMessage(e)}`); };

  const create = () => {
    const cash = Number(f.cash);
    if (!f.facilityId.trim() || !f.facilityName.trim() || !f.facilityCode.trim() || !Number.isInteger(cash) || cash < 0 || f.cash === '' || purposes.length === 0) { setError(t('All fields and at least one purpose are required.')); return; }
    const input: LicensingAgreementRequest = { facilityId: f.facilityId.trim(), facilityName: f.facilityName.trim(), facilityCode: f.facilityCode.trim(), licenseType, purposesAllowed: purposes as LicensingAgreementRequest['purposesAllowed'], enforceSafeHarborDeidentification: true, prohibitReidentificationClause: true, complianceStandard: standard, compensationModel: model, cashPerHundredRecordsXaf: cash };
    setError(null); setOk(null);
    write(input, (key) => api.createAgreement(input, key)).then(() => { setOk(t('Agreement saved.')); list.reload(); }, fail('Agreement not saved'));
  };
  const open = (a: LicensingAgreement) => {
    setSel(a); setLedger(null); setError(null);
    api.getLedger(a.facilityId, { limit: 50 }).then((p) => setLedger(p.items), fail('Ledger not loaded'));
  };
  const afterChange = (a: LicensingAgreement) => { setSel(a); list.reload(); };
  const sign = () => {
    if (!sel) return;
    setError(null); setOk(null);
    api.signAgreement(sel.facilityId, { signatoryDirectorName: signName.trim(), signatoryTitle: signTitle.trim() }).then((a) => { afterChange(a); setOk(t('Agreement saved.')); }, fail('Sign failed'));
  };
  const cashOut = () => {
    const amt = Number(payout.amount);
    if (!sel || !Number.isInteger(amt) || amt <= 0 || !payout.method.trim() || !payout.account.trim()) { setError(t('Positive amount, method and account are required.')); return; }
    const input = { amountXaf: amt, payoutMethod: payout.method.trim(), accountDetails: payout.account.trim() };
    setError(null); setOk(null);
    write({ f: sel.facilityId, ...input }, (key) => api.requestCashPayout(sel.facilityId, input, key)).then(() => { setOk(t('Payout instruction recorded.')); open(sel); list.reload(); }, fail('Payout not recorded'));
  };
  const inKind = () => {
    const q = Number(claim.qty);
    if (!sel || !claim.productId.trim() || !Number.isInteger(q) || q <= 0) { setError(t('Product ID and a positive quantity are required.')); return; }
    const input = { productId: claim.productId.trim(), quantity: q };
    setError(null); setOk(null);
    write({ f: sel.facilityId, ...input }, (key) => api.claimInKind(sel.facilityId, input, key)).then(() => { setOk(t('Claim recorded.')); open(sel); list.reload(); }, fail('Claim not recorded'));
  };

  return (
    <PanelShell title={t('Data licensing agreements')} testId="licensing-panel" language={language}>
      {list.loadError && <ErrorBanner>{t('Agreements not loaded')}: {list.loadError}</ErrorBanner>}
      {error && <ErrorBanner>{error}</ErrorBanner>}
      {ok && <OkBanner>{ok}</OkBanner>}
      <table className="w-full text-left">
        <thead><tr><th scope="col">{t('Facility')}</th><th scope="col">{t('License type')}</th><th scope="col">{t('Status')}</th><th scope="col">{t('Balance (XAF)')}</th><th scope="col"><span className="sr-only">{t('Details')}</span></th></tr></thead>
        <tbody>{(list.items ?? []).map((a) => (
          <tr key={a.id}><td>{a.facilityName} ({a.facilityCode})</td><td>{a.licenseType}</td><td>{t(a.status)}</td><td>{a.accruedCompensationBalanceXaf}</td>
            <td><button type="button" onClick={() => open(a)} className={btnCls}>{t('Open')}<span className="sr-only"> {a.facilityName}</span></button></td></tr>
        ))}</tbody>
      </table>

      {sel && (
        <div className="p-2 rounded border space-y-3" data-testid="licensing-detail">
          <h3 className="font-bold">{sel.facilityName} · {t(sel.status)}</h3>
          {sel.status === 'pending_signature' && (
            <div className="space-y-2">
              <p className="text-slate-500">{t('Signing seals the terms with a hash.')}</p>
              <div className="flex flex-wrap gap-2">
                <Field label={t('Signatory director name')}>{(id) => <input id={id} value={signName} onChange={(e) => setSignName(e.target.value)} className={inputCls} />}</Field>
                <Field label={t('Signatory title')}>{(id) => <input id={id} value={signTitle} onChange={(e) => setSignTitle(e.target.value)} className={inputCls} />}</Field>
              </div>
              <button type="button" onClick={sign} className={btnCls}>{t('Sign agreement')}</button>
            </div>
          )}
          {sel.status === 'active' && (
            <div className="grid md:grid-cols-2 gap-3">
              <div className="space-y-2">
                <h4 className="font-semibold">{t('Cash payout instruction')}</h4>
                <p className="text-slate-500">{t('No payment is executed; this records an instruction against the balance.')}</p>
                <Field label={t('Amount (XAF)')}>{(id) => <input id={id} inputMode="numeric" value={payout.amount} onChange={(e) => setPayout({ ...payout, amount: e.target.value })} className={inputCls} />}</Field>
                <Field label={t('Payout method')}>{(id) => <input id={id} value={payout.method} onChange={(e) => setPayout({ ...payout, method: e.target.value })} className={inputCls} />}</Field>
                <Field label={t('Account details')}>{(id) => <input id={id} value={payout.account} onChange={(e) => setPayout({ ...payout, account: e.target.value })} className={inputCls} />}</Field>
                <button type="button" onClick={cashOut} className={btnCls}>{t('Record payout instruction')}</button>
              </div>
              <div className="space-y-2">
                <h4 className="font-semibold">{t('In-kind claim')}</h4>
                <Field label={t('Product ID')}>{(id) => <input id={id} value={claim.productId} onChange={(e) => setClaim({ ...claim, productId: e.target.value })} className={inputCls} />}</Field>
                <Field label={t('Quantity')}>{(id) => <input id={id} inputMode="numeric" value={claim.qty} onChange={(e) => setClaim({ ...claim, qty: e.target.value })} className={inputCls} />}</Field>
                <button type="button" onClick={inKind} className={btnCls}>{t('Record claim')}</button>
              </div>
            </div>
          )}
          <h4 className="font-semibold">{t('Ledger')}</h4>
          <table className="w-full text-left">
            <thead><tr><th scope="col">{t('Recorded at')}</th><th scope="col">{t('Kind')}</th><th scope="col">{t('Amount (XAF)')}</th><th scope="col">{t('Balance (XAF)')}</th></tr></thead>
            <tbody>{(ledger ?? []).map((l) => <tr key={l.id}><td>{l.createdAt}</td><td>{l.kind}</td><td>{l.amountXaf}</td><td>{l.balanceAfterXaf}</td></tr>)}</tbody>
          </table>
        </div>
      )}

      <fieldset className="p-2 rounded border space-y-2">
        <legend className="font-bold">{t('Create agreement')}</legend>
        <div className="flex flex-wrap gap-2">
          <Field label={t('Facility ID')}>{(id) => <input id={id} value={f.facilityId} onChange={(e) => setF({ ...f, facilityId: e.target.value })} className={inputCls} />}</Field>
          <Field label={t('Facility name')}>{(id) => <input id={id} value={f.facilityName} onChange={(e) => setF({ ...f, facilityName: e.target.value })} className={inputCls} />}</Field>
          <Field label={t('Facility code')}>{(id) => <input id={id} value={f.facilityCode} onChange={(e) => setF({ ...f, facilityCode: e.target.value })} className={inputCls} />}</Field>
          <Field label={t('Cash per 100 records (XAF)')}>{(id) => <input id={id} inputMode="numeric" value={f.cash} onChange={(e) => setF({ ...f, cash: e.target.value })} className={inputCls} />}</Field>
          <Field label={t('License type')}>{(id) => <select id={id} value={licenseType} onChange={(e) => setLicenseType(e.target.value as typeof licenseType)} className={inputCls}>{LICENSE_TYPES.map((x) => <option key={x}>{x}</option>)}</select>}</Field>
          <Field label={t('Compliance standard')}>{(id) => <select id={id} value={standard} onChange={(e) => setStandard(e.target.value as typeof standard)} className={inputCls}>{STANDARDS.map((x) => <option key={x}>{x}</option>)}</select>}</Field>
          <Field label={t('Compensation model')}>{(id) => <select id={id} value={model} onChange={(e) => setModel(e.target.value as typeof model)} className={inputCls}>{MODELS.map((x) => <option key={x}>{x}</option>)}</select>}</Field>
        </div>
        <fieldset className="flex flex-wrap gap-3"><legend>{t('Purposes allowed')}</legend>
          {PURPOSES.map((p) => <label key={p} className="flex items-center gap-1"><input type="checkbox" checked={purposes.includes(p)} onChange={(e) => setPurposes(e.target.checked ? [...purposes, p] : purposes.filter((x) => x !== p))} />{p}</label>)}
        </fieldset>
        <button type="button" onClick={create} className={btnCls}>{t('Create agreement')}</button>
      </fieldset>
    </PanelShell>
  );
};

/** All three research panels. Renders nothing while api.research_ctms is OFF. */
export const ResearchOpsPanels: React.FC<{ language?: string }> = ({ language }) => {
  const t = usePt(language);
  const api = useResearchApi();
  if (!api) return null;
  return (
    <div className="space-y-4" data-testid="research-ops-panels">
      <PharmacyIngest api={api} t={t} language={language} />
      <SaltRotation api={api} t={t} language={language} />
      <Licensing api={api} t={t} language={language} />
    </div>
  );
};
