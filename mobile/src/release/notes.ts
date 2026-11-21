/**
 * GENERATED from mobile/CHANGELOG.md by scripts/release-notes.mjs. Do not edit by hand: edit the changelog and run `npm run release:notes`.
 */
export interface ReleaseNoteGroup { title: string; items: string[] }
export interface ReleaseNote { version: string; date: string | null; en: ReleaseNoteGroup[]; fr: ReleaseNoteGroup[] }

export const RELEASE_NOTES: readonly ReleaseNote[] = [
  {
    "version": "1.0.0",
    "date": "2026-11-20",
    "en": [
      {
        "title": "Added",
        "items": [
          "Sign in inside the app with your phone number, staff ID or email, a passkey, and a 6-digit verification code.",
          "Updates now arrive in the background. When one is ready you choose when to restart; open forms and unsent work are never interrupted.",
          "\"What's new\" shows the changes after each update, and About shows the version, build, channel and update details."
        ]
      }
    ],
    "fr": [
      {
        "title": "Ajouté",
        "items": [
          "Connexion directement dans l'application avec votre numéro de téléphone, votre matricule ou votre e-mail, une clé d'accès et un code de vérification à 6 chiffres.",
          "Les mises à jour arrivent désormais en arrière-plan. Quand l'une est prête, vous choisissez le moment du redémarrage ; les formulaires ouverts et le travail non envoyé ne sont jamais interrompus.",
          "« Nouveautés » présente les changements après chaque mise à jour, et « À propos » indique la version, le build, le canal et la mise à jour."
        ]
      }
    ]
  }
];
