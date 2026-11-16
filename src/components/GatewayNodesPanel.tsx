/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Integration gateway node registry, operator-recorded test runs and local MPI search / import-check (api.integration_gateway).
 * Flag OFF: renders nothing, zero requests. Registry/log only: nothing is dispatched to a node. Updates use If-Match.
 */
import React, { useState } from 'react';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createIntegrationGatewayApi, type GatewayNode, type GatewayNodeInput, type InteropTestRun, type InteropTestRunInput, type MpiMatch, type MpiImportCheck } from '../api/integrationGatewayApi';
import { toProblemInfo } from '../api/apiCommon';
import { PanelShell, ErrorBanner, OkBanner, Field, inputCls, btnCls, usePt } from './platformWiringUi';

const KINDS: GatewayNodeInput['kind'][] = ['mpi', 'fhir', 'hl7v2', 'other'];
const OUTCOMES: InteropTestRunInput['outcome'][] = ['passed', 'failed', 'skipped'];

export const GatewayNodesPanel: React.FC<{ language?: string }> = ({ language }) => {
  const t = usePt(language);
  const api = useModuleApi('integration_gateway', createIntegrationGatewayApi);
  const nodes = useApiRead(api, async (a) => a.listNodes());
  const write = useIdempotentWrite();
  const [name, setName] = useState('');
  const [kind, setKind] = useState<GatewayNodeInput['kind']>('mpi');
  const [url, setUrl] = useState('');
  const [secretRef, setSecretRef] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [ok, setOk] = useState<string | null>(null);
  const [selected, setSelected] = useState<GatewayNode | null>(null);
  const [runs, setRuns] = useState<InteropTestRun[] | null>(null);
  const [outcome, setOutcome] = useState<InteropTestRunInput['outcome']>('passed');
  const [note, setNote] = useState('');
  const [nhid, setNhid] = useState('');
  const [phone, setPhone] = useState('');
  const [matches, setMatches] = useState<MpiMatch[] | null>(null);
  const [check, setCheck] = useState<MpiImportCheck | null>(null);
  if (!api) return null;

  const fail = (what: string) => (e: unknown) => { setOk(null); setError(`${t(what)}: ${problemMessage(e)}`); };
  const add = () => {
    if (!name.trim() || !/^https:\/\//i.test(url.trim())) { setError(t('Name and an https:// endpoint URL are required.')); return; }
    const input: GatewayNodeInput = { name: name.trim(), kind, endpointUrl: url.trim(), secretRef: secretRef.trim() || null, enabled: true };
    setError(null); setOk(null);
    write(input, (key) => api.createNode(input, key)).then(() => { setOk(t('Node saved.')); setName(''); setUrl(''); setSecretRef(''); nodes.reload(); }, fail('Node not saved'));
  };
  const toggle = (n: GatewayNode) => {
    setError(null); setOk(null);
    api.updateNode(n.id, n.version, { name: n.name, kind: n.kind, endpointUrl: n.endpointUrl, secretRef: n.secretRef ?? null, enabled: !n.enabled })
      .then(() => { setOk(t('Node saved.')); nodes.reload(); }, fail('Node not saved'));
  };
  const openRuns = (n: GatewayNode) => {
    setSelected(n); setRuns(null); setError(null);
    api.listTestRuns(n.id).then(setRuns, fail('Test runs not loaded'));
  };
  const record = () => {
    if (!selected) return;
    const input: InteropTestRunInput = { outcome, ...(note.trim() ? { note: note.trim() } : {}) };
    setError(null); setOk(null);
    write({ id: selected.id, ...input }, (key) => api.recordTestRun(selected.id, input, key))
      .then(() => { setOk(t('Test run recorded.')); setNote(''); openRuns(selected); }, fail('Test run not recorded'));
  };
  const query = () => ({ nationalHealthId: nhid.trim() || null, phone: phone.trim() || null });
  const mpi = (mode: 'search' | 'check') => {
    if (!nhid.trim() && !phone.trim()) { setError(t('Enter a national health ID or a phone number.')); return; }
    setError(null); setMatches(null); setCheck(null);
    if (mode === 'search') api.mpiSearch(query()).then(setMatches, fail('Search failed'));
    else api.mpiImportCheck(query()).then(setCheck, (e) => setError(`${t('Search failed')}: ${toProblemInfo(e).message}`));
  };

  return (
    <PanelShell title={t('Integration gateway nodes')} testId="gateway-nodes-panel" language={language}>
      <p className="text-slate-500">{t('Registry only: the server never calls a node endpoint and nothing is dispatched.')}</p>
      {nodes.loadError && <ErrorBanner>{t('Nodes not loaded')}: {nodes.loadError}</ErrorBanner>}
      {error && <ErrorBanner>{error}</ErrorBanner>}
      {ok && <OkBanner>{ok}</OkBanner>}
      <ul>
        {(nodes.items ?? []).map((n) => (
          <li key={n.id} className="flex flex-wrap items-center gap-2 py-1">
            <span>{n.name} · {n.kind} · {n.endpointUrl} · {n.enabled ? t('Enabled') : t('Disabled')}</span>
            <button type="button" onClick={() => toggle(n)} className={btnCls}>{n.enabled ? t('Disable') : t('Enable')}<span className="sr-only"> {n.name}</span></button>
            <button type="button" onClick={() => openRuns(n)} className={btnCls}>{t('Test runs')}<span className="sr-only"> {n.name}</span></button>
          </li>
        ))}
      </ul>
      <div className="flex flex-wrap gap-2">
        <Field label={t('Node name')}>{(id) => <input id={id} value={name} onChange={(e) => setName(e.target.value)} className={inputCls} />}</Field>
        <Field label={t('Node kind')}>{(id) => <select id={id} value={kind} onChange={(e) => setKind(e.target.value as typeof kind)} className={inputCls}>{KINDS.map((k) => <option key={k} value={k}>{k}</option>)}</select>}</Field>
        <Field label={t('Endpoint URL (https)')}>{(id) => <input id={id} value={url} onChange={(e) => setUrl(e.target.value)} className={inputCls} />}</Field>
        <Field label={t('Secret reference (optional)')}>{(id) => <input id={id} value={secretRef} onChange={(e) => setSecretRef(e.target.value)} className={inputCls} />}</Field>
      </div>
      <button type="button" onClick={add} className={btnCls}>{t('Add node')}</button>

      {selected && (
        <div className="p-2 rounded border space-y-2" data-testid="gateway-test-runs">
          <h3 className="font-bold">{t('Test runs')}: {selected.name}</h3>
          <p className="text-slate-500">{t('Test runs are operator-recorded results; nothing is sent to the node.')}</p>
          <ul>{(runs ?? []).map((r) => <li key={r.id}>{r.recordedAt} · {t(r.outcome)} · {r.recordedBy}{r.note ? ` · ${r.note}` : ''}</li>)}</ul>
          <div className="flex flex-wrap gap-2">
            <Field label={t('Test outcome')}>{(id) => <select id={id} value={outcome} onChange={(e) => setOutcome(e.target.value as typeof outcome)} className={inputCls}>{OUTCOMES.map((o) => <option key={o} value={o}>{t(o)}</option>)}</select>}</Field>
            <Field label={t('Note (optional)')}>{(id) => <input id={id} value={note} onChange={(e) => setNote(e.target.value)} className={inputCls} />}</Field>
          </div>
          <button type="button" onClick={record} className={btnCls}>{t('Record test run')}</button>
        </div>
      )}

      <div className="p-2 rounded border space-y-2" data-testid="gateway-mpi">
        <h3 className="font-bold">{t('Master patient index (local registry)')}</h3>
        <p className="text-slate-500">{t('Local search only. Nothing is created or sent.')}</p>
        <div className="flex flex-wrap gap-2">
          <Field label={t('National health ID')}>{(id) => <input id={id} value={nhid} onChange={(e) => setNhid(e.target.value)} className={inputCls} />}</Field>
          <Field label={t('Phone')}>{(id) => <input id={id} value={phone} onChange={(e) => setPhone(e.target.value)} className={inputCls} />}</Field>
        </div>
        <div className="flex gap-2">
          <button type="button" onClick={() => mpi('search')} className={btnCls}>{t('Search local registry')}</button>
          <button type="button" onClick={() => mpi('check')} className={btnCls}>{t('Check import for duplicates')}</button>
        </div>
        {matches && (matches.length === 0 ? <p role="status">{t('No matches.')}</p> : <ul>{matches.map((m) => <li key={m.patientId}>{m.fullName} · {m.clinicNumber} · {t('Matched on')}: {m.matchedFields.join(', ')}</li>)}</ul>)}
        {check && <p role="status">{check.status === 'new' ? t('Import check: new patient, no duplicate.') : t('Import check: this would duplicate a local patient.')}</p>}
      </div>
    </PanelShell>
  );
};
