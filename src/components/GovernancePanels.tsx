/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Governance panels, each behind its own flag and rendering nothing (zero requests) when OFF:
 *  - ESignaturePanel (api.e_signature): sign a document hash with a stated intent, verify one signature or the whole hash chain;
 *  - AccessReviewPanel (api.access_review): the role-assignment report and a reviewer attestation bound to that report's hash;
 *  - TerminologyPanel (api.governance): the clinic's code-system catalogue, concept search and maker-checker concept maps;
 *  - ServerTemplatesPanel (api.governance): versioned document templates (create, edit with If-Match).
 * Creates carry an Idempotency-Key; edits of an existing record carry If-Match with its version. Content is clinic-entered; nothing is bundled.
 */
import React, { useState } from 'react';
import { useModuleApi } from '../api/moduleSource';
import { createESignatureApi, createAccessReviewApi, createTerminologyCatalogueApi, createDocumentTemplatesApi, type TemplateInput, type TemplateView } from '../api/financeGovernanceApi';
import { tr } from '../i18n/wiringScreens';
import { Btn, Feedback, Field, ResultView, Shell, nonEmpty, useAction, type PanelProps, useList } from './wiring/kit.tsx';

const ErrBanner: React.FC<{ text: string | null; what: string }> = ({ text, what }) => (text ? <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900">{what}: {text}</div> : null);

export const ESignaturePanel: React.FC<PanelProps> = ({ language }) => {
  const api = useModuleApi('e_signature', createESignatureApi);
  const list = useList(api, async (x) => (await x.list()).items);
  const [v, setV] = useState<Record<string, string>>({});
  const [shown, setShown] = useState<unknown>(null);
  const a = useAction(language);
  if (!api) return null;
  const t = tr(language);
  const set = (k: string) => (x: string) => setV((o) => ({ ...o, [k]: x }));

  const sign = async () => {
    if (!nonEmpty(v.documentType ?? '') || !nonEmpty(v.documentRef ?? '') || !/^[0-9a-f]{64}$/.test(v.documentHash ?? '') || !nonEmpty(v.intentText ?? '') || v.consent !== 'true') {
      a.setNotice(null); a.setError(t('Document type, reference, a 64-character lowercase SHA-256 hash, the statement of intent and your consent to sign electronically are required.', 'Type, référence, empreinte SHA-256 de 64 caractères minuscules, déclaration d’intention et consentement à la signature électronique sont obligatoires.')); return;
    }
    const body = { documentType: v.documentType.trim(), documentRef: v.documentRef.trim(), documentHash: v.documentHash, intentText: v.intentText.trim(), consentElectronic: true };
    const out = await a.run(t('Not signed', 'Non signé'), body, (key) => api.sign(body, key), t('Signed and added to the chain.', 'Signé et ajouté à la chaîne.'));
    if (out) { setShown(out); list.reload(); }
  };
  const verify = (id: string) => async () => { setShown(null); const out = await a.run(t('Verification failed', 'Vérification impossible'), { id, v: v.documentHash }, () => api.verify(id, nonEmpty(v.documentHash ?? '')), t('Verification complete.', 'Vérification terminée.')); if (out) setShown(out); };
  const chain = async () => { setShown(null); const out = await a.run(t('Verification failed', 'Vérification impossible'), { op: 'chain' }, () => api.verifyChain(), t('Chain verification complete.', 'Vérification de la chaîne terminée.')); if (out) setShown(out); };

  return (
    <Shell testId="e-signature-panel" language={language} title={t('Electronic signatures (server)', 'Signatures électroniques (serveur)')}
      hint={t('Signs a document’s SHA-256 hash, not the document itself. Each signature is chained to the previous one and cannot be edited.', 'Signe l’empreinte SHA-256 d’un document, pas le document. Chaque signature est chaînée à la précédente et ne peut pas être modifiée.')}>
      <ErrBanner text={list.loadError} what={t('Could not load signatures', 'Impossible de charger les signatures')} />
      <ul aria-label={t('Signatures', 'Signatures')}>
        {(list.items ?? []).map((s) => <li key={s.id}>#{s.sequence} · {s.documentType} {s.documentRef} · {s.signerId} · {s.signedAt} <Btn tone="plain" busy={a.busy} onClick={verify(s.id)}>{t('Verify', 'Vérifier')}<span className="sr-only"> #{s.sequence}</span></Btn></li>)}
      </ul>
      <Btn tone="plain" busy={a.busy} onClick={chain}>{t('Verify the whole chain', 'Vérifier toute la chaîne')}</Btn>
      <fieldset className="border rounded p-2 grid gap-2 sm:grid-cols-2">
        <legend className="font-medium">{t('Sign a document', 'Signer un document')}</legend>
        <Field label={t('Document type', 'Type de document')} value={v.documentType ?? ''} onChange={set('documentType')} required />
        <Field label={t('Document reference', 'Référence du document')} value={v.documentRef ?? ''} onChange={set('documentRef')} required />
        <Field label={t('Document SHA-256 (lowercase hex)', 'SHA-256 du document (hex minuscule)')} value={v.documentHash ?? ''} onChange={set('documentHash')} required />
        <Field label={t('Statement of intent', 'Déclaration d’intention')} value={v.intentText ?? ''} onChange={set('intentText')} required />
        <Field type="checkbox" label={t('I consent to sign electronically', 'Je consens à signer électroniquement')} value={v.consent ?? 'false'} onChange={set('consent')} />
        <div className="self-end"><Btn onClick={sign} busy={a.busy}>{t('Sign', 'Signer')}</Btn></div>
      </fieldset>
      <Feedback error={a.error} notice={a.notice} />
      <ResultView value={shown} label={t('Result', 'Résultat')} />
    </Shell>
  );
};

export const AccessReviewPanel: React.FC<PanelProps> = ({ language }) => {
  const api = useModuleApi('access_review', createAccessReviewApi);
  const report = useList(api, async (x) => [await x.report()]);
  const past = useList(api, async (x) => (await x.attestations({ limit: 50 })).items);
  const [decision, setDecision] = useState('');
  const [comment, setComment] = useState('');
  const a = useAction(language);
  if (!api) return null;
  const t = tr(language);
  const r = report.items?.[0];
  const attest = async () => {
    if (!r || (decision !== 'approved' && decision !== 'changes_required')) { a.setNotice(null); a.setError(t('Load the report and choose a decision first.', 'Chargez le rapport et choisissez d’abord une décision.')); return; }
    const body = { decision: decision as 'approved' | 'changes_required', comment: nonEmpty(comment) ?? null, reportHash: r.reportHash };
    const out = await a.run(t('Attestation not saved', 'Attestation non enregistrée'), body, (key) => api.attest(body, key), t('Attestation recorded.', 'Attestation enregistrée.'));
    if (out) past.reload();
  };
  return (
    <Shell testId="access-review-panel" language={language} title={t('Access review (server)', 'Revue des accès (serveur)')}
      hint={t('Review who holds which role, then attest. Your attestation is tied to this report’s hash; a changed report needs a new attestation.', 'Vérifiez qui détient quel rôle, puis attestez. Votre attestation est liée à l’empreinte de ce rapport ; un rapport modifié exige une nouvelle attestation.')}>
      <ErrBanner text={report.loadError ?? past.loadError} what={t('Could not load the review', 'Impossible de charger la revue')} />
      {r && <>
        <p>{r.subjectCount} {t('people', 'personnes')} · {r.assignmentCount} {t('role assignments', 'attributions de rôle')} · {t('report hash', 'empreinte')} <code>{r.reportHash}</code></p>
        <div className="overflow-auto max-h-64" tabIndex={0} aria-label={t('Role assignments', 'Attributions de rôle')}>
          <table className="w-full text-left"><thead><tr><th scope="col">{t('Person', 'Personne')}</th><th scope="col">{t('Role', 'Rôle')}</th><th scope="col">{t('Granted', 'Attribué')}</th><th scope="col">{t('By', 'Par')}</th></tr></thead>
            <tbody>{(r.rows ?? []).map((x, i) => <tr key={`${x.subjectId}-${x.roleKey}-${i}`}><td>{x.subjectId}</td><td>{x.roleName}</td><td>{x.grantedAt}</td><td>{x.grantedBy}</td></tr>)}</tbody></table>
        </div>
      </>}
      <div className="grid gap-2 sm:grid-cols-3">
        <Field label={t('Decision', 'Décision')} value={decision} onChange={setDecision} options={['approved', 'changes_required']} required />
        <Field label={t('Comment', 'Commentaire')} value={comment} onChange={setComment} />
        <div className="self-end"><Btn onClick={attest} busy={a.busy}>{t('Attest', 'Attester')}</Btn></div>
      </div>
      <Feedback error={a.error} notice={a.notice} />
      <ul aria-label={t('Earlier attestations', 'Attestations précédentes')}>{(past.items ?? []).map((p) => <li key={p.id}>{p.attestedAt} · {p.reviewerId} · {p.decision}</li>)}</ul>
    </Shell>
  );
};

export const TerminologyPanel: React.FC<PanelProps> = ({ language }) => {
  const api = useModuleApi('governance', createTerminologyCatalogueApi);
  const systems = useList(api, async (x) => (await x.listSystems()).items);
  const maps = useList(api, async (x) => (await x.listMaps()).items);
  const [v, setV] = useState<Record<string, string>>({});
  const [found, setFound] = useState<unknown>(null);
  const [elements, setElements] = useState<unknown>(null);
  const a = useAction(language);
  if (!api) return null;
  const t = tr(language);
  const set = (k: string) => (x: string) => setV((o) => ({ ...o, [k]: x }));
  const need = (ok: boolean) => { if (!ok) { a.setNotice(null); a.setError(t('Please fill in the required fields.', 'Veuillez renseigner les champs obligatoires.')); } return ok; };

  const addSystem = async () => {
    if (!need(!!nonEmpty(v.name ?? '') && !!nonEmpty(v.uri ?? '') && !!nonEmpty(v.version ?? ''))) return;
    const body = { name: v.name.trim(), uri: v.uri.trim(), version: v.version.trim() };
    const out = await a.run(t('Code system not saved', 'Système de codes non enregistré'), body, (key) => api.createSystem(body, key), t('Code system added as a draft.', 'Système de codes ajouté en brouillon.'));
    if (out) systems.reload();
  };
  const status = (id: string, rowVersion: number, s: 'active' | 'retired') => async () => {
    const out = await a.run(t('Status not changed', 'Statut non modifié'), { id, rowVersion, s }, () => api.setSystemStatus(id, rowVersion, s), t('Status changed.', 'Statut modifié.'));
    if (out) systems.reload();
  };
  const addConcept = async () => {
    if (!need(!!v.systemId && !!nonEmpty(v.code ?? '') && !!nonEmpty(v.display ?? ''))) return;
    const body = { code: v.code.trim(), display: v.display.trim() };
    await a.run(t('Concept not saved', 'Concept non enregistré'), { s: v.systemId, ...body }, (key) => api.addConcept(v.systemId, body, key), t('Concept added.', 'Concept ajouté.'));
  };
  const search = async () => {
    if (!need(!!nonEmpty(v.q ?? ''))) return;
    setFound(null); const out = await a.run(t('Search failed', 'Recherche impossible'), { q: v.q, s: v.searchSystem }, () => api.search(v.q.trim(), nonEmpty(v.searchSystem ?? '')));
    if (out) setFound(out.items.length ? out.items.map((c) => `${c.code}: ${c.display}`) : t('No concept found.', 'Aucun concept trouvé.'));
  };
  const addMap = async () => {
    if (!need(!!nonEmpty(v.mapName ?? '') && !!v.sourceSystemId && !!v.targetSystemId)) return;
    const body = { name: v.mapName.trim(), sourceSystemId: v.sourceSystemId, targetSystemId: v.targetSystemId };
    const out = await a.run(t('Concept map not saved', 'Table de correspondance non enregistrée'), body, (key) => api.createMap(body, key), t('Concept map added.', 'Table de correspondance ajoutée.'));
    if (out) maps.reload();
  };
  const addElement = async () => {
    if (!need(!!v.mapId && !!nonEmpty(v.sourceCode ?? '') && !!nonEmpty(v.targetCode ?? ''))) return;
    const body = { sourceCode: v.sourceCode.trim(), targetCode: v.targetCode.trim() };
    await a.run(t('Mapping not saved', 'Correspondance non enregistrée'), { m: v.mapId, ...body }, (key) => api.addElement(v.mapId, body, key), t('Mapping proposed; a different person must approve it.', 'Correspondance proposée ; une autre personne doit l’approuver.'));
  };
  const showElements = async () => {
    if (!need(!!v.mapId)) return;
    setElements(null); const out = await a.run(t('Mappings not loaded', 'Correspondances non chargées'), { m: v.mapId, op: 'list' }, () => api.listElements(v.mapId));
    if (out) setElements(out.items);
  };
  const decide = (approve: boolean) => async () => {
    if (!need(!!v.mapId && !!nonEmpty(v.elementId ?? ''))) return;
    await a.run(t('Decision not saved', 'Décision non enregistrée'), { m: v.mapId, e: v.elementId, approve }, () => api.decideElement(v.mapId, v.elementId.trim(), approve, nonEmpty(v.note ?? '')), approve ? t('Mapping approved.', 'Correspondance approuvée.') : t('Mapping rejected.', 'Correspondance rejetée.'));
  };
  const sysIds = (systems.items ?? []).map((s) => s.id);
  const mapIds = (maps.items ?? []).map((m) => m.id);

  return (
    <Shell testId="terminology-panel" language={language} title={t('Terminology catalogue (server)', 'Catalogue de terminologie (serveur)')}
      hint={t('The clinic’s own code systems and mappings. Mapping decisions need a different person from the proposer.', 'Les systèmes de codes et correspondances propres à la clinique. Une décision sur une correspondance exige une personne différente du proposant.')}>
      <ErrBanner text={systems.loadError ?? maps.loadError} what={t('Could not load the catalogue', 'Impossible de charger le catalogue')} />
      <ul aria-label={t('Code systems', 'Systèmes de codes')}>
        {(systems.items ?? []).map((s) => <li key={s.id}>{s.name} · {s.uri} · {s.version} · {s.status} · <span className="text-slate-500">{s.id}</span>
          {s.status !== 'active' && <> <Btn tone="plain" busy={a.busy} onClick={status(s.id, s.rowVersion, 'active')}>{t('Activate', 'Activer')}<span className="sr-only"> {s.name}</span></Btn></>}
          {s.status === 'active' && <> <Btn tone="plain" busy={a.busy} onClick={status(s.id, s.rowVersion, 'retired')}>{t('Retire', 'Retirer')}<span className="sr-only"> {s.name}</span></Btn></>}</li>)}
      </ul>
      <div className="grid gap-2 sm:grid-cols-4">
        <Field label={t('System name', 'Nom du système')} value={v.name ?? ''} onChange={set('name')} required /><Field label="URI" value={v.uri ?? ''} onChange={set('uri')} required />
        <Field label={t('Version', 'Version')} value={v.version ?? ''} onChange={set('version')} required /><div className="self-end"><Btn onClick={addSystem} busy={a.busy}>{t('Add code system', 'Ajouter le système')}</Btn></div>
        <Field label={t('Add concept to system', 'Ajouter un concept au système')} value={v.systemId ?? ''} onChange={set('systemId')} options={sysIds} required />
        <Field label={t('Code', 'Code')} value={v.code ?? ''} onChange={set('code')} required /><Field label={t('Display text', 'Libellé')} value={v.display ?? ''} onChange={set('display')} required />
        <div className="self-end"><Btn onClick={addConcept} busy={a.busy}>{t('Add concept', 'Ajouter le concept')}</Btn></div>
        <Field label={t('Search concepts', 'Rechercher des concepts')} value={v.q ?? ''} onChange={set('q')} required /><Field label={t('In system (optional)', 'Dans le système (facultatif)')} value={v.searchSystem ?? ''} onChange={set('searchSystem')} options={sysIds} />
        <div className="self-end"><Btn onClick={search} busy={a.busy}>{t('Search', 'Rechercher')}</Btn></div><span />
      </div>
      <ResultView value={found} label={t('Concepts found', 'Concepts trouvés')} />
      <h3 className="font-medium">{t('Concept maps', 'Tables de correspondance')}</h3>
      <ul aria-label={t('Concept maps', 'Tables de correspondance')}>{(maps.items ?? []).map((m) => <li key={m.id}>{m.name} · v{m.mapVersion} · <span className="text-slate-500">{m.id}</span></li>)}</ul>
      <div className="grid gap-2 sm:grid-cols-4">
        <Field label={t('Map name', 'Nom de la table')} value={v.mapName ?? ''} onChange={set('mapName')} required />
        <Field label={t('Source system', 'Système source')} value={v.sourceSystemId ?? ''} onChange={set('sourceSystemId')} options={sysIds} required />
        <Field label={t('Target system', 'Système cible')} value={v.targetSystemId ?? ''} onChange={set('targetSystemId')} options={sysIds} required />
        <div className="self-end"><Btn onClick={addMap} busy={a.busy}>{t('Add concept map', 'Ajouter la table')}</Btn></div>
        <Field label={t('Concept map', 'Table de correspondance')} value={v.mapId ?? ''} onChange={set('mapId')} options={mapIds} required />
        <Field label={t('Source code', 'Code source')} value={v.sourceCode ?? ''} onChange={set('sourceCode')} required /><Field label={t('Target code', 'Code cible')} value={v.targetCode ?? ''} onChange={set('targetCode')} required />
        <div className="self-end space-x-1"><Btn onClick={addElement} busy={a.busy}>{t('Propose mapping', 'Proposer la correspondance')}</Btn><Btn tone="plain" onClick={showElements} busy={a.busy}>{t('List mappings', 'Lister les correspondances')}</Btn></div>
        <Field label={t('Mapping ID to decide', 'ID de correspondance à décider')} value={v.elementId ?? ''} onChange={set('elementId')} /><Field label={t('Decision note', 'Note de décision')} value={v.note ?? ''} onChange={set('note')} />
        <div className="self-end space-x-1"><Btn tone="plain" onClick={decide(true)} busy={a.busy}>{t('Approve mapping', 'Approuver')}</Btn><Btn tone="plain" onClick={decide(false)} busy={a.busy}>{t('Reject mapping', 'Rejeter')}</Btn></div>
      </div>
      <ResultView value={elements} label={t('Mappings', 'Correspondances')} />
      <Feedback error={a.error} notice={a.notice} />
    </Shell>
  );
};

export const ServerTemplatesPanel: React.FC<PanelProps> = ({ language }) => {
  const api = useModuleApi('governance', createDocumentTemplatesApi);
  const list = useList(api, async (x) => (await x.list({ limit: 100 })).items);
  const [editing, setEditing] = useState<TemplateView | null>(null);
  const [v, setV] = useState<Record<string, string>>({ status: 'draft' });
  const a = useAction(language);
  if (!api) return null;
  const t = tr(language);
  const set = (k: string) => (x: string) => setV((o) => ({ ...o, [k]: x }));
  const edit = (x: TemplateView) => () => { setEditing(x); setV({ name: x.name, templateType: x.templateType, content: x.content, status: x.status }); };
  const save = async () => {
    if (!nonEmpty(v.name ?? '') || !nonEmpty(v.templateType ?? '') || !nonEmpty(v.content ?? '')) { a.setNotice(null); a.setError(t('Name, type and content are required.', 'Nom, type et contenu sont obligatoires.')); return; }
    const body: TemplateInput = { name: v.name.trim(), templateType: v.templateType.trim(), content: v.content, status: v.status || 'draft' };
    const out = editing
      ? await a.run(t('Template not saved', 'Modèle non enregistré'), { id: editing.id, v: editing.version, body }, () => api.update(editing.id, editing.version, body), t('New template version saved.', 'Nouvelle version du modèle enregistrée.'))
      : await a.run(t('Template not saved', 'Modèle non enregistré'), body, (key) => api.create(body, key), t('Template created.', 'Modèle créé.'));
    if (out) { setEditing(null); setV({ status: 'draft' }); list.reload(); }
  };
  return (
    <Shell testId="server-templates-panel" language={language} title={t('Document templates (server, versioned)', 'Modèles de documents (serveur, versionnés)')}
      hint={t('Each save creates a new version; saving a stale version is refused (412) so nobody overwrites a colleague’s change.', 'Chaque enregistrement crée une nouvelle version ; enregistrer une version périmée est refusé (412) afin que personne n’écrase la modification d’un collègue.')}>
      <ErrBanner text={list.loadError} what={t('Could not load templates', 'Impossible de charger les modèles')} />
      <ul aria-label={t('Templates', 'Modèles')}>
        {(list.items ?? []).map((x) => <li key={x.id}>{x.name} · {x.templateType} · v{x.version} · {x.status} <Btn tone="plain" onClick={edit(x)}>{t('Edit', 'Modifier')}<span className="sr-only"> {x.name}</span></Btn></li>)}
      </ul>
      <fieldset className="border rounded p-2 grid gap-2 sm:grid-cols-2">
        <legend className="font-medium">{editing ? t(`Edit template (version ${editing.version})`, `Modifier le modèle (version ${editing.version})`) : t('New template', 'Nouveau modèle')}</legend>
        <Field label={t('Name', 'Nom')} value={v.name ?? ''} onChange={set('name')} required /><Field label={t('Type', 'Type')} value={v.templateType ?? ''} onChange={set('templateType')} required />
        <Field label={t('Status', 'Statut')} value={v.status ?? ''} onChange={set('status')} options={['draft', 'active', 'retired']} />
        <Field type="textarea" rows={6} label={t('Content', 'Contenu')} value={v.content ?? ''} onChange={set('content')} required />
        <div className="space-x-1 self-end"><Btn onClick={save} busy={a.busy}>{t('Save', 'Enregistrer')}</Btn>{editing && <Btn tone="plain" onClick={() => { setEditing(null); setV({ status: 'draft' }); }}>{t('Cancel edit', 'Annuler la modification')}</Btn>}</div>
      </fieldset>
      <Feedback error={a.error} notice={a.notice} />
    </Shell>
  );
};
