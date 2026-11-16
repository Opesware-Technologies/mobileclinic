/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Module 86 interop partner registry (api.interop_partners only; renders nothing when the flag is OFF so the offline
 * Integration Gateway is unchanged). Registry only: nothing is sent to a partner. A failed read/write is shown, never faked.
 */
import React, { useState } from 'react';
import { useModuleApi, useApiRead, useIdempotentWrite, problemMessage } from '../api/moduleSource';
import { createInteropPartnersApi, type InteropPartnerRequest } from '../api/interopPartnersApi';

const PROTOCOLS: NonNullable<InteropPartnerRequest['protocol']>[] = ['HL7-FHIR-R4', 'DHIS2-REST', 'MINSANTE-MPI-SOAP/REST'];

export const InteropPartnersPanel: React.FC = () => {
  const api = useModuleApi('interop_partners', createInteropPartnersApi);
  const partners = useApiRead(api, async (a) => (await a.listPartners({ limit: 200 })).items);
  const write = useIdempotentWrite();
  const [name, setName] = useState('');
  const [baseUrl, setBaseUrl] = useState('');
  const [protocol, setProtocol] = useState<NonNullable<InteropPartnerRequest['protocol']>>('HL7-FHIR-R4');
  const [error, setError] = useState<string | null>(null);
  if (!api) return null;

  const add = () => {
    if (!name.trim() || !baseUrl.trim()) { setError('Name and https:// base URL are required.'); return; }
    const input: InteropPartnerRequest = { name: name.trim(), baseUrl: baseUrl.trim(), protocol, active: true };
    setError(null);
    write(input, (key) => api.createPartner(input, key)).then(
      () => { setName(''); setBaseUrl(''); partners.reload(); },
      (e) => setError(`Partner not saved: ${problemMessage(e)}`),
    );
  };

  return (
    <section aria-label="Interop partner registry" data-testid="interop-partners-panel" className="p-4 rounded-xl border bg-white dark:bg-slate-900 space-y-3 text-xs">
      <h2 className="font-bold">Interop partner registry (server)</h2>
      <p className="text-slate-500">Registry only. No message is sent to a partner from here.</p>
      {partners.loadError && <div role="alert">Could not load partners: {partners.loadError}</div>}
      {error && <div role="alert">{error}</div>}
      <ul>
        {(partners.items ?? []).map((p) => (
          <li key={p.id}>{p.name} · {p.protocol} · {p.baseUrl} · {p.active ? 'active' : 'inactive'}</li>
        ))}
      </ul>
      <div className="flex flex-wrap gap-2">
        <input aria-label="Partner name" value={name} onChange={(e) => setName(e.target.value)} className="border rounded px-2 py-1" />
        <input aria-label="Partner base URL" value={baseUrl} onChange={(e) => setBaseUrl(e.target.value)} className="border rounded px-2 py-1" />
        <select aria-label="Partner protocol" value={protocol} onChange={(e) => setProtocol(e.target.value as typeof protocol)} className="border rounded px-2 py-1">
          {PROTOCOLS.map((p) => <option key={p} value={p}>{p}</option>)}
        </select>
        <button type="button" onClick={add} className="px-3 py-1 rounded bg-teal-700 text-white">Register partner</button>
      </div>
    </section>
  );
};
