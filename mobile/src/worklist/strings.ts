/** Strings of the per-person worklist (kept beside the shared dictionary to avoid collisions). EN and FR are both required (type-checked). */
import { useI18n, type Lang } from '../i18n';

export const wlEn = {
  title: 'My worklist', entry: 'My worklist', entryHint: 'Results and chat items you acknowledged',
  seg_todo: 'To do', seg_in_progress: 'In progress', seg_done: 'Done', segments: 'Worklist status',
  filters: 'Filters', filterType: 'Type', filterPriority: 'Priority', all: 'All',
  type_lab_result: 'Lab result', type_imaging_result: 'Imaging result', type_prescription: 'Prescription', type_referral: 'Referral',
  type_handover_item: 'Handover item', type_task: 'Task', type_chat_message: 'Message', type_none: 'Task',
  prio_critical: 'Critical', prio_high: 'High', prio_routine: 'Routine',
  origin_chat: 'From Health Chat', origin_result_loop: 'From result review', origin_manual: 'Assigned', origin_rule: 'Automatic',
  empty_todo: 'Nothing to do. Items appear here when you acknowledge a result or a chat item.', empty_in_progress: 'Nothing in progress.', empty_done: 'No completed items yet.',
  start: 'Start', complete: 'Mark done', completeNote: 'Note (optional)', completeConfirm: 'Mark this item as done?', cancel: 'Cancel',
  openChat: 'Open in Health Chat', openRecord: 'Open record', loadMore: 'Load more', done: 'Done',
  queued: 'Saved offline: it will be marked done when back online.', completed: 'Marked done.', started: 'Started.',
  notAllowed: 'Your role does not have a worklist.', acknowledgedAt: 'Acknowledged {time}', completedAt: 'Done {time}',
};
export type WlKey = keyof typeof wlEn;

export const wlFr: Record<WlKey, string> = {
  title: 'Ma liste de travail', entry: 'Ma liste de travail', entryHint: 'Résultats et éléments de discussion que vous avez accusés',
  seg_todo: 'À faire', seg_in_progress: 'En cours', seg_done: 'Terminé', segments: 'Statut de la liste',
  filters: 'Filtres', filterType: 'Type', filterPriority: 'Priorité', all: 'Tous',
  type_lab_result: 'Résultat de laboratoire', type_imaging_result: 'Résultat d’imagerie', type_prescription: 'Ordonnance', type_referral: 'Référence',
  type_handover_item: 'Élément de relève', type_task: 'Tâche', type_chat_message: 'Message', type_none: 'Tâche',
  prio_critical: 'Critique', prio_high: 'Élevée', prio_routine: 'Routine',
  origin_chat: 'Depuis Health Chat', origin_result_loop: 'Depuis la revue des résultats', origin_manual: 'Attribué', origin_rule: 'Automatique',
  empty_todo: 'Rien à faire. Les éléments apparaissent ici quand vous accusez réception d’un résultat ou d’un élément de discussion.', empty_in_progress: 'Rien en cours.',
  empty_done: 'Aucun élément terminé pour l’instant.',
  start: 'Commencer', complete: 'Marquer terminé', completeNote: 'Note (facultative)', completeConfirm: 'Marquer cet élément comme terminé ?', cancel: 'Annuler',
  openChat: 'Ouvrir dans Health Chat', openRecord: 'Ouvrir le dossier', loadMore: 'Charger plus', done: 'Terminé',
  queued: 'Enregistré hors ligne : il sera marqué terminé au retour de la connexion.', completed: 'Marqué terminé.', started: 'Commencé.',
  notAllowed: 'Votre rôle n’a pas de liste de travail.', acknowledgedAt: 'Accusé {time}', completedAt: 'Terminé {time}',
};

export function wlText(lang: Lang, k: WlKey, vars?: Record<string, string | number>): string {
  let s = (lang === 'fr' ? wlFr : wlEn)[k];
  for (const [n, v] of Object.entries(vars ?? {})) s = s.replace(`{${n}}`, String(v));
  return s;
}

export function useWl() {
  const { lang } = useI18n();
  return { lang, wt: (k: WlKey, vars?: Record<string, string | number>) => wlText(lang, k, vars) };
}
