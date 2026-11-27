/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Public Contact Page (/contact) — Dedicated deployment consultation,
 * hospital onboarding, HPE ProLiant on-premise architecture review, and DPO inquiry page
 * with editorial team photography, quick-select routing cards, and Spring Boot PostgreSQL intake.
 * Developed by Opes Health Systems.
 */
import React, { useState } from 'react';
import {
  ArrowRight,
  Building2,
  CheckCircle2,
  Clock,
  Cloud,
  Code2,
  Mail,
  MapPin,
  Send,
  Server,
  ShieldCheck,
  Stethoscope,
} from 'lucide-react';
import type { Language } from '../../types/index';
import type { PublicRoute } from './PublicShell';
import { FormField, controlCls, Button } from '../ui/index';
import { submitContactInquiry } from '../../platform/signup';
import { BRAND_NAME, BRAND_SEAL } from '../../brand';
import contactTeamImg from '../../assets/images/contact_african_deployment_team_1795647131388.webp';

interface ContactPageProps {
  language: Language;
  onNavigate: (route: PublicRoute) => void;
}

export const ContactPage: React.FC<ContactPageProps> = ({ language, onNavigate }) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);

  const [heroImgErr, setHeroImgErr] = useState(false);
  const [name, setName] = useState('');
  const [facility, setFacility] = useState('');
  const [facilityType, setFacilityType] = useState('hospital');
  const [topic, setTopic] = useState('cloud_saas');
  const [email, setEmail] = useState('');
  const [message, setMessage] = useState('');
  const [honeypot, setHoneypot] = useState('');
  const [formError, setFormError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [submittedRef, setSubmittedRef] = useState<string | null>(null);

  const topicLabelMap: Record<string, string> = {
    cloud_saas: 'Managed Cloud SaaS Onboarding',
    on_premise: 'On-Premise Perpetual Licence & HPE Gen11',
    custom_enterprise: 'Custom Owned Software & Mobile Apps (30M+ FCFA)',
    demo: 'Guided Clinical Walkthrough',
    migration: 'Legacy Data Migration & OHADA Setup',
  };

  const quickTopics = [
    {
      id: 'cloud_saas',
      icon: Cloud,
      title: tr('Managed Cloud SaaS', 'Cloud SaaS Géré'),
      desc: tr('90-day trial onboarding & facility setup from 5 000 FCFA/mo.', 'Démarrage essai 90 j et paramétrage dès 5 000 FCFA/mois.'),
    },
    {
      id: 'on_premise',
      icon: Server,
      title: tr('On-Premise HPE Gen11', 'Serveur Sur Site HPE'),
      desc: tr('Perpetual facility licence, hardware BOM & 6-week rollout.', 'Licence perpétuelle, matériel et déploiement en 6 semaines.'),
    },
    {
      id: 'custom_enterprise',
      icon: Code2,
      title: tr('Custom Build (30M+ FCFA)', 'Sur Mesure (30M+ FCFA)'),
      desc: tr('Source code ownership, branded mobile apps & multi-site BI.', 'Propriété code source, apps mobiles et réseau multi-sites.'),
    },
    {
      id: 'demo',
      icon: Stethoscope,
      title: tr('Guided Clinical Walkthrough', 'Démo clinique guidée'),
      desc: tr('Live review of ED, OR, FEFO Pharmacy, Lab & OHADA finance.', 'Revue en direct Urgences, Bloc, Pharmacie, Labo & OHADA.'),
    },
  ];

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setFormError(null);
    const trimmedEmail = email.trim();
    if (!name.trim() || !facility.trim() || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
      setFormError(
        tr(
          'Please enter your full name, facility name, and a valid work email address.',
          'Veuillez saisir votre nom complet, le nom de votre établissement et une adresse e-mail valide.',
        ),
      );
      return;
    }

    setSubmitting(true);
    const topicPrefix = `[${topicLabelMap[topic] ?? topic}]`;
    const mappedInquiryType =
      topic === 'on_premise'
        ? 'on_premise_perpetual'
        : topic === 'custom_enterprise'
          ? 'custom_enterprise'
          : topic === 'cloud_saas'
            ? 'cloud_saas'
            : 'general_contact';
    const resp = await submitContactInquiry({
      language,
      fullName: name.trim(),
      email: trimmedEmail,
      organization: facility.trim(),
      facilityType,
      inquiryType: mappedInquiryType,
      message: `${topicPrefix} ${message.trim() || 'Requested clinical deployment consultation.'}`,
      websiteHoneypot: honeypot,
    });
    setSubmitting(false);

    if (resp.ok) {
      setSubmittedRef(resp.referenceCode);
    } else {
      setFormError(resp.error);
    }
  };

  const resetForm = () => {
    setSubmittedRef(null);
    setName('');
    setEmail('');
    setFacility('');
    setMessage('');
    setFormError(null);
  };

  return (
    <div data-testid="page-contact" className="w-full">
      {/* 1. EDITORIAL HERO BAND */}
      <section className="bg-white border-b border-slate-200/80">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-12 sm:py-16 space-y-10">
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-10 items-stretch">
            <div className="lg:col-span-6 flex flex-col justify-center space-y-4">
              <div className="flex items-center gap-3">
                <img
                  src={BRAND_SEAL}
                  alt={`${BRAND_NAME} Official Seal`}
                  referrerPolicy="no-referrer"
                  className="w-10 h-10 object-contain shrink-0"
                />
                <p className="text-xs font-semibold text-[#008A6E]">
                  Opes Health Systems · {tr('Contact & Clinical Engineering', 'Contact et ingénierie clinique')}
                </p>
              </div>
              <h1
                className="font-semibold tracking-tight text-slate-900 leading-[1.08]"
                style={{ fontSize: 'clamp(2.25rem, 3.6vw, 3.25rem)', textWrap: 'balance' }}
              >
                {tr('Talk directly with our clinical cloud & deployment team.', 'Échangez directement avec notre équipe cloud et déploiement.')}
              </h1>
              <p className="text-base text-slate-600 leading-relaxed max-w-xl">
                {tr(
                  'Whether you are launching on our Managed Cloud SaaS, deploying an On-Premise HPE ProLiant Gen11 hospital server, or scoping a Custom Owned Platform starting at 30M FCFA, our engineers respond within one business day.',
                  'Que vous démarriez sur notre Cloud SaaS Géré, installiez un serveur sur site HPE ProLiant Gen11 ou prépariez un projet propriétaire dès 30M FCFA, nos ingénieurs vous répondent sous un jour ouvré.',
                )}
              </p>

              <div className="flex flex-wrap items-center gap-x-5 gap-y-2 pt-2 text-xs font-medium text-slate-600">
                <span>{tr('1 Business Day Engineering SLA', 'Réponse ingénierie sous 1 jour ouvré')}</span>
                <span aria-hidden="true" className="text-slate-300">·</span>
                <span>WAT (UTC+1)</span>
                <span aria-hidden="true" className="text-slate-300">·</span>
                <span>{tr('Bilingual EN / FR Support', 'Support bilingue FR / EN')}</span>
              </div>
            </div>

            <div className="lg:col-span-6">
              <div className="rounded-2xl border border-slate-200/90 bg-slate-50 p-2 h-full overflow-hidden">
                {heroImgErr ? (
                  <div className="w-full h-full min-h-[240px] rounded-xl bg-[#0B2545] text-white flex items-center justify-center p-8 text-sm font-semibold">
                    Opes Health Systems · Clinical Deployment Engineering
                  </div>
                ) : (
                  <img
                    src={contactTeamImg}
                    referrerPolicy="no-referrer"
                    onError={() => setHeroImgErr(true)}
                    alt={tr(
                      'Hospital medical directors and clinical software engineers reviewing a hospital network deployment plan',
                      'Directeurs médicaux et ingénieurs cliniques préparant un déploiement hospitalier',
                    )}
                    className="w-full h-full min-h-[240px] aspect-[16/9] lg:aspect-auto object-cover rounded-xl"
                  />
                )}
              </div>
            </div>
          </div>

          {/* Interactive Quick-Route Topic Selector */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            {quickTopics.map((item) => {
              const Icon = item.icon;
              const active = topic === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => setTopic(item.id)}
                  className={`text-left rounded-2xl p-5 border transition-colors cursor-pointer space-y-2 ${
                    active
                      ? 'bg-[#F8FAFC] border-[#10345F] ring-1 ring-[#10345F]/20'
                      : 'bg-white border-slate-200/90 hover:border-slate-300'
                  }`}
                >
                  <div className="flex items-center justify-between gap-2">
                    <Icon className={`w-5 h-5 ${active ? 'text-[#008A6E]' : 'text-[#10345F]'}`} strokeWidth={1.85} />
                    {active && (
                      <span className="text-xs font-semibold text-[#008A6E]">
                        {tr('Selected', 'Sélectionné')}
                      </span>
                    )}
                  </div>
                  <p className="text-sm font-semibold text-slate-900">{item.title}</p>
                  <p className="text-xs text-slate-600 leading-relaxed">{item.desc}</p>
                </button>
              );
            })}
          </div>
        </div>
      </section>

      {/* 2. MAIN SPLIT: DIRECT CHANNELS + VALIDATED INQUIRY FORM */}
      <section className="bg-[#F8FAFC]">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-16 grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
          {/* Left Column: Direct Channels & Operational SLA */}
          <div className="lg:col-span-5 space-y-5">
            <article className="bg-white rounded-2xl border border-slate-200/90 p-6 space-y-4">
              <div className="flex items-center gap-3">
                <span className="w-10 h-10 rounded-xl bg-[#F8FAFC] border border-slate-200 text-[#10345F] inline-flex items-center justify-center shrink-0">
                  <Mail className="w-4 h-4" strokeWidth={1.75} />
                </span>
                <div>
                  <h2 className="text-base font-semibold text-slate-900">
                    {tr('Direct Departmental Desks', 'Contacts directs par pôle')}
                  </h2>
                  <p className="text-xs text-slate-500">
                    {tr('Routed directly to engineering & onboarding leads', 'Routé vers nos responsables cliniques et techniques')}
                  </p>
                </div>
              </div>
              <dl className="divide-y divide-slate-200/70 text-sm">
                <div className="py-3 flex flex-wrap items-center justify-between gap-2">
                  <dt className="text-slate-600">{tr('Email', 'E-mail')}</dt>
                  <dd className="font-semibold text-[#10345F]"><a href="mailto:medicabria@opeshealthsystems.com" className="hover:underline">medicabria@opeshealthsystems.com</a></dd>
                </div>
                <div className="py-3 flex flex-wrap items-center justify-between gap-2">
                  <dt className="text-slate-600">{tr('Phone and WhatsApp', 'Téléphone et WhatsApp')}</dt>
                  <dd className="font-semibold text-[#10345F] tabular-nums"><a href="https://wa.me/237670416238" target="_blank" rel="noopener noreferrer" className="hover:underline">+237 670 416 238</a></dd>
                </div>
                <div className="py-3 flex flex-wrap items-center justify-between gap-2">
                  <dt className="text-slate-600">{tr('Rollouts, trials, security and data protection', 'Déploiements, essais, sécurité et protection des données')}</dt>
                  <dd className="font-semibold text-[#10345F]">{tr('Same email and phone', 'Même e-mail et téléphone')}</dd>
                </div>
              </dl>
            </article>

            <article className="bg-white rounded-2xl border border-slate-200/90 p-6 space-y-4">
              <div className="flex items-center gap-3">
                <span className="w-10 h-10 rounded-xl bg-[#F8FAFC] border border-slate-200 text-[#008A6E] inline-flex items-center justify-center shrink-0">
                  <Clock className="w-4 h-4" strokeWidth={1.75} />
                </span>
                <div>
                  <h2 className="text-base font-semibold text-slate-900">
                    {tr('Regional Offices & Response SLA', 'Bureaux régionaux et engagements')}
                  </h2>
                  <p className="text-xs text-slate-500">WAT (UTC+1) · {tr('Bilingual EN / FR', 'Bilingue FR / EN')}</p>
                </div>
              </div>
              <ul className="space-y-3 text-xs sm:text-sm text-slate-600 leading-relaxed">
                <li className="flex items-start gap-2.5">
                  <MapPin className="w-4 h-4 text-[#008A6E] shrink-0 mt-0.5" strokeWidth={1.9} />
                  <span>
                    {tr(
                      'Douala & Yaoundé regional engineering offices supporting CEMAC & West African facilities.',
                      'Équipes régionales à Douala et Yaoundé accompagnant les établissements CEMAC et d’Afrique de l’Ouest.',
                    )}
                  </span>
                </li>
                <li className="flex items-start gap-2.5">
                  <Building2 className="w-4 h-4 text-[#008A6E] shrink-0 mt-0.5" strokeWidth={1.9} />
                  <span>
                    {tr(
                      'New facility inquiries receive an engineering response within 1 business day.',
                      'Chaque demande d’établissement reçoit une réponse d’ingénierie sous 1 jour ouvré.',
                    )}
                  </span>
                </li>
                <li className="flex items-start gap-2.5">
                  <ShieldCheck className="w-4 h-4 text-[#10345F] shrink-0 mt-0.5" strokeWidth={1.9} />
                  <span>
                    {tr(
                      'Do not include identifiable patient records (PHI) in public inquiry messages.',
                      'Merci de ne jamais inclure de données patients identifiables dans ce formulaire public.',
                    )}
                  </span>
                </li>
              </ul>
            </article>

            <div className="flex flex-wrap items-center gap-5 px-1 text-sm">
              <button
                type="button"
                onClick={() => onNavigate('pricing')}
                className="inline-flex items-center gap-1.5 font-semibold text-[#10345F] hover:text-[#008A6E] hover:underline cursor-pointer"
              >
                <span>{tr('View FCFA facility pricing', 'Voir les tarifs en FCFA')}</span>
                <ArrowRight className="w-4 h-4" />
              </button>
              <button
                type="button"
                onClick={() => onNavigate('privacy')}
                className="font-medium text-slate-600 hover:text-[#10345F] hover:underline cursor-pointer"
              >
                {tr('Privacy & PHI Policy', 'Politique de confidentialité')}
              </button>
            </div>
          </div>

          {/* Right Column: Live Consultation Intake Form */}
          <div className="lg:col-span-7 bg-white rounded-2xl border border-slate-200/90 p-6 sm:p-8">
            {submittedRef ? (
              <div role="status" data-testid="contact-confirmation" className="py-8 text-center space-y-4">
                <span className="w-12 h-12 rounded-2xl bg-[#008A6E]/10 text-[#008A6E] inline-flex items-center justify-center mx-auto">
                  <CheckCircle2 className="w-6 h-6" />
                </span>
                <h2 className="text-xl font-semibold text-slate-900">
                  {tr('Consultation request recorded', 'Demande de consultation enregistrée')}
                </h2>
                <p className="text-xs font-mono text-[#10345F]">
                  {tr('Reference', 'Référence')}: <strong>{submittedRef}</strong>
                </p>
                <p className="text-sm font-medium text-[#008A6E]" data-testid="intake-thanks">
                  {tr(`Thank you, our team will contact you at ${email.trim()}.`, `Merci, notre équipe vous contactera à l’adresse ${email.trim()}.`)}
                </p>
                <p className="text-sm text-slate-600 max-w-md mx-auto leading-relaxed">
                  {tr(
                    `Our clinical deployment team received your inquiry for ${facility} (${email}). While you wait, you can also launch your 90-day trial immediately.`,
                    `Notre équipe de déploiement a bien reçu votre demande pour ${facility} (${email}). Vous pouvez également démarrer votre essai de 90 jours dès maintenant.`,
                  )}
                </p>
                <div className="pt-2 flex flex-wrap justify-center gap-3">
                  <Button tone="primary" onClick={() => onNavigate('signup')} className="bg-[#10345F]! border-[#10345F]! hover:bg-[#0B2545]!">
                    {tr('Start 90-Day Trial', 'Démarrer l’essai 90 jours')}
                  </Button>
                  <Button tone="plain" onClick={resetForm}>
                    {tr('Send Another Inquiry', 'Envoyer une autre demande')}
                  </Button>
                </div>
              </div>
            ) : (
              <form onSubmit={(e) => void handleSubmit(e)} className="space-y-5" noValidate>
                <div className="pb-4 border-b border-slate-200/80">
                  <h2 className="text-lg font-semibold text-[#10345F]">
                    {tr('Request a Guided Walkthrough or Deployment Proposal', 'Demander une démonstration ou une proposition de déploiement')}
                  </h2>
                  <p className="text-xs text-slate-500 mt-1">
                    {tr(
                      'All inquiries are logged with a tracking reference for our clinical engineering team.',
                      'Chaque demande génère une référence de suivi pour notre équipe d’ingénierie clinique.',
                    )}
                  </p>
                </div>

                <div className="sr-only" aria-hidden="true">
                  <label htmlFor="contact-website-hp">Website</label>
                  <input
                    id="contact-website-hp"
                    type="text"
                    tabIndex={-1}
                    autoComplete="off"
                    value={honeypot}
                    onChange={(e) => setHoneypot(e.target.value)}
                  />
                </div>

                {formError && (
                  <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-3.5 py-2.5 text-sm text-red-800">
                    {formError}
                  </div>
                )}

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <FormField label={tr('Full Name', 'Nom complet')} required>
                    {(props) => (
                      <input
                        {...props}
                        className={controlCls}
                        value={name}
                        onChange={(e) => setName(e.target.value)}
                        placeholder="Dr. Jean-Paul Ndi"
                        required
                      />
                    )}
                  </FormField>

                  <FormField label={tr('Work Email', 'E-mail professionnel')} required>
                    {(props) => (
                      <input
                        {...props}
                        type="email"
                        className={controlCls}
                        value={email}
                        onChange={(e) => setEmail(e.target.value)}
                        placeholder="director@hospital.org"
                        required
                      />
                    )}
                  </FormField>

                  <FormField label={tr('Facility or Organization', 'Établissement ou organisation')} required>
                    {(props) => (
                      <input
                        {...props}
                        className={controlCls}
                        value={facility}
                        onChange={(e) => setFacility(e.target.value)}
                        placeholder={tr('St. Luke District Hospital', 'Hôpital de District…')}
                        required
                      />
                    )}
                  </FormField>

                  <FormField label={tr('Facility Type', 'Type d’établissement')}>
                    {(props) => (
                      <select {...props} className={controlCls} value={facilityType} onChange={(e) => setFacilityType(e.target.value)}>
                        <option value="hospital">{tr('Hospital', 'Hôpital')}</option>
                        <option value="clinic">{tr('Clinic', 'Clinique')}</option>
                        <option value="health_centre">{tr('Health Centre (CSI/CMA)', 'Centre de Santé (CSI/CMA)')}</option>
                        <option value="pharmacy">{tr('Pharmacy', 'Pharmacie')}</option>
                        <option value="laboratory">{tr('Laboratory', 'Laboratoire')}</option>
                        <option value="imaging_centre">{tr('Imaging Centre', 'Centre d’Imagerie')}</option>
                      </select>
                    )}
                  </FormField>

                  <div className="sm:col-span-2">
                    <FormField label={tr('Inquiry Topic', 'Objet de la demande')}>
                      {(props) => (
                        <select {...props} className={controlCls} value={topic} onChange={(e) => setTopic(e.target.value)}>
                          <option value="cloud_saas">{tr('Managed Cloud SaaS Onboarding & Trial', 'Démarrage Cloud SaaS Géré et essai')}</option>
                          <option value="on_premise">{tr('On-Premise Perpetual Licence & HPE ProLiant Gen11', 'Licence perpétuelle sur site et HPE ProLiant Gen11')}</option>
                          <option value="custom_enterprise">{tr('Custom Owned Software & Mobile Apps (From 30M FCFA)', 'Propriété logicielle et apps mobiles sur mesure (dès 30M FCFA)')}</option>
                          <option value="demo">{tr('Guided Clinical Walkthrough', 'Démonstration clinique guidée')}</option>
                          <option value="migration">{tr('Legacy Patient & OHADA Tariff Data Migration', 'Reprise de données historiques et tarifs OHADA')}</option>
                        </select>
                      )}
                    </FormField>
                  </div>

                  <div className="sm:col-span-2">
                    <FormField label={tr('Project Details & Timeline', 'Détails du projet et calendrier')}>
                      {(props) => (
                        <textarea
                          {...props}
                          rows={4}
                          className={controlCls}
                          value={message}
                          onChange={(e) => setMessage(e.target.value)}
                          placeholder={tr(
                            'Share bed capacity, active departments, preferred hosting region, or target go-live date…',
                            'Précisez le nombre de lits, services actifs, hébergement souhaité ou date de mise en service…',
                          )}
                        />
                      )}
                    </FormField>
                  </div>
                </div>

                <div className="flex flex-wrap items-center justify-between gap-3 pt-2">
                  <p className="text-xs text-slate-500">
                    {tr('Protected under our ', 'Traité selon notre ')}
                    <button
                      type="button"
                      onClick={() => onNavigate('privacy')}
                      className="text-[#10345F] font-semibold hover:underline cursor-pointer"
                    >
                      {tr('Privacy Policy', 'Politique de confidentialité')}
                    </button>
                    .
                  </p>
                  <button
                    type="submit"
                    disabled={submitting}
                    className="inline-flex items-center justify-center gap-2 px-6 h-11 rounded-xl bg-[#10345F] hover:bg-[#0B2545] disabled:opacity-60 text-white text-sm font-semibold whitespace-nowrap transition-colors cursor-pointer"
                  >
                    <Send className="w-4 h-4" strokeWidth={1.75} />
                    <span>
                      {submitting
                        ? tr('Sending…', 'Envoi en cours…')
                        : tr('Send Consultation Request', 'Envoyer la demande')}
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
