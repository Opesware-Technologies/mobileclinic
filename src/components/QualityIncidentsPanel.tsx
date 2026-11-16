/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Module 76 incident reporting, RCA and CAPA (api.quality_incidents only; renders nothing when the flag is OFF).
 * Severity scale and lifecycle are server-owned; every refusal is shown, never faked.
 */
import React, { useRef, useState } from 'react';
import { toProblemInfo } from '../api/apiCommon';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createQualityIncidentsApi, type QualityIncident, type QualityReportRequest, type QualityCapaRequest, type QualityCapa } from '../api/qualityIncidentsApi';

const TYPES: QualityReportRequest['type'][] = ['adverse_event', 'near_miss', 'medication_error', 'other'];
const KINDS: QualityCapaRequest['kind'][] = ['corrective', 'preventive'];

export const QualityIncidentsPanel: React.FC = () => {
  const api = useModuleApi('quality_incidents', createQualityIncidentsApi);
  const incidents = useApiRead(api, async (a) => (await a.listIncidents({ limit: 100 })).items);
  const severities = useApiRead(api, async (a) => (await a.listSeverityLevels()).items);
  const write = useIdempotentWrite();
  const [facilityId, setFacilityId] = useState('');
  const [type, setType] = useState<QualityReportRequest['type']>('near_miss');
  const [description, setDescription] = useState('');
  const [selected, setSelected] = useState<QualityIncident | null>(null);
  const [severity, setSeverity] = useState('');
  const [findings, setFindings] = useState('');
  const [rootCauses, setRootCauses] = useState('');
  const [capaKind, setCapaKind] = useState<QualityCapaRequest['kind']>('corrective');
  const [capaText, setCapaText] = useState('');
  const [capaOwner, setCapaOwner] = useState('');
  const [capaDue, setCapaDue] = useState('');
  const [closure, setClosure] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [capas, setCapas] = useState<QualityCapa[]>([]);
  const [capaNotes, setCapaNotes] = useState<Record<string, string>>({});
  const [rcaReady, setRcaReady] = useState(false);
  const selGen = useRef(0);
  const reportDraft = useRef<{ fp: string; occurredAt: string } | null>(null);
  if (!api) return null;

  const fail = (what: string) => (e: unknown) => setError(`${what}: ${problemMessage(e)}`);
  const refreshed = (i: QualityIncident) => { setSelected(i); incidents.reload(); };
  const loadCapas = (id: string, gen: number) =>
    api.listCapas(id).then((l) => { if (selGen.current === gen) setCapas(l.items); }, (e) => { if (selGen.current === gen) fail('Could not load CAPAs')(e); });
  const open = (i: QualityIncident) => {
    const gen = ++selGen.current;
    setSelected(i); setError(null); setCapas([]); setCapaNotes({});
    // incident-specific form state must never leak from the previously opened incident
    setFindings(''); setRootCauses(''); setSeverity(''); setClosure('');
    setCapaText(''); setCapaOwner(''); setCapaDue(''); setRcaReady(false);
    loadCapas(i.id, gen);
    api.getRca(i.id).then(
      (r) => { if (selGen.current !== gen) return; setFindings(r.findings); setRootCauses(r.rootCauses); setRcaReady(true); },
      (e) => {
        if (selGen.current !== gen) return;
        if (toProblemInfo(e).status === 404) setRcaReady(true); // no RCA recorded yet: safe to author one
        else fail('Could not load RCA')(e);
      },
    );
  };

  const report = () => {
    if (!facilityId.trim() || !description.trim()) { setError('Facility and description are required.'); return; }
    // occurredAt is part of the idempotency fingerprint: keep it stable while retrying the same report
    const fields = { facilityId: facilityId.trim(), type, description: description.trim() };
    const fp = JSON.stringify(fields);
    if (!reportDraft.current || reportDraft.current.fp !== fp) reportDraft.current = { fp, occurredAt: new Date().toISOString() };
    const input: QualityReportRequest = { ...fields, occurredAt: reportDraft.current.occurredAt };
    setError(null);
    write(input, (key) => api.reportIncident(input, key)).then(() => { reportDraft.current = null; setDescription(''); incidents.reload(); }, fail('Incident not saved'));
  };
  const triage = () => selected && severity && api.triageIncident(selected.id, selected.version, { severityCode: severity }).then(refreshed, fail('Triage refused'));
  const investigate = () => selected && api.startInvestigation(selected.id, selected.version).then(refreshed, fail('Investigation refused'));
  const saveRca = () => {
    if (!selected || !rcaReady) return;
    const gen = selGen.current;
    api.saveRca(selected.id, { findings, rootCauses }).then(() => { if (selGen.current === gen) setError(null); }, fail('RCA not saved'));
  };
  const updateCapa = (c: QualityCapa, status: QualityCapa['status']) => {
    const note = (capaNotes[c.id] ?? '').trim();
    if (status === 'done' && !note) { setError('A completion note is required to mark a CAPA done.'); return; }
    const gen = selGen.current;
    setError(null);
    api.updateCapaStatus(c.id, c.version, { status, ...(status === 'done' ? { completionNote: note } : {}) })
      .then(() => loadCapas(c.incidentId, gen), fail('CAPA update refused'));
  };
  const addCapa = () => {
    if (!selected) return;
    const input: QualityCapaRequest = { kind: capaKind, description: capaText.trim(), ownerId: capaOwner.trim(), dueDate: capaDue };
    const gen = selGen.current;
    write(input, (key) => api.addCapa(selected.id, input, key)).then(() => { setCapaText(''); loadCapas(selected.id, gen); }, fail('CAPA not saved'));
  };
  const close = () => selected && api.closeIncident(selected.id, selected.version, { closureSummary: closure }).then(refreshed, fail('Closure refused'));

  return (
    <section aria-label="Incident reporting, RCA and CAPA" data-testid="quality-incidents-panel" className="p-4 rounded-xl border bg-white dark:bg-slate-900 space-y-3 text-xs">
      <h2 className="font-bold">Incident reporting, RCA and CAPA (server)</h2>
      {incidents.loadError && <div role="alert">Could not load incidents: {incidents.loadError}</div>}
      {error && <div role="alert">{error}</div>}
      <ul>
        {(incidents.items ?? []).map((i) => (
          <li key={i.id}><button type="button" onClick={() => open(i)} className="underline">{i.type} · {i.status} · {i.description}</button></li>
        ))}
      </ul>
      <div className="flex flex-wrap gap-2">
        <input aria-label="Incident facility" value={facilityId} onChange={(e) => setFacilityId(e.target.value)} className="border rounded px-2 py-1" />
        <select aria-label="Incident type" value={type} onChange={(e) => setType(e.target.value as typeof type)} className="border rounded px-2 py-1">
          {TYPES.map((t) => <option key={t} value={t}>{t}</option>)}
        </select>
        <input aria-label="Incident description" value={description} onChange={(e) => setDescription(e.target.value)} className="border rounded px-2 py-1" />
        <button type="button" onClick={report} className="px-3 py-1 rounded bg-teal-700 text-white">Report incident</button>
      </div>
      {selected && (
        <div className="space-y-2 border-t pt-2" data-testid="incident-detail">
          <div className="font-bold">{selected.description} ({selected.status}{selected.severityCode ? `, severity ${selected.severityCode}` : ''})</div>
          <div className="flex flex-wrap gap-2">
            <select aria-label="Severity" value={severity} onChange={(e) => setSeverity(e.target.value)} className="border rounded px-2 py-1">
              <option value="">Severity</option>
              {(severities.items ?? []).filter((s) => s.active).map((s) => <option key={s.code} value={s.code}>{s.labelEn}</option>)}
            </select>
            <button type="button" onClick={triage} className="px-3 py-1 rounded border">Triage</button>
            <button type="button" onClick={investigate} className="px-3 py-1 rounded border">Start investigation</button>
          </div>
          <div className="flex flex-wrap gap-2">
            <input aria-label="RCA findings" disabled={!rcaReady} value={findings} onChange={(e) => setFindings(e.target.value)} className="border rounded px-2 py-1" />
            <input aria-label="RCA root causes" disabled={!rcaReady} value={rootCauses} onChange={(e) => setRootCauses(e.target.value)} className="border rounded px-2 py-1" />
            <button type="button" onClick={saveRca} disabled={!rcaReady} className="px-3 py-1 rounded border">Save RCA</button>
          </div>
          <ul>
            {capas.map((c) => (
              <li key={c.id} className="flex flex-wrap gap-2 items-center">
                <span>{c.kind}: {c.description} ({c.status}){c.completionNote ? ` - ${c.completionNote}` : ''}</span>
                {c.status === 'open' && <button type="button" onClick={() => updateCapa(c, 'in_progress')} className="px-2 py-0.5 rounded border">Start CAPA {c.id}</button>}
                {c.status === 'in_progress' && (
                  <>
                    <input aria-label={`Completion note ${c.id}`} value={capaNotes[c.id] ?? ''} onChange={(e) => setCapaNotes({ ...capaNotes, [c.id]: e.target.value })} className="border rounded px-2 py-0.5" />
                    <button type="button" onClick={() => updateCapa(c, 'done')} className="px-2 py-0.5 rounded border">Mark CAPA {c.id} done</button>
                  </>
                )}
              </li>
            ))}
          </ul>
          <div className="flex flex-wrap gap-2">
            <select aria-label="CAPA kind" value={capaKind} onChange={(e) => setCapaKind(e.target.value as typeof capaKind)} className="border rounded px-2 py-1">
              {KINDS.map((k) => <option key={k} value={k}>{k}</option>)}
            </select>
            <input aria-label="CAPA description" value={capaText} onChange={(e) => setCapaText(e.target.value)} className="border rounded px-2 py-1" />
            <input aria-label="CAPA owner" value={capaOwner} onChange={(e) => setCapaOwner(e.target.value)} className="border rounded px-2 py-1" />
            <input aria-label="CAPA due date" type="date" value={capaDue} onChange={(e) => setCapaDue(e.target.value)} className="border rounded px-2 py-1" />
            <button type="button" onClick={addCapa} className="px-3 py-1 rounded border">Add CAPA</button>
          </div>
          <div className="flex flex-wrap gap-2">
            <input aria-label="Closure summary" value={closure} onChange={(e) => setClosure(e.target.value)} className="border rounded px-2 py-1" />
            <button type="button" onClick={close} className="px-3 py-1 rounded border">Close incident</button>
          </div>
        </div>
      )}
    </section>
  );
};
