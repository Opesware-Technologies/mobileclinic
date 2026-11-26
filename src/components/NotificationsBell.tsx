/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Top-bar notification bell: the signed-in staff member's own feed (GET /platform/my-notifications, flag api.mobile_practitioner).
 * Polls about once a minute (usePolling: backs off on errors, pauses in a hidden tab, stops on 401/403/404). Without a server runtime
 * (device-only mode) or with the flag OFF it renders nothing and sends nothing. Escape or a click outside closes the list.
 */
import React, { useCallback, useEffect, useId, useRef, useState } from 'react';
import { Bell, Check } from 'lucide-react';
import { useModuleApi } from '../api/moduleSource';
import { usePolling } from '../api/usePolling';
import { toProblemInfo } from '../api/apiCommon';
import { NOTIFICATIONS_FLAG, createNotificationsApi, type StaffNotification } from '../api/notificationsApi';
import { Badge, type BadgeTone } from './ui';

type Lang = 'en' | 'fr';

/** Titles of the server message keys (same wording as the mobile app). Unknown keys fall back to the key in words. */
const MESSAGES: Record<string, { en: string; fr: string }> = {
  news2_escalation_required: { en: 'NEWS2 escalation: review the patient', fr: 'Escalade NEWS2 : évaluez le patient' },
  result_critical_available: { en: 'New critical result', fr: 'Nouveau résultat critique' },
  result_available: { en: 'New result available', fr: 'Nouveau résultat disponible' },
  imaging_result_available: { en: 'Imaging result available', fr: 'Résultat d’imagerie disponible' },
  task_assigned: { en: 'Task assigned to you', fr: 'Tâche qui vous est assignée' },
  referral_received: { en: 'Referral received', fr: 'Référence reçue' },
  payroll_submitted: { en: 'Payroll submitted for approval', fr: 'Paie soumise pour approbation' },
  staff_license_expiring: { en: 'A staff licence is due to expire', fr: 'Une autorisation d’exercer arrive à échéance' },
  medication_dose_overdue: { en: 'Medication dose overdue', fr: 'Dose de médicament en retard' },
  message_new: { en: 'New Health Chat message', fr: 'Nouveau message dans Discussions santé' },
  message_urgent: { en: 'Urgent Health Chat message', fr: 'Message urgent dans Discussions santé' },
  message_stat: { en: 'STAT Health Chat message: respond now', fr: 'Message STAT dans Discussions santé : répondre maintenant' },
  message_consult: { en: 'Consult request in Health Chats', fr: 'Demande d’avis dans Discussions santé' },
  message_break_glass: { en: 'Emergency access (break-glass) message', fr: 'Message d’accès d’urgence (bris de glace)' },
  shift_reminder: { en: 'Upcoming shift', fr: 'Garde à venir' },
  shift_assigned: { en: 'Shift added to your roster', fr: 'Garde ajoutée à votre planning' },
  shift_changed: { en: 'One of your shifts changed', fr: 'Une de vos gardes a changé' },
  shift_cancelled: { en: 'Shift cancelled', fr: 'Garde annulée' },
  shift_clock_in_reminder: { en: 'Your shift has started: clock in', fr: 'Votre garde a commencé : pointez' },
  shift_swap_requested: { en: 'Swap or cover request', fr: 'Demande d’échange ou de remplacement' },
  shift_swap_accepted: { en: 'Shift swap waiting for approval', fr: 'Échange de garde à approuver' },
  shift_swap_declined: { en: 'Swap request declined', fr: 'Demande d’échange déclinée' },
  shift_swap_approved: { en: 'Shift swap approved', fr: 'Échange de garde approuvé' },
  shift_swap_rejected: { en: 'Shift swap not approved', fr: 'Échange de garde refusé' },
  time_off_requested: { en: 'Time-off request to approve', fr: 'Demande de congé à approuver' },
  time_off_approved: { en: 'Time off approved', fr: 'Congé approuvé' },
  time_off_rejected: { en: 'Time off not approved', fr: 'Congé refusé' },
  result_routed_to_cover: { en: 'Result routed to you (covering)', fr: 'Résultat qui vous est transmis (suppléance)' },
  result_critical_unacknowledged: { en: 'Critical result not acknowledged', fr: 'Résultat critique non accusé' },
  medication_offline_write_refused: { en: 'Offline medication record needs review', fr: 'Enregistrement médicament hors ligne à revoir' },
};

export function notificationTitle(messageKey: string, lang: Lang): string {
  const m = MESSAGES[messageKey.replace(/\./g, '_')];
  if (m) return m[lang];
  const words = messageKey.replace(/[._]+/g, ' ').trim();
  return words ? words.charAt(0).toUpperCase() + words.slice(1) : messageKey;
}

/** Badge text: nothing at 0, the count up to 9, then "9+". */
export function badgeText(n: number | null | undefined): string | null {
  if (!n || n < 1) return null;
  return n > 9 ? '9+' : String(n);
}

/** Screen a notification leads to, from its record type (web tab ids); null when there is no web screen for it. */
export function notificationTab(n: Pick<StaffNotification, 'refType'>): string | null {
  switch (n.refType) {
    case 'shift': case 'shift_swap_request': case 'time_off_request': return 'my-shifts';
    case 'emar_administration': case 'emar_task': return 'emar';
    case 'lab_order': return 'lab';
    case 'shift_handover': case 'handover': return 'handover';
    default: return null;
  }
}

const L = {
  en: { bell: 'Notifications', bellUnread: 'Notifications, {n} unread', title: 'Notifications', empty: 'You are all caught up', emptyBody: 'Shift alerts, new results and decisions on your requests appear here.', markRead: 'Mark as read', open: 'Open', loading: 'Loading…', retry: 'Try again', unread: 'Unread', failed: 'Notifications could not be loaded.' },
  fr: { bell: 'Notifications', bellUnread: 'Notifications, {n} non lues', title: 'Notifications', empty: 'Vous êtes à jour', emptyBody: 'Les alertes de garde, nouveaux résultats et décisions sur vos demandes apparaissent ici.', markRead: 'Marquer comme lue', open: 'Ouvrir', loading: 'Chargement…', retry: 'Réessayer', unread: 'Non lue', failed: 'Impossible de charger les notifications.' },
} as const;

const SEVERITY: Record<NonNullable<StaffNotification['severity']>, { tone: BadgeTone; en: string; fr: string }> = {
  emergency: { tone: 'danger', en: 'Emergency', fr: 'Urgence vitale' },
  urgent: { tone: 'warn', en: 'Urgent', fr: 'Urgent' },
  important: { tone: 'info', en: 'Important', fr: 'Important' },
  routine: { tone: 'neutral', en: 'Routine', fr: 'Routine' },
};

function ago(iso: string, lang: Lang, now = Date.now()): string {
  const t = Date.parse(iso);
  if (Number.isNaN(t)) return iso;
  const min = Math.round((t - now) / 60_000);
  const rtf = new Intl.RelativeTimeFormat(lang, { numeric: 'auto' });
  if (Math.abs(min) < 60) return rtf.format(min, 'minute');
  const h = Math.round(min / 60);
  if (Math.abs(h) < 48) return rtf.format(h, 'hour');
  return new Date(t).toLocaleDateString(lang === 'fr' ? 'fr-FR' : 'en-GB', { day: 'numeric', month: 'short' });
}

export const NotificationsBell: React.FC<{
  language: Lang;
  /** Opens a screen; with canOpen, a notification that leads to a screen the user may open gets an "Open" action. */
  onNavigate?: (tab: string) => void;
  canOpen?: (tab: string) => boolean;
  /** Poll interval (ms); 60 s by default. */
  pollMs?: number;
}> = ({ language, onNavigate, canOpen, pollMs = 60_000 }) => {
  const s = L[language === 'fr' ? 'fr' : 'en'];
  const lang: Lang = language === 'fr' ? 'fr' : 'en';
  const api = useModuleApi(NOTIFICATIONS_FLAG, createNotificationsApi);
  const load = useCallback(() => api!.list({ limit: 20 }), [api]);
  const feed = usePolling(api ? load : null, { baseMs: pollMs, maxMs: Math.max(pollMs * 10, 600_000) });
  const [open, setOpen] = useState(false);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [readIds, setReadIds] = useState<Set<string>>(() => new Set());
  const rootRef = useRef<HTMLDivElement>(null);
  const buttonRef = useRef<HTMLButtonElement>(null);
  const panelId = useId();

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') { setOpen(false); buttonRef.current?.focus(); }
    };
    const onDown = (e: MouseEvent) => {
      if (rootRef.current && !rootRef.current.contains(e.target as Node)) setOpen(false);
    };
    window.addEventListener('keydown', onKey);
    document.addEventListener('mousedown', onDown);
    return () => { window.removeEventListener('keydown', onKey); document.removeEventListener('mousedown', onDown); };
  }, [open]);

  // A fresh page from the server is the truth again.
  useEffect(() => { setReadIds(new Set()); }, [feed.data]);

  // Device-only mode, flag OFF, or the server says this feed is not for this account: nothing to show.
  const status = feed.error?.status;
  if (!api || (!feed.data && (status === 403 || status === 404))) return null;

  const items = (feed.data?.items ?? []).map((n) => (readIds.has(n.id) && !n.readAt ? { ...n, readAt: new Date().toISOString() } : n));
  const unread = Math.max(0, (feed.data?.unread ?? 0) - [...readIds].filter((id) => feed.data?.items.some((n) => n.id === id && !n.readAt)).length);
  const badge = badgeText(unread);
  const label = unread > 0 ? s.bellUnread.replace('{n}', String(unread)) : s.bell;

  const markRead = async (n: StaffNotification) => {
    setBusyId(n.id); setActionError(null);
    try {
      await api.markRead(n.id, n.version);
      setReadIds((prev) => new Set(prev).add(n.id));
      feed.refresh();
    } catch (e) {
      setActionError(toProblemInfo(e).message);
    } finally { setBusyId(null); }
  };

  return (
    <div className="relative" ref={rootRef}>
      <button
        ref={buttonRef}
        type="button"
        data-testid="notifications-bell"
        onClick={() => setOpen((v) => !v)}
        aria-label={label}
        aria-expanded={open}
        aria-haspopup="dialog"
        aria-controls={open ? panelId : undefined}
        title={s.bell}
        className="relative w-9 h-9 sm:w-10 sm:h-10 inline-flex items-center justify-center rounded-xl border border-slate-300 bg-white text-slate-700 hover:bg-slate-50 transition-colors cursor-pointer shrink-0"
      >
        <Bell className="w-4 h-4" strokeWidth={1.75} aria-hidden="true" />
        {badge && (
          <span aria-hidden="true" data-testid="notifications-badge"
            className="absolute -top-1.5 -right-1.5 min-w-5 h-5 px-1 rounded-full bg-red-600 text-white text-xs font-semibold leading-5 text-center tabular-nums">
            {badge}
          </span>
        )}
      </button>
      {open && (
        <div
          id={panelId}
          role="dialog"
          aria-label={s.title}
          className="fixed sm:absolute left-2 right-2 sm:left-auto sm:right-0 top-16 sm:top-auto sm:mt-2 sm:w-96 max-h-[70vh] overflow-y-auto rounded-2xl bg-white border border-slate-200/90 shadow-xl z-50"
        >
          <div className="px-4 py-3 border-b border-slate-100 flex items-center justify-between gap-2">
            <h2 className="text-base font-semibold text-slate-900">{s.title}</h2>
            {unread > 0 && <Badge tone="danger">{unread}</Badge>}
          </div>
          {feed.loading && !feed.data ? (
            <p role="status" className="px-4 py-6 text-sm text-slate-600">{s.loading}</p>
          ) : feed.error && !feed.data ? (
            <div role="alert" className="px-4 py-4 text-sm text-slate-700 space-y-2">
              <p>{s.failed} {feed.error.message}</p>
              <button type="button" onClick={feed.refresh} className="text-sm font-medium text-teal-700 underline cursor-pointer">{s.retry}</button>
            </div>
          ) : items.length === 0 ? (
            <div className="px-4 py-8 text-center">
              <p className="text-sm font-semibold text-slate-800">{s.empty}</p>
              <p className="text-sm text-slate-600 mt-1">{s.emptyBody}</p>
            </div>
          ) : (
            <ul className="divide-y divide-slate-100" aria-label={s.title}>
              {items.map((n) => {
                const isUnread = !n.readAt;
                const sev = n.severity ? SEVERITY[n.severity] : null;
                const tab = notificationTab(n);
                const canGo = !!(tab && onNavigate && (!canOpen || canOpen(tab)));
                return (
                  <li key={n.id} data-testid="notification-item" className="px-4 py-3 flex items-start gap-3">
                    <span aria-hidden="true" className={`mt-1.5 w-2 h-2 rounded-full shrink-0 ${isUnread ? 'bg-blue-600' : 'bg-transparent'}`} />
                    <div className="min-w-0 flex-1">
                      <p className={`text-sm ${isUnread ? 'font-semibold text-slate-900' : 'text-slate-700'}`}>
                        {notificationTitle(n.messageKey, lang)}
                        {isUnread && <span className="sr-only"> ({s.unread})</span>}
                      </p>
                      <div className="mt-1 flex flex-wrap items-center gap-2 text-xs text-slate-500">
                        <time dateTime={n.createdAt}>{ago(n.createdAt, lang)}</time>
                        {sev && sev.tone !== 'neutral' && <Badge tone={sev.tone}>{sev[lang]}</Badge>}
                      </div>
                      {(isUnread || canGo) && (
                        <div className="mt-2 flex flex-wrap gap-2">
                          {canGo && (
                            <button type="button" onClick={() => { setOpen(false); onNavigate!(tab!); if (isUnread) void markRead(n); }}
                              className="px-2.5 min-h-8 rounded-lg border border-slate-300 text-xs font-medium text-slate-800 hover:bg-slate-50 cursor-pointer">
                              {s.open}
                            </button>
                          )}
                          {isUnread && (
                            <button type="button" onClick={() => void markRead(n)} disabled={busyId === n.id} aria-busy={busyId === n.id || undefined}
                              className="inline-flex items-center gap-1 px-2.5 min-h-8 rounded-lg border border-slate-300 text-xs font-medium text-slate-800 hover:bg-slate-50 disabled:opacity-60 cursor-pointer">
                              <Check className="w-3.5 h-3.5" aria-hidden="true" />{s.markRead}
                            </button>
                          )}
                        </div>
                      )}
                    </div>
                  </li>
                );
              })}
            </ul>
          )}
          {actionError && <p role="alert" className="px-4 py-2 border-t border-slate-100 text-xs text-red-700">{actionError}</p>}
        </div>
      )}
    </div>
  );
};
