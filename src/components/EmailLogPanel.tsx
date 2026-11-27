/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Platform console > Email log (saas_admin / platform_admin): every e-mail the application sent (sales-inbox notice, submitter acknowledgement,
 * welcome e-mails), filterable, with the exact message as sent. The HTML is shown ONLY inside a sandboxed iframe (sandbox="" : no scripts, no
 * same-origin, no forms, no top navigation) through srcdoc, never injected into the page. Read only: no resend (docs/EMAILS.md).
 * Keycloak's own e-mails (password reset, verification) are sent by Keycloak and do not appear here.
 */
import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { Mail, RefreshCw, X } from 'lucide-react';
import { Badge, Button, EmptyState, PageHeader, Table, controlCls, type BadgeTone } from './ui';
import { Page, Panel, Toolbar } from './ui/page';
import { problemMessage } from '../api/moduleSource';
import { getApiRuntime, getApiRuntimeVersion, subscribeApiRuntime } from '../api/apiRuntime';
import { createEmailLogApi, type EmailKind, type EmailLogDetail, type EmailLogItem, type EmailStatus } from '../api/emailLogApi';

const KIND_LABEL: Record<EmailKind, [string, string]> = {
  inquiry_notice: ['Team notice (website form)', 'Avis à l’équipe (formulaire du site)'],
  inquiry_ack: ['Acknowledgement to submitter', 'Accusé de réception au demandeur'],
  welcome_tenant_admin: ['Welcome: facility administrator', 'Bienvenue : administrateur d’établissement'],
  welcome_staff: ['Welcome: staff member', 'Bienvenue : membre du personnel'],
};
const STATUS_LABEL: Record<EmailStatus, [string, string, BadgeTone]> = {
  QUEUED: ['Queued', 'En file', 'info'],
  SENT: ['Sent', 'Envoyé', 'ok'],
  FAILED: ['Failed', 'Échec', 'danger'],
  SKIPPED: ['Not sent (SMTP off)', 'Non envoyé (SMTP inactif)', 'warn'],
};

export const EmailLogPanel: React.FC<{ language: 'en' | 'fr' }> = ({ language }) => {
  const L = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const [rtVersion, setRtVersion] = useState(getApiRuntimeVersion());
  useEffect(() => subscribeApiRuntime(() => setRtVersion(getApiRuntimeVersion())), []);
  const api = useMemo(() => {
    const rt = getApiRuntime();
    return rt ? createEmailLogApi(rt.client) : null;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [rtVersion]);

  const [kind, setKind] = useState<EmailKind | ''>('');
  const [status, setStatus] = useState<EmailStatus | ''>('');
  const [q, setQ] = useState('');
  const [items, setItems] = useState<EmailLogItem[]>([]);
  const [cursor, setCursor] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [detail, setDetail] = useState<EmailLogDetail | null>(null);
  const [showText, setShowText] = useState(false);

  const load = useCallback((more?: string | null) => {
    if (!api) return;
    setLoading(true);
    api.list({ kind: kind || undefined, status: status || undefined, q: q.trim() || undefined, cursor: more ?? undefined, limit: 50 }).then((page) => {
      setItems((prev) => (more ? [...prev, ...page.items] : page.items));
      setCursor(page.nextCursor ?? null);
      setError(null);
    }, (e: unknown) => setError(`${L('The e-mail log could not be loaded', 'Le journal des e-mails n’a pas pu être chargé')}: ${problemMessage(e)}`))
      .finally(() => setLoading(false));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [api, kind, status, q]);
  useEffect(() => { const t = setTimeout(() => load(null), 250); return () => clearTimeout(t); }, [load]);

  const open = (id: string) => {
    if (!api) return;
    setShowText(false);
    api.get(id).then(setDetail, (e: unknown) => setError(`${L('This e-mail could not be opened', 'Cet e-mail n’a pas pu être ouvert')}: ${problemMessage(e)}`));
  };

  const when = (iso?: string | null) => (iso ? iso.replace('T', ' ').slice(0, 16) : '');

  return (
    <Page data-testid="email-log">
      <PageHeader
        title={L('Email log', 'Journal des e-mails')}
        subtitle={L('Every e-mail the platform sent, exactly as sent. Password and verification e-mails come from the sign-in service and are not listed here.',
          'Chaque e-mail envoyé par la plateforme, tel qu’il a été envoyé. Les e-mails de mot de passe et de vérification viennent du service de connexion et n’apparaissent pas ici.')}
        actions={<Button tone="plain" onClick={() => load(null)} disabled={!api || loading}><RefreshCw size={16} aria-hidden="true" /> {L('Refresh', 'Actualiser')}</Button>}
      />
      {!api && (
        <EmptyState icon={<Mail size={20} aria-hidden="true" />} title={L('Server not connected', 'Serveur non connecté')}
          body={L('The e-mail log lives on the server. Connect this console to the platform API to see it.', 'Le journal des e-mails est sur le serveur. Connectez cette console à l’API de la plateforme pour le consulter.')} />
      )}
      {api && (
        <Panel>
          <Toolbar>
            <input type="search" className={controlCls} value={q} onChange={(e) => setQ(e.target.value)} maxLength={120}
              placeholder={L('Search recipient, subject or reference', 'Rechercher destinataire, objet ou référence')} aria-label={L('Search', 'Rechercher')} />
            <select value={kind} onChange={(e) => setKind(e.target.value as EmailKind | '')} aria-label={L('Kind', 'Type')} className={controlCls}>
              <option value="">{L('All kinds', 'Tous les types')}</option>
              {(Object.keys(KIND_LABEL) as EmailKind[]).map((k) => <option key={k} value={k}>{L(KIND_LABEL[k][0], KIND_LABEL[k][1])}</option>)}
            </select>
            <select value={status} onChange={(e) => setStatus(e.target.value as EmailStatus | '')} aria-label={L('Status', 'Statut')} className={controlCls}>
              <option value="">{L('All statuses', 'Tous les statuts')}</option>
              {(Object.keys(STATUS_LABEL) as EmailStatus[]).map((s) => <option key={s} value={s}>{L(STATUS_LABEL[s][0], STATUS_LABEL[s][1])}</option>)}
            </select>
          </Toolbar>
          {error && <p role="alert" className="text-sm text-red-700 mb-3" data-testid="email-log-error">{error}</p>}
          {items.length === 0 && !loading ? (
            <EmptyState icon={<Mail size={20} aria-hidden="true" />} title={L('No e-mails', 'Aucun e-mail')} body={L('Nothing matches these filters yet.', 'Rien ne correspond encore à ces filtres.')} />
          ) : (
            <Table label={L('Email log', 'Journal des e-mails')}>
              <thead>
                <tr>
                  <th scope="col">{L('Date', 'Date')}</th>
                  <th scope="col">{L('Kind', 'Type')}</th>
                  <th scope="col">{L('Recipient', 'Destinataire')}</th>
                  <th scope="col">{L('Subject', 'Objet')}</th>
                  <th scope="col">{L('Status', 'Statut')}</th>
                </tr>
              </thead>
              <tbody>
                {items.map((i) => (
                  <tr key={i.id} data-testid="email-log-row" className="cursor-pointer hover:bg-white/60" onClick={() => open(i.id)}>
                    <td className="tabular-nums whitespace-nowrap">{when(i.createdAt)}</td>
                    <td>{L(KIND_LABEL[i.kind]?.[0] ?? i.kind, KIND_LABEL[i.kind]?.[1] ?? i.kind)}</td>
                    <td className="break-all">{i.recipient}{i.bcc ? <span className="block text-xs text-slate-500">{L('Copy', 'Copie')}: {i.bcc}</span> : null}</td>
                    <td>
                      <button type="button" className="text-left text-slate-900 underline-offset-2 hover:underline" onClick={(e) => { e.stopPropagation(); open(i.id); }}>{i.subject}</button>
                      {i.relatedRef ? <span className="block text-xs text-slate-500">{i.relatedRef}</span> : null}
                    </td>
                    <td><Badge tone={STATUS_LABEL[i.status]?.[2] ?? 'neutral'}>{L(STATUS_LABEL[i.status]?.[0] ?? i.status, STATUS_LABEL[i.status]?.[1] ?? i.status)}</Badge></td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
          {cursor && (
            <div className="mt-3 flex justify-center">
              <Button tone="plain" onClick={() => load(cursor)} disabled={loading}>{L('Load more', 'Charger plus')}</Button>
            </div>
          )}
        </Panel>
      )}
      {detail && (
        <Panel data-testid="email-log-detail"
          title={detail.subject}
          actions={<Button tone="plain" size="sm" onClick={() => setDetail(null)} aria-label={L('Close', 'Fermer')}><X size={16} aria-hidden="true" /></Button>}>
          <dl className="grid grid-cols-1 sm:grid-cols-[10rem_1fr] gap-x-4 gap-y-1 text-sm mb-4">
            <dt className="text-slate-500">{L('To', 'À')}</dt><dd className="break-all">{detail.recipient}</dd>
            {detail.bcc && (<><dt className="text-slate-500">{L('Copy (BCC)', 'Copie (Cci)')}</dt><dd className="break-all">{detail.bcc}</dd></>)}
            {detail.replyTo && (<><dt className="text-slate-500">{L('Reply-To', 'Répondre à')}</dt><dd className="break-all">{detail.replyTo}</dd></>)}
            <dt className="text-slate-500">{L('Kind', 'Type')}</dt><dd>{L(KIND_LABEL[detail.kind]?.[0] ?? detail.kind, KIND_LABEL[detail.kind]?.[1] ?? detail.kind)} · {detail.language.toUpperCase()}</dd>
            <dt className="text-slate-500">{L('Status', 'Statut')}</dt>
            <dd>{L(STATUS_LABEL[detail.status]?.[0] ?? detail.status, STATUS_LABEL[detail.status]?.[1] ?? detail.status)}
              {` · ${detail.attempts} ${L('attempt(s)', 'tentative(s)')}`}{detail.sentAt ? ` · ${when(detail.sentAt)}` : ''}{detail.lastError ? ` · ${detail.lastError}` : ''}</dd>
            {detail.relatedRef && (<><dt className="text-slate-500">{L('Reference', 'Référence')}</dt><dd>{detail.relatedRef}</dd></>)}
          </dl>
          <div className="flex gap-2 mb-3" role="group" aria-label={L('Version', 'Version')}>
            <Button size="sm" tone={showText ? 'plain' : 'primary'} onClick={() => setShowText(false)} aria-pressed={!showText}>{L('As sent (HTML)', 'Tel qu’envoyé (HTML)')}</Button>
            <Button size="sm" tone={showText ? 'primary' : 'plain'} onClick={() => setShowText(true)} aria-pressed={showText}>{L('Text version', 'Version texte')}</Button>
          </div>
          {showText ? (
            <pre className="whitespace-pre-wrap break-words text-sm bg-white/70 rounded-lg p-3 border border-slate-200 max-h-[70vh] overflow-auto" data-testid="email-log-text">{detail.textBody}</pre>
          ) : (
            // sandbox="" = every restriction: no scripts, no same-origin, no forms, no popups, no top navigation. srcdoc keeps it off the network origin.
            <iframe title={L('E-mail as sent', 'E-mail tel qu’envoyé')} sandbox="" srcDoc={detail.htmlBody} referrerPolicy="no-referrer"
              className="w-full h-[70vh] rounded-lg border border-slate-200 bg-white" data-testid="email-log-html" />
          )}
        </Panel>
      )}
    </Page>
  );
};

export default EmailLogPanel;
