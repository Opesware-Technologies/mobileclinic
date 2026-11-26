/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Public Pricing Page (/pricing) — Managed Cloud SaaS FCFA plans for all 6 facility types
 * (pulled directly from src/platform/pricing.ts), monthly/annual billing toggle, complete FCFA feature &
 * managed-cloud infrastructure comparison matrix, interactive accordion FAQ, and clear paths to
 * On-Premise Perpetual Licence and Custom Owned Software (from 30M FCFA).
 * Developed by Opes Health Systems.
 */
import React, { useState } from 'react';
import { ArrowRight, Check, ChevronDown, Cloud, Code2, Minus, Server } from 'lucide-react';
import type { Language, FacilityType } from '../../types/index';
import type { PublicRoute } from './PublicShell';
import { facilityPlans, fcfa, TRIAL_DAYS, TRIAL_MONTHS } from '../../platform/pricing';
import { facilityTypeLabel } from '../../platform/facilityTypes';
import { BRAND_EMBLEM_WHITE, BRAND_NAME, BRAND_SEAL } from '../../brand';

interface PricingPageProps {
  language: Language;
  onNavigate: (route: PublicRoute) => void;
  onSelectPlan?: (facilityType: FacilityType) => void;
}

const MATRIX_ROWS: Array<{
  en: string;
  fr: string;
  support: Record<FacilityType, boolean>;
}> = [
  {
    en: 'Managed Cloud Hosting, Automated Daily Backups & Encrypted Storage',
    fr: 'Hébergement Cloud Géré, sauvegardes quotidiennes automatiques et stockage chiffré',
    support: { health_centre: true, pharmacy: true, laboratory: true, imaging_centre: true, clinic: true, hospital: true },
  },
  {
    en: '99.95% Monitored Uptime, Zero-Downtime Upgrades & Security Patching',
    fr: 'Disponibilité supervisée 99,95 %, mises à jour sans coupure et sécurité gérée',
    support: { health_centre: true, pharmacy: true, laboratory: true, imaging_centre: true, clinic: true, hospital: true },
  },
  {
    en: 'Patient Registration, Directory & Patient Health Summary Quick-View',
    fr: 'Enregistrement patients, répertoire et fiche synthèse santé rapide',
    support: { health_centre: true, pharmacy: true, laboratory: true, imaging_centre: true, clinic: true, hospital: true },
  },
  {
    en: 'Outpatient Triage, Consultations & Doctors/Nurses Mobile Companion Sync',
    fr: 'Triage ambulatoire, consultations et synchronisation apps mobiles Médecins/Infirmiers',
    support: { health_centre: true, pharmacy: false, laboratory: false, imaging_centre: false, clinic: true, hospital: true },
  },
  {
    en: 'Emergency Department (ESI 1–5) & Operating Theatre (WHO Checklists)',
    fr: 'Urgences (ESI 1–5) et Bloc Opératoire (Checklists OMS)',
    support: { health_centre: true, pharmacy: false, laboratory: false, imaging_centre: false, clinic: true, hospital: true },
  },
  {
    en: 'Inpatient Wards, Live Bed Occupancy & Electronic MAR (eMAR)',
    fr: 'Hospitalisation, occupation des lits et eMAR',
    support: { health_centre: true, pharmacy: false, laboratory: false, imaging_centre: false, clinic: true, hospital: true },
  },
  {
    en: 'Pharmacy Dispensing Queue, FEFO Lots & Cold Chain 2–8°C Monitoring',
    fr: 'Dispensation pharmacie, lots FEFO et surveillance chaîne du froid 2–8°C',
    support: { health_centre: true, pharmacy: true, laboratory: true, imaging_centre: false, clinic: true, hospital: true },
  },
  {
    en: 'Laboratory Specimen Worklist, Critical Alerts & TAT SLA Gauges',
    fr: 'Liste de travail laboratoire, alertes critiques et délais TAT',
    support: { health_centre: true, pharmacy: false, laboratory: true, imaging_centre: false, clinic: true, hospital: true },
  },
  {
    en: 'Radiology Modality Worklist & Diagnostic Reporting',
    fr: 'Liste de travail radiologie et comptes-rendus d’imagerie',
    support: { health_centre: true, pharmacy: false, laboratory: false, imaging_centre: true, clinic: true, hospital: true },
  },
  {
    en: 'Cashier Shifts, Revenue Analytics, Insurance PEC & OHADA General Ledger',
    fr: 'Caisse, analyse des revenus, PEC assurance et grand livre OHADA',
    support: { health_centre: true, pharmacy: true, laboratory: true, imaging_centre: true, clinic: true, hospital: true },
  },
  {
    en: 'HR Staff Records, Licence Alerts & CNPS / DIPE Payroll',
    fr: 'Dossiers RH, alertes licences et paie CNPS / DIPE',
    support: { health_centre: true, pharmacy: true, laboratory: true, imaging_centre: true, clinic: true, hospital: true },
  },
  {
    en: 'Offline-Resilient Clinical Sync + Cryptographic Audit Trail',
    fr: 'Continuité hors ligne + piste d’audit cryptographique',
    support: { health_centre: true, pharmacy: true, laboratory: true, imaging_centre: true, clinic: true, hospital: true },
  },
];

export const PricingPage: React.FC<PricingPageProps> = ({ language, onNavigate, onSelectPlan }) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);
  const plans = facilityPlans();
  const [billingCycle, setBillingCycle] = useState<'monthly' | 'annual'>('monthly');
  const [openFaq, setOpenFaq] = useState<number>(0);

  const faqs = [
    {
      qEn: 'What does Opes Health Systems manage in the Cloud SaaS plans?',
      qFr: 'Que gère Opes Health Systems dans les formules Cloud SaaS ?',
      aEn: 'Everything operational: automated encrypted daily PostgreSQL backups, redundant cloud storage, 99.95% monitored uptime, SSL certificates, security patches, and zero-downtime clinical updates.',
      aFr: 'Toute l’exploitation technique : sauvegardes quotidiennes chiffrées PostgreSQL, stockage cloud redondant, disponibilité 99,95 %, certificats SSL, sécurité et mises à jour sans coupure.',
    },
    {
      qEn: 'Are there extra charges per clinician, nurse, or cashier?',
      qFr: 'Y a-t-il des frais supplémentaires par médecin ou caissier ?',
      aEn: 'No. Every plan is priced flat per facility, not per seat. You can create role-scoped accounts for your entire clinical, pharmacy, lab, and accounting staff.',
      aFr: 'Non. La tarification est forfaitaire par établissement et non par utilisateur. Créez autant de comptes sécurisés que nécessaire pour toutes vos équipes.',
    },
    {
      qEn: 'What happens if our hospital internet drops temporarily?',
      qFr: 'Que se passe-t-il en cas de coupure Internet temporaire ?',
      aEn: 'Medicabria’s offline-resilient clinical engine lets staff continue registering patients, triaging, consulting, and dispensing without interruption, synchronizing automatically when connectivity returns.',
      aFr: 'Notre moteur clinique résilient hors ligne permet de continuer l’accueil, le triage, les consultations et la pharmacie, puis synchronise automatiquement dès le retour du réseau.',
    },
    {
      qEn: 'Can we start on Cloud SaaS and later move to an On-Premise server?',
      qFr: 'Pouvons-nous démarrer sur le Cloud puis migrer sur un serveur local ?',
      aEn: 'Yes. Your facility retains 100% ownership of its clinical and financial data. You can export your complete PostgreSQL archive or upgrade to our On-Premise Perpetual Licence at any time.',
      aFr: 'Oui. Votre établissement reste propriétaire à 100 % de ses données cliniques et financières et peut exporter son archive ou passer en licence perpétuelle sur site à tout moment.',
    },
  ];

  return (
    <div data-testid="page-pricing" className="w-full">
      {/* 1. PRICING HERO & BILLING TOGGLE */}
      <section className="bg-white border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-12 sm:py-16 space-y-10">
          <header className="flex flex-col lg:flex-row lg:items-end lg:justify-between gap-6">
            <div className="max-w-3xl space-y-3">
              <div className="flex flex-wrap items-center gap-2 text-xs font-semibold text-[#008A6E]">
                <span>{tr('Managed Clinical Cloud SaaS', 'SaaS Cloud Clinique Géré')}</span>
                <span aria-hidden="true" className="text-slate-300">·</span>
                <span className="text-[#10345F]">
                  {tr(
                    `${TRIAL_DAYS}-Day (${TRIAL_MONTHS}-Month) Free Trial`,
                    `Essai gratuit ${TRIAL_DAYS} jours (${TRIAL_MONTHS} mois)`,
                  )}
                </span>
                <span aria-hidden="true" className="text-slate-300">·</span>
                <span className="text-slate-600">{tr('Backups, Storage, Uptime & Security Included', 'Sauvegardes, stockage, disponibilité et sécurité inclus')}</span>
              </div>
              <h1
                className="font-semibold tracking-tight text-slate-900 leading-[1.08]"
                style={{ fontSize: 'clamp(2.25rem, 3.6vw, 3.25rem)', textWrap: 'balance' }}
              >
                {tr('Transparent cloud pricing in FCFA. Unlimited staff accounts.', 'Tarifs cloud transparents en FCFA. Utilisateurs illimités.')}
              </h1>
              <p className="text-base text-slate-600 leading-relaxed">
                {tr(
                  'Run your hospital, clinic, pharmacy, lab, or imaging centre in our managed Java Spring Boot & PostgreSQL cloud for one flat monthly rate — zero server hardware to buy and zero per-seat penalties.',
                  'Exploitez votre hôpital, clinique, pharmacie, laboratoire ou centre d’imagerie dans notre cloud géré Java Spring Boot & PostgreSQL pour un forfait mensuel unique — zéro serveur à acheter et zéro frais par utilisateur.',
                )}
              </p>
            </div>

            {/* Interactive Billing Cadence Control */}
            <div
              role="group"
              aria-label={tr('Billing cycle', 'Cycle de facturation')}
              className="inline-flex items-center gap-1 p-1 rounded-xl bg-[#F8FAFC] border border-slate-200 self-start shrink-0"
            >
              <button
                type="button"
                aria-pressed={billingCycle === 'monthly'}
                onClick={() => setBillingCycle('monthly')}
                className={`px-4 h-9 rounded-lg text-xs font-semibold whitespace-nowrap transition-colors cursor-pointer ${
                  billingCycle === 'monthly' ? 'bg-[#10345F] text-white' : 'text-slate-700 hover:bg-white'
                }`}
              >
                {tr('Monthly Billing', 'Facturation mensuelle')}
              </button>
              <button
                type="button"
                aria-pressed={billingCycle === 'annual'}
                onClick={() => setBillingCycle('annual')}
                className={`px-4 h-9 rounded-lg text-xs font-semibold whitespace-nowrap transition-colors cursor-pointer ${
                  billingCycle === 'annual' ? 'bg-[#10345F] text-white' : 'text-slate-700 hover:bg-white'
                }`}
              >
                {tr('Annual (2 Months Free)', 'Annuel (2 mois offerts)')}
              </button>
            </div>
          </header>

          {/* All 6 Managed Cloud SaaS Facility Plan Cards */}
          <div aria-label={tr('Facility plans', 'Formules par établissement')} className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
            {plans.map((plan) => {
              const featured = plan.facilityType === 'hospital';
              const annualTotalXaf = plan.monthlyFeeXaf * 10;
              const displayAmount = billingCycle === 'monthly' ? fcfa(plan.monthlyFeeXaf) : fcfa(annualTotalXaf);
              return (
                <article
                  key={plan.id}
                  data-testid={`pricing-card-${plan.facilityType}`}
                  className={`rounded-2xl p-6 sm:p-7 flex flex-col justify-between gap-6 ${
                    featured
                      ? 'bg-[#F8FAFC] border-2 border-[#10345F]'
                      : 'bg-white border border-slate-200/90'
                  }`}
                >
                  <div className="space-y-4">
                    <div className="flex items-start justify-between gap-2">
                      <div>
                        <h2 className="text-lg font-semibold text-slate-900">
                          {fr ? plan.nameFr : plan.name}
                        </h2>
                        <p className="text-xs text-slate-500 mt-0.5">
                          {facilityTypeLabel(plan.facilityType, language)}
                        </p>
                      </div>
                      {featured && (
                        <span className="text-xs font-semibold text-[#008A6E] whitespace-nowrap">
                          {tr('Full Hospital Cloud', 'Hôpital complet')}
                        </span>
                      )}
                    </div>

                    <div>
                      <div className="flex items-baseline gap-1.5">
                        <span className="text-3xl font-semibold tracking-tight text-[#10345F] tabular-nums">
                          {displayAmount}
                        </span>
                        <span className="text-sm text-slate-500">
                          {billingCycle === 'monthly' ? tr('/ month', '/ mois') : tr('/ year', '/ an')}
                        </span>
                      </div>
                      {billingCycle === 'annual' && (
                        <p className="text-xs text-slate-500 tabular-nums mt-0.5">
                          {tr(
                            `Save ${fcfa(plan.monthlyFeeXaf * 2)} vs. monthly (${fcfa(plan.monthlyFeeXaf)}/mo)`,
                            `Économisez ${fcfa(plan.monthlyFeeXaf * 2)} par an (${fcfa(plan.monthlyFeeXaf)}/mois)`,
                          )}
                        </p>
                      )}
                    </div>

                    <p className="text-xs font-semibold text-[#008A6E]">
                      {tr(`Includes ${TRIAL_DAYS}-day free cloud trial · 0 FCFA today`, `Essai cloud gratuit ${TRIAL_DAYS} jours · 0 FCFA aujourd’hui`)}
                    </p>

                    <p className="text-sm text-slate-600 leading-relaxed pt-3 border-t border-slate-200/80">
                      {fr ? plan.includes.fr : plan.includes.en}
                    </p>

                    <div className="text-xs text-slate-600 flex items-center gap-2">
                      <Cloud className="w-4 h-4 text-[#10345F] shrink-0" />
                      <span>{tr('Backups, encrypted storage, SSL & 99.95% uptime included', 'Sauvegardes, stockage chiffré, SSL et disponibilité inclus')}</span>
                    </div>
                  </div>

                  <button
                    type="button"
                    onClick={() => (onSelectPlan ? onSelectPlan(plan.facilityType) : onNavigate('signup'))}
                    className={`w-full h-11 rounded-xl text-sm font-semibold inline-flex items-center justify-center gap-2 transition-colors whitespace-nowrap cursor-pointer ${
                      featured
                        ? 'bg-[#10345F] hover:bg-[#0B2545] text-white'
                        : 'bg-white border border-slate-300 text-slate-800 hover:border-[#10345F] hover:text-[#10345F]'
                    }`}
                  >
                    <span>{tr('Start 90-Day Cloud Trial', 'Démarrer l’essai 90 jours')}</span>
                    <ArrowRight className="w-4 h-4" />
                  </button>
                </article>
              );
            })}
          </div>
        </div>
      </section>

      {/* 2. DETAILED COMPARISON MATRIX BAND */}
      <section className="bg-[#F8FAFC] border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 space-y-6">
          <div className="max-w-2xl space-y-1.5">
            <p className="text-xs font-semibold text-[#008A6E]">
              {tr('Module & Infrastructure Scope', 'Périmètre fonctionnel et technique')}
            </p>
            <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
              {tr('Detailed Plan Comparison Matrix (FCFA)', 'Tableau comparatif détaillé des formules (FCFA)')}
            </h2>
            <p className="text-sm text-slate-600">
              {tr(
                'Managed cloud infrastructure, clinical modules, mobile companion sync, and OHADA finance included per facility type.',
                'Infrastructure cloud gérée, modules cliniques, apps mobiles et finance OHADA inclus selon votre structure.',
              )}
            </p>
          </div>

          <div className="bg-white rounded-2xl border border-slate-200/90 overflow-hidden">
            <div className="ui-table-wrap">
              <table className="w-full text-sm text-left">
                <thead>
                  <tr className="bg-[#F8FAFC] border-b border-slate-200">
                    <th className="px-5 py-4 font-semibold text-slate-800 min-w-[260px]">
                      {tr('Capability / Managed Cloud Service', 'Fonctionnalité / Service Cloud Géré')}
                    </th>
                    {plans.map((p) => (
                      <th key={p.id} className="px-3.5 py-4 text-center font-semibold text-slate-900 whitespace-nowrap">
                        <span className="block">{facilityTypeLabel(p.facilityType, language)}</span>
                        <span className="block text-xs font-medium text-[#10345F] tabular-nums mt-0.5">
                          {fcfa(p.monthlyFeeXaf)}{tr('/mo', '/m')}
                        </span>
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-200/70">
                  {MATRIX_ROWS.map((row) => (
                    <tr key={row.en} className="hover:bg-[#F8FAFC]">
                      <td className="px-5 py-3.5 font-medium text-slate-800">{fr ? row.fr : row.en}</td>
                      {plans.map((p) => (
                        <td key={p.id} className="px-3.5 py-3.5 text-center">
                          {row.support[p.facilityType] ? (
                            <span className="inline-flex items-center justify-center w-6 h-6 rounded-full bg-[#008A6E]/10 text-[#008A6E]">
                              <Check className="w-4 h-4" strokeWidth={2.25} aria-label={tr('Included', 'Inclus')} />
                            </span>
                          ) : (
                            <Minus className="w-4 h-4 text-slate-300 inline" aria-label={tr('Not applicable', 'Non applicable')} />
                          )}
                        </td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      </section>

      {/* 3. ALTERNATIVE OWNERSHIP MODELS BAND */}
      <section className="bg-white border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 space-y-6">
          <div className="max-w-2xl space-y-1.5">
            <p className="text-xs font-semibold text-[#008A6E]">
              {tr('Sovereign Hosting & Source Ownership', 'Hébergement souverain & propriété')}
            </p>
            <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
              {tr('Prefer to Host on Your Own Server or Own the Software Outright?', 'Vous préférez un serveur sur site ou acheter et posséder le logiciel ?')}
            </h2>
            <p className="text-sm sm:text-base text-slate-600">
              {tr(
                'Beyond our Managed Cloud SaaS, Opes Health Systems offers two full-ownership deployment models.',
                'Au-delà du Cloud SaaS Géré, Opes Health Systems propose deux modèles de déploiement en propriété.',
              )}
            </p>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            <article className="bg-[#F8FAFC] rounded-2xl border border-slate-200/90 p-6 sm:p-7 flex flex-col justify-between gap-5">
              <div className="space-y-2.5">
                <div className="flex items-center gap-2 text-xs font-semibold text-[#10345F]">
                  <Server className="w-4 h-4 text-[#008A6E]" />
                  <span>{tr('Facility On-Premise · Perpetual Licence', 'Sur site · Licence perpétuelle')}</span>
                </div>
                <h3 className="text-lg font-semibold text-slate-900">
                  {tr('Hospital Server Room Edition (HPE ProLiant Gen11)', 'Édition Serveur Hospitalier Local (HPE ProLiant Gen11)')}
                </h3>
                <p className="text-sm text-slate-600 leading-relaxed">
                  {tr(
                    'One-time perpetual facility licence installed on your own HPE ProLiant Gen11 server with full hardware equipment checklist, Doctors & Nurses Wi-Fi mobile apps, 6-week deployment, and staff + IT training.',
                    'Licence perpétuelle installée sur votre serveur HPE ProLiant Gen11 avec liste complète des équipements, apps mobiles sur Wi-Fi hôpital, déploiement en 6 semaines et formation.',
                  )}
                </p>
              </div>
              <button
                type="button"
                onClick={() => onNavigate('on_premise')}
                className="inline-flex items-center gap-1.5 text-sm font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer self-start"
              >
                <span>{tr('View On-Premise Specs & Perpetual Licence', 'Voir les spécifications Sur Site et Licence Perpétuelle')}</span>
                <ArrowRight className="w-4 h-4" />
              </button>
            </article>

            <article className="bg-[#F8FAFC] rounded-2xl border border-slate-200/90 p-6 sm:p-7 flex flex-col justify-between gap-5">
              <div className="space-y-2.5">
                <div className="flex items-center gap-2 text-xs font-semibold text-[#10345F]">
                  <Code2 className="w-4 h-4 text-[#008A6E]" />
                  <span>{tr('Full Source Ownership · From 30 000 000 FCFA', 'Propriété du code source · Dès 30 000 000 FCFA')}</span>
                </div>
                <h3 className="text-lg font-semibold text-slate-900">
                  {tr('Buy, Own & Build Your Custom Hospital Platform', 'Achetez, possédez ou faites développer votre plateforme sur mesure')}
                </h3>
                <p className="text-sm text-slate-600 leading-relaxed">
                  {tr(
                    'Starting at 30,000,000 FCFA depending on custom features — complete source code ownership, bespoke hospital software & mobile apps, deployment, integrations, training, monitoring, and support.',
                    'À partir de 30 000 000 FCFA selon les fonctionnalités — propriété du code source, logiciel et apps mobiles sur mesure, déploiement, intégrations, formation, monitoring et support.',
                  )}
                </p>
              </div>
              <button
                type="button"
                onClick={() => onNavigate('custom_enterprise')}
                className="inline-flex items-center gap-1.5 text-sm font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer self-start"
              >
                <span>{tr('Explore Custom Ownership (From 30M FCFA)', 'Découvrir l’offre Propriété & Sur Mesure')}</span>
                <ArrowRight className="w-4 h-4" />
              </button>
            </article>
          </div>
        </div>
      </section>

      {/* 4. INTERACTIVE ACCORDION FAQ */}
      <section className="bg-[#F8FAFC]">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 grid grid-cols-1 lg:grid-cols-12 gap-10 items-start">
          <div className="lg:col-span-4 space-y-3">
            <p className="text-xs font-semibold text-[#008A6E]">{tr('Billing & Operations FAQ', 'Questions fréquentes')}</p>
            <h2 className="text-2xl font-semibold tracking-tight text-slate-900">
              {tr('Clear answers for hospital directors and finance teams', 'Des réponses claires pour les directions hospitalières')}
            </h2>
            <p className="text-sm text-slate-600 leading-relaxed">
              {tr(
                'Need a formal institutional quote for a ministry, board, or multi-site hospital group? Speak directly with our deployment engineers.',
                'Besoin d’un devis institutionnel pour un conseil d’administration ou un groupe hospitalier ? Échangez directement avec nos ingénieurs.',
              )}
            </p>
            <button
              type="button"
              onClick={() => onNavigate('contact')}
              className="inline-flex items-center gap-1.5 text-sm font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer pt-1"
            >
              <span>{tr('Contact Deployment Engineering', 'Contacter nos ingénieurs')}</span>
              <ArrowRight className="w-4 h-4" />
            </button>
          </div>

          <div className="lg:col-span-8 bg-white rounded-2xl border border-slate-200/90 divide-y divide-slate-200/80 overflow-hidden">
            {faqs.map((faq, idx) => {
              const isOpen = openFaq === idx;
              return (
                <div key={faq.qEn}>
                  <button
                    type="button"
                    aria-expanded={isOpen}
                    onClick={() => setOpenFaq(isOpen ? -1 : idx)}
                    className="w-full px-6 py-5 text-left flex items-center justify-between gap-4 hover:bg-slate-50/70 transition-colors cursor-pointer"
                  >
                    <span className="text-base font-semibold text-slate-900">{fr ? faq.qFr : faq.qEn}</span>
                    <ChevronDown
                      className={`w-5 h-5 text-slate-500 shrink-0 transition-transform ${isOpen ? 'rotate-180 text-[#10345F]' : ''}`}
                    />
                  </button>
                  {isOpen && (
                    <div className="px-6 pb-5 text-sm text-slate-600 leading-relaxed">
                      {fr ? faq.aFr : faq.aEn}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </div>
      </section>

      {/* 5. INSTITUTIONAL CONVERSION BAND */}
      <section className="relative overflow-hidden bg-[#0B2545] text-white">
        <img
          src={BRAND_EMBLEM_WHITE}
          alt=""
          aria-hidden="true"
          referrerPolicy="no-referrer"
          className="pointer-events-none select-none absolute -right-12 -bottom-20 w-80 h-80 object-contain opacity-[0.06]"
        />
        <div className="relative z-10 mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-12 flex flex-col sm:flex-row items-start sm:items-center justify-between gap-6">
          <div className="flex items-center gap-4">
            <div className="w-14 h-14 rounded-full bg-white p-1 shrink-0">
              <img
                src={BRAND_SEAL}
                alt={`${BRAND_NAME} Institutional Seal`}
                referrerPolicy="no-referrer"
                className="w-full h-full object-contain rounded-full"
              />
            </div>
            <div>
              <h2 className="text-xl sm:text-2xl font-semibold text-white">
                {tr('Start your 90-day cloud trial at 0 FCFA today.', 'Démarrez votre essai cloud 90 jours à 0 FCFA aujourd’hui.')}
              </h2>
              <p className="text-sm text-slate-300 mt-0.5">
                {tr('Unlimited staff accounts · No credit card required during trial.', 'Utilisateurs illimités · Aucune carte requise pendant l’essai.')}
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={() => onNavigate('signup')}
            className="inline-flex items-center gap-2 px-6 h-11 rounded-xl bg-white text-[#0B2545] hover:bg-slate-100 text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer shrink-0"
          >
            <span>{tr('Register Your Facility', 'Inscrire votre établissement')}</span>
            <ArrowRight className="w-4 h-4" />
          </button>
        </div>
      </section>
    </div>
  );
};
