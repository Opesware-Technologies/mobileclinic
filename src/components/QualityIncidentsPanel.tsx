/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Module 76 incident reporting, RCA and CAPA (api.quality_incidents only; renders nothing when the flag is OFF).
 * Severity scale and lifecycle are server-owned; every refusal is shown, never faked.
 */
import React, { useRef, useState } from 'react';
import { toProblemInfo } from '../api/apiCommon';
import { useModuleApi, useApiRead, problemMessage } from '../api/moduleSource';
import { createQualityIncidentsApi, type QualityIncident, type QualityReportRequest, type QualityCapaRequest, type QualityCapa } from '../api/qualityIncidentsApi';
import { tr } from '../i18n/wiringScreens';
import { useUnsavedChanges, useSubmitGuard, savingLabel, useFieldErrors, requiredMsg, useSaveFeedback, formatDateTime, toDateTimeLocalValue } from '../hooks';

const TYPES: QualityReportRequest['type'][] = ['adverse_event', 'near_miss', 'medication_error', 'other'];
const KINDS: QualityCapaRequest['kind'][] = ['corrective', 'preventive'];

const TYPE_LABEL: Record<string, [string, string]> = {
  adverse_event: ['Adverse event', 'Événement indésirable'], near_miss: ['Near miss', 'Presque-accident'],
  medication_error: ['Medication error', 'Erreur médicamenteuse'], other: ['Other', 'Autre'],
};
const STATUS_LABEL: Record<string, [string, string]> = {
  reported: ['reported', 'signalé'], triaged: ['triaged', 'trié'], investigating: ['investigating', 'en investigation'], actions: ['actions', 'actions'], closed: ['closed', 'clôturé'],
  open: ['open', 'ouvert'], in_progress: ['in progress', 'en cours'], done: ['done', 'terminé'],
};
const KIND_LABEL: Record<string, [string, string]> = { corrective: ['corrective', 'corrective'], preventive: ['preventive', 'préventive'] };

export const QualityIncidentsPanel: React.FC<{ language?: string }> = ({ language }) => {
  const t = tr(language);
  const lbl = (m: Record<string, [string, string]>, k: string) => (m[k] ? t(m[k][0], m[k][1]) : k);
  const api = useModuleApi('quality_incidents', createQualityIncidentsApi);
  const incidents = useApiRead(api, async (a) => (await a.listIncidents({ limit: 100 })).items);
  const severities = useApiRead(api, async (a) => (await a.listSeverityLevels()).items);
  const [facilityId, setFacilityId] = useState('');
  const [type, setType] = useState<QualityReportRequest['type']>('near_miss');
  const [description, setDescription] = useState('');
  const [occurredAt, setOccurredAt] = useState('');
  const [location, setLocation] = useState('');
  const [anonymous, setAnonymous] = useState(false);
  const guard = useSubmitGuard();
  const capaGuard = useSubmitGuard();
  const fe = useFieldErrors();
  const fb = useSaveFeedback(language);
  const reportDirty = !!(facilityId.trim() || description.trim() || occurredAt || location.trim() || anonymous);
  const unsaved = useUnsavedChanges(reportDirty, { language });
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
  const rcaBase = useRef({ findings: '', rootCauses: '' });
  if (!api) return null;

  const fail = (what: string) => (e: unknown) => { setError(`${what}: ${problemMessage(e)}`); };
  const refreshed = (i: QualityIncident) => { setSelected(i); incidents.reload(); };
  const loadCapas = (id: string, gen: number) =>
    api.listCapas(id).then((l) => { if (selGen.current === gen) setCapas(l.items); }, (e) => { if (selGen.current === gen) fail(t('Could not load CAPAs', 'Impossible de charger les CAPA'))(e); });
  const open = (i: QualityIncident) => {
    const detailDirty = findings !== rcaBase.current.findings || rootCauses !== rcaBase.current.rootCauses || !!capaText.trim() || !!closure.trim();
    if (selected && selected.id !== i.id && detailDirty && !unsavedDetail()) return;
    rcaBase.current = { findings: '', rootCauses: '' };
    const gen = ++selGen.current;
    setSelected(i); setError(null); setCapas([]); setCapaNotes({});
    // incident-specific form state must never leak from the previously opened incident
    setFindings(''); setRootCauses(''); setSeverity(''); setClosure('');
    setCapaText(''); setCapaOwner(''); setCapaDue(''); setRcaReady(false);
    loadCapas(i.id, gen);
    api.getRca(i.id).then(
      (r) => { if (selGen.current !== gen) return; rcaBase.current = { findings: r.findings, rootCauses: r.rootCauses }; setFindings(r.findings); setRootCauses(r.rootCauses); setRcaReady(true); },
      (e) => {
        if (selGen.current !== gen) return;
        if (toProblemInfo(e).status === 404) setRcaReady(true); // no RCA recorded yet: safe to author one
        else fail(t('Could not load RCA', 'Impossible de charger l’analyse des causes'))(e);
      },
    );
  };

  const report = async () => {
    const when = occurredAt ? new Date(occurredAt) : null;
    const ok = fe.validate({
      facilityId: facilityId.trim() ? null : requiredMsg(language),
      occurredAt: !when || Number.isNaN(when.getTime()) ? requiredMsg(language)
        : when.getTime() > Date.now() + 60_000 ? t('The incident time cannot be in the future.', 'L’heure de l’incident ne peut pas être dans le futur.') : null,
      description: description.trim() ? null : requiredMsg(language),
    });
    if (!ok || !when) return;
    // occurredAt is what the user entered (local time -> ISO instant), never the save time
    const input: QualityReportRequest = {
      facilityId: facilityId.trim(), type, description: description.trim(), occurredAt: when.toISOString(), anonymous,
      ...(location.trim() ? { location: location.trim() } : {}),
    };
    setError(null);
    try {
      const done = await guard.run(input, (key) => api.reportIncident(input, key));
      if (done === undefined) return;
      setDescription(''); setOccurredAt(''); setLocation(''); setAnonymous(false); fe.clearAll();
      fb.success(t('Incident reported.', 'Incident signalé.'));
      incidents.reload();
    } catch (e) { fb.fail(t('Incident not saved', 'Incident non enregistré'), e); }
  };
  function unsavedDetail() { return window.confirm(t('You have unsaved changes that will be lost. Discard them?', 'Des modifications non enregistrées seront perdues. Les abandonner ?')); }
  const triage = () => selected && severity && api.triageIncident(selected.id, selected.version, { severityCode: severity }).then(refreshed, fail(t('Triage refused', 'Triage refusé')));
  const investigate = () => selected && api.startInvestigation(selected.id, selected.version).then(refreshed, fail(t('Investigation refused', 'Investigation refusée')));
  const saveRca = () => {
    if (!selected || !rcaReady) return;
    const gen = selGen.current;
    api.saveRca(selected.id, { findings, rootCauses }).then(() => { if (selGen.current === gen) { setError(null); rcaBase.current = { findings, rootCauses }; fb.success(t('RCA saved.', 'Analyse enregistrée.')); } }, fail(t('RCA not saved', 'Analyse des causes non enregistrée')));
  };
  const updateCapa = (c: QualityCapa, status: QualityCapa['status']) => {
    const note = (capaNotes[c.id] ?? '').trim();
    if (status === 'done' && !note) { setError(t('A completion note is required to mark a CAPA done.', 'Une note de clôture est requise pour terminer une CAPA.')); return; }
    const gen = selGen.current;
    setError(null);
    api.updateCapaStatus(c.id, c.version, { status, ...(status === 'done' ? { completionNote: note } : {}) })
      .then(() => loadCapas(c.incidentId, gen), fail(t('CAPA update refused', 'Mise à jour CAPA refusée')));
  };
  const addCapa = () => {
    if (!selected) return;
    const input: QualityCapaRequest = { kind: capaKind, description: capaText.trim(), ownerId: capaOwner.trim(), dueDate: capaDue };
    const gen = selGen.current;
    if (!input.description || !input.ownerId || !input.dueDate) { setError(t('CAPA description, owner and due date are required.', 'Description, responsable et échéance de la CAPA sont obligatoires.')); return; }
    capaGuard.run(input, (key) => api.addCapa(selected.id, input, key)).then((r) => { if (r === undefined) return; setCapaText(''); fb.success(t('CAPA added.', 'CAPA ajoutée.')); loadCapas(selected.id, gen); }, fail(t('CAPA not saved', 'CAPA non enregistrée')));
  };
  const close = () => selected && api.closeIncident(selected.id, selected.version, { closureSummary: closure }).then(refreshed, fail(t('Closure refused', 'Clôture refusée')));

  return (
    <section aria-label={t('Incident reporting, RCA and CAPA', 'Signalement des incidents, analyse des causes et CAPA')} data-testid="quality-incidents-panel" className="p-4 rounded-xl border bg-white space-y-3 text-sm">
      <h2 className="font-bold">{t('Incident reporting, RCA and CAPA (server)', 'Signalement des incidents, analyse des causes et CAPA (serveur)')}</h2>
      {incidents.loadError && <div role="alert">{t('Could not load incidents', 'Impossible de charger les incidents')}: {incidents.loadError}</div>}
      {error && <div role="alert">{error}</div>}
      {fb.view}
      <ul>
        {(incidents.items ?? []).map((i) => (
          <li key={i.id}><button type="button" onClick={() => open(i)} className="underline text-left">{lbl(TYPE_LABEL, i.type)} · {lbl(STATUS_LABEL, i.status)} · {formatDateTime(i.occurredAt, language)} · {i.description}</button></li>
        ))}
      </ul>
      <form noValidate onSubmit={(e) => { e.preventDefault(); void report(); }} className="grid gap-2 sm:grid-cols-2" aria-label={t('Report an incident', 'Signaler un incident')}>
        <label className="flex flex-col">{t('Facility', 'Établissement')} *
          <input {...fe.fieldProps('facilityId')} aria-label={t('Incident facility', 'Établissement de l’incident')} value={facilityId} onChange={(e) => { setFacilityId(e.target.value); fe.clearField('facilityId'); }} className="border rounded px-2 py-1" />
          <fe.ErrorFor name="facilityId" />
        </label>
        <label className="flex flex-col">{t('Type', 'Type')}
          <select aria-label={t('Incident type', 'Type d’incident')} value={type} onChange={(e) => setType(e.target.value as typeof type)} className="border rounded px-2 py-1">
            {TYPES.map((k) => <option key={k} value={k}>{lbl(TYPE_LABEL, k)}</option>)}
          </select>
        </label>
        <label className="flex flex-col">{t('When did it happen?', 'Quand cela s’est-il produit ?')} *
          <input {...fe.fieldProps('occurredAt')} type="datetime-local" max={toDateTimeLocalValue()} aria-label={t('Incident occurred at', 'Incident survenu le')} value={occurredAt} onChange={(e) => { setOccurredAt(e.target.value); fe.clearField('occurredAt'); }} className="border rounded px-2 py-1" />
          <fe.ErrorFor name="occurredAt" />
        </label>
        <label className="flex flex-col">{t('Location (optional)', 'Lieu (facultatif)')}
          <input aria-label={t('Incident location', 'Lieu de l’incident')} maxLength={200} value={location} onChange={(e) => setLocation(e.target.value)} className="border rounded px-2 py-1" />
        </label>
        <label className="flex flex-col sm:col-span-2">{t('Description', 'Description')} *
          <textarea {...fe.fieldProps('description')} aria-label={t('Incident description', 'Description de l’incident')} maxLength={4000} rows={3} value={description} onChange={(e) => { setDescription(e.target.value); fe.clearField('description'); }} className="border rounded px-2 py-1" />
          <fe.ErrorFor name="description" />
        </label>
        <div className="sm:col-span-2 space-y-1">
          <label className="flex items-center gap-2">
            <input type="checkbox" aria-label={t('Report anonymously', 'Signaler anonymement')} checked={anonymous} onChange={(e) => setAnonymous(e.target.checked)} />
            {t('Report anonymously', 'Signaler anonymement')}
          </label>
          <p className="text-xs text-slate-600">{anonymous
            ? t('Your identity will not be stored with this report.', 'Votre identité ne sera pas enregistrée avec ce signalement.')
            : t('Reporter: you (the signed-in user is recorded by the server).', 'Déclarant : vous (l’utilisateur connecté est enregistré par le serveur).')}</p>
        </div>
        <div className="sm:col-span-2 flex gap-2">
          <button type="submit" disabled={guard.busy} aria-busy={guard.busy} className="px-3 py-1 rounded bg-teal-700 text-white disabled:opacity-60">{guard.busy ? savingLabel(language) : t('Report incident', 'Signaler l’incident')}</button>
          {reportDirty && <button type="button" onClick={() => { if (unsaved.confirmDiscard()) { setFacilityId(''); setDescription(''); setOccurredAt(''); setLocation(''); setAnonymous(false); fe.clearAll(); guard.reset(); } }} className="px-3 py-1 rounded border">{t('Clear', 'Effacer')}</button>}
        </div>
      </form>
      {selected && (
        <div className="space-y-2 border-t pt-2" data-testid="incident-detail">
          <div className="font-bold">{selected.description} ({lbl(STATUS_LABEL, selected.status)}{selected.severityCode ? `, ${t('severity', 'gravité')} ${selected.severityCode}` : ''}) · {formatDateTime(selected.occurredAt, language)}{selected.anonymous ? ` · ${t('anonymous', 'anonyme')}` : selected.reportedBy ? ` · ${t('reported by', 'signalé par')} ${selected.reportedBy}` : ''}</div>
          <div className="flex flex-wrap gap-2">
            <select aria-label={t('Severity', 'Gravité')} value={severity} onChange={(e) => setSeverity(e.target.value)} className="border rounded px-2 py-1">
              <option value="">{t('Severity', 'Gravité')}</option>
              {(severities.items ?? []).filter((s) => s.active).map((s) => <option key={s.code} value={s.code}>{language === 'fr' && (s as { labelFr?: string }).labelFr ? (s as { labelFr?: string }).labelFr : s.labelEn}</option>)}
            </select>
            <button type="button" onClick={triage} className="px-3 py-1 rounded border">{t('Triage', 'Trier')}</button>
            <button type="button" onClick={investigate} className="px-3 py-1 rounded border">{t('Start investigation', 'Démarrer l’investigation')}</button>
          </div>
          <div className="flex flex-wrap gap-2">
            <input aria-label={t('RCA findings', 'Constats de l’analyse')} disabled={!rcaReady} value={findings} onChange={(e) => setFindings(e.target.value)} className="border rounded px-2 py-1" />
            <input aria-label={t('RCA root causes', 'Causes profondes')} disabled={!rcaReady} value={rootCauses} onChange={(e) => setRootCauses(e.target.value)} className="border rounded px-2 py-1" />
            <button type="button" onClick={saveRca} disabled={!rcaReady} className="px-3 py-1 rounded border">{t('Save RCA', 'Enregistrer l’analyse')}</button>
          </div>
          <ul>
            {capas.map((c) => (
              <li key={c.id} className="flex flex-wrap gap-2 items-center">
                <span>{lbl(KIND_LABEL, c.kind)}: {c.description} ({lbl(STATUS_LABEL, c.status)}){c.completionNote ? ` - ${c.completionNote}` : ''}</span>
                {c.status === 'open' && <button type="button" onClick={() => updateCapa(c, 'in_progress')} className="px-2 py-0.5 rounded border">{t('Start CAPA', 'Démarrer la CAPA')} {c.id}</button>}
                {c.status === 'in_progress' && (
                  <>
                    <input aria-label={`${t('Completion note', 'Note de clôture')} ${c.id}`} value={capaNotes[c.id] ?? ''} onChange={(e) => setCapaNotes({ ...capaNotes, [c.id]: e.target.value })} className="border rounded px-2 py-0.5" />
                    <button type="button" onClick={() => updateCapa(c, 'done')} className="px-2 py-0.5 rounded border">{language === 'fr' ? `Terminer la CAPA ${c.id}` : `Mark CAPA ${c.id} done`}</button>
                  </>
                )}
              </li>
            ))}
          </ul>
          <div className="flex flex-wrap gap-2">
            <select aria-label={t('CAPA kind', 'Type de CAPA')} value={capaKind} onChange={(e) => setCapaKind(e.target.value as typeof capaKind)} className="border rounded px-2 py-1">
              {KINDS.map((k) => <option key={k} value={k}>{lbl(KIND_LABEL, k)}</option>)}
            </select>
            <input aria-label={t('CAPA description', 'Description de la CAPA')} value={capaText} onChange={(e) => setCapaText(e.target.value)} className="border rounded px-2 py-1" />
            <input aria-label={t('CAPA owner', 'Responsable de la CAPA')} value={capaOwner} onChange={(e) => setCapaOwner(e.target.value)} className="border rounded px-2 py-1" />
            <input aria-label={t('CAPA due date', 'Échéance de la CAPA')} type="date" value={capaDue} onChange={(e) => setCapaDue(e.target.value)} className="border rounded px-2 py-1" />
            <button type="button" onClick={addCapa} disabled={capaGuard.busy} aria-busy={capaGuard.busy} className="px-3 py-1 rounded border">{capaGuard.busy ? savingLabel(language) : t('Add CAPA', 'Ajouter une CAPA')}</button>
          </div>
          <div className="flex flex-wrap gap-2">
            <input aria-label={t('Closure summary', 'Résumé de clôture')} value={closure} onChange={(e) => setClosure(e.target.value)} className="border rounded px-2 py-1" />
            <button type="button" onClick={close} className="px-3 py-1 rounded border">{t('Close incident', 'Clôturer l’incident')}</button>
          </div>
        </div>
      )}
    </section>
  );
};
