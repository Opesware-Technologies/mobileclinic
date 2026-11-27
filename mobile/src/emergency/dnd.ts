/**
 * Do Not Disturb access (Android). The "emergency" channel asks to bypass Do Not Disturb, which Android honours only when the user grants
 * the app DND access in system settings. We never prompt for it on our own: the user opens this explanation screen from Settings and
 * chooses to go to the system page. Without it, emergency codes still arrive at the highest importance, just not through DND.
 * Listing the app on that system page needs ACCESS_NOTIFICATION_POLICY in the Android manifest (app.config.ts, in builds from 1.1.0); on
 * older builds the page opens but the app may not be listed, and nothing else changes.
 */
import type { Lang } from '../i18n';

export const DND_INTENT = 'android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS';

type LinkingLike = { sendIntent?: (action: string) => Promise<void>; openSettings: () => Promise<void> };
/** Opens the system DND access page; falls back to the app's settings page; never throws. */
export async function openDndSettings(l: LinkingLike, os: string): Promise<'dnd' | 'app' | 'failed'> {
  if (os !== 'android') return 'failed';
  try { if (l.sendIntent) { await l.sendIntent(DND_INTENT); return 'dnd'; } } catch { /* fall through */ }
  try { await l.openSettings(); return 'app'; } catch { return 'failed'; }
}

const en = {
  title: 'Emergency alerts and Do Not Disturb', row: 'Emergency alerts in Do Not Disturb',
  body: 'Emergency codes use the "Emergency codes" notification channel. To let them sound while your phone is on Do Not Disturb, Android needs you to allow Do Not Disturb access for Medicabria.',
  without: 'If you do not allow it, emergency codes still arrive at the highest priority, but Do Not Disturb may silence them. Follow your facility’s policy.',
  open: 'Open Do Not Disturb settings', notListed: 'If Medicabria is not in the list, your version does not support it yet. Emergency codes still arrive at the highest priority.',
  failed: 'Settings could not be opened on this device.', ios: 'On iPhone, emergency alerts follow your organisation’s set-up and your Focus settings.',
};
const fr: Record<keyof typeof en, string> = {
  title: 'Alertes d’urgence et Ne pas déranger', row: 'Alertes d’urgence en mode Ne pas déranger',
  body: 'Les codes d’urgence utilisent le canal de notification « Codes d’urgence ». Pour qu’ils sonnent quand le téléphone est en mode Ne pas déranger, Android vous demande d’autoriser l’accès Ne pas déranger pour Medicabria.',
  without: 'Sans cette autorisation, les codes d’urgence arrivent toujours en priorité maximale, mais le mode Ne pas déranger peut les rendre silencieux. Suivez la politique de votre établissement.',
  open: 'Ouvrir les réglages Ne pas déranger', notListed: 'Si Medicabria n’apparaît pas dans la liste, votre version ne le permet pas encore. Les codes d’urgence arrivent toujours en priorité maximale.',
  failed: 'Impossible d’ouvrir les réglages sur cet appareil.', ios: 'Sur iPhone, les alertes d’urgence suivent la configuration de votre organisation et vos réglages Concentration.',
};
export type DndKey = keyof typeof en;
export const dndEn = en; export const dndFr = fr;
export const dndText = (lang: Lang, k: DndKey) => (lang === 'fr' ? fr : en)[k];
