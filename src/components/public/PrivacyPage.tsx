/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Dedicated Privacy & PHI Data Governance Policy Page (/privacy) — Authoritative, print-ready
 * institutional data protection charter featuring the official Medicabria seal, horizontal brand lockup,
 * key PHI commitments summary, sticky Table of Contents, and 8 comprehensive clauses.
 * Developed by Opes Health Systems.
 */
import React, { useState } from 'react';
import { ArrowRight, CheckCircle2, Printer, ShieldCheck } from 'lucide-react';
import type { Language } from '../../types/index';
import type { PublicRoute } from './PublicShell';
import { Button } from '../ui/index';
import { BRAND_LOGO_HORIZONTAL, BRAND_NAME, BRAND_SEAL } from '../../brand';

interface PrivacyPageProps {
  language: Language;
  onNavigate?: (route: PublicRoute) => void;
}

export const PrivacyPage: React.FC<PrivacyPageProps> = ({ language, onNavigate }) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);
  const [activeId, setActiveId] = useState('ownership');

  const sections = [
    {
      id: 'ownership',
      enTitle: '1. Patient Health Information (PHI) Ownership',
      frTitle: '1. Propriété des données de santé (PHI)',
      enBody:
        'Each subscribing hospital, clinic, health centre, pharmacy, laboratory, or imaging centre retains 100% legal and technical ownership of all patient records, clinical encounters, vital signs, lab results, prescriptions, and financial ledgers. Opes Health Systems acts strictly as an authorized data processor and never sells, rents, profiles, or monetizes identifiable patient data.',
      frBody:
        'Chaque établissement abonné conserve 100 % de la propriété légale et technique des dossiers patients, consultations, constantes vitales, résultats de laboratoire, ordonnances et écritures financières. Opes Health Systems agit strictement comme sous-traitant technique et ne vend, ne loue et ne monétise jamais de données patients identifiables.',
    },
    {
      id: 'isolation',
      enTitle: '2. Managed Cloud Isolation, Automated Backups & PostgreSQL RLS',
      frTitle: '2. Isolation Cloud Géré, sauvegardes automatiques et PostgreSQL RLS',
      enBody:
        'Both our Managed Clinical Cloud and On-Premise deployments enforce PostgreSQL 16 Row-Level Security (RLS) policies on clinical, acute, pharmacy, and billing tables so every database query is strictly scoped to the authenticated facility tenant. All traffic is encrypted in transit over TLS 1.3 and at rest using AES-256, backed by automated encrypted daily snapshots and Keycloak OIDC role-based access control.',
      frBody:
        'Notre Cloud Clinique Géré comme nos déploiements sur site appliquent des règles PostgreSQL 16 Row-Level Security (RLS) sur toutes les tables cliniques, pharmacie et facturation afin de cloisonner strictement chaque établissement. Les échanges sont chiffrés via TLS 1.3 et AES-256 au repos avec sauvegardes quotidiennes chiffrées et contrôle d’accès RBAC via Keycloak OIDC.',
    },
    {
      id: 'audit',
      enTitle: '3. Tamper-Evident Audit Logging & Step-Up MFA',
      frTitle: '3. Journalisation infalsifiable et MFA renforcée',
      enBody:
        'Sensitive clinical reads, record mutations, tenant administration actions, and research exports are written to an append-only hash-chained audit ledger periodically anchored to off-database object storage. High-sensitivity operations such as clinical PHI export downloads and platform support impersonation require explicit facility consent and enforce Step-Up MFA.',
      frBody:
        'Les consultations sensibles, modifications cliniques, actions d’administration et exports de recherche sont consignés dans un journal d’audit chaîné cryptographiquement et ancré hors base de données. Les opérations critiques exigent une authentification forte (Step-Up MFA).',
    },
    {
      id: 'residency',
      enTitle: '4. Data Residency, On-Premise Sovereignty & Retention',
      frTitle: '4. Résidence des données, souveraineté sur site et conservation',
      enBody:
        'Facilities electing our On-Premise Perpetual Licence retain 100% physical data residency inside their own hospital server room with zero external cloud transmission. Managed Cloud facilities define clinical record retention aligned with national Ministry of Health and OHADA 10-year financial archive mandates.',
      frBody:
        'Les établissements optant pour la Licence Perpétuelle Sur Site conservent 100 % de leurs données physiquement dans leur propre salle serveur sans aucune transmission externe. Les établissements Cloud appliquent les durées légales de conservation médicale et comptable OHADA (10 ans).',
    },
    {
      id: 'research',
      enTitle: '5. De-Identified Research Exports & Safe Harbor',
      frTitle: '5. Exports de recherche anonymisés (Safe Harbor)',
      enBody:
        'Facilities opting into public health or clinical research exports apply deterministic Safe Harbor de-identification, study-scoped HMAC salts, and k-anonymity threshold checks before any dataset leaves the clinical boundary. Identifiable names, phone numbers, addresses, and national IDs are stripped prior to download.',
      frBody:
        'Les établissements participant à la recherche clinique appliquent une désidentification Safe Harbor stricte, des sels cryptographiques par protocole et des seuils de k-anonymat avant toute extraction. Noms, téléphones, adresses et identifiants nationaux sont supprimés avant export.',
    },
    {
      id: 'offline',
      enTitle: '6. Offline Continuity & Zero Advertising Trackers',
      frTitle: '6. Continuité hors ligne et zéro traceur publicitaire',
      enBody:
        'When offline-first continuity mode is active on an authorized clinical workstation, scoped working queues are stored locally in the browser until synchronization with the facility Spring Boot server completes. Public marketing pages do not load third-party advertising trackers, behavioral profiling pixels, or cross-site marketing cookies.',
      frBody:
        'Lorsque le mode hors ligne est activé sur un poste clinique autorisé, les files de travail sont conservées localement jusqu’à synchronisation avec le serveur Spring Boot de l’établissement. Les pages publiques n’utilisent aucun traceur publicitaire ni cookie marketing tiers.',
    },
    {
      id: 'incident',
      enTitle: '7. Security Incident & Breach Notification Commitment',
      frTitle: '7. Notification d’incident de sécurité',
      enBody:
        'Opes Health Systems maintains 24/7 automated intrusion and anomaly monitoring across Managed Cloud infrastructure. In the event of a confirmed security incident affecting facility PHI, designated hospital administrators and compliance officers are notified within 24 hours with root-cause scope, containment actions, and cryptographic audit evidence.',
      frBody:
        'Opes Health Systems assure une supervision sécurité 24/7 sur l’infrastructure Cloud Géré. En cas d’incident confirmé affectant des données de santé, les administrateurs de l’établissement sont notifiés sous 24 heures avec le périmètre précis, les mesures d’endiguement et les preuves d’audit.',
    },
    {
      id: 'rights',
      enTitle: '8. Data Subject Requests & Data Protection Officer (DPO)',
      frTitle: '8. Droits des personnes et Délégué à la Protection des Données (DPO)',
      enBody:
        'Patients seeking access to, portability of, or correction of their clinical records should contact the healthcare facility where care was delivered. Facility administrators and compliance officers with security, Data Processing Agreement (DPA), or privacy questions can reach our Data Protection Officer directly via our Contact page or at medicabria@opeshealthsystems.com.',
      frBody:
        'Les patients souhaitant accéder à leur dossier médical, l’exporter ou le rectifier doivent s’adresser à leur établissement de soins. Les administrateurs et responsables conformité peuvent joindre notre Délégué à la Protection des Données via la page Contact ou à medicabria@opeshealthsystems.com.',
    },
  ];

  return (
    <div data-testid="page-privacy" className="w-full">
      {/* Institutional Legal Header */}
      <section className="bg-white border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-10 sm:py-14 space-y-6">
          <div className="flex flex-wrap items-center justify-between gap-4 pb-6 border-b border-slate-200/80">
            <div className="flex items-center gap-3.5">
              <img
                src={BRAND_SEAL}
                alt={`${BRAND_NAME} Official Seal`}
                referrerPolicy="no-referrer"
                className="w-12 h-12 object-contain shrink-0"
              />
              <span className="h-8 w-px bg-slate-200 shrink-0" aria-hidden="true" />
              <img
                src={BRAND_LOGO_HORIZONTAL}
                alt={`${BRAND_NAME} IHIS`}
                referrerPolicy="no-referrer"
                className="h-8 w-auto object-contain"
              />
            </div>

            <div className="flex items-center gap-2 no-print">
              {onNavigate && (
                <Button tone="plain" size="sm" onClick={() => onNavigate('contact')}>
                  {tr('Contact DPO', 'Contacter le DPO')}
                  <ArrowRight className="w-3.5 h-3.5" />
                </Button>
              )}
              <Button tone="plain" size="sm" onClick={() => window.print()}>
                <Printer className="w-4 h-4" strokeWidth={1.75} />
                {tr('Print', 'Imprimer')}
              </Button>
            </div>
          </div>

          <div className="max-w-3xl space-y-3">
            <p className="inline-flex items-center gap-1.5 text-xs font-semibold text-[#008A6E]">
              <ShieldCheck className="w-3.5 h-3.5" strokeWidth={2} />
              <span>{tr('Data Protection · PHI Governance Charter', 'Protection des données · Charte PHI')}</span>
            </p>
            <h1 className="text-3xl sm:text-4xl font-semibold tracking-tight text-slate-900">
              {tr('Privacy & PHI Data Policy', 'Politique de confidentialité et données de santé')}
            </h1>
            <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-slate-500">
              <span>{tr('Document ID: MED-PHI-2026.11', 'Réf. document : MED-PHI-2026.11')}</span>
              <span aria-hidden="true">·</span>
              <span>{tr('Effective November 2026', 'En vigueur en novembre 2026')}</span>
              <span aria-hidden="true">·</span>
              <span>DPO: medicabria@opeshealthsystems.com</span>
            </div>
          </div>

          {/* Plain-Language PHI Safeguards Summary */}
          <div className="grid grid-cols-1 md:grid-cols-3 gap-4 pt-2">
            {[
              tr('Zero sale or monetization of patient health data — ever', 'Aucune vente ni monétisation des données de santé'),
              tr('PostgreSQL 16 Row-Level Security & TLS 1.3 / AES-256 encryption', 'Isolation PostgreSQL 16 RLS et chiffrement TLS 1.3 / AES-256'),
              tr('24-hour confirmed incident notification & hash-chained audit logs', 'Notification d’incident sous 24h et journal d’audit immuable'),
            ].map((point) => (
              <div key={point} className="bg-[#F8FAFC] rounded-xl border border-slate-200/90 px-4 py-3 flex items-start gap-2.5 text-xs sm:text-sm text-slate-700">
                <CheckCircle2 className="w-4 h-4 text-[#008A6E] shrink-0 mt-0.5" />
                <span>{point}</span>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* Main Privacy Policy Body & Sticky TOC */}
      <section className="bg-[#F8FAFC]">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-12 lg:py-16 grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
          <aside className="lg:col-span-4 lg:sticky lg:top-24 bg-white rounded-2xl border border-slate-200/90 p-5 space-y-3 no-print">
            <h2 className="text-xs font-semibold text-slate-500 px-3">
              {tr('Policy Sections', 'Sommaire de la politique')}
            </h2>
            <ul className="space-y-1 text-sm">
              {sections.map((s) => {
                const active = activeId === s.id;
                return (
                  <li key={s.id}>
                    <a
                      href={`#privacy-${s.id}`}
                      onClick={() => setActiveId(s.id)}
                      className={`block px-3 py-2 rounded-lg transition-colors ${
                        active
                          ? 'bg-[#10345F]/8 text-[#10345F] font-semibold'
                          : 'text-slate-700 hover:bg-slate-50 hover:text-[#10345F]'
                      }`}
                    >
                      {fr ? s.frTitle : s.enTitle}
                    </a>
                  </li>
                );
              })}
            </ul>
            {onNavigate && (
              <div className="pt-3 mt-3 border-t border-slate-200/80 px-3 flex flex-col gap-2 text-xs">
                <button
                  type="button"
                  onClick={() => onNavigate('terms')}
                  className="text-left font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer"
                >
                  {tr('View Terms & Conditions →', 'Voir les Conditions générales →')}
                </button>
                <button
                  type="button"
                  onClick={() => onNavigate('contact')}
                  className="text-left font-medium text-slate-600 hover:text-[#10345F] hover:underline cursor-pointer"
                >
                  {tr('Request Data Processing Agreement (DPA) →', 'Demander l’accord DPA →')}
                </button>
              </div>
            )}
          </aside>

          <div className="lg:col-span-8 bg-white rounded-2xl border border-slate-200/90 p-6 sm:p-10 divide-y divide-slate-200/70">
            {sections.map((s) => (
              <section key={s.id} id={`privacy-${s.id}`} className="scroll-mt-24 py-6 first:pt-0 last:pb-0 space-y-2.5">
                <h2 className="text-lg font-semibold text-[#10345F]">{fr ? s.frTitle : s.enTitle}</h2>
                <p className="text-sm sm:text-base text-slate-700 leading-relaxed">{fr ? s.frBody : s.enBody}</p>
              </section>
            ))}
          </div>
        </div>
      </section>
    </div>
  );
};
