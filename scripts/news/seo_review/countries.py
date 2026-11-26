"""Accuracy overrides for the six CEMAC country landing pages.

Fields: 'seo_title', 'meta', 'h1', 'subheadline', 'cta', 'pillar:<n>:title', 'pillar:<n>:description' (n from 0) per
language, and 'payers:<n>' with lang 'all' for the language-neutral payers and regulations list (shown as market context).
"""
from seo_reasons import *  # noqa: F401,F403

C = 'country-cameroon'
G = 'country-gabon'
K = 'country-congo-brazzaville'
T = 'country-chad'
A = 'country-central-african-republic'
E = 'country-equatorial-guinea'

O = [
    # ------------------------------------------------------------------ Cameroon
    (C, 'all', 'payers:0', 'MINSANTE National Digital Health Strategic Plan (2026–2030)', 'MINSANTE national digital health strategy', R_PLAN),
    (C, 'all', 'payers:5', 'DHIS2 & CAMTEL National Health Data Infrastructure', 'DHIS2 national health reporting', R_PLAN),
    (C, 'en', 'meta', 'Medicabria is Cameroon\'s #1 bilingual (EN/FR) Hospital Management System. Offline-first speed, CNPS & CSU split-billing, Mobile Money, MINSANTE 2026–2030 readiness, and OPES Health Network connectivity.',
     'Medicabria is a bilingual (EN/FR) Hospital Management System for Cameroon: offline resilience, CNPS, CSU and insurer co-payment billing, FHIR R4 interoperability, and a built-in OPES Health Network connection.', R_SUPER),
    (C, 'en', 'h1', 'Cameroon’s Complete Hospital Management System — Built in Douala for National Healthcare Reality', 'Cameroon’s Complete Hospital Management System — Built for National Healthcare Reality', R_SUPPORT),
    (C, 'en', 'subheadline', 'with offline-first reliability and real-time physician mobility.', 'with offline resilience and doctor and nurse mobile apps.', R_FEAT),
    (C, 'en', 'pillar:0:title', '100% MINSANTE 2026–2030 & DHIS2 Ready', 'Built for National Standards & Reporting', R_PLAN),
    (C, 'en', 'pillar:0:description', 'Engineered around Cameroon\'s National Digital Health Strategic Plan (2026–2030) with ICD-10 coding, HL7 FHIR APIs, OpenHIM compatibility, and automated monthly DHIS2 reporting.',
     'ICD-10 coding, HL7 FHIR R4 APIs and structured ministry reporting exports; national DHIS2 and health information exchange integration is delivered through the custom and national programme editions.', R_DHIS2),
    (C, 'en', 'pillar:2:title', 'CNPS, CSU, Private Insurance & Mobile Money Split-Billing', 'CNPS, CSU & Private Insurance Split-Billing', R_MOMO),
    (C, 'en', 'pillar:2:description', 'Automate complex XAF co-payments across CNPS, Universal Health Coverage (CSU), corporate insurers, MTN MoMo, and Orange Money without cashier errors or revenue leakage.',
     'Handle XAF co-payments across CNPS, Universal Health Coverage (CSU), and corporate insurer conventions with cashier reconciliation; MTN MoMo and Orange Money connections are integration projects in the multi-site and custom editions.', R_MOMO),
    (C, 'en', 'pillar:3:description', 'Physicians review critical lab alerts, round on wards, and access consent-verified patient histories across networked clinics and diagnostic centers via OPESCare.',
     'Physicians receive critical lab alerts and round on wards from their phones; as the OPES Health Network is switched on for each facility, they can view patient summaries from participating clinics and diagnostic centers.', R_NET),
    (C, 'fr', 'meta', 'Medicabria est le Système d\'Information Hospitalier bilingue (FR/EN) de référence au Cameroun : mode hors-ligne, facturation CNPS/CSU/Assurances, Mobile Money et conformité MINSANTE 2026-2030.',
     'Medicabria est un Système d\'Information Hospitalier bilingue (FR/EN) pour le Cameroun : résilience hors-ligne, facturation CNPS/CSU/Assurances, interopérabilité FHIR R4 et connexion intégrée au Réseau de Santé OPES.', R_SUPER),
    (C, 'fr', 'h1', 'Le Système d\'Information Hospitalier de Référence au Cameroun — Conçu pour la Performance Clinique et Financière', 'Le Système d\'Information Hospitalier Complet pour le Cameroun — Conçu pour la Performance Clinique et Financière', R_SUPER),
    (C, 'fr', 'subheadline', 'avec une continuité hors-ligne totale et l\'Application Mobile Médecin.', 'avec une résilience hors-ligne et l\'Application Mobile Médecin.', R_FEAT),
    (C, 'fr', 'pillar:0:title', 'Conforme au Plan Stratégique MINSANTE 2026–2030 & DHIS2', 'Conçu pour les Normes et le Rapportage Nationaux', R_PLAN),
    (C, 'fr', 'pillar:0:description', 'Aligné sur les normes nationales d\'accréditation logicielle, la codification CIM-10, les API HL7 FHIR et l\'exportation automatisée vers DHIS2.',
     'Codification CIM-10, API HL7 FHIR R4 et exports structurés pour les rapports ministériels ; l\'intégration nationale DHIS2 est réalisée dans les éditions sur mesure et programmes nationaux.', R_DHIS2),
    (C, 'fr', 'pillar:2:title', 'Facturation Fractionnée CNPS, CSU, Assurances & Mobile Money', 'Facturation Fractionnée CNPS, CSU & Assurances', R_MOMO),
    (C, 'fr', 'pillar:2:description', 'Gérez automatiquement les prises en charge CNPS, Couverture Santé Universelle (CSU), assurances privées, MTN MoMo et Orange Money sans fuite de recettes.',
     'Gérez les prises en charge CNPS, Couverture Santé Universelle (CSU) et conventions d\'assurances privées avec rapprochement de caisse ; MTN MoMo et Orange Money sont des projets d\'intégration des éditions multi-sites et sur mesure.', R_MOMO),
    (C, 'fr', 'pillar:3:description', 'Alertes instantanées de laboratoire critique, visites au lit du patient et partage sécurisé des antécédents via l\'identifiant OPESCare.',
     'Alertes de laboratoire critique et visites au lit du patient sur smartphone ; résumé patient partagé entre établissements participants à mesure que le Réseau de Santé OPES est activé.', R_NET),

    # ------------------------------------------------------------------ Gabon
    (G, 'all', 'payers:3', 'OHADA Commercial & Data Governance Compliance', 'OHADA accounting framework', R_COMPLY),
    (G, 'en', 'subheadline', 'Streamline CNAMGS claims, eliminate inpatient consumable leakage, and connect Libreville and Port-Gentil care teams in real time.', 'Streamline CNAMGS claims, reduce inpatient consumable leakage, and connect Libreville and Port-Gentil care teams in real time.', R_SUPER),
    (G, 'en', 'pillar:0:description', 'Automate co-pay calculations, pre-authorization tracking, and clean itemized bordereaux for CNAMGS and major Gabonese corporate insurers.', 'Configure co-pay rules, guarantees and itemized claims for CNAMGS and Gabonese corporate insurer conventions; electronic submission to payers is an integration project.', R_INSURER),
    (G, 'en', 'pillar:1:title', 'Airtel Money, Moov Money & XAF Treasury Control', 'XAF Cash & Treasury Control', R_MOMO),
    (G, 'en', 'pillar:1:description', 'Reconcile mobile money, card, and cash drawers per shift with immutable audit trails and zero manual spreadsheet errors.', 'Reconcile cashier sessions per shift with a complete audit trail; Airtel Money and Moov Money connections are integration projects in the multi-site and custom editions.', R_MOMO),
    (G, 'en', 'pillar:2:description', 'Eliminate stockouts and expired medications across outpatient counters and inpatient wards with automated First-Expired, First-Out alerts.', 'Reduce stockouts and expired medications across outpatient counters and inpatient wards with First-Expired, First-Out dispensing, expiry alerts and reorder levels.', R_SUPER),
    (G, 'en', 'pillar:3:description', 'while remaining connected to the regional OPES Health Network.', 'with a built-in OPES Health Network connection, switched on as the network rolls out.', R_NET),
    (G, 'fr', 'pillar:0:description', 'Calcul automatique du ticket modérateur, suivi des prises en charge et édition de bordereaux conformes pour la CNAMGS et les assureurs gabonais.', 'Calcul du ticket modérateur, suivi des prises en charge et préparation des bordereaux pour la CNAMGS et les conventions des assureurs gabonais ; la télétransmission aux payeurs est un projet d\'intégration.', R_INSURER),
    (G, 'fr', 'pillar:1:title', 'Encaissement Airtel Money, Moov Money & Contrôle de Caisse FCFA', 'Encaissement & Contrôle de Caisse FCFA', R_MOMO),
    (G, 'fr', 'pillar:1:description', 'Rapprochement instantané des paiements mobiles, espèces et chèques par équipe de garde avec piste d\'audit complète.', 'Rapprochement des sessions de caisse par équipe de garde avec piste d\'audit complète ; Airtel Money et Moov Money sont des projets d\'intégration des éditions multi-sites et sur mesure.', R_MOMO),
    (G, 'fr', 'pillar:3:description', 'avec connexion native au Réseau de Santé OPES.', 'avec une connexion intégrée au Réseau de Santé OPES, activée au fil de son déploiement.', R_NET),

    # ------------------------------------------------------------------ Republic of Congo
    (K, 'en', 'meta', 'offline-first speed, lab integration, and OPES Health Network.', 'offline resilience, connected laboratory workflows, and a built-in OPES Health Network connection.', R_LIS),
    (K, 'en', 'pillar:0:description', 'with automated pre-authorization checks and itemized XAF invoicing.', 'with guarantees, coverage checks and itemized XAF invoicing.', R_INSURER),
    (K, 'en', 'pillar:2:title', 'Uninterrupted Offline-First Operations', 'Offline-Resilient Operations', R_FEAT),
    (K, 'en', 'pillar:2:description', 'Keep reception, pharmacy, lab, and inpatient wards running at full speed even during ISP or power disruptions.', 'Keep reception, pharmacy, lab, and inpatient wards working during ISP disruptions: the web app reconciles when the connection returns, and on-premise installations need no internet for daily care.', R_FEAT),
    (K, 'fr', 'meta', 'mode hors-ligne et intégration laboratoire.', 'résilience hors-ligne et circuits de laboratoire connectés.', R_LIS),
    (K, 'fr', 'pillar:0:description', 'avec contrôle des plafonds et facturation FCFA sans erreur.', 'avec suivi des prises en charge et facturation FCFA détaillée.', R_SUPER),
    (K, 'fr', 'pillar:2:title', 'Continuité Totale en Mode Hors-Ligne', 'Continuité en Mode Hors-Ligne', R_FEAT),
    (K, 'fr', 'pillar:2:description', 'Assurez le fonctionnement fluide de l\'accueil, de la pharmacie et des urgences même en cas de coupure internet.', 'Maintenez l\'accueil, la pharmacie et les urgences en activité lors des coupures internet : l\'application web se resynchronise au retour de la connexion et les installations sur site ne dépendent pas d\'internet.', R_FEAT),

    # ------------------------------------------------------------------ Chad
    (T, 'all', 'payers:0', 'National Health Development Plan (PNDS) & DHIS2', 'National health development planning & DHIS2 reporting', R_PLAN),
    (T, 'en', 'meta', 'solar/low-bandwidth optimization, NGO & DHIS2 reporting,', 'on-premise operation for low-bandwidth sites, structured programme reporting,', R_DHIS2),
    (T, 'en', 'subheadline', 'airtight pharmacy inventory control, and one-click DHIS2/donor reporting across', 'traceable pharmacy inventory control, and structured programme and donor reporting across', R_DHIS2),
    (T, 'en', 'pillar:0:title', 'True Offline-First & Low-Bandwidth Architecture', 'Offline-Resilient & Low-Bandwidth Operation', R_FEAT),
    (T, 'en', 'pillar:0:description', 'Designed to operate smoothly on local hospital servers with lightweight encrypted cloud sync whenever internet bandwidth is limited.', 'Runs on the hospital’s own server with no internet dependency for daily care (on-premise licence), or in the cloud with a web app that keeps working when the connection drops.', R_FEAT),
    (T, 'en', 'pillar:1:title', 'One-Click DHIS2 & NGO Partner Reporting', 'Structured DHIS2 & NGO Partner Reporting', R_DHIS2),
    (T, 'en', 'pillar:1:description', 'Generate validated epidemiological, maternal-child health, and donor program reports automatically from daily clinical entries.', 'Produce epidemiological, maternal-child health, and programme reports from daily clinical entries; direct national DHIS2 integration is delivered through the custom and national programme editions.', R_DHIS2),
    (T, 'en', 'pillar:2:title', 'Airtight Pharmacy & Supply Chain Accountability', 'Pharmacy & Supply Chain Accountability', R_SUPER),
    (T, 'en', 'pillar:3:description', 'for rapid bedside charting and cross-facility patient continuity.', 'for ward rounds and progress notes, with cross-facility continuity as the OPES Health Network is switched on.', R_NET),
    (T, 'fr', 'meta', 'faible bande passante, rapports DHIS2/ONG', 'fonctionnement sur site pour faible bande passante, rapports de programmes', R_DHIS2),
    (T, 'fr', 'pillar:0:title', 'Architecture Offline-First Optimisée Faible Bande Passante', 'Fonctionnement Hors-Ligne & Faible Bande Passante', R_FEAT),
    (T, 'fr', 'pillar:0:description', 'Fonctionne à pleine vitesse sur serveur local avec synchronisation cloud légère et chiffrée dès que la connexion est disponible.', 'Fonctionne sur le serveur de l\'hôpital sans dépendance internet pour les soins quotidiens (licence sur site), ou dans le cloud avec une application web qui continue de fonctionner quand la connexion tombe.', R_FEAT),
    (T, 'fr', 'pillar:1:title', 'Rapports Automatisés DHIS2 & Partenaires Techniques', 'Rapports Structurés DHIS2 & Partenaires Techniques', R_DHIS2),
    (T, 'fr', 'pillar:1:description', 'Produisez en un clic vos statistiques épidémiologiques, maternelles et de programmes sans recompilation manuelle.', 'Produisez vos statistiques épidémiologiques, maternelles et de programmes à partir des saisies quotidiennes ; l\'intégration nationale DHIS2 est réalisée dans les éditions sur mesure et programmes nationaux.', R_DHIS2),
    (T, 'fr', 'pillar:2:description', 'pour éliminer les pertes et péremptions.', 'pour réduire les pertes et péremptions.', R_SUPER),

    # ------------------------------------------------------------------ Central African Republic
    (A, 'en', 'pillar:0:title', 'Zero-Dependency Local Continuity', 'Local Continuity Without Internet Dependency', R_FEAT),
    (A, 'en', 'pillar:0:description', 'Operates 24/7 on local hospital infrastructure without requiring constant external internet connectivity.', 'With the on-premise licence, Medicabria runs on the facility’s own server and network, with no internet dependency for daily care.', R_FEAT),
    (A, 'en', 'pillar:1:description', 'Role-specific workflows and bilingual training modules get nurses, pharmacists, and cashiers productive in days.', 'Role-specific workspaces and role-based training sessions (typically two days per team) get nurses, pharmacists, and cashiers productive quickly.', R_SUPPORT),
    (A, 'en', 'pillar:2:description', 'Track cash, Mobile Money, corporate accounts, and subsidized/NGO patient vouchers in one auditable ledger.', 'Track cash, corporate accounts, and subsidized or NGO-covered patients in one auditable OHADA ledger; mobile money connections are integration projects in the multi-site and custom editions.', R_MOMO),
    (A, 'en', 'pillar:3:title', 'Automated SNIS / DHIS2 Health Indicators', 'Structured SNIS / DHIS2 Health Indicators', R_DHIS2),
    (A, 'en', 'pillar:3:description', 'Eliminate end-of-month manual tally errors with structured ICD-10 clinical capture.', 'Reduce end-of-month manual tally errors with structured ICD-10 clinical capture and reporting exports; direct DHIS2 integration is delivered through the custom and national programme editions.', R_DHIS2),
    (A, 'fr', 'pillar:0:title', 'Autonomie Locale 24h/24 Sans Dépendance Internet', 'Autonomie Locale Sans Dépendance Internet', R_FEAT),
    (A, 'fr', 'pillar:0:description', 'Toutes les opérations cliniques et financières fonctionnent en continu sur le réseau local de l\'établissement.', 'Avec la licence sur site, les opérations cliniques et financières fonctionnent sur le serveur et le réseau local de l\'établissement, sans dépendance internet pour les soins quotidiens.', R_FEAT),
    (A, 'fr', 'pillar:2:description', 'Gérez espèces, Mobile Money, conventions entreprises et prises en charge subventionnées dans un journal unique.', 'Gérez espèces, conventions entreprises et prises en charge subventionnées dans un journal comptable OHADA unique ; le Mobile Money est un projet d\'intégration des éditions multi-sites et sur mesure.', R_MOMO),
    (A, 'fr', 'pillar:3:title', 'Génération Automatique des Statistiques SNIS / DHIS2', 'Statistiques SNIS / DHIS2 Structurées', R_DHIS2),
    (A, 'fr', 'pillar:3:description', 'Supprimez les erreurs de compilation manuelle en fin de mois grâce à la saisie structurée des diagnostics.', 'Réduisez les erreurs de compilation manuelle en fin de mois grâce à la saisie structurée des diagnostics et aux exports ; l\'intégration directe DHIS2 est réalisée dans les éditions sur mesure et programmes nationaux.', R_DHIS2),

    # ------------------------------------------------------------------ Equatorial Guinea
    (E, 'en', 'meta', 'INSESO & corporate billing, CEMAC cross-border OPESCare continuity, and mobile doctor workflows.', 'INSESO & corporate billing, cross-border continuity through the OPES Health Network as it rolls out, and mobile doctor workflows.', R_NET),
    (E, 'en', 'h1', 'Modern Hospital Management Software for Malabo and Bata’s Leading Clinics', 'Modern Hospital Management Software for Malabo and Bata Clinics', R_CUST),
    (E, 'en', 'subheadline', 'with seamless CEMAC cross-border patient continuity.', 'with CEMAC cross-border patient continuity as the OPES Health Network rolls out.', R_NET),
    (E, 'en', 'pillar:1:description', 'Via the OPES Health Network and OPESCare Health ID, patients traveling between Equatorial Guinea and Cameroon retain verified digital records.', 'As the OPES Health Network is switched on at participating facilities, patients traveling between Equatorial Guinea and Cameroon can be found by their NFC health ID card, with their summary (allergies, conditions, medications, immunisations) available to the treating team.', R_NET),
    (E, 'en', 'pillar:2:title', 'Doctor Mobile App & Diagnostic Analyzer Integration', 'Doctor Mobile App & Connected Diagnostics', R_LIS),
    (E, 'fr', 'meta', 'continuité transfrontalière CEMAC et application mobile médecin.', 'continuité transfrontalière via le Réseau de Santé OPES au fil de son déploiement et application mobile médecin.', R_NET),
    (E, 'fr', 'subheadline', 'avec la continuité transfrontalière du Réseau OPES.', 'avec la continuité transfrontalière du Réseau OPES, au fil de son déploiement.', R_NET),
    (E, 'fr', 'pillar:1:description', 'Grâce au Réseau de Santé OPES et à l\'identifiant OPESCare, les patients suivis entre la Guinée Équatoriale et le Cameroun conservent leur historique.', 'À mesure que le Réseau de Santé OPES est activé dans les établissements participants, les patients suivis entre la Guinée Équatoriale et le Cameroun sont retrouvés grâce à leur carte d\'identité santé NFC, avec leur résumé (allergies, pathologies, traitements, vaccinations).', R_NET),
    (E, 'fr', 'pillar:3:title', 'Fiabilité Hors-Ligne & Sécurité de Niveau Entreprise', 'Fiabilité Hors-Ligne & Sécurité', R_SUPER),
]
