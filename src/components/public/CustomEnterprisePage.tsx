/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Custom Enterprise Ownership & Bespoke Software Page (/custom-enterprise) —
 * For hospitals, multi-site hospital networks, and health groups who want to buy, own, and maintain
 * the full software or commission bespoke hospital software and mobile apps starting at 30,000,000 FCFA.
 * Includes full development, deployment, integrations, training, 24/7 monitoring, and ongoing support.
 * Developed by Opes Health Systems.
 */
import React, { useState } from 'react';
import {
  Activity,
  ArrowRight,
  Building2,
  CheckCircle2,
  Code2,
  GraduationCap,
  Headphones,
  Layers,
  Network,
  Send,
  Server,
  ShieldCheck,
  Smartphone,
} from 'lucide-react';
import type { Language } from '../../types/index';
import type { PublicRoute } from './PublicShell';
import { FormField, controlCls, Button } from '../ui/index';
import { submitContactInquiry } from '../../platform/signup';
import { BRAND_EMBLEM_WHITE, BRAND_NAME, BRAND_SEAL } from '../../brand';
import enterpriseTeamImg from '../../assets/images/custom_enterprise_medicabria_boardroom_1795647126786.webp';

interface CustomEnterprisePageProps {
  language: Language;
  onNavigate: (route: PublicRoute) => void;
}

export const CustomEnterprisePage: React.FC<CustomEnterprisePageProps> = ({ language, onNavigate }) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);
  const [heroImgErr, setHeroImgErr] = useState(false);

  // Scoping form state (persists to Spring Boot PostgreSQL /api/v1/public/contact-inquiries)
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [organization, setOrganization] = useState('');
  const [siteCount, setSiteCount] = useState('3');
  const [budgetRange, setBudgetRange] = useState('30M - 50M FCFA');
  const [customMobileApps, setCustomMobileApps] = useState(true);
  const [notes, setNotes] = useState('');
  const [honeypot, setHoneypot] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [submittedRef, setSubmittedRef] = useState<string | null>(null);

  const lifecyclePillars = [
    {
      icon: Code2,
      num: '01',
      title: tr('Bespoke Software & Custom Mobile App Development', 'Développement logiciel et apps mobiles sur mesure'),
      body: tr(
        'Tailored clinical specialties, custom hospital branding, executive BI dashboards, and branded iOS & Android apps for your doctors, nurses, and patients — engineered in Java 21 Spring Boot, PostgreSQL 16, and React/TypeScript.',
        'Spécialités cliniques sur mesure, identité visuelle de votre groupe, tableaux de bord direction et applications mobiles iOS & Android dédiées aux médecins, infirmiers et patients.',
      ),
    },
    {
      icon: Server,
      num: '02',
      title: tr('Turnkey Cloud, Hybrid, or On-Premise Deployment', 'Déploiement clé en main Cloud, Hybride ou Sur Site'),
      body: tr(
        'Production deployment onto your dedicated hospital HPE ProLiant Gen11 cluster, private sovereign datacentre, or managed cloud infrastructure — complete with automated CI/CD pipelines, TLS, and disaster recovery.',
        'Déploiement en production sur vos serveurs HPE ProLiant Gen11, votre datacentre souverain ou un cloud privé dédié, avec pipelines CI/CD, TLS et plan de reprise d’activité.',
      ),
    },
    {
      icon: Network,
      num: '03',
      title: tr('Clinical Equipment, Insurer & Payment Integrations', 'Intégrations équipements biomédicaux, assurances et paiements'),
      body: tr(
        'Bi-directional HL7 v2 / FHIR R4 interfaces for laboratory analysers, DICOM/PACS radiology links, private insurer & national PEC verification APIs, Mobile Money / bank payment gateways, and biometric attendance clocks.',
        'Interfaces bidirectionnelles HL7 v2 / FHIR R4 avec vos automates de laboratoire, PACS/DICOM imagerie, API assurances PEC, passerelles Mobile Money / banques et pointeuses biométriques.',
      ),
    },
    {
      icon: GraduationCap,
      num: '04',
      title: tr('Enterprise Training & Internal Engineering Handover', 'Formation des équipes et transfert à votre direction IT'),
      body: tr(
        'Executive leadership briefings, departmental clinical train-the-trainer certification, plus hands-on Java Spring Boot, PostgreSQL DBA, and DevOps handover workshops so your own IT team can maintain the platform independently.',
        'Sessions direction, certification de formateurs cliniques internes et transfert complet Java Spring Boot / PostgreSQL / DevOps pour rendre votre équipe IT autonome.',
      ),
    },
    {
      icon: Activity,
      num: '05',
      title: tr('24/7 Proactive Monitoring & Performance Engineering', 'Supervision proactive 24/7 et optimisation continue'),
      body: tr(
        'Prometheus & Grafana observability stack, automated PostgreSQL query & backup integrity alerts, uptime heartbeats across every hospital site, and quarterly disaster-recovery restoration drills.',
        'Supervision Prometheus & Grafana, alertes automatiques de performance PostgreSQL et sauvegardes, contrôle de disponibilité multi-sites et exercices trimestriels de reprise.',
      ),
    },
    {
      icon: Headphones,
      num: '06',
      title: tr('Dedicated Engineering Support & Evolution Retainer', 'Support dédié et accompagnement évolutif'),
      body: tr(
        'Named lead clinical engineer, guaranteed incident response SLAs, ongoing security patching, regulatory OHADA/CNPS compliance updates, and priority capacity for new hospital features as your network expands.',
        'Ingénieur référent dédié, SLA de réponse garantis, correctifs de sécurité continus, mises à jour réglementaires OHADA/CNPS et évolutions prioritaires au fil de votre croissance.',
      ),
    },
  ];

  const investmentTiers = [
    {
      budgetValue: '30M - 50M FCFA',
      defaultSites: '1',
      name: tr('Single Hospital Ownership Edition', 'Édition Propriété Hôpital Unique'),
      price: tr('From 30 000 000 FCFA', 'À partir de 30 000 000 FCFA'),
      subtitle: tr('Full software ownership for 1 hospital or flagship clinic', 'Propriété complète pour 1 hôpital ou clinique de référence'),
      featured: true,
      points: [
        tr('Full Java Spring Boot + PostgreSQL + Web source code licence & IP handover', 'Transfert de licence code source Java Spring Boot + PostgreSQL + Web'),
        tr('Custom hospital branding, tailored clinical workflows & tariff templates', 'Charte visuelle propre, parcours cliniques et grilles tarifaires sur mesure'),
        tr('Branded Doctors & Nurses mobile apps (iOS & Android)', 'Applications mobiles Médecins et Infirmiers à votre marque'),
        tr('Turnkey deployment (Cloud or On-Premise) + legacy data migration', 'Déploiement clé en main (Cloud ou Sur Site) + reprise de données'),
        tr('Full clinical & IT staff training + 12 months monitoring & support included', 'Formation complète clinique/IT + 12 mois de supervision et support inclus'),
      ],
    },
    {
      budgetValue: '50M - 100M FCFA',
      defaultSites: '4',
      name: tr('Multi-Site Hospital Network Suite', 'Suite Réseau Hospitalier Multi-Sites'),
      price: tr('From 55 000 000 FCFA', 'À partir de 55 000 000 FCFA'),
      subtitle: tr('Unified custom platform for 2 – 10 hospitals, clinics & pharmacies', 'Plateforme unifiée pour 2 à 10 hôpitaux, cliniques et pharmacies'),
      featured: false,
      points: [
        tr('Cross-facility master patient index (MPI) & inter-hospital referrals', 'Index patient unique inter-sites (MPI) et transferts inter-hôpitaux'),
        tr('Custom Doctor, Nurse & Patient Portal mobile apps (iOS & Android)', 'Apps mobiles Médecin, Infirmier et Portail Patient sur mesure'),
        tr('Lab analyser (HL7/ASTM), PACS/DICOM & Mobile Money / insurer APIs', 'Intégrations automates labo (HL7), PACS/DICOM, Mobile Money et assurances'),
        tr('Consolidated group OHADA finance, pharmacy central depot & executive BI', 'Consolidation financière OHADA, dépôt pharmacie central et BI groupe'),
        tr('24/7 multi-site monitoring, DevOps handover & dedicated support SLA', 'Supervision 24/7 multi-sites, transfert DevOps et SLA dédié'),
      ],
    },
    {
      budgetValue: '100M+ FCFA',
      defaultSites: '12',
      name: tr('National / Regional Health Programme', 'Programme Régional ou Groupe Majeur'),
      price: tr('Custom Scoped Proposal', 'Sur devis architectural'),
      subtitle: tr('Bespoke public health, ministry, or 10+ site healthcare enterprise', 'Système sur mesure pour réseau 10+ sites ou programme national'),
      featured: false,
      points: [
        tr('Dedicated product engineering squad co-building your exact clinical specification', 'Équipe d’ingénierie dédiée construisant votre cahier des charges exact'),
        tr('National DHIS2 / FHIR R4 health information exchange & epidemiological reporting', 'Interopérabilité nationale DHIS2 / FHIR R4 et tableaux épidémiologiques'),
        tr('Active-active multi-region PostgreSQL high availability & sovereign compliance', 'Haute disponibilité PostgreSQL multi-sites et conformité souveraine'),
        tr('Train-the-trainer academy across regional districts & executive change management', 'Académie de formateurs régionaux et conduite du changement'),
        tr('Multi-year co-maintenance, 24/7 NOC monitoring & quarterly security audits', 'Co-maintenance pluriannuelle, supervision 24/7 et audits de sécurité'),
      ],
    },
  ];

  const milestones = [
    {
      stage: tr('Phase 1 · Weeks 1 – 3', 'Phase 1 · Semaines 1 – 3'),
      title: tr('Discovery, Clinical Architecture & Fixed Specification', 'Cadrage, architecture clinique et cahier des charges'),
      detail: tr(
        'On-site workshops with medical directors, department heads, finance, and IT to finalize custom feature specs, integration contracts, and delivery milestones.',
        'Ateliers sur site avec la direction médicale, financière et IT pour figer les fonctionnalités sur mesure, intégrations et jalons.',
      ),
    },
    {
      stage: tr('Phase 2 · Weeks 4 – 10', 'Phase 2 · Semaines 4 – 10'),
      title: tr('Custom Backend, Web & Mobile App Engineering', 'Développement backend, web et applications mobiles'),
      detail: tr(
        'Sprint-by-sprint delivery on Java 21 Spring Boot, PostgreSQL 16, React web workspaces, and branded Doctor/Nurse/Patient mobile apps with bi-weekly live demos.',
        'Livraisons itératives Java 21 Spring Boot, PostgreSQL 16, interfaces web et apps mobiles dédiées avec démonstrations toutes les deux semaines.',
      ),
    },
    {
      stage: tr('Phase 3 · Weeks 11 – 14', 'Phase 3 · Semaines 11 – 14'),
      title: tr('Integrations, Deployment & Clinical UAT', 'Intégrations, déploiement et recette clinique'),
      detail: tr(
        'Connect lab analysers, PACS, insurer/payment gateways, deploy to your target infrastructure, migrate historical records, and complete clinical user acceptance testing.',
        'Connexion automates labo, PACS et paiements, déploiement sur votre infrastructure, reprise de données et recette métier complète.',
      ),
    },
    {
      stage: tr('Phase 4 · Weeks 15 – 16+', 'Phase 4 · Semaines 15 – 16+'),
      title: tr('Training, Source Handover, Monitoring & Ongoing Support', 'Formation, remise du code source, monitoring et support'),
      detail: tr(
        'Full departmental go-live, internal IT DevOps handover of repositories & documentation, 24/7 Prometheus/Grafana monitoring activation, and ongoing SLA support.',
        'Mise en service, remise complète des dépôts de code et documentations, activation du monitoring 24/7 et démarrage du support SLA.',
      ),
    },
  ];

  const selectTierForScoping = (budgetValue: string, defaultSites: string) => {
    setBudgetRange(budgetValue);
    setSiteCount(defaultSites);
    const el = document.getElementById('enterprise-scoping');
    if (el) el.scrollIntoView({ behavior: 'smooth', block: 'start' });
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    const trimmedEmail = email.trim();
    if (!fullName.trim() || !organization.trim() || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
      setError(
        tr(
          'Please enter your name, hospital/group name, and a valid work email address.',
          'Veuillez saisir votre nom, le nom de votre organisation et une adresse e-mail valide.',
        ),
      );
      return;
    }

    setSubmitting(true);
    const parsedSites = Number.parseInt(siteCount, 10);
    const resp = await submitContactInquiry({
      language,
      fullName: fullName.trim(),
      email: trimmedEmail,
      organization: organization.trim(),
      facilityType: parsedSites > 1 ? 'hospital_network' : 'hospital',
      inquiryType: 'custom_enterprise',
      estimatedBudgetXaf: budgetRange,
      siteCount: Number.isFinite(parsedSites) && parsedSites >= 1 ? parsedSites : 1,
      mobileAppRequired: customMobileApps,
      message: `[Custom Enterprise Ownership · ${budgetRange}] Sites: ${siteCount || '1'} · Custom Mobile Apps: ${customMobileApps ? 'Yes' : 'No'}. ${notes.trim() || 'Requested executive scoping session for full software ownership and bespoke build.'}`,
      websiteHoneypot: honeypot,
    });
    setSubmitting(false);

    if (resp.ok) {
      setSubmittedRef(resp.referenceCode);
    } else {
      setError(resp.error);
    }
  };

  return (
    <div data-testid="page-custom-enterprise" className="w-full">
      {/* 1. HERO BAND */}
      <section className="relative overflow-hidden bg-white border-b border-slate-200/80">
        <img
          src={BRAND_EMBLEM_WHITE}
          alt=""
          aria-hidden="true"
          referrerPolicy="no-referrer"
          className="pointer-events-none select-none absolute -right-24 -top-24 w-[480px] h-[480px] object-contain brightness-0 opacity-[0.025]"
        />
        <div className="relative z-10 mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-12 sm:py-16 lg:py-20 space-y-12">
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-10 items-stretch">
            <div className="lg:col-span-6 flex flex-col justify-center space-y-5">
              <div className="flex flex-wrap items-center gap-2 text-xs font-semibold text-[#008A6E]">
                <span>{tr('Full Software Ownership & Custom Engineering', 'Propriété complète et développement sur mesure')}</span>
                <span aria-hidden="true" className="text-slate-300">·</span>
                <span className="text-[#10345F] tabular-nums">{tr('Starting at 30 000 000 FCFA', 'À partir de 30 000 000 FCFA')}</span>
              </div>

              <h1
                className="font-semibold tracking-tight text-slate-900 leading-[1.08]"
                style={{ fontSize: 'clamp(2.25rem, 3.6vw, 3.25rem)', textWrap: 'balance' }}
              >
                {tr(
                  'Buy, own, and customize your own hospital platform and mobile apps.',
                  'Achetez, possédez et faites développer votre propre plateforme hospitalière et vos apps mobiles.',
                )}
              </h1>

              <p className="text-base text-slate-600 leading-relaxed max-w-xl">
                {tr(
                  'Built for flagship hospitals, multi-site healthcare networks, and private groups that want complete ownership of their software and source code — or a custom-built hospital platform & mobile suite tailored to their exact clinical and financial operations. Engagements start at 30,000,000 FCFA depending on features, covering end-to-end development, deployment, integrations, training, monitoring, and support.',
                  'Conçu pour les hôpitaux de référence et groupes hospitaliers qui souhaitent acquérir et posséder pleinement leur logiciel et code source — ou faire développer leur propre plateforme et applications mobiles. Investissement à partir de 30 000 000 FCFA selon les fonctionnalités, incluant développement, déploiement, intégrations, formation, supervision et support.',
                )}
              </p>

              <div className="flex flex-wrap items-center gap-3 pt-1">
                <a
                  href="#enterprise-scoping"
                  className="inline-flex items-center gap-2 px-6 h-12 rounded-xl bg-[#10345F] hover:bg-[#0B2545] text-white text-sm font-semibold whitespace-nowrap transition-colors"
                >
                  <span>{tr('Book Executive Architecture Call', 'Planifier un cadrage direction')}</span>
                  <ArrowRight className="w-4 h-4" strokeWidth={2} />
                </a>
                <button
                  type="button"
                  onClick={() => onNavigate('on_premise')}
                  className="inline-flex items-center gap-2 px-5 h-12 rounded-xl border border-slate-300 bg-white hover:border-[#10345F] hover:text-[#10345F] text-slate-800 text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer"
                >
                  {tr('See Standard On-Premise Licence', 'Voir la licence sur site standard')}
                </button>
              </div>
            </div>

            <div className="lg:col-span-6">
              <div className="rounded-2xl border border-slate-200/90 bg-slate-50 p-2 h-full overflow-hidden">
                {heroImgErr ? (
                  <div className="w-full h-full min-h-[280px] rounded-xl bg-[#0B2545] text-white flex flex-col items-center justify-center p-8 text-center gap-3">
                    <Layers className="w-10 h-10 text-[#5EEAD4]" />
                    <p className="text-sm font-semibold">Custom Hospital Platform & Source Ownership</p>
                  </div>
                ) : (
                  <img
                    src={enterpriseTeamImg}
                    referrerPolicy="no-referrer"
                    onError={() => setHeroImgErr(true)}
                    alt={tr(
                      'Hospital directors and senior software architects reviewing custom multi-site healthcare dashboards and system blueprints',
                      'Directeurs hospitaliers et architectes logiciels étudiant une plateforme hospitalière multi-sites sur mesure',
                    )}
                    className="w-full h-full min-h-[280px] aspect-[16/9] lg:aspect-auto object-cover rounded-xl"
                  />
                )}
              </div>
            </div>
          </div>

          {/* 4 Ownership Highlights Strip */}
          <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
            {[
              {
                value: '30M FCFA',
                label: tr('Starting Investment', 'Investissement de départ'),
                detail: tr('Scoped transparently based on custom features, mobile apps & integrations', 'Ajusté selon vos fonctionnalités, apps mobiles et intégrations'),
              },
              {
                value: '100% IP',
                label: tr('Source Code & Ownership', 'Propriété du code source'),
                detail: tr('Java Spring Boot, PostgreSQL schema, Web & Mobile repositories transferred', 'Dépôts Java Spring Boot, PostgreSQL, Web et Mobile livrés'),
              },
              {
                value: '6-in-1',
                label: tr('Turnkey Lifecycle Included', 'Cycle complet inclus'),
                detail: tr('Development · Deployment · Integration · Training · Monitoring · Support', 'Développement · Déploiement · Intégration · Formation · Monitoring · Support'),
              },
              {
                value: tr('Zero Lock-In', 'Zéro dépendance'),
                label: tr('Maintain Internally or With Us', 'Autonomie ou co-maintenance'),
                detail: tr('Operate with your own IT engineers or retain Opes Health on SLA', 'Gérez avec votre équipe IT ou conservez notre SLA d’accompagnement'),
              },
            ].map((item) => (
              <div key={item.label} className="bg-[#F8FAFC] rounded-2xl border border-slate-200/90 p-5 space-y-1.5">
                <p className="text-2xl sm:text-3xl font-semibold tracking-tight text-[#10345F] tabular-nums">{item.value}</p>
                <p className="text-sm font-semibold text-slate-900">{item.label}</p>
                <p className="text-xs text-slate-600 leading-relaxed">{item.detail}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* 2. SIX END-TO-END INCLUDED PILLARS */}
      <section className="bg-[#F8FAFC] border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 lg:py-20 space-y-8">
          <div className="max-w-3xl space-y-2">
            <div className="flex items-center gap-2 text-xs font-semibold text-[#008A6E]">
              <ShieldCheck className="w-4 h-4" strokeWidth={1.9} />
              <span>{tr('Complete Turnkey Delivery', 'Prestation clé en main de bout en bout')}</span>
            </div>
            <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
              {tr('Everything Included From Architecture to 24/7 Production Support', 'Tout est inclus : du développement au support en production')}
            </h2>
            <p className="text-sm sm:text-base text-slate-600 leading-relaxed">
              {tr(
                'You are never handed raw code and left alone. Every custom ownership engagement delivers a live, battle-tested hospital ecosystem backed by production monitoring and engineering support.',
                'Nous ne livrons jamais un simple code sans accompagnement. Chaque projet vous remet un écosystème hospitalier vivant, intégré, supervisé et soutenu par nos ingénieurs.',
              )}
            </p>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
            {lifecyclePillars.map((pillar) => {
              const Icon = pillar.icon;
              return (
                <article key={pillar.num} className="bg-white rounded-2xl border border-slate-200/90 p-6 space-y-3">
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-xs font-semibold text-[#10345F] tabular-nums">{pillar.num}</span>
                    <span className="w-9 h-9 rounded-xl bg-[#F8FAFC] border border-slate-200 text-[#10345F] inline-flex items-center justify-center">
                      <Icon className="w-5 h-5" strokeWidth={1.75} />
                    </span>
                  </div>
                  <h3 className="text-base font-semibold text-slate-900 leading-snug">{pillar.title}</h3>
                  <p className="text-sm text-slate-600 leading-relaxed">{pillar.body}</p>
                </article>
              );
            })}
          </div>
        </div>
      </section>

      {/* 3. INVESTMENT TIERS (STARTING AT 30M FCFA) */}
      <section className="bg-white border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 lg:py-20 space-y-8">
          <div className="max-w-3xl space-y-2">
            <div className="flex items-center gap-2 text-xs font-semibold text-[#008A6E]">
              <Building2 className="w-4 h-4" strokeWidth={1.9} />
              <span>{tr('Transparent Investment Scope', 'Grille d’investissement transparente')}</span>
            </div>
            <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
              {tr('Custom Ownership & Bespoke Build Tiers in FCFA', 'Formules d’acquisition et développement sur mesure en FCFA')}
            </h2>
            <p className="text-sm sm:text-base text-slate-600 leading-relaxed">
              {tr(
                'Final project pricing scales cleanly with the number of hospitals, custom clinical specialties, third-party integrations, and branded mobile applications required.',
                'Le budget final s’adapte au nombre d’établissements, aux spécialités sur mesure, aux intégrations tierces et aux applications mobiles souhaitées.',
              )}
            </p>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
            {investmentTiers.map((tier) => (
              <article
                key={tier.name}
                className={`rounded-2xl p-6 sm:p-7 flex flex-col justify-between gap-6 ${
                  tier.featured
                    ? 'bg-[#F8FAFC] border-2 border-[#10345F]'
                    : 'bg-white border border-slate-200/90'
                }`}
              >
                <div className="space-y-4">
                  <div className="space-y-1">
                    <h3 className="text-lg font-semibold text-[#10345F]">{tier.name}</h3>
                    <p className="text-xs text-slate-500">{tier.subtitle}</p>
                  </div>
                  <p className="text-2xl font-semibold text-slate-900 tabular-nums">{tier.price}</p>
                  <ul className="space-y-2.5 pt-4 border-t border-slate-200/80 text-sm text-slate-700">
                    {tier.points.map((pt) => (
                      <li key={pt} className="flex items-start gap-2.5">
                        <CheckCircle2 className="w-4 h-4 text-[#008A6E] shrink-0 mt-0.5" strokeWidth={1.9} />
                        <span>{pt}</span>
                      </li>
                    ))}
                  </ul>
                </div>
                <button
                  type="button"
                  onClick={() => selectTierForScoping(tier.budgetValue, tier.defaultSites)}
                  className={`w-full h-11 rounded-xl text-sm font-semibold inline-flex items-center justify-center gap-2 whitespace-nowrap transition-colors cursor-pointer ${
                    tier.featured
                      ? 'bg-[#10345F] hover:bg-[#0B2545] text-white'
                      : 'bg-white border border-slate-300 text-slate-800 hover:border-[#10345F] hover:text-[#10345F]'
                  }`}
                >
                  <span>{tr('Scope This Edition', 'Cadrer cette formule')}</span>
                  <ArrowRight className="w-4 h-4" />
                </button>
              </article>
            ))}
          </div>
        </div>
      </section>

      {/* 4. FOUR-PHASE MILESTONE DELIVERY GOVERNANCE */}
      <section className="bg-[#F8FAFC] border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 space-y-8">
          <div className="max-w-3xl space-y-2">
            <p className="text-xs font-semibold text-[#008A6E]">
              {tr('Delivery Governance', 'Gouvernance de livraison')}
            </p>
            <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
              {tr('Milestone-Driven Delivery & Payment Governance', 'Livraison par jalons vérifiables et gouvernance transparente')}
            </h2>
            <p className="text-sm sm:text-base text-slate-600">
              {tr(
                'Every custom programme is structured around verifiable clinical milestones — you validate working software at each phase before release.',
                'Chaque projet est découpé en jalons cliniques vérifiables : vous validez le logiciel fonctionnel à chaque étape.',
              )}
            </p>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-5">
            {milestones.map((m) => (
              <div key={m.stage} className="bg-white rounded-2xl border border-slate-200/90 p-6 space-y-2.5">
                <p className="text-xs font-semibold text-[#008A6E] tabular-nums">{m.stage}</p>
                <h3 className="text-base font-semibold text-[#10345F] leading-snug">{m.title}</h3>
                <p className="text-sm text-slate-600 leading-relaxed">{m.detail}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      {/* 5. EXECUTIVE SCOPING FORM (BACKED BY SPRING BOOT + POSTGRESQL) */}
      <section id="enterprise-scoping" className="bg-white scroll-mt-20">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 lg:py-20 grid grid-cols-1 lg:grid-cols-12 gap-10 items-start">
          <div className="lg:col-span-5 space-y-5">
            <div className="flex items-center gap-3.5">
              <img
                src={BRAND_SEAL}
                alt={`${BRAND_NAME} Official Seal`}
                referrerPolicy="no-referrer"
                className="w-12 h-12 object-contain shrink-0"
              />
              <div>
                <p className="text-xs font-semibold text-[#008A6E]">{tr('Executive Architecture Consultation', 'Consultation architecture direction')}</p>
                <p className="text-xs text-slate-500">Opes Health Systems · Principal Engineering</p>
              </div>
            </div>

            <h2 className="text-2xl sm:text-3xl font-semibold tracking-tight text-slate-900">
              {tr('Start Scoping Your Custom Owned Hospital Platform', 'Lancez le cadrage de votre plateforme hospitalière propriétaire')}
            </h2>
            <p className="text-sm sm:text-base text-slate-600 leading-relaxed">
              {tr(
                'Tell us about your hospital or healthcare network, required custom modules, mobile apps, and integration priorities. Our principal clinical architects will prepare a formal scope document, milestone timeline, and fixed FCFA quotation.',
                'Présentez-nous votre hôpital ou réseau de santé, vos modules sur mesure, vos applications mobiles et vos intégrations. Nos architectes prépareront un dossier de cadrage, un planning jalonné et un devis fixe en FCFA.',
              )}
            </p>
            <div className="bg-[#F8FAFC] rounded-2xl border border-slate-200/90 p-5 space-y-2.5 text-xs text-slate-600 leading-relaxed">
              <p className="text-sm font-semibold text-[#10345F]">
                {tr('Prefer to start immediately with zero capital outlay?', 'Vous préférez démarrer immédiatement sans investissement initial ?')}
              </p>
              <p>
                {tr(
                  'Launch on our Managed Clinical Cloud SaaS starting at 5,000 FCFA/month (90-day free trial) — we manage backups, storage, uptime, and security.',
                  'Démarrez sur notre Cloud Clinique Géré dès 5 000 FCFA/mois (essai gratuit 90 jours) — nous gérons sauvegardes, stockage, disponibilité et sécurité.',
                )}
              </p>
              <button
                type="button"
                onClick={() => onNavigate('pricing')}
                className="inline-flex items-center gap-1.5 text-sm font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline pt-1 cursor-pointer"
              >
                <span>{tr('View Managed Cloud SaaS Pricing', 'Voir les tarifs Cloud SaaS')}</span>
                <ArrowRight className="w-4 h-4" />
              </button>
            </div>
          </div>

          <div className="lg:col-span-7 bg-[#F8FAFC] rounded-2xl border border-slate-200/90 p-6 sm:p-8">
            {submittedRef ? (
              <div role="status" data-testid="enterprise-scoping-confirmation" className="py-8 text-center space-y-4">
                <span className="w-12 h-12 rounded-2xl bg-[#008A6E]/10 text-[#008A6E] inline-flex items-center justify-center mx-auto">
                  <CheckCircle2 className="w-6 h-6" />
                </span>
                <h3 className="text-xl font-semibold text-slate-900">
                  {tr('Executive scoping inquiry recorded', 'Demande de cadrage entreprise enregistrée')}
                </h3>
                <p className="text-xs font-mono text-[#10345F]">
                  {tr('Reference', 'Référence')}: <strong>{submittedRef}</strong>
                </p>
                <p className="text-sm font-medium text-[#008A6E]" data-testid="intake-thanks">
                  {tr(`Thank you, our team will contact you at ${email.trim()}.`, `Merci, notre équipe vous contactera à l’adresse ${email.trim()}.`)}
                </p>
                <p className="text-sm text-slate-600 max-w-md mx-auto leading-relaxed">
                  {tr(
                    `Our principal engineering team received your custom software ownership request for ${organization} (${budgetRange}) and will contact ${email} within 1 business day.`,
                    `Nos architectes ont reçu votre demande d’acquisition logicielle pour ${organization} (${budgetRange}) et vous contacteront à ${email} sous 1 jour ouvré.`,
                  )}
                </p>
                <div className="pt-2">
                  <Button tone="plain" onClick={() => setSubmittedRef(null)}>
                    {tr('Submit Another Scoping Request', 'Envoyer une autre demande')}
                  </Button>
                </div>
              </div>
            ) : (
              <form onSubmit={(e) => void handleSubmit(e)} className="space-y-4" noValidate>
                <div className="sr-only" aria-hidden="true">
                  <label htmlFor="ent-hp">Website</label>
                  <input id="ent-hp" type="text" tabIndex={-1} autoComplete="off" value={honeypot} onChange={(e) => setHoneypot(e.target.value)} />
                </div>

                {error && (
                  <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-3.5 py-2.5 text-sm text-red-800">
                    {error}
                  </div>
                )}

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <FormField label={tr('Full Name & Title', 'Nom complet et fonction')} required>
                    {(props) => (
                      <input {...props} className={controlCls} value={fullName} onChange={(e) => setFullName(e.target.value)} placeholder="Dr. André Mballa, Medical Director" required />
                    )}
                  </FormField>
                  <FormField label={tr('Executive Email', 'E-mail professionnel')} required>
                    {(props) => (
                      <input {...props} type="email" className={controlCls} value={email} onChange={(e) => setEmail(e.target.value)} placeholder="ceo@hospitalgroup.org" required />
                    )}
                  </FormField>
                  <FormField label={tr('Hospital or Healthcare Group', 'Hôpital ou groupe hospitalier')} required>
                    {(props) => (
                      <input {...props} className={controlCls} value={organization} onChange={(e) => setOrganization(e.target.value)} placeholder={tr('Central Regional Medical Group', 'Groupe Hospitalier…')} required />
                    )}
                  </FormField>
                  <FormField label={tr('Number of Hospitals / Sites', 'Nombre d’hôpitaux / sites')}>
                    {(props) => (
                      <input {...props} type="number" min={1} className={controlCls} value={siteCount} onChange={(e) => setSiteCount(e.target.value)} placeholder="3" />
                    )}
                  </FormField>
                  <div className="sm:col-span-2">
                    <FormField label={tr('Estimated Investment Scope (FCFA)', 'Budget estimatif du projet (FCFA)')}>
                      {(props) => (
                        <select {...props} className={controlCls} value={budgetRange} onChange={(e) => setBudgetRange(e.target.value)}>
                          <option value="30M - 50M FCFA">{tr('30 000 000 – 50 000 000 FCFA (Single Hospital Custom Ownership)', '30 000 000 – 50 000 000 FCFA (Propriété Hôpital Unique)')}</option>
                          <option value="50M - 100M FCFA">{tr('50 000 000 – 100 000 000 FCFA (Multi-Site Hospital Network & Mobile Suite)', '50 000 000 – 100 000 000 FCFA (Réseau Multi-Sites et Apps Mobiles)')}</option>
                          <option value="100M+ FCFA">{tr('100 000 000+ FCFA (Regional / National Custom Healthcare Platform)', '100 000 000+ FCFA (Plateforme Régionale ou Nationale Sur Mesure)')}</option>
                        </select>
                      )}
                    </FormField>
                  </div>
                  <div className="sm:col-span-2">
                    <label className="inline-flex items-center gap-2.5 text-sm text-slate-800 cursor-pointer select-none">
                      <input
                        type="checkbox"
                        checked={customMobileApps}
                        onChange={(e) => setCustomMobileApps(e.target.checked)}
                        className="w-4 h-4 rounded border-slate-300 text-[#10345F] focus:ring-[#10345F]"
                      />
                      <span>{tr('Include custom-branded Doctors, Nurses & Patient iOS/Android mobile apps', 'Inclure des applications mobiles sur mesure Médecins, Infirmiers et Patients (iOS/Android)')}</span>
                    </label>
                  </div>
                  <div className="sm:col-span-2">
                    <FormField label={tr('Custom Features, Integrations & Target Launch', 'Fonctionnalités sur mesure, intégrations et échéance')}>
                      {(props) => (
                        <textarea
                          {...props}
                          rows={4}
                          className={controlCls}
                          value={notes}
                          onChange={(e) => setNotes(e.target.value)}
                          placeholder={tr(
                            'Describe required specialties, lab/PACS integrations, insurer/Mobile Money APIs, hosting preference (Cloud vs On-Premise), and target timeline…',
                            'Décrivez vos spécialités, intégrations labo/PACS, API assurances/Mobile Money, hébergement souhaité et calendrier…',
                          )}
                        />
                      )}
                    </FormField>
                  </div>
                </div>

                <div className="flex items-center justify-between gap-4 pt-2">
                  <span className="inline-flex items-center gap-1.5 text-xs text-slate-500">
                    <Smartphone className="w-4 h-4 text-[#008A6E]" />
                    <span>{tr('Response within 1 business day', 'Réponse sous 1 jour ouvré')}</span>
                  </span>
                  <button
                    type="submit"
                    disabled={submitting}
                    data-testid="enterprise-scoping-submit"
                    className="inline-flex items-center justify-center gap-2 px-6 h-11 rounded-xl bg-[#10345F] hover:bg-[#0B2545] disabled:opacity-60 text-white text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer"
                  >
                    <Send className="w-4 h-4" strokeWidth={1.75} />
                    <span>
                      {submitting
                        ? tr('Sending…', 'Envoi…')
                        : tr('Request Executive Architecture Proposal', 'Demander le dossier de cadrage')}
                    </span>
                  </button>
                </div>
              </form>
            )}
          </div>
        </div>
      </section>
    </div>
  );
};
