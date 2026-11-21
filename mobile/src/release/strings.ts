/** Release / OTA update strings (EN + FR). */
import { useI18n } from '../i18n';
import { fill } from '../shell/strings';

export const ren = {
  updateReady: 'Update ready',
  updateReadyBody: 'Restart to update. It takes a few seconds; you stay signed in.',
  restartNow: 'Restart now', later: 'Later',
  waitingForSync: 'Restart is available once your offline work has finished sending.',
  whatsNew: "What's new", whatsNewIn: "What's new in {v}", whatsNewEmpty: 'No release notes for this version.',
  done: 'Done', versionLabel: 'Version', buildLabel: 'Build', runtimeLabel: 'Runtime version', channelLabel: 'Update channel', updateIdLabel: 'Update',
  embedded: 'Built in (no update applied)', notAvailable: 'Not available in this build',
  checkForUpdates: 'Check for updates', checking: 'Checking…', downloading: 'Downloading update…', upToDate: 'Medicabria is up to date.',
  updateFailed: 'Could not check for updates. Try again when you are online.', updatesDisabled: 'Updates are managed by the app store for this build.',
  updatesSection: 'Updates', releaseNotes: 'Release notes',
};
export type ReleaseKey = keyof typeof ren;
export const rfr: Record<ReleaseKey, string> = {
  updateReady: 'Mise à jour prête',
  updateReadyBody: 'Redémarrez pour mettre à jour. Cela prend quelques secondes ; vous restez connecté.',
  restartNow: 'Redémarrer', later: 'Plus tard',
  waitingForSync: 'Le redémarrage sera possible une fois votre travail hors ligne envoyé.',
  whatsNew: 'Nouveautés', whatsNewIn: 'Nouveautés de la version {v}', whatsNewEmpty: 'Aucune note de version pour cette version.',
  done: 'Terminé', versionLabel: 'Version', buildLabel: 'Build', runtimeLabel: 'Version d’exécution', channelLabel: 'Canal de mise à jour', updateIdLabel: 'Mise à jour',
  embedded: 'Intégrée (aucune mise à jour appliquée)', notAvailable: 'Non disponible dans ce build',
  checkForUpdates: 'Rechercher des mises à jour', checking: 'Recherche…', downloading: 'Téléchargement de la mise à jour…', upToDate: 'Medicabria est à jour.',
  updateFailed: 'Impossible de rechercher des mises à jour. Réessayez une fois en ligne.', updatesDisabled: 'Pour ce build, les mises à jour passent par la boutique d’applications.',
  updatesSection: 'Mises à jour', releaseNotes: 'Notes de version',
};

export function useRT() {
  const { lang } = useI18n();
  return { lang, t: (k: ReleaseKey, vars?: Record<string, string | number>) => fill((lang === 'fr' ? rfr : ren)[k] ?? ren[k], vars) };
}
