/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Public Features Page (/features) — Complete clinical, acute, pharmacy, diagnostic,
 * OHADA finance, mobile, and security capabilities with editorial photography, segmented filtering,
 * zero-pill metadata discipline, and 14-Role Care Continuum Coverage Matrix.
 * Developed by Opes Health Systems.
 */
import React, { useState } from 'react';
import {
  ArrowRight,
  Banknote,
  BedDouble,
  Calculator,
  CheckCircle2,
  Microscope,
  Network,
  Pill,
  Scale,
  ScanSearch,
  Scissors,
  Server,
  ShieldCheck,
  Siren,
  Wrench,
  type LucideIcon,
} from 'lucide-react';
import type { Language } from '../../types/index';
import type { PublicRoute } from './PublicShell';
import { BRAND_EMBLEM_WHITE } from '../../brand';
import featuresHeroImg from '../../assets/images/features_command_medicabria_screens_1795647124315.webp';

type FeatureCategory = 'all' | 'clinical' | 'pharmacy_diag' | 'finance_hr' | 'platform';

interface FeatureItem {
  num: string;
  category: Exclude<FeatureCategory, 'all'>;
  wide?: boolean;
  icon: LucideIcon;
  enTitle: string;
  frTitle: string;
  enBody: string;
  frBody: string;
  highlightsEn: string[];
  highlightsFr: string[];
}

const FEATURES: FeatureItem[] = [
  {
    num: '01',
    category: 'clinical',
    wide: true,
    icon: Siren,
    enTitle: 'Emergency Department Live Board & ESI 1–5 Triage',
    frTitle: 'Tableau des Urgences (ED) et Triage ESI 1–5',
    enBody:
      'Automatically compute Emergency Severity Index scores from vitals and risk flags, monitor resuscitation bays, track SLA breach timers, and hand off directly to inpatient wards with locked bed allocation.',
    frBody:
      'Calculez automatiquement le niveau ESI depuis les constantes, suivez les box de réanimation, surveillez les délais SLA et transférez directement vers les services d’hospitalisation.',
    highlightsEn: ['Automated ESI 1–5', 'Resuscitation bay grid', '1-click ward admission'],
    highlightsFr: ['Calcul ESI 1–5', 'Carte des box', 'Hospitalisation directe'],
  },
  {
    num: '02',
    category: 'clinical',
    icon: Scissors,
    enTitle: 'Operating Theatre (OR) & PACU Safety',
    frTitle: 'Bloc Opératoire et SSPI (PACU)',
    enBody:
      'Enforce the WHO Surgical Safety Checklist (Sign-In, Time-Out, Sign-Out), sponge and instrument counts, Aldrete recovery tracking, and automated implant billing to the patient invoice.',
    frBody:
      'Appliquez la checklist sécurité OMS (Sign-In, Time-Out, Sign-Out), le comptage compresses/instruments, le suivi SSPI et la facturation automatique des implants.',
    highlightsEn: ['WHO Safety Checklist', 'Sponge/sharps counts', 'Auto implant billing'],
    highlightsFr: ['Checklist OMS', 'Comptage opératoire', 'Facturation implants'],
  },
  {
    num: '03',
    category: 'clinical',
    icon: BedDouble,
    enTitle: 'Inpatient Wards, eMAR & NEWS2',
    frTitle: 'Hospitalisation, eMAR et NEWS2',
    enBody:
      'Visual ward occupancy gauges, electronic Medication Administration Records with overdue alerts, nursing flowsheets, and early-warning deterioration scoring.',
    frBody:
      'Jauges d’occupation des lits, administration médicamenteuse eMAR avec alertes de retard, feuilles de soins infirmiers et score d’alerte précoce NEWS2.',
    highlightsEn: ['Live ward census', 'Overdue eMAR alerts', 'NEWS2 deterioration'],
    highlightsFr: ['Recensement lits', 'Alertes eMAR', 'Score NEWS2'],
  },
  {
    num: '04',
    category: 'clinical',
    wide: true,
    icon: Calculator,
    enTitle: 'Bedside ICU, Oncology & Paediatric Calculators',
    frTitle: 'Calculateurs Cliniques (USI, Oncologie, Pédiatrie)',
    enBody:
      'Built-in Glasgow Coma Scale (GCS), SOFA/APACHE II scoring, Mosteller Body Surface Area for chemotherapy, and weight-based paediatric dosing with safety ceilings.',
    frBody:
      'Score de Glasgow (GCS), SOFA/APACHE II, surface corporelle Mosteller pour l’oncologie et posologie pédiatrique au poids avec plafonds de sécurité.',
    highlightsEn: ['GCS / SOFA / APACHE II', 'Oncology BSA (m²)', 'Paediatric mg/kg dosing'],
    highlightsFr: ['GCS / SOFA / APACHE II', 'Surface corporelle', 'Posologie pédiatrique'],
  },
  {
    num: '05',
    category: 'pharmacy_diag',
    wide: true,
    icon: Pill,
    enTitle: 'Pharmacy Dispensing, FEFO Lots & Cold Chain 2–8°C',
    frTitle: 'Pharmacie FEFO, Lots et Chaîne du Froid 2–8°C',
    enBody:
      'Pharmacist verification-to-dispense queue, First-Expired-First-Out batch tracking, 90-day expiry warnings, low-stock reorder triggers, and real-time vaccine/blood-bank refrigerator excursion gauges.',
    frBody:
      'File vérification-dispensation, traçabilité par lot FEFO, alertes expiration 90 jours, réapprovisionnement et surveillance température 2–8°C des vaccins et produits sanguins.',
    highlightsEn: ['FEFO stock health gauge', 'Expiring lot alerts', '2–8°C VVM monitoring'],
    highlightsFr: ['Jauge santé FEFO', 'Alertes péremption', 'Suivi 2–8°C et PCV'],
  },
  {
    num: '06',
    category: 'pharmacy_diag',
    icon: Microscope,
    enTitle: 'Laboratory Worklist, Critical Alerts & TAT SLA',
    frTitle: 'Laboratoire, Alertes Critiques et Délais (TAT)',
    enBody:
      'Specimen collection, bench processing, pathologist release, real-time critical value broadcast alerts to clinicians, and median turnaround-time tracking computed from recorded timestamps.',
    frBody:
      'Prélèvement, analyse, validation biologique, diffusion temps réel des valeurs critiques et suivi du délai médian calculé sur horodatage réel.',
    highlightsEn: ['Real-time critical alerts', 'Specimen pipeline', 'Median TAT hours'],
    highlightsFr: ['Alertes critiques temps réel', 'Pipeline prélèvements', 'Délai médian réel'],
  },
  {
    num: '07',
    category: 'pharmacy_diag',
    icon: ScanSearch,
    enTitle: 'Radiology & Imaging Centre Reporting',
    frTitle: 'Radiologie et Centres d’Imagerie',
    enBody:
      'Dedicated radiographer and reporting radiologist worklists for X-Ray, Ultrasound, CT, and MRI with modality volume analytics and instant report verification.',
    frBody:
      'Listes dédiées aux manipulateurs et radiologues (Radio, Écho, Scanner, IRM) avec volume par modalité et validation rapide des comptes-rendus.',
    highlightsEn: ['Modality analytics', 'Ordered-to-reported flow', 'Integrated billing'],
    highlightsFr: ['Volume par modalité', 'Flux prescription-CR', 'Facturation intégrée'],
  },
  {
    num: '08',
    category: 'finance_hr',
    wide: true,
    icon: Scale,
    enTitle: 'OHADA Accounting, Cashier Controls & Insurer Co-Pay Split',
    frTitle: 'Comptabilité OHADA, Caisse et Prise en Charge (PEC)',
    enBody:
      'Full revenue cycle with cashier shift reconciliation, variance detection, atomic OHADA general-ledger reversal on invoice voids, and insurer Letter-of-Guarantee ceiling consumption.',
    frBody:
      'Cycle de recettes complet : sessions de caisse, détection d’écarts, contre-passation atomique OHADA sur annulation et suivi des plafonds de prise en charge assurance.',
    highlightsEn: ['OHADA double-entry GL', 'PEC ceiling enforcement', 'AR ageing breakdown'],
    highlightsFr: ['Grand livre OHADA', 'Plafonds PEC', 'Ancienneté créances'],
  },
  {
    num: '09',
    category: 'finance_hr',
    icon: Banknote,
    enTitle: 'HR, Shift Rostering & CNPS / DIPE Payroll',
    frTitle: 'RH, Plannings et Paie CNPS / DIPE',
    enBody:
      'Manage clinician licences with 60-day expiry alerts, ward shift rosters, leave requests, statutory CNPS/DIPE deductions, and dual-control payroll run approvals.',
    frBody:
      'Suivi des licences médicales (alerte 60 j), plannings d’équipe, congés, cotisations CNPS/DIPE et circuit d’approbation de la paie.',
    highlightsEn: ['CNPS & DIPE ready', '60-day licence alerts', 'Maker-checker approval'],
    highlightsFr: ['Conforme CNPS / DIPE', 'Alertes licences 60 j', 'Circuit d’approbation'],
  },
  {
    num: '10',
    category: 'finance_hr',
    icon: Wrench,
    enTitle: 'Non-Drug Procurement & Biomedical Assets',
    frTitle: 'Achats Hors-Pharmacie et Biomédical',
    enBody:
      '3-way PO/GRN/invoice matching for surgical & store supplies, medical equipment risk classification, calibration certificates, and automated preventive maintenance work orders.',
    frBody:
      'Rapprochement 3-voies (BC/BL/Facture), registre des équipements biomédicaux, certificats de calibration et ordres automatiques de maintenance préventive.',
    highlightsEn: ['3-way PO matching', 'Equipment uptime gauge', 'Automated PM orders'],
    highlightsFr: ['Rapprochement 3-voies', 'Jauge disponibilité', 'Maintenance préventive'],
  },
  {
    num: '11',
    category: 'platform',
    icon: Server,
    enTitle: 'Managed Clinical Cloud: Backups, Storage, Uptime & Security',
    frTitle: 'Cloud Clinique Géré : Sauvegardes, Stockage, Disponibilité et Sécurité',
    enBody:
      'Powered by Java 21 Spring Boot & PostgreSQL 16 Row-Level Security with automated daily encrypted backups, redundant storage, 99.95% monitored uptime, Keycloak OIDC SSO, and zero-downtime security updates.',
    frBody:
      'Propulsé par Java 21 Spring Boot & PostgreSQL 16 RLS avec sauvegardes quotidiennes chiffrées automatiques, stockage redondant, disponibilité 99,95 %, Keycloak SSO et sécurité gérée.',
    highlightsEn: ['Automated daily backups', '99.95% monitored uptime', 'PostgreSQL RLS & audit'],
    highlightsFr: ['Sauvegardes automatiques', 'Disponibilité 99,95 %', 'PostgreSQL RLS & audit'],
  },
  {
    num: '12',
    category: 'platform',
    wide: true,
    icon: Network,
    enTitle: 'Doctors & Nurses Mobile Apps, FHIR R4 & Offline Sync',
    frTitle: 'Apps Mobiles Médecins & Infirmiers, FHIR R4 et Synchro Hors Ligne',
    enBody:
      'Bedside iOS & Android apps for ward rounds, barcode eMAR, and critical lab push alerts, paired with HL7 FHIR R4 interoperability, Safe Harbor research exports, and seamless offline sync.',
    frBody:
      'Applications iOS & Android au chevet du patient (visites, eMAR code-barres, alertes critiques), passerelle HL7 FHIR R4, exports recherche anonymisés et continuité hors ligne.',
    highlightsEn: ['iOS & Android mobile apps', 'FHIR R4 & SMART scopes', 'Offline-resilient sync'],
    highlightsFr: ['Apps iOS & Android', 'FHIR R4 & SMART', 'Continuité hors ligne'],
  },
];

interface FeaturesPageProps {
  language: Language;
  onNavigate: (route: PublicRoute) => void;
}

export const FeaturesPage: React.FC<FeaturesPageProps> = ({ language, onNavigate }) => {
  const [filter, setFilter] = useState<FeatureCategory>('all');
  const [heroImgErr, setHeroImgErr] = useState(false);
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);

  const visible = filter === 'all' ? FEATURES : FEATURES.filter((f) => f.category === filter);

  const tabs: Array<{ id: FeatureCategory; label: string; count: number }> = [
    { id: 'all', label: tr('All Capabilities', 'Toutes'), count: FEATURES.length },
    { id: 'clinical', label: tr('Clinical & Acute Care', 'Clinique & urgences'), count: FEATURES.filter((f) => f.category === 'clinical').length },
    { id: 'pharmacy_diag', label: tr('Pharmacy & Diagnostics', 'Pharmacie & diagnostics'), count: FEATURES.filter((f) => f.category === 'pharmacy_diag').length },
    { id: 'finance_hr', label: tr('Finance, HR & Assets', 'Finance, RH & biomédical'), count: FEATURES.filter((f) => f.category === 'finance_hr').length },
    { id: 'platform', label: tr('Cloud, Mobile & FHIR', 'Cloud, Mobile & FHIR'), count: FEATURES.filter((f) => f.category === 'platform').length },
  ];

  const roleGroups = [
    {
      title: tr('Bedside Clinical Care', 'Soins cliniques au chevet'),
      roles: [
        tr('Triage & Emergency Nurse (ESI 1–5)', 'Infirmier triage & urgences (ESI 1–5)'),
        tr('Attending Clinician & Specialist', 'Médecin clinicien et spécialiste'),
        tr('Inpatient Ward Nurse & eMAR', 'Infirmier hospitalisation & eMAR'),
        tr('Operating Theatre & PACU Team', 'Équipe bloc opératoire & SSPI'),
      ],
    },
    {
      title: tr('Diagnostics & Medication', 'Diagnostics & médicaments'),
      roles: [
        tr('Dispensing Pharmacist (FEFO)', 'Pharmacien dispensateur (FEFO)'),
        tr('Laboratory Scientist & Bench Tech', 'Biologiste & technicien laboratoire'),
        tr('Radiographer & Reporting Radiologist', 'Manipulateur & radiologue'),
        tr('Cold-Chain & Vaccine Officer', 'Responsable chaîne du froid'),
      ],
    },
    {
      title: tr('Revenue, OHADA & People', 'Recettes, OHADA & RH'),
      roles: [
        tr('Front-Desk Intake & Cashier', 'Accueil & caissier de garde'),
        tr('OHADA General-Ledger Accountant', 'Comptable grand livre OHADA'),
        tr('HR & CNPS / DIPE Payroll Officer', 'Responsable RH & paie CNPS / DIPE'),
        tr('Procurement & Biomedical Engineer', 'Achats & ingénieur biomédical'),
      ],
    },
    {
      title: tr('Governance & External Access', 'Gouvernance & accès externes'),
      roles: [
        tr('Medical & Facility Administrator', 'Directeur médical & administrateur'),
        tr('Clinical Research Officer (Safe Harbor)', 'Chargé de recherche (Safe Harbor)'),
        tr('HL7 FHIR R4 Integration Partner', 'Partenaire interopérabilité FHIR R4'),
        tr('Patient Health Summary Portal', 'Portail patient & synthèse santé'),
      ],
    },
  ];

  return (
    <div data-testid="page-features" className="w-full">
      {/* 1. EDITORIAL HERO BAND */}
      <section className="bg-white border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-12 sm:py-16 lg:py-20">
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-10 items-stretch">
            <div className="lg:col-span-6 flex flex-col justify-center space-y-5">
              <div className="flex flex-wrap items-center gap-2 text-xs font-semibold text-[#008A6E]">
                <span>{tr('Medicabria IHIS Capabilities', 'Fonctionnalités Medicabria SIHS')}</span>
                <span aria-hidden="true" className="text-slate-300">·</span>
                <span className="text-[#10345F]">{tr('12 Integrated Modules · 14 Role Workspaces', '12 modules intégrés · 14 espaces métiers')}</span>
              </div>

              <h1
                className="font-semibold tracking-tight text-slate-900 leading-[1.08]"
                style={{ fontSize: 'clamp(2.25rem, 3.6vw, 3.25rem)', textWrap: 'balance' }}
              >
                {tr('Every hospital department connected in one clinical operating system.', 'Chaque service hospitalier connecté dans un seul système clinique.')}
              </h1>

              <p className="text-base text-slate-600 leading-relaxed max-w-xl">
                {tr(
                  'From Emergency triage and Operating Theatre checklists to FEFO pharmacy, real-time critical lab alerts, and double-entry OHADA accounting — available on Managed Cloud SaaS, On-Premise HPE Gen11 servers, or Custom Ownership.',
                  'Du triage des urgences et du bloc opératoire à la pharmacie FEFO, aux alertes labo critiques temps réel et à la comptabilité OHADA — disponible en Cloud SaaS Géré, sur serveur HPE Gen11 ou en propriété complète.',
                )}
              </p>

              <div className="flex flex-wrap items-center gap-3 pt-1">
                <button
                  type="button"
                  onClick={() => onNavigate('login')}
                  className="inline-flex items-center gap-2 px-5 h-11 rounded-xl bg-[#10345F] hover:bg-[#0B2545] text-white text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer"
                >
                  <span>{tr('Open Interactive Role Demo', 'Ouvrir la démo par rôle')}</span>
                  <ArrowRight className="w-4 h-4" />
                </button>
                <button
                  type="button"
                  onClick={() => onNavigate('pricing')}
                  className="inline-flex items-center gap-2 px-5 h-11 rounded-xl border border-slate-300 bg-white hover:border-[#10345F] hover:text-[#10345F] text-slate-800 text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer"
                >
                  {tr('Compare FCFA Plans', 'Comparer les tarifs FCFA')}
                </button>
              </div>
            </div>

            <div className="lg:col-span-6">
              <div className="rounded-2xl border border-slate-200/90 bg-slate-50 p-2 h-full overflow-hidden">
                {heroImgErr ? (
                  <div className="w-full h-full min-h-[280px] rounded-xl bg-[#0B2545] text-white flex flex-col items-center justify-center p-8 text-center gap-3">
                    <ShieldCheck className="w-10 h-10 text-[#5EEAD4]" />
                    <p className="text-sm font-semibold">Medicabria Unified Clinical Command</p>
                  </div>
                ) : (
                  <img
                    src={featuresHeroImg}
                    referrerPolicy="no-referrer"
                    onError={() => setHeroImgErr(true)}
                    alt={tr(
                      'Clinicians and nurses collaborating at a bright hospital clinical command workstation reviewing electronic charts and diagnostic imaging',
                      'Médecins et infirmiers collaborant sur un poste de commande clinique hospitalier',
                    )}
                    className="w-full h-full min-h-[280px] aspect-[16/9] lg:aspect-auto object-cover rounded-xl"
                  />
                )}
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* 2. FILTERABLE MODULE ARCHITECTURE GRID */}
      <section className="bg-[#F8FAFC] border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 lg:py-20 space-y-8">
          <div className="flex flex-col lg:flex-row lg:items-end justify-between gap-5">
            <div className="max-w-2xl space-y-1.5">
              <p className="text-xs font-semibold text-[#008A6E]">
                {tr('Modular Clinical Architecture', 'Architecture clinique modulaire')}
              </p>
              <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
                {tr('Inspect all 12 production modules', 'Découvrez les 12 modules en production')}
              </h2>
            </div>

            {/* Interactive Segmented Filter Bar */}
            <div
              className="inline-flex flex-wrap items-center gap-1 p-1 rounded-xl bg-white border border-slate-200"
              role="tablist"
              aria-label={tr('Filter features', 'Filtrer les fonctionnalités')}
            >
              {tabs.map((t) => {
                const active = filter === t.id;
                return (
                  <button
                    key={t.id}
                    type="button"
                    role="tab"
                    aria-selected={active}
                    onClick={() => setFilter(t.id)}
                    className={`min-h-9 px-3.5 rounded-lg text-xs sm:text-sm font-medium whitespace-nowrap transition-colors cursor-pointer ${
                      active
                        ? 'bg-[#10345F] text-white font-semibold'
                        : 'text-slate-600 hover:text-[#10345F] hover:bg-slate-50'
                    }`}
                  >
                    {t.label} <span className={`tabular-nums ml-1 ${active ? 'text-slate-300' : 'text-slate-400'}`}>({t.count})</span>
                  </button>
                );
              })}
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-12 gap-5">
            {visible.map((f) => {
              const Icon = f.icon;
              const highlights = fr ? f.highlightsFr : f.highlightsEn;
              const spanClass = filter === 'all' ? (f.wide ? 'lg:col-span-7' : 'lg:col-span-5') : 'lg:col-span-6';
              return (
                <article
                  key={f.num}
                  className={`${spanClass} bg-white rounded-2xl border border-slate-200/90 p-6 sm:p-7 flex flex-col justify-between gap-6`}
                >
                  <div className="space-y-3">
                    <div className="flex items-center justify-between gap-2">
                      <span className="text-xs font-semibold text-[#10345F] tabular-nums">{f.num}</span>
                      <span className="w-10 h-10 rounded-xl bg-[#F8FAFC] border border-slate-200 text-[#10345F] inline-flex items-center justify-center">
                        <Icon className="w-5 h-5" strokeWidth={1.75} />
                      </span>
                    </div>
                    <h3 className="text-lg font-semibold text-slate-900">{fr ? f.frTitle : f.enTitle}</h3>
                    <p className="text-sm text-slate-600 leading-relaxed">{fr ? f.frBody : f.enBody}</p>
                  </div>
                  <div className="flex flex-wrap items-center gap-x-3 gap-y-1.5 pt-4 border-t border-slate-200/80 text-xs font-medium text-slate-700">
                    {highlights.map((h, i) => (
                      <React.Fragment key={h}>
                        {i > 0 && <span aria-hidden="true" className="text-slate-300">·</span>}
                        <span>{h}</span>
                      </React.Fragment>
                    ))}
                  </div>
                </article>
              );
            })}
          </div>
        </div>
      </section>

      {/* 3. ROLE-BASED ACCESS CONTINUUM MATRIX */}
      <section className="bg-white border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 lg:py-20 space-y-8">
          <div className="max-w-2xl space-y-2">
            <p className="text-xs font-semibold text-[#008A6E]">
              {tr('Least-Privilege Clinical RBAC', 'Contrôle d’accès clinique RBAC')}
            </p>
            <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
              {tr('Every role sees only the clinical and financial controls it needs', 'Chaque rôle accède uniquement aux outils de son métier')}
            </h2>
            <p className="text-sm sm:text-base text-slate-600 leading-relaxed">
              {tr(
                'Zero cluttered mega-menus. Staff sign in to a dedicated workspace enforced at both the UI layer and PostgreSQL Row-Level Security.',
                'Aucun menu surchargé : chaque professionnel se connecte à un espace dédié protégé au niveau applicatif et PostgreSQL RLS.',
              )}
            </p>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-5">
            {roleGroups.map((group) => (
              <div key={group.title} className="bg-[#F8FAFC] rounded-2xl border border-slate-200/90 p-6 space-y-4">
                <h3 className="text-base font-semibold text-[#10345F]">{group.title}</h3>
                <ul className="space-y-2.5 text-sm text-slate-700">
                  {group.roles.map((role) => (
                    <li key={role} className="flex items-start gap-2">
                      <CheckCircle2 className="w-4 h-4 text-[#008A6E] shrink-0 mt-0.5" strokeWidth={2} />
                      <span>{role}</span>
                    </li>
                  ))}
                </ul>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* 4. INSTITUTIONAL CONVERSION BAND */}
      <section className="relative overflow-hidden bg-[#0B2545] text-white">
        <img
          src={BRAND_EMBLEM_WHITE}
          alt=""
          aria-hidden="true"
          referrerPolicy="no-referrer"
          className="pointer-events-none select-none absolute -right-12 -bottom-20 w-80 h-80 object-contain opacity-[0.06]"
        />
        <div className="relative z-10 mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-14 flex flex-col lg:flex-row lg:items-center justify-between gap-6">
          <div className="max-w-2xl space-y-2">
            <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-white">
              {tr('Want to inspect these workflows with live sample data?', 'Souhaitez-vous tester ces modules avec des données d’exemple ?')}
            </h2>
            <p className="text-sm sm:text-base text-slate-300">
              {tr(
                'Compare per-facility FCFA plans or open any of the 14 clinical, pharmacy, laboratory, and OHADA finance dashboards right now.',
                'Comparez nos formules en FCFA ou ouvrez instantanément l’un des 14 tableaux de bord cliniques, pharmacie, laboratoire et OHADA.',
              )}
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-3 shrink-0">
            <button
              type="button"
              onClick={() => onNavigate('pricing')}
              className="px-5 h-11 rounded-xl border border-white/25 text-white hover:bg-white/10 text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer"
            >
              {tr('Compare Pricing', 'Comparer les tarifs')}
            </button>
            <button
              type="button"
              onClick={() => onNavigate('login')}
              className="inline-flex items-center gap-2 px-5 h-11 rounded-xl bg-white text-[#0B2545] hover:bg-slate-100 text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer"
            >
              <span>{tr('Open Interactive Demo', 'Ouvrir la démo')}</span>
              <ArrowRight className="w-4 h-4" />
            </button>
          </div>
        </div>
      </section>
    </div>
  );
};
