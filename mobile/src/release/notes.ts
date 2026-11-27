/**
 * GENERATED from mobile/CHANGELOG.md by scripts/release-notes.mjs. Do not edit by hand: edit the changelog and run `npm run release:notes`.
 */
export interface ReleaseNoteGroup { title: string; items: string[] }
export interface ReleaseNote { version: string; date: string | null; en: ReleaseNoteGroup[]; fr: ReleaseNoteGroup[] }

export const RELEASE_NOTES: readonly ReleaseNote[] = [
  {
    "version": "1.1.1",
    "date": "2026-11-27",
    "en": [
      {
        "title": "Removed",
        "items": [
          "The \"Try a demo\" section is no longer on the sign-in screen."
        ]
      }
    ],
    "fr": [
      {
        "title": "Retiré",
        "items": [
          "La section « Essayer une démo » ne figure plus sur l'écran de connexion."
        ]
      }
    ]
  },
  {
    "version": "1.1.0",
    "date": "2026-11-27",
    "en": [
      {
        "title": "Added",
        "items": [
          "My worklist: your tasks in To do, In progress and Done. You can complete a task offline; it is sent when you are back online.",
          "Continue on PC: link a computer with a QR code or a short code and carry on the same work there. You can see and remove linked devices.",
          "Care plans: staff can enrol patients and follow visits, reviews and refills; patients can see their plan and what is due.",
          "Health Chats: send photos and PDF documents, or attach an item from the record. Files that fail can be retried, and files written offline are sent later.",
          "Health Chats privacy: when a chat shares patient data, staff choose the purpose of sharing, and screenshots of confidential screens are detected and recorded.",
          "Emergency codes have their own screens and notification channel. In Settings you can allow them to sound during Do Not Disturb (Android).",
          "Triage queue ordered by urgency, send a patient to the doctor after triage, and a Ready for consult list for doctors.",
          "Ward nurse home, showing observations that are due and open handovers.",
          "Tap a patient health ID card (NFC) to find the patient, on phones that have NFC."
        ]
      },
      {
        "title": "Changed",
        "items": [
          "Home, tabs and menu now follow the services your facility offers. Features that are not switched on are hidden.",
          "Notifications are grouped by urgency: emergency codes, critical results, urgent alerts, Health Chats and shifts."
        ]
      }
    ],
    "fr": [
      {
        "title": "Ajouté",
        "items": [
          "Ma liste de travail : vos tâches classées À faire, En cours et Terminé. Vous pouvez terminer une tâche hors ligne ; elle est envoyée au retour de la connexion.",
          "Continuer sur PC : associez un ordinateur avec un code QR ou un code court et poursuivez le même travail. Vous pouvez voir et retirer les appareils associés.",
          "Plans de soins : le personnel peut inscrire des patients et suivre les visites, les bilans et les renouvellements ; les patients voient leur plan et ce qui est prévu.",
          "Discussions santé : envoyez des photos et des documents PDF, ou joignez un élément du dossier. Un envoi échoué peut être relancé, et les fichiers ajoutés hors ligne sont envoyés plus tard.",
          "Confidentialité des Discussions santé : quand une discussion partage des données patient, le personnel choisit le motif du partage, et les captures d'écran des écrans confidentiels sont détectées et consignées.",
          "Les codes d'urgence ont leurs propres écrans et leur canal de notification. Dans les Réglages, vous pouvez les autoriser à sonner en mode Ne pas déranger (Android).",
          "File de triage classée par urgence, envoi du patient au médecin après le triage, et liste « Prêt pour la consultation » pour les médecins.",
          "Accueil infirmier de service, avec les observations à faire et les transmissions ouvertes.",
          "Approchez une carte d'identité santé du patient (NFC) pour retrouver le patient, sur les téléphones équipés du NFC."
        ]
      },
      {
        "title": "Modifié",
        "items": [
          "L'accueil, les onglets et le menu suivent désormais les services proposés par votre établissement. Les fonctions non activées sont masquées.",
          "Les notifications sont regroupées par urgence : codes d'urgence, résultats critiques, alertes urgentes, Discussions santé et gardes."
        ]
      }
    ]
  },
  {
    "version": "1.0.5",
    "date": "2026-11-25",
    "en": [
      {
        "title": "Changed",
        "items": [
          "Clear message when your session has expired; sign-in errors explained"
        ]
      }
    ],
    "fr": [
      {
        "title": "Modifié",
        "items": [
          "Message clair quand votre session a expiré ; erreurs de connexion expliquées"
        ]
      }
    ]
  },
  {
    "version": "1.0.4",
    "date": "2026-11-21",
    "en": [
      {
        "title": "Changed",
        "items": [
          "Fixed broken screens; features not yet switched on for your clinic are hidden"
        ]
      }
    ],
    "fr": [
      {
        "title": "Modifié",
        "items": [
          "Écrans défectueux corrigés ; les fonctions pas encore activées pour votre établissement sont masquées"
        ]
      }
    ]
  },
  {
    "version": "1.0.3",
    "date": "2026-11-21",
    "en": [
      {
        "title": "Changed",
        "items": [
          "Fixed the message box in Health Chats"
        ]
      }
    ],
    "fr": [
      {
        "title": "Modifié",
        "items": [
          "Correction de la zone de message dans les Discussions santé"
        ]
      }
    ]
  },
  {
    "version": "1.0.2",
    "date": "2026-11-20",
    "en": [
      {
        "title": "Changed",
        "items": [
          "The message box is no longer hidden behind the phone's buttons",
          "Critical and urgent alerts now show on Android",
          "New notification bell in the header",
          "Messages are now called Health Chats",
          "New text size and high contrast settings",
          "Home screen now adapts to your role",
          "Compact shift card on the home screen",
          "Clearer message on sign-in when the phone is offline"
        ]
      }
    ],
    "fr": [
      {
        "title": "Modifié",
        "items": [
          "La zone de saisie des messages n'est plus cachée derrière les boutons du téléphone",
          "Les alertes critiques et urgentes s'affichent désormais sur Android",
          "Nouvelle cloche de notifications dans l'en-tête",
          "Les messages s'appellent désormais Discussions santé",
          "Nouveaux réglages de taille du texte et de contraste élevé",
          "L'accueil s'adapte désormais à votre rôle",
          "Carte de garde compacte sur l'accueil",
          "Message plus clair à la connexion quand le téléphone est hors ligne"
        ]
      }
    ]
  },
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
