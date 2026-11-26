/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Public Website Shell — sticky frosted-glass clinical-blue header,
 * semantic multi-page links (/features, /pricing, /on-premise, /custom-enterprise, /about,
 * /contact, /terms, /privacy, /login, /signup), responsive mobile drawer, and quiet institutional footer.
 * Developed by Opes Health Systems.
 */
import React, { useState } from 'react';
import { Menu, X, ArrowRight } from 'lucide-react';
import type { Language } from '../../types/index';
import { WhatsAppContact } from './WhatsAppContact';
import {
  BRAND_FOOTER,
  BRAND_LOGO_HORIZONTAL,
  BRAND_NAME,
  BRAND_SEAL,
} from '../../brand';

export type PublicRoute =
  | 'landing'
  | 'features'
  | 'pricing'
  | 'on_premise'
  | 'custom_enterprise'
  | 'about'
  | 'help'
  | 'contact'
  | 'terms'
  | 'privacy'
  | 'login'
  | 'platform'
  | 'signup';

export const ROUTE_TO_PATH: Record<PublicRoute, string> = {
  landing: '/',
  features: '/features',
  pricing: '/pricing',
  on_premise: '/on-premise',
  custom_enterprise: '/custom-enterprise',
  about: '/about',
  help: '/help',
  contact: '/contact',
  terms: '/terms',
  privacy: '/privacy',
  login: '/login',
  platform: '/platform',
  signup: '/signup',
};

export function pathToPublicRoute(pathname: string): PublicRoute {
  const clean = pathname.replace(/\/+$/, '') || '/';
  if (clean === '/features') return 'features';
  if (clean === '/pricing') return 'pricing';
  if (clean === '/on-premise' || clean === '/on-premises' || clean === '/perpetual' || clean === '/server') return 'on_premise';
  if (clean === '/custom-enterprise' || clean === '/custom' || clean === '/enterprise' || clean === '/buy-software') return 'custom_enterprise';
  if (clean === '/about' || clean === '/about-us') return 'about';
  if (clean === '/help' || clean === '/help-center' || clean === '/support') return 'help';
  if (clean === '/contact' || clean === '/contact-us') return 'contact';
  if (clean === '/terms' || clean === '/terms-and-conditions') return 'terms';
  if (clean === '/privacy' || clean === '/privacy-policy') return 'privacy';
  if (clean === '/login' || clean === '/signin') return 'login';
  if (clean === '/platform') return 'platform';
  if (clean === '/signup' || clean === '/register') return 'signup';
  return 'landing';
}

interface PublicShellProps {
  route: PublicRoute;
  onNavigate: (route: PublicRoute) => void;
  language: Language;
  onLanguageChange: (lang: Language) => void;
  children: React.ReactNode;
}

const LANGS: Array<'en' | 'fr' | 'es'> = ['en', 'fr', 'es'];

export const PublicShell: React.FC<PublicShellProps> = ({
  route,
  onNavigate,
  language,
  onLanguageChange,
  children,
}) => {
  const [mobileOpen, setMobileOpen] = useState(false);
  const fr = language === 'fr';
  const lang3: 'en' | 'fr' | 'es' = language === 'fr' || language === 'es' ? language : 'en';
  const tr = (en: string, frText: string) => (fr ? frText : en);

  // Clean 5-link priority-ordered top navigation bar (single-line, zero wrap).
  // Institutional / company links (About, Contact, Terms, Privacy) live cleanly in the footer.
  const navItems: Array<{ id: PublicRoute; label: string; testId: string }> = [
    { id: 'landing', label: tr('Home', 'Accueil'), testId: 'public-nav-home' },
    { id: 'features', label: tr('Features', 'Fonctionnalités'), testId: 'public-nav-features' },
    { id: 'pricing', label: tr('Cloud Pricing', 'Tarifs Cloud'), testId: 'public-nav-pricing' },
    { id: 'on_premise', label: tr('On-Premise', 'Sur site'), testId: 'public-nav-on_premise' },
    { id: 'custom_enterprise', label: tr('Custom Build', 'Sur mesure'), testId: 'public-nav-custom_enterprise' },
  ];

  const go = (target: PublicRoute) => {
    onNavigate(target);
    setMobileOpen(false);
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  const handleLinkClick = (target: PublicRoute) => (e: React.MouseEvent<HTMLAnchorElement>) => {
    if (e.metaKey || e.ctrlKey || e.shiftKey || e.altKey || e.button !== 0) return;
    e.preventDefault();
    go(target);
  };

  return (
    <div className="min-h-screen bg-white text-slate-900 flex flex-col">
      {/* Clean Single-Row Sticky Clinical Header */}
      <header className="sticky top-0 z-40 bg-white/95 backdrop-blur-md border-b border-slate-200/90">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 h-[4.5rem] sm:h-20 flex items-center justify-between gap-8">
          {/* Zone 1: Brand Logo */}
          <a
            href={ROUTE_TO_PATH.landing}
            onClick={handleLinkClick('landing')}
            aria-label={`${BRAND_NAME} — ${tr('Home', 'Accueil')}`}
            className="flex items-center shrink-0 cursor-pointer focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#10345F] rounded-md"
          >
            <img
              src={BRAND_LOGO_HORIZONTAL}
              alt={`${BRAND_NAME} Integrated Healthcare Information System`}
              referrerPolicy="no-referrer"
              className="h-12 sm:h-14 w-auto object-contain"
            />
            <span className="sr-only">{BRAND_NAME}</span>
          </a>

          {/* Zone 2: Priority-Ordered Desktop Navigation (5 clean single-line text links) */}
          <nav
            aria-label={tr('Primary navigation', 'Navigation principale')}
            className="hidden lg:flex items-center"
          >
            <ul role="list" className="flex items-center gap-6">
              {navItems.map((item) => {
                const active = route === item.id;
                return (
                  <li key={item.id}>
                    <a
                      href={ROUTE_TO_PATH[item.id]}
                      onClick={handleLinkClick(item.id)}
                      aria-current={active ? 'page' : undefined}
                      data-testid={item.testId}
                      className={`relative py-2 text-sm whitespace-nowrap shrink-0 transition-colors cursor-pointer ${
                        active
                          ? 'text-[#10345F] font-semibold after:absolute after:inset-x-0 after:bottom-0 after:h-0.5 after:bg-[#10345F] after:rounded-full'
                          : 'text-slate-600 font-medium hover:text-[#10345F]'
                      }`}
                    >
                      {item.label}
                    </a>
                  </li>
                );
              })}
              <li>
                <a href="/news" data-testid="public-nav-news" className="relative py-2 text-sm whitespace-nowrap shrink-0 transition-colors cursor-pointer text-slate-600 font-medium hover:text-[#10345F]">
                  {tr("News", "Actualités")}
                </a>
              </li>
            </ul>
          </nav>

          {/* Zone 3: Language Switcher + Sign In + Primary Trial CTA */}
          <div className="hidden lg:flex items-center gap-4 shrink-0">
            <div
              role="group"
              aria-label="Language"
              className="inline-flex items-center gap-1 text-xs"
            >
              {LANGS.map((code, idx) => (
                <React.Fragment key={code}>
                  {idx > 0 && <span className="text-slate-300 select-none" aria-hidden="true">/</span>}
                  <button
                    type="button"
                    onClick={() => onLanguageChange(code)}
                    aria-pressed={lang3 === code}
                    className={`px-1 py-1 rounded font-medium transition-colors cursor-pointer ${
                      lang3 === code
                        ? 'text-[#10345F] font-semibold'
                        : 'text-slate-500 hover:text-slate-900'
                    }`}
                  >
                    {code.toUpperCase()}
                  </button>
                </React.Fragment>
              ))}
            </div>

            <span className="h-5 w-px bg-slate-200" aria-hidden="true" />

            <a
              href={ROUTE_TO_PATH.login}
              onClick={handleLinkClick('login')}
              data-testid="public-nav-signin"
              className={`text-sm font-medium whitespace-nowrap shrink-0 transition-colors cursor-pointer ${
                route === 'login' ? 'text-[#10345F] font-semibold' : 'text-slate-700 hover:text-[#10345F]'
              }`}
            >
              {tr('Sign In', 'Connexion')}
            </a>

            <a
              href={ROUTE_TO_PATH.signup}
              onClick={handleLinkClick('signup')}
              data-testid="public-nav-trial"
              className="inline-flex items-center gap-1.5 px-4 h-9 rounded-lg bg-[#10345F] hover:bg-[#0B2545] text-white text-sm font-semibold whitespace-nowrap shrink-0 transition-colors cursor-pointer"
            >
              <span>{tr('Start 90-Day Trial', 'Essai 90 jours')}</span>
              <ArrowRight className="w-4 h-4" strokeWidth={2} />
            </a>
          </div>

          {/* Mobile & Tablet Menu Toggle */}
          <div className="flex lg:hidden items-center gap-2.5">
            <a
              href={ROUTE_TO_PATH.login}
              onClick={handleLinkClick('login')}
              className="px-3 h-9 inline-flex items-center rounded-lg text-slate-700 hover:text-[#10345F] text-sm font-medium whitespace-nowrap cursor-pointer"
            >
              {tr('Sign In', 'Connexion')}
            </a>
            <button
              type="button"
              onClick={() => setMobileOpen((v) => !v)}
              aria-label={mobileOpen ? tr('Close menu', 'Fermer le menu') : tr('Open menu', 'Ouvrir le menu')}
              aria-expanded={mobileOpen}
              className="w-10 h-10 inline-flex items-center justify-center rounded-lg border border-slate-200 bg-white text-slate-700 hover:bg-slate-50 cursor-pointer"
            >
              {mobileOpen ? <X className="w-5 h-5" /> : <Menu className="w-5 h-5" />}
            </button>
          </div>
        </div>

        {/* Mobile Dropdown Drawer */}
        {mobileOpen && (
          <div className="lg:hidden border-t border-slate-200 bg-white px-4 py-4 space-y-4">
            <nav aria-label={tr('Mobile navigation', 'Navigation mobile')} className="flex flex-col gap-1">
              {navItems.map((item) => (
                <a
                  key={item.id}
                  href={ROUTE_TO_PATH[item.id]}
                  onClick={handleLinkClick(item.id)}
                  className={`w-full text-left px-3 py-2.5 rounded-lg text-sm cursor-pointer ${
                    route === item.id
                      ? 'bg-slate-100 text-[#10345F] font-semibold'
                      : 'text-slate-700 font-medium hover:bg-slate-50'
                  }`}
                >
                  {item.label}
                </a>
              ))}
            </nav>

            <div className="pt-3 border-t border-slate-200/80 flex flex-wrap gap-x-5 gap-y-2 px-3 text-xs text-slate-600">
              <a href={ROUTE_TO_PATH.about} onClick={handleLinkClick('about')} className="hover:text-[#10345F] cursor-pointer">
                {tr('About Us', 'À propos')}
              </a>
              <a href={ROUTE_TO_PATH.help} onClick={handleLinkClick('help')} className="hover:text-[#10345F] cursor-pointer">
                {tr('Help Center', 'Centre d’aide')}
              </a>
              <a href={ROUTE_TO_PATH.contact} onClick={handleLinkClick('contact')} className="hover:text-[#10345F] cursor-pointer">
                {tr('Contact Us', 'Nous contacter')}
              </a>
              <a href={ROUTE_TO_PATH.terms} onClick={handleLinkClick('terms')} className="hover:text-[#10345F] cursor-pointer">
                {tr('Terms of Service', 'Conditions d’utilisation')}
              </a>
              <a href={ROUTE_TO_PATH.privacy} onClick={handleLinkClick('privacy')} className="hover:text-[#10345F] cursor-pointer">
                {tr('Privacy Policy', 'Politique de confidentialité')}
              </a>
            </div>

            <div className="pt-3 border-t border-slate-200/80 flex items-center justify-between gap-3">
              <div className="inline-flex items-center gap-1.5 text-xs">
                {LANGS.map((code, idx) => (
                  <React.Fragment key={code}>
                    {idx > 0 && <span className="text-slate-300" aria-hidden="true">/</span>}
                    <button
                      type="button"
                      onClick={() => onLanguageChange(code)}
                      className={`px-1.5 py-1 rounded font-semibold cursor-pointer ${
                        lang3 === code ? 'text-[#10345F]' : 'text-slate-500'
                      }`}
                    >
                      {code.toUpperCase()}
                    </button>
                  </React.Fragment>
                ))}
              </div>
              <a
                href={ROUTE_TO_PATH.signup}
                onClick={handleLinkClick('signup')}
                className="flex-1 h-10 px-4 inline-flex items-center justify-center rounded-lg bg-[#10345F] hover:bg-[#0B2545] text-white text-sm font-semibold cursor-pointer"
              >
                {tr('Start 90-Day Trial', 'Essai 90 jours')}
              </a>
            </div>
          </div>
        )}
      </header>

      {/* Main Content */}
      <main className="flex-1 w-full">{children}</main>

      {/* Institutional Navy-Anchored Footer */}
      <footer role="contentinfo" className="bg-white border-t-2 border-[#10345F]">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-12 lg:py-16">
          <div className="grid grid-cols-1 md:grid-cols-12 gap-10 text-sm">
            {/* Brand & Institutional Seal */}
            <div className="md:col-span-4 space-y-4">
              <div className="flex items-center gap-3.5">
                <img
                  src={BRAND_SEAL}
                  alt={`${BRAND_NAME} Official Institutional Seal`}
                  referrerPolicy="no-referrer"
                  className="w-16 h-16 object-contain shrink-0"
                />
                <span className="h-12 w-px bg-slate-200 shrink-0" aria-hidden="true" />
                <img
                  src={BRAND_LOGO_HORIZONTAL}
                  alt={`${BRAND_NAME} IHIS`}
                  referrerPolicy="no-referrer"
                  className="h-12 w-auto object-contain"
                />
              </div>
              <p className="text-sm text-slate-600 leading-relaxed max-w-sm">
                {tr(
                  'Integrated Healthcare Information System for hospitals, clinics, laboratories, and pharmacies — managed cloud, on-premise, and enterprise deployments.',
                  'Système intégré d’information de santé pour hôpitaux, cliniques, laboratoires et pharmacies — déploiements cloud, sur site et entreprise.',
                )}
              </p>
              <address className="not-italic text-sm text-slate-700 space-y-1" data-testid="footer-contact">
                <div>
                  <a href="mailto:medicabria@opeshealthsystems.com" className="font-semibold text-[#10345F] hover:underline">medicabria@opeshealthsystems.com</a>
                </div>
                <div>
                  <a href="https://wa.me/237670416238" target="_blank" rel="noopener noreferrer" className="font-semibold text-[#10345F] hover:underline tabular-nums">WhatsApp / {tr('Phone', 'Tél.')}: +237 670 416 238</a>
                </div>
              </address>
              <p className="text-xs font-medium text-[#10345F]/80">
                {tr(
                  'Douala & Yaoundé · Serving CEMAC & West African Care Networks',
                  'Douala & Yaoundé · Au service des réseaux de soins CEMAC et d’Afrique de l’Ouest',
                )}
              </p>
            </div>

            {/* Platform Column */}
            <nav aria-label={tr('Platform links', 'Liens plateforme')} className="md:col-span-3 space-y-3">
              <h2 className="text-sm font-semibold text-[#0B2545]">{tr('Platform', 'Plateforme')}</h2>
              <ul role="list" className="space-y-2.5 text-slate-600">
                <li>
                  <a href={ROUTE_TO_PATH.landing} onClick={handleLinkClick('landing')} className="hover:text-[#10345F] transition-colors cursor-pointer">
                    {tr('Home', 'Accueil')}
                  </a>
                </li>
                <li>
                  <a href={ROUTE_TO_PATH.features} onClick={handleLinkClick('features')} className="hover:text-[#10345F] transition-colors cursor-pointer">
                    {tr('Features', 'Fonctionnalités')}
                  </a>
                </li>
                <li>
                  <a href={ROUTE_TO_PATH.pricing} onClick={handleLinkClick('pricing')} className="hover:text-[#10345F] transition-colors cursor-pointer">
                    {tr('Cloud Pricing', 'Tarifs Cloud')}
                  </a>
                </li>
                <li>
                  <a href={ROUTE_TO_PATH.on_premise} onClick={handleLinkClick('on_premise')} className="hover:text-[#10345F] transition-colors cursor-pointer">
                    {tr('On-Premise', 'Serveur sur site')}
                  </a>
                </li>
                <li>
                  <a href={ROUTE_TO_PATH.custom_enterprise} onClick={handleLinkClick('custom_enterprise')} className="hover:text-[#10345F] transition-colors cursor-pointer">
                    {tr('Custom Build', 'Sur mesure')}
                  </a>
                </li>
                <li>
                  <a href="/news" className="hover:text-[#10345F] transition-colors cursor-pointer">
                    {tr('News', 'Actualités')}
                  </a>
                </li>
              </ul>
            </nav>

            {/* Support, Company & Legal Column */}
            <nav aria-label={tr('Support and legal links', 'Support et liens légaux')} className="md:col-span-3 space-y-3">
              <h2 className="text-sm font-semibold text-[#0B2545]">{tr('Support & Legal', 'Support et légal')}</h2>
              <ul role="list" className="space-y-2.5 text-slate-600">
                <li>
                  <a
                    href={ROUTE_TO_PATH.help}
                    onClick={handleLinkClick('help')}
                    data-testid="public-nav-help"
                    className="hover:text-[#10345F] transition-colors cursor-pointer"
                  >
                    {tr('Help Center', 'Centre d’aide')}
                  </a>
                </li>
                <li>
                  <a
                    href={ROUTE_TO_PATH.contact}
                    onClick={handleLinkClick('contact')}
                    data-testid="public-nav-contact"
                    className="hover:text-[#10345F] transition-colors cursor-pointer"
                  >
                    {tr('Contact Us', 'Nous contacter')}
                  </a>
                </li>
                <li>
                  <a
                    href={ROUTE_TO_PATH.about}
                    onClick={handleLinkClick('about')}
                    data-testid="public-nav-about"
                    className="hover:text-[#10345F] transition-colors cursor-pointer"
                  >
                    {tr('About Us', 'À propos')}
                  </a>
                </li>
                <li>
                  <a
                    href={ROUTE_TO_PATH.terms}
                    onClick={handleLinkClick('terms')}
                    data-testid="public-nav-terms"
                    className="hover:text-[#10345F] transition-colors cursor-pointer"
                  >
                    {tr('Terms of Service', 'Conditions d’utilisation')}
                  </a>
                </li>
                <li>
                  <a
                    href={ROUTE_TO_PATH.privacy}
                    onClick={handleLinkClick('privacy')}
                    data-testid="public-nav-privacy"
                    className="hover:text-[#10345F] transition-colors cursor-pointer"
                  >
                    {tr('Privacy Policy', 'Politique de confidentialité')}
                  </a>
                </li>
              </ul>
            </nav>

            {/* Access Column */}
            <nav aria-label={tr('Account access links', 'Accès aux comptes')} className="md:col-span-2 space-y-3">
              <h2 className="text-sm font-semibold text-[#0B2545]">{tr('Access', 'Accès')}</h2>
              <ul role="list" className="space-y-2.5 text-slate-600">
                <li>
                  <a href={ROUTE_TO_PATH.login} onClick={handleLinkClick('login')} className="font-semibold text-[#10345F] hover:text-[#0B2545] transition-colors cursor-pointer">
                    {tr('Sign In', 'Connexion')}
                  </a>
                </li>
                <li>
                  <a href={ROUTE_TO_PATH.signup} onClick={handleLinkClick('signup')} className="hover:text-[#10345F] transition-colors cursor-pointer">
                    {tr('90-Day Cloud Trial', 'Essai 90 jours')}
                  </a>
                </li>
                <li>
                  <a
                    href={ROUTE_TO_PATH.platform}
                    onClick={handleLinkClick('platform')}
                    data-testid="footer-platform-link"
                    className="hover:text-[#10345F] transition-colors cursor-pointer"
                  >
                    {tr('Operator Console', 'Console opérateur')}
                  </a>
                </li>
              </ul>
            </nav>
          </div>
        </div>

        {/* Institutional Navy Bottom Legal Bar */}
        <div className="bg-[#0B2545] text-slate-200">
          <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-4 flex flex-col sm:flex-row items-center justify-between gap-3 text-xs">
            <p className="text-slate-300">© 2026 {BRAND_FOOTER}</p>
            <nav aria-label={tr('Essential legal and support links', 'Liens légaux et support essentiels')} className="flex flex-wrap items-center justify-center gap-x-3 gap-y-1.5">
              <a href={ROUTE_TO_PATH.terms} onClick={handleLinkClick('terms')} className="hover:text-[#5EEAD4] transition-colors cursor-pointer whitespace-nowrap">
                {tr('Terms of Service', 'Conditions d’utilisation')}
              </a>
              <span className="text-slate-500" aria-hidden="true">·</span>
              <a href={ROUTE_TO_PATH.privacy} onClick={handleLinkClick('privacy')} className="hover:text-[#5EEAD4] transition-colors cursor-pointer whitespace-nowrap">
                {tr('Privacy Policy', 'Politique de confidentialité')}
              </a>
              <span className="text-slate-500" aria-hidden="true">·</span>
              <a href={ROUTE_TO_PATH.help} onClick={handleLinkClick('help')} className="hover:text-[#5EEAD4] transition-colors cursor-pointer whitespace-nowrap">
                {tr('Help Center', 'Centre d’aide')}
              </a>
              <span className="text-slate-500" aria-hidden="true">·</span>
              <a href={ROUTE_TO_PATH.contact} onClick={handleLinkClick('contact')} className="hover:text-[#5EEAD4] transition-colors cursor-pointer whitespace-nowrap">
                {tr('Contact Us', 'Nous contacter')}
              </a>
            </nav>
          </div>
        </div>
      </footer>
      <WhatsAppContact language={language === 'fr' ? 'fr' : 'en'} />
    </div>
  );
};
