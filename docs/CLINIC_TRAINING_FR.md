# Medicabria : aide-mémoire pour le personnel des cliniques

Ce guide décrit ce que font les écrans **aujourd'hui**. Il ne contient aucune règle clinique : scores de triage, doses, prix et diagnostics relèvent des protocoles de votre clinique et des responsables nommés dans `docs/LAUNCH_BLOCKERS.md`. Les captures d'écran de `docs/img/` ont été produites avec des données de test **fictives**.

Version anglaise : [CLINIC_TRAINING.md](CLINIC_TRAINING.md).

---

## 1. Deux modes de fonctionnement : hors ligne ou serveur (« indicateur ACTIVÉ / DÉSACTIVÉ »)

Chaque partie de l'application (patients, triage et consultation, stock de pharmacie, laboratoire, services d'hospitalisation, facturation, ...) est soit :

| État | Ce que cela signifie pour vous |
|---|---|
| **Indicateur DÉSACTIVÉ** (par défaut) | L'écran fonctionne exactement comme avant, avec les données enregistrées **sur cet appareil**. Rien n'est envoyé au serveur central depuis cet écran. |
| **Indicateur ACTIVÉ** | L'écran lit et enregistre sur le **serveur central**. Les autres appareils de votre clinique voient les mêmes dossiers. |

C'est votre administrateur qui active un module pour la clinique ; vous ne le choisissez pas sur votre appareil. Pour savoir ce qui est activé, un administrateur ouvre **Go-live Status** (section 9).

Quand un module est ACTIVÉ :
- **L'enregistrement ne se replie jamais sur l'appareil.** Si le serveur refuse ou n'est pas joignable, un **message rouge** s'affiche et *rien n'est enregistré*. Corrigez le problème ou réessayez ; appuyer de nouveau sur le même bouton est sans danger (le serveur reconnaît la demande répétée et n'enregistre pas deux fois).
- **La lecture peut se replier.** Si le serveur n'est pas joignable, un **message jaune** l'indique et l'écran affiche la copie de l'appareil, qui peut être ancienne.
- Certaines actions qui n'ont pas encore de version serveur sont **refusées avec un message** au lieu d'être faites sur l'appareil (par exemple les réglages des passerelles de paiement mobile).

## 2. Messages que vous pouvez voir

| Message | Signification | Que faire |
|---|---|---|
| Jaune : « Could not load ... from the server. Showing the offline copy » | Serveur injoignable pour la lecture | Continuez la lecture avec prudence ; la liste peut être ancienne. Prévenez l'administrateur si cela dure. |
| Rouge : « ... not saved / not created / not recorded: (motif) » | Le serveur a refusé l'enregistrement, avec son motif | Lisez le motif, corrigez le formulaire, appuyez de nouveau. Rien n'a été enregistré. |
| Bandeau rouge en haut : **« Session expirée : le serveur ne vous reconnaît plus »** (401) | Votre connexion a expiré ou a été révoquée | Reconnectez-vous. La dernière action n'a **pas** été enregistrée. |
| Bandeau orange en haut : **« Accès refusé (403) ... »** | Votre rôle ne permet pas cette action | Demandez à votre administrateur ; n'essayez pas de contourner. Rien n'a été modifié. |
| « ... is not available in server mode / not connected to the server API » | Cette action n'a pas encore de version serveur | Utilisez l'écran indiqué dans le message, ou attendez la fonctionnalité. |

Les bandeaux 401/403 s'affichent en français lorsque la langue de l'application est le français ; les autres messages des écrans existants peuvent rester en anglais.

![Bandeau de session expirée (données fictives)](img/signed-out-banner.png)

## 3. Travail hors ligne

- Avec tous les indicateurs DÉSACTIVÉS, l'application continue de fonctionner sans Internet sur les données de l'appareil, comme toujours.
- Avec un module ACTIVÉ et sans connexion : la lecture affiche la copie locale avec un message jaune ; **l'enregistrement est refusé** avec un message rouge. Notez les informations sur papier et saisissez-les au retour de la connexion, ou demandez à l'administrateur si ce module doit rester activé sur votre site.

## 4. Triage et consultation (module : consultations externes)

- **Triage & Pré-Consult** : choisissez le patient, saisissez le motif de la visite et les signes vitaux mesurés, puis **Complete Triage & Send to Doctor**. Avec l'indicateur ACTIVÉ, l'acuité affichée ensuite est calculée par le serveur ; l'écran ne la modifie pas.
- **Application mobile (triage rapide)** : avec l'indicateur ACTIVÉ, vous devez saisir vous-même la **durée des symptômes** et un **score de douleur (0-10)** ; seuls les signes vitaux saisis sont envoyés.
- **Clinical Intake** (assistant) : avec l'indicateur ACTIVÉ, le motif principal, les notes d'examen, le diagnostic principal et la durée des symptômes sont **obligatoires** (rien n'est rempli à votre place). L'enregistrement se fait par étapes (triage, consultation, puis admission facultative). Si une étape échoue, le message indique ce qui a déjà été enregistré ; un nouvel appui **reprend à l'étape en échec** sans créer de doublon.
- **Doctor Consultation** : **Save Encounter** enregistre la consultation sur le serveur. La facturation automatique depuis cet écran n'est pas disponible en mode serveur (créez la facture dans la facturation). **Send to Central LIS** crée la demande d'examen lorsque le module laboratoire est activé.

## 5. Stock de pharmacie (module : commandes / médicaments)

- Avec l'indicateur ACTIVÉ, la liste du stock, les lots et les mouvements viennent du serveur.
- **Add stock / Restock** envoie une réception au serveur. Vous devez indiquer l'établissement du lot.
- **La déduction du stock ne se fait pas depuis cet écran** en mode serveur : le serveur déduit automatiquement lorsque la dispensation enregistrée dans la consultation est traitée. L'écran vous le signale si vous essayez.

## 6. Laboratoire et radiologie (module : diagnostics)

- Avec l'indicateur ACTIVÉ, demandes et résultats sont lus et enregistrés sur le serveur. Les erreurs s'affichent en rouge et rien n'est enregistré localement.

## 7. Services d'hospitalisation (module : hospitalisation)

- Avec l'indicateur ACTIVÉ, le tableau des lits, les admissions, les notes infirmières et les sorties passent par le serveur.
- Cliquez sur un **lit libre** pour admettre, puis **Confirm Bed Assignment**. Si le lit a été pris entre-temps, le serveur refuse et le motif s'affiche.
- La **sortie** ne crée pas de facture en mode serveur : créez la facture d'hospitalisation dans la facturation.

## 8. Facturation et caisse (module : recettes)

- **Create Itemized Invoice** puis **Issue Itemized Invoice** crée la facture sur le serveur.
- **Settle Bill** : choisissez le canal et le montant (XAF entiers uniquement ; un montant décimal est refusé avant tout envoi). Un paiement **supérieur au solde dû est refusé** par le serveur et le motif s'affiche ; rien n'est enregistré. Les paiements mobiles et par bon exigent une **référence**.
- La configuration des passerelles de paiement mobile n'est pas reliée au serveur et est refusée en mode serveur.

## 8b. Les postes de la clinique et le catalogue (modules : opérations hospitalières et recettes)

Lorsque votre administrateur active ces modules, le menu affiche une section **Flux de la clinique** : un écran par poste (**triage, médecin, pharmacie, laboratoire, imagerie, admission, caisse**) et le **Catalogue de la clinique**. Avec les indicateurs DÉSACTIVÉS, ces entrées sont absentes et rien ne change.

- **Chaque poste** liste les patients qui attendent à ce poste pour **votre établissement**. La liste s'actualise seule (la ligne sous le titre indique la fréquence). Si le serveur a des difficultés, le délai s'allonge et un message jaune signale que la liste peut être périmée. **Actualiser** force une mise à jour. **Accès refusé (403)** signifie que votre rôle ne peut pas voir ou faire cela ; rien n'a été modifié.
- **Les boutons que vous ne pouvez pas utiliser sont masqués.** Seuls les rôles administrateur et clinicien peuvent agir sur un poste ; les autres rôles voient la liste en lecture seule.
- **Triage :** *Enregistrer l'arrivée d'un patient connu* remet un patient connu dans la file de triage. **Médecin :** *Enregistrer un soin / service* enregistre un soin, un acte, un service ou un médicament donné et **ajoute les frais à la facture ouverte** au tarif de la clinique ; *Demander une admission* envoie le patient au poste d'admission. **Laboratoire / imagerie / admission :** *Marquer terminé* (ou *Marquer admis*) clôt l'élément ; l'attribution du lit reste dans les services d'hospitalisation.
- **Pharmacie :** *Dispenser* déduit le stock et ajoute les frais. Le résultat s'affiche **exactement comme le serveur l'a renvoyé** : s'il n'y avait pas assez de stock, vous voyez *Déficit de stock : 4 unité(s) dispensée(s) sur 10*, et si rien n'a pu être dispensé, l'élément **reste ouvert**. Le succès n'est jamais affiché si le stock n'a pas réellement bougé.
- **Caisse :** affiche la facture ouverte du patient. Une ligne **SANS PRIX** (0 XAF) signifie que la clinique n'a pas fixé de prix pour ce médicament ou ce service : **demandez à la clinique de le tarifer dans le Catalogue** avant que la facture soit définitive. L'écran n'invente jamais de prix.
- **Catalogue de la clinique (administrateur) :** onglets médicaments, examens de laboratoire, imagerie, services, lits et tarifs. *Ajouter* et *Modifier* enregistrent sur le serveur (un clic répété est sans risque). Reliez un élément à un **code tarifaire** pour que ses frais soient tarifés ; sans code il affiche **SANS PRIX**. Les prix sont en XAF entiers.
- **Importer :** collez du CSV (en-tête `kind,code,name,tariffCode,active`) ou un tableau JSON, ou choisissez un fichier. **Aperçu (essai à blanc)** montre d'abord ce qui serait créé, mis à jour ou inchangé, et les lignes à corriger ; **Importer réellement** reste désactivé tant que vous n'avez pas prévisualisé exactement ces données. Le serveur n'a pas d'essai à blanc : l'aperçu est calculé à l'écran à partir du catalogue actuel ; le résultat du serveur après l'import réel fait foi. L'import est tout ou rien et un second import identique ne change rien.

## 9. Pour les administrateurs

### Go-live Status (État de mise en service)
Affiche, pour votre clinique, les modules ACTIVÉS ou DÉSACTIVÉS et, à côté de chacun, les blocages de lancement ouverts qui s'appliquent lorsqu'il est activé. Il ne modifie rien : les décisions appartiennent aux responsables nommés dans chaque blocage. L'écran existe en français.

![Go-live Status (données fictives)](img/go-live-status.png)

### Doublons de patients (Patient Registry, module : accès patient)
- Le panneau liste les paires de patients ayant le **même identifiant national de santé ou le même numéro de téléphone** (trouvées par le serveur).
- **Demander un examen de fusion** exige un motif. Un administrateur autre que le demandeur approuve ou rejette, avec une note.
- **Approuver enregistre seulement la décision. Les dossiers ne sont PAS fusionnés** (la fusion n'est pas implémentée).

![Registre des patients depuis le serveur (données fictives)](img/patient-directory-server.png)

### Importation des données existantes (intégration de la clinique)
1. Choisissez l'importateur et l'établissement, puis chargez l'export hors ligne de l'appareil ou téléversez le fichier d'export.
2. Lancez d'abord un **Essai à blanc**. Le bouton **Importer réellement** reste désactivé tant qu'un essai à blanc n'a pas réussi sur *exactement* ces données ; toute modification exige un nouvel essai.
3. Lisez le rapport : comptes, chaque enregistrement **rejeté** avec son motif, sommes de contrôle et avertissements. Aucun enregistrement n'est écarté en silence.
4. Appuyez sur **Importer réellement**. En cas d'échec, appuyer de nouveau est sans danger.
Le tableau du haut indique si chaque module est activé ; un importateur dont le module est désactivé ne peut pas être lancé.

![Importation après un essai à blanc (données fictives)](img/data-import-dry-run.png)

### Clés d'API et webhooks, exports de recherche, indicateurs des locataires
- Une nouvelle clé d'API ou un secret de webhook est affiché **une seule fois**. Copiez-le immédiatement ; il n'est pas conservé sur l'appareil et ne peut plus être affiché.
- Les exports de recherche dé-identifiés n'affichent que des comptes et une somme de contrôle ; il n'y a pas de téléchargement.
- Les indicateurs de modules des locataires (administrateurs de la plateforme uniquement) se modifient **un par un après confirmation** ; chaque changement est inscrit dans la piste d'audit de la plateforme.

### Intégration d'un locataire (administrateurs de la plateforme uniquement ; menu « Tenant Onboarding »)
Quatre étapes : **1 Création** (formule, statut Essai, redevance mensuelle). La fourchette de prix autorisée et la durée de l'essai s'affichent en haut ; la redevance doit rester dans la fourchette, et une formule sans prix configuré exige de saisir la redevance explicitement. **2 Indicateurs de modules** : « Appliquer les droits de la formule » active les modules inclus dans la formule ; les échecs sont listés par module et chaque indicateur peut aussi être activé ou désactivé seul. **3 Premier administrateur** : saisissez le sujet (uid) du fournisseur d'identité et un motif ; le compte doit déjà y exister. Aucun mot de passe ni jeton n'est jamais saisi dans cet écran. **4 Aperçu de la facture** : montre une période de facturation pour le cycle choisi ; rien n'est facturé. En cas d'échec en cours de route, utilisez « Reprendre avec un locataire existant ». Chaque refus (403 rôle, 409 existe déjà, 422 données refusées) s'affiche en rouge avec la raison du serveur.

### Appartenances des utilisateurs (administrateurs ; menu « User Memberships »)
Liste les personnes autorisées à se connecter à votre clinique. Vous pouvez créer une appartenance, la suspendre ou la réactiver, définir ses établissements et ses rôles de connexion (l'ensemble complet, avec un motif). **Avertissement affiché à l'écran :** les rôles infirmier de triage, pharmacien et caissier n'ont pas encore de rôle de connexion ; ces utilisateurs sont donc refusés par défaut et un administrateur ne peut pas les leur accorder (décision du propriétaire en attente). Si un autre administrateur a modifié la même personne avant vous, un message « Conflit » s'affiche : rechargez puis recommencez.

### File de revue de synchronisation (administrateurs ; menu « Sync Review Queue »)
Les modifications hors ligne en conflit avec le serveur y sont mises en attente. Ouvrez un élément, lisez la modification mise en attente (affichée en texte brut), puis choisissez : garder la version du serveur, réappliquer la modification du client, ou la rejeter. Un élément ne peut être résolu qu'une fois. Si la synchronisation est désactivée sur le serveur, l'écran indique « introuvable ».

### Sélecteur d'établissement (facultatif)
Lorsque votre administrateur l'active, une barre au-dessus des écrans liste les établissements autorisés par le serveur pour votre compte (ou « Tout le locataire »), avec le statut du locataire et les avertissements du serveur. Votre choix n'est retenu que pour cet onglet du navigateur.

## 10. Qui contacter

- Connexion, rôles, « Accès refusé » : l'administrateur de votre clinique.
- Un module qui devrait ou ne devrait pas être activé : l'administrateur de votre clinique (Go-live Status).
- Contenu clinique (scores, doses, protocoles) : votre responsable clinique. L'application ne les décide pas.

## 11. Autres modules (registres)
Lorsque votre administrateur active un module, il apparaît dans le menu sous **Autres modules** (entretien, linge, déchets médicaux, morgue, contrôle des infections, santé scolaire, etc.). Un module désactivé n'est pas listé.
- **Enregistrements** : la liste montre le titre, le type de formulaire, le statut, le sujet et la version. Filtrez par type de formulaire et par statut ; **Charger plus** affiche la page suivante. **Nouvel enregistrement** demande un type de formulaire et un titre. Les **Champs** sont libres : ajoutez les noms et valeurs dont votre clinique a besoin (**Ajouter un champ**). Si votre clinique a défini des champs typés pour un type d'enregistrement, vous les remplissez à la place.
- **Statut** : un bouton comme « Passer à stored » n'apparaît que pour l'étape suivante du flux proposée par le serveur. On ne peut ni sauter d'étape ni revenir en arrière. **Historique** (lorsque le module en tient un) est en lecture seule.
- **Comptages** : totaux par type de formulaire et par statut, calculés par le serveur.
- **Catalogue** (administrateurs uniquement) : les options et types d'enregistrement que définit votre clinique, avec le flux de statuts et les champs typés. Pour obtenir des suggestions de noms de champs pour un formulaire, ajoutez des entrées de catalogue avec la clé `fields.<type de formulaire>`.
- **Rôles** : administrateurs et cliniciens peuvent écrire ; les administrateurs de la plateforme peuvent seulement lire. Si un rôle est refusé, vous voyez « Accès refusé (403) » et rien ne change. « Conflit (409) » ou « modifié par quelqu'un d'autre » : rechargez et recommencez. « Non accepté (422) » : lisez la raison du serveur et corrigez la saisie.
- Rien n'est conservé sur l'appareil pour ces modules. Si le serveur est injoignable, l'écran l'indique et appuyer de nouveau sur le bouton est sans risque (la même requête est reconnue, jamais dupliquée).

## 12. Modules cliniques (formulaires patient)
Lorsque votre administrateur active un module clinique, il apparaît dans le menu sous **Modules cliniques** : consentements, boîte de tâches du clinicien, anatomie pathologique, explorations fonctionnelles, banque de sang, urgences, bloc opératoire, néonatalogie, dentaire, ophtalmologie, ORL, oncologie, néphrologie et dialyse, cardiologie, neurologie, santé comportementale, rééducation. Un module désactivé, ou que votre rôle ne peut pas lire, n'est pas listé. Les administrateurs de la plateforme ne voient pas les modules cliniques.
- **Patient** : saisissez un nom ou un numéro de clinique et appuyez sur **Rechercher des patients**, puis choisissez le patient. La liste montre alors les enregistrements de ce patient et **Nouvel enregistrement** est prérempli. Sans choix, la liste montre tous les enregistrements que vous avez le droit de voir. Si la recherche de patients n'est pas activée pour votre clinique, saisissez l'identifiant du patient. Un formulaire est enregistré pour UN patient, sauf les registres d'établissement que le serveur accepte sans patient (registre des poches de sang et registres de la banque de sang, registre de retraitement des endoscopes, nettoyage de déversement de chimiothérapie, qualité de l'eau de dialyse) : saisissez alors l'identifiant de l'établissement.
- **Enregistrements** : filtrez par type de formulaire et par statut, **Charger plus** pour la page suivante. **Nouvel enregistrement** : choisissez le type de formulaire, puis **Réponses** : ajoutez les noms et valeurs dont votre clinique a besoin (**Ajouter un champ**). Le plan directeur ne liste aucun champ pour ces formulaires : le serveur vérifie seulement que les réponses sont bien formées, rien n'est noté, totalisé ni interprété.
- **Étapes de statut** : uniquement là où le serveur a un flux. Intervention au bloc : réservée, pré-op, liste de contrôle de sécurité, opération, SSPI, transférée (issue service ou domicile à la dernière étape). Passage aux urgences : arrivée, tri, box, traitement, disposition (issue : sortie, admission, bloc, transfert ou décès). Consentement : présenté, expliqué, signé (nommez au moins un signataire : patient, tuteur ou témoin) ; un consentement signé ne peut plus être modifié et peut être **retiré** une fois (conservé avec l'auteur et l'heure). L'anatomie pathologique et les explorations suivent les étapes du plan directeur. Boîte de tâches : **Signer** une tâche en attente ou escaladée. Seule l'étape SUIVANTE est proposée ; on ne peut ni sauter ni revenir en arrière. Un formulaire sans flux n'a pas de bouton de statut.
- **Modifier** : vous modifiez la version que vous avez vue. Si quelqu'un d'autre l'a changée, vous voyez « L'enregistrement a été modifié par quelqu'un d'autre » : rechargez la liste et recommencez.
- **Comptages** : les comptages du serveur (par type de formulaire, par étape ou type de tâche ; les rapports d'activité donnent aussi les patients distincts pour les dates choisies). La banque de sang, les urgences, le bloc et la néonatalogie n'ont pas de rapport dans le contrat : aucun n'est affiché.
- **Registre des poches de sang** : une ligne par numéro de poche, qui doit être unique. Enregistrements uniquement : aucune règle de compatibilité, de cross-match ou de péremption n'est calculée.
- **Catalogue des protocoles** (oncologie) : la liste propre à la clinique, vide tant qu'un administrateur n'ajoute pas d'entrées ; les cliniciens la lisent et peuvent choisir un protocole sur un formulaire d'oncologie. Un protocole n'est qu'une référence : aucune dose, aucun cycle ni aucune surface corporelle n'est calculé.
- **Rôles** : administrateurs et cliniciens lisent ; surtout les cliniciens écrivent (consentements et registre des poches : les administrateurs aussi ; catalogue des protocoles : administrateurs uniquement). Les boutons que votre rôle ne peut pas utiliser sont masqués. « Accès refusé (403) », « Conflit (409) », « Non accepté (422) » : lisez le motif du serveur et corrigez la saisie.
- Rien n'est conservé sur l'appareil pour ces modules. Si le serveur est injoignable, l'écran l'indique et appuyer de nouveau sur le bouton est sans risque (la même requête est reconnue, jamais dupliquée).
