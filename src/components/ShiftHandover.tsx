/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Shift handover (SBAR, WHO Patient Safety Solution 3) for nurses and clinicians. Server only: GET/POST /outpatient-clinical/handovers,
 * GET /handovers/{id}, POST /handovers/{id}/acknowledge (roles clinician | triage_nurse, flag api.mobile_practitioner). Without the server
 * or with the flag OFF the screen says so and sends nothing. The outgoing nurse writes; the incoming nurse acknowledges (once, If-Match).
 */
import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { ArrowRightLeft, Plus, RefreshCw } from 'lucide-react';
import type { AppRole } from '../types/index';
import { useApiRead, useIdempotentWrite, useModuleApi } from '../api/moduleSource';
import { getApiRuntime } from '../api/apiRuntime';
import { apiIdToken, toProblemInfo, type ProblemInfo } from '../api/apiCommon';
import { decodeJwtPayload } from '../api/keycloakAuth';
import { HANDOVER_FLAG, createHandoverApi, type ShiftHandover as Handover } from '../api/handoverApi';
import { ClinicalPatientPicker, type PickedPatient } from './ClinicalPatientPicker';
import { Badge, Button, EmptyState, FormField, PageHeader, Table, controlCls } from './ui';
import { Dialog, Page, Panel, Segmented } from './ui/page';

type Lang = 'en' | 'fr';
type View = 'incoming' | 'mine' | 'done';

const EN = {
  title: 'Shift handover', subtitle: 'Hand patients over to the next shift with SBAR, and acknowledge the handovers you receive.',
  write: 'Write handover', refresh: 'Refresh', incoming: 'To acknowledge', mine: 'Written by me', done: 'Acknowledged',
  patient: 'Patient', situation: 'Situation', background: 'Background', assessment: 'Assessment', recommendation: 'Recommendation',
  sHint: 'What is happening with the patient now?', bHint: 'Relevant history, diagnosis, treatment so far.',
  aHint: 'Your assessment: what you think the problem is.', rHint: 'What the incoming team should do, and when.',
  writtenBy: 'Written by', writtenAt: 'Written', acknowledgedBy: 'Acknowledged by', status: 'Status', actions: 'Actions',
  open: 'Open', acknowledged: 'Acknowledged', view: 'View', acknowledge: 'Acknowledge', ackConfirm: 'Confirm you have read this handover and take over the patient.',
  ownHandover: 'You wrote this handover: the incoming nurse or doctor acknowledges it.', you: 'You',
  save: 'Save handover', cancel: 'Cancel', close: 'Close', saved: 'Handover saved.', acked: 'Handover acknowledged.',
  required: 'Required.', pickPatient: 'Choose the patient this handover is about.',
  loading: 'Loading handovers…', emptyIncoming: 'Nothing to acknowledge', emptyIncomingBody: 'Handovers written by the outgoing shift appear here.',
  emptyMine: 'You have not written a handover', emptyMineBody: 'Write one for each patient you hand over at the end of your shift.',
  emptyDone: 'No acknowledged handovers yet', list: 'Handovers',
  offTitle: 'Shift handover is not switched on', offBody: 'Handovers are shared through the hospital server. An administrator switches on the mobile practitioner module (shift handover) for your clinic; until then nothing is sent.',
  noServerTitle: 'Shift handover needs the hospital server', noServerBody: 'This device is working on its own copy, so handovers cannot be shared with the next shift.',
  e403: 'Your role cannot open shift handovers on the server.', e404: 'Shift handover is not switched on for your clinic.',
  e409: 'This handover was already acknowledged.', e412: 'This handover changed in the meantime. Refresh and try again.',
  e422: 'The server did not accept this: ', network: 'The server cannot be reached. Nothing was saved; pressing the button again is safe.',
  // patient picker
  'Facility': 'Facility', 'Clear patient': 'Clear patient', 'Search by name or clinic number': 'Search by name or clinic number', 'Search patients': 'Search patients',
  'Patient ID': 'Patient ID', 'Use this patient': 'Use this patient', 'Patient search is not enabled for your clinic: type the patient ID.': 'Patient search is not enabled for your clinic: type the patient ID.',
  'No patient found.': 'No patient found.', 'Search results': 'Search results',
};
type Key = keyof typeof EN;
const FR: Record<Key, string> = {
  title: 'Relève de service', subtitle: 'Transmettez vos patients à l’équipe suivante avec SBAR et prenez en compte les relèves reçues.',
  write: 'Rédiger la relève', refresh: 'Actualiser', incoming: 'À prendre en compte', mine: 'Rédigées par moi', done: 'Prises en compte',
  patient: 'Patient', situation: 'Situation', background: 'Contexte', assessment: 'Évaluation', recommendation: 'Recommandation',
  sHint: 'Que se passe-t-il pour le patient maintenant ?', bHint: 'Antécédents utiles, diagnostic, traitement en cours.',
  aHint: 'Votre évaluation : quel est le problème selon vous.', rHint: 'Ce que l’équipe suivante doit faire, et quand.',
  writtenBy: 'Rédigée par', writtenAt: 'Rédigée le', acknowledgedBy: 'Prise en compte par', status: 'Statut', actions: 'Actions',
  open: 'Ouverte', acknowledged: 'Prise en compte', view: 'Voir', acknowledge: 'Prendre en compte', ackConfirm: 'Confirmez avoir lu cette relève et prendre en charge le patient.',
  ownHandover: 'Vous avez rédigé cette relève : l’infirmier(ère) ou le médecin entrant la prend en compte.', you: 'Vous',
  save: 'Enregistrer la relève', cancel: 'Annuler', close: 'Fermer', saved: 'Relève enregistrée.', acked: 'Relève prise en compte.',
  required: 'Obligatoire.', pickPatient: 'Choisissez le patient concerné par cette relève.',
  loading: 'Chargement des relèves…', emptyIncoming: 'Rien à prendre en compte', emptyIncomingBody: 'Les relèves rédigées par l’équipe sortante apparaissent ici.',
  emptyMine: 'Vous n’avez rédigé aucune relève', emptyMineBody: 'Rédigez-en une pour chaque patient transmis en fin de garde.',
  emptyDone: 'Aucune relève prise en compte', list: 'Relèves',
  offTitle: 'La relève de service n’est pas activée', offBody: 'Les relèves sont partagées par le serveur de l’hôpital. Un administrateur active le module praticien mobile (relève de service) pour votre clinique ; d’ici là, rien n’est envoyé.',
  noServerTitle: 'La relève de service nécessite le serveur de l’hôpital', noServerBody: 'Cet appareil travaille sur sa propre copie : les relèves ne peuvent pas être partagées avec l’équipe suivante.',
  e403: 'Votre rôle ne peut pas ouvrir les relèves sur le serveur.', e404: 'La relève de service n’est pas activée pour votre clinique.',
  e409: 'Cette relève a déjà été prise en compte.', e412: 'Cette relève a changé entre-temps. Actualisez puis réessayez.',
  e422: 'Le serveur n’a pas accepté : ', network: 'Le serveur est injoignable. Rien n’a été enregistré ; vous pouvez réappuyer sans risque.',
  'Facility': 'Établissement', 'Clear patient': 'Retirer le patient', 'Search by name or clinic number': 'Rechercher par nom ou numéro de dossier', 'Search patients': 'Rechercher des patients',
  'Patient ID': 'Identifiant du patient', 'Use this patient': 'Utiliser ce patient', 'Patient search is not enabled for your clinic: type the patient ID.': 'La recherche de patients n’est pas activée pour votre clinique : saisissez l’identifiant du patient.',
  'No patient found.': 'Aucun patient trouvé.', 'Search results': 'Résultats de recherche',
};

export function handoverText(lang: Lang) {
  const d = lang === 'fr' ? FR : EN;
  return (k: string) => (d as Record<string, string>)[k] ?? k;
}

function problemText(p: ProblemInfo, t: (k: Key) => string): string {
  if (p.kind === 'network') return t('network');
  if (p.status === 403) return t('e403');
  if (p.status === 404) return t('e404');
  if (p.status === 409) return t('e409');
  if (p.status === 412) return t('e412');
  if (p.status === 400 || p.status === 422) return `${t('e422')}${p.message}`;
  return p.message;
}

function fmt(iso: string | null | undefined, lang: Lang): string {
  if (!iso) return '';
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleString(lang === 'fr' ? 'fr-FR' : 'en-GB', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
}

/** Subject of the signed-in account's API token (the server's actor id), or null when unknown. */
function useTokenSubject(): string | null {
  const [sub, setSub] = useState<string | null>(null);
  useEffect(() => {
    let live = true;
    void apiIdToken().then((tok) => {
      if (!live || !tok) return;
      try { const s = decodeJwtPayload(tok).sub; if (typeof s === 'string') setSub(s); } catch { /* not a JWT: unknown */ }
    });
    return () => { live = false; };
  }, []);
  return sub;
}

export const ShiftHandover: React.FC<{ language: Lang; roles: AppRole[] }> = ({ language }) => {
  const lang: Lang = language === 'fr' ? 'fr' : 'en';
  const t = useMemo(() => handoverText(lang), [lang]) as (k: Key) => string;
  const api = useModuleApi(HANDOVER_FLAG, createHandoverApi);
  const hasServer = !!getApiRuntime();
  const me = useTokenSubject();
  const list = useApiRead(api, useCallback(async (a: NonNullable<typeof api>) => (await a.list({ limit: 100 })).items ?? [], []));
  const [view, setView] = useState<View>('incoming');
  const [detail, setDetail] = useState<Handover | null>(null);
  const [writing, setWriting] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);

  if (!api) {
    return (
      <Page narrow>
        <PageHeader title={t('title')} subtitle={t('subtitle')} />
        <EmptyState icon={<ArrowRightLeft className="w-6 h-6" />} title={hasServer ? t('offTitle') : t('noServerTitle')} body={hasServer ? t('offBody') : t('noServerBody')} />
      </Page>
    );
  }

  const all = list.items ?? [];
  const mine = (h: Handover) => !!me && h.writtenBy === me;
  const rows = {
    incoming: all.filter((h) => h.status === 'open' && !mine(h)),
    mine: all.filter((h) => mine(h)),
    done: all.filter((h) => h.status === 'acknowledged'),
  };
  const shown = rows[view];
  const emptyTitle = view === 'incoming' ? t('emptyIncoming') : view === 'mine' ? t('emptyMine') : t('emptyDone');
  const emptyBody = view === 'incoming' ? t('emptyIncomingBody') : view === 'mine' ? t('emptyMineBody') : undefined;
  const who = (id: string | null | undefined) => (id && me && id === me ? t('you') : id ?? '');

  return (
    <Page>
      <PageHeader
        title={t('title')}
        subtitle={t('subtitle')}
        actions={<>
          <Button tone="plain" onClick={list.reload} aria-label={t('refresh')}><RefreshCw className="w-4 h-4" aria-hidden="true" /><span className="hidden sm:inline">{t('refresh')}</span></Button>
          <Button onClick={() => { setNotice(null); setWriting(true); }}><Plus className="w-4 h-4" aria-hidden="true" />{t('write')}</Button>
        </>}
      />
      {notice && <p role="status" className="text-sm text-emerald-800 bg-emerald-50 border border-emerald-200 rounded-lg px-3 py-2">{notice}</p>}
      <Segmented<View> label={t('list')} value={view} onChange={setView}
        options={[{ value: 'incoming', label: t('incoming'), count: rows.incoming.length }, { value: 'mine', label: t('mine'), count: rows.mine.length }, { value: 'done', label: t('done'), count: rows.done.length }]} />
      <Panel>
        {list.loadError ? (
          <div role="alert" className="text-sm text-red-800 bg-red-50 border border-red-200 rounded-lg px-3 py-2 flex flex-wrap items-center gap-3">
            <span>{list.loadError}</span>
            <Button size="sm" tone="plain" onClick={list.reload}>{t('refresh')}</Button>
          </div>
        ) : list.loading ? (
          <p role="status" className="text-sm text-slate-600">{t('loading')}</p>
        ) : shown.length === 0 ? (
          <EmptyState title={emptyTitle} body={emptyBody} />
        ) : (
          <Table label={t('list')}>
            <thead><tr><th scope="col">{t('patient')}</th><th scope="col" className="hidden md:table-cell">{t('situation')}</th><th scope="col" className="hidden sm:table-cell">{t('writtenAt')}</th><th scope="col">{t('status')}</th><th scope="col">{t('actions')}</th></tr></thead>
            <tbody>
              {shown.map((h) => (
                <tr key={h.id} data-testid="handover-row">
                  <td className="sm:min-w-40">
                    <span className="font-medium text-slate-900">{h.patientName}</span>
                    {h.clinicNumber && <span className="block text-xs text-slate-500">{h.clinicNumber}</span>}
                    <span className="sm:hidden block text-xs text-slate-500">{fmt(h.writtenAt, lang)}</span>
                  </td>
                  <td className="hidden md:table-cell max-w-md"><span className="line-clamp-2">{h.situation}</span></td>
                  <td className="hidden sm:table-cell whitespace-nowrap">{fmt(h.writtenAt, lang)}<span className="block text-xs text-slate-500">{who(h.writtenBy)}</span></td>
                  <td><Badge tone={h.status === 'open' ? 'warn' : 'ok'}>{h.status === 'open' ? t('open') : t('acknowledged')}</Badge></td>
                  <td><Button size="sm" tone="plain" onClick={() => { setNotice(null); setDetail(h); }}>{t('view')}</Button></td>
                </tr>
              ))}
            </tbody>
          </Table>
        )}
      </Panel>
      {detail && (
        <HandoverDetail api={api} handover={detail} own={mine(detail)} lang={lang} t={t} who={who}
          onClose={() => setDetail(null)} onAcknowledged={() => { setDetail(null); setNotice(t('acked')); list.reload(); }} />
      )}
      {writing && (
        <WriteHandover api={api} t={t} onClose={() => setWriting(false)} onSaved={() => { setWriting(false); setNotice(t('saved')); setView('mine'); list.reload(); }} />
      )}
    </Page>
  );
};

type Api = ReturnType<typeof createHandoverApi>;

const HandoverDetail: React.FC<{
  api: Api; handover: Handover; own: boolean; lang: Lang; t: (k: Key) => string; who: (id: string | null | undefined) => string;
  onClose: () => void; onAcknowledged: () => void;
}> = ({ api, handover, own, lang, t, who, onClose, onAcknowledged }) => {
  const [h, setH] = useState(handover);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  // The list row can be stale: read the current version before acting.
  useEffect(() => {
    let live = true;
    api.get(handover.id).then((x) => { if (live) setH(x); }, () => { /* keep the row; the acknowledge call reports any problem */ });
    return () => { live = false; };
  }, [api, handover.id]);
  const ack = async () => {
    setBusy(true); setError(null);
    try { await api.acknowledge(h.id, h.version); onAcknowledged(); } catch (e) { setError(problemText(toProblemInfo(e), t)); } finally { setBusy(false); }
  };
  const canAck = h.status === 'open' && !own;
  const sbar: Array<[Key, string]> = [['situation', h.situation], ['background', h.background], ['assessment', h.assessment], ['recommendation', h.recommendation]];
  return (
    <Dialog title={h.patientName} subtitle={h.clinicNumber ?? undefined} onClose={onClose} closeLabel={t('close')} size="lg"
      footer={<>
        <Button tone="plain" onClick={onClose}>{t('close')}</Button>
        {canAck && <Button onClick={() => void ack()} busy={busy}>{t('acknowledge')}</Button>}
      </>}>
      <dl className="space-y-3">
        {sbar.map(([k, v]) => (
          <div key={k}>
            <dt className="text-sm font-semibold text-slate-900">{t(k)}</dt>
            <dd className="text-sm text-slate-700 whitespace-pre-wrap">{v}</dd>
          </div>
        ))}
        <div className="pt-3 border-t border-slate-100 grid sm:grid-cols-2 gap-3 text-sm">
          <div><dt className="text-xs text-slate-500">{t('writtenBy')}</dt><dd>{who(h.writtenBy)} · {fmt(h.writtenAt, lang)}</dd></div>
          <div><dt className="text-xs text-slate-500">{t('status')}</dt><dd><Badge tone={h.status === 'open' ? 'warn' : 'ok'}>{h.status === 'open' ? t('open') : t('acknowledged')}</Badge></dd></div>
          {h.acknowledgedAt && <div><dt className="text-xs text-slate-500">{t('acknowledgedBy')}</dt><dd>{who(h.acknowledgedBy)} · {fmt(h.acknowledgedAt, lang)}</dd></div>}
        </div>
      </dl>
      {canAck && <p className="text-sm text-slate-600">{t('ackConfirm')}</p>}
      {own && h.status === 'open' && <p className="text-sm text-slate-600">{t('ownHandover')}</p>}
      {error && <p role="alert" className="text-sm text-red-700">{error}</p>}
    </Dialog>
  );
};

const WriteHandover: React.FC<{ api: Api; t: (k: Key) => string; onClose: () => void; onSaved: () => void }> = ({ api, t, onClose, onSaved }) => {
  const [patient, setPatient] = useState<PickedPatient | null>(null);
  const [f, setF] = useState({ situation: '', background: '', assessment: '', recommendation: '' });
  const [tried, setTried] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const write = useIdempotentWrite();
  const fields: Array<{ k: keyof typeof f; hint: Key }> = [
    { k: 'situation', hint: 'sHint' }, { k: 'background', hint: 'bHint' }, { k: 'assessment', hint: 'aHint' }, { k: 'recommendation', hint: 'rHint' },
  ];
  const missing = (k: keyof typeof f) => tried && !f[k].trim();
  const save = async () => {
    setTried(true); setError(null);
    if (!patient) { setError(t('pickPatient')); return; }
    if (fields.some(({ k }) => !f[k].trim())) return;
    const input = { patientId: patient.id, situation: f.situation.trim(), background: f.background.trim(), assessment: f.assessment.trim(), recommendation: f.recommendation.trim() };
    setBusy(true);
    try { await write(input, (key) => api.write(input, key)); onSaved(); } catch (e) { setError(problemText(toProblemInfo(e), t)); } finally { setBusy(false); }
  };
  return (
    <Dialog title={t('write')} onClose={onClose} closeLabel={t('close')} size="lg" closeOnBackdropClick={false}
      footer={<>
        <Button tone="plain" onClick={onClose}>{t('cancel')}</Button>
        <Button onClick={() => void save()} busy={busy}>{t('save')}</Button>
      </>}>
      <ClinicalPatientPicker idPrefix="handover-patient" label={t('patient')} value={patient} onChange={setPatient} t={t as (s: string) => string} />
      {fields.map(({ k, hint }) => (
        <FormField key={k} label={t(k)} hint={t(hint)} required error={missing(k) ? t('required') : null}>
          {(p) => <textarea {...p} rows={3} className={controlCls} value={f[k]} onChange={(e) => setF({ ...f, [k]: e.target.value })} />}
        </FormField>
      ))}
      {error && <p role="alert" className="text-sm text-red-700">{error}</p>}
    </Dialog>
  );
};
