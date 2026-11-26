/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medicabria Public Website Router — maps unauthenticated URL paths to dedicated individual pages:
 * / (Landing), /features, /pricing, /on-premise, /custom-enterprise, /about, /contact,
 * /terms, /privacy, /login, /platform, and /signup.
 * Developed by Opes Health Systems.
 */
import React, { useEffect, useState } from 'react';
import type { FacilityType, Language, UserAccount } from '../../types/index';
import { PublicShell, ROUTE_TO_PATH, pathToPublicRoute, type PublicRoute } from './PublicShell';
import { LandingPage } from './LandingPage';
import { FeaturesPage } from './FeaturesPage';
import { PricingPage } from './PricingPage';
import { OnPremisePage } from './OnPremisePage';
import { CustomEnterprisePage } from './CustomEnterprisePage';
import { AboutPage } from './AboutPage';
import { HelpCenterPage } from './HelpCenterPage';
import { ContactPage } from './ContactPage';
import { TermsPage } from './TermsPage';
import { PrivacyPage } from './PrivacyPage';
import { LoginPage } from './LoginPage';
import { LoginView } from '../LoginView';

interface PublicSiteRouterProps {
  language: Language;
  onLanguageChange: (lang: Language) => void;
  onLoginSuccess: (user: UserAccount) => void;
}

const ROUTE_TITLES: Record<PublicRoute, { en: string; fr: string }> = {
  landing: {
    en: 'Medicabria — Managed Cloud Hospital, Clinic & Pharmacy SaaS',
    fr: 'Medicabria — Plateforme Cloud SaaS Hôpital, Clinique & Pharmacie',
  },
  features: { en: 'Features — Medicabria Cloud', fr: 'Fonctionnalités — Medicabria Cloud' },
  pricing: { en: 'Cloud SaaS Pricing (FCFA) — Medicabria', fr: 'Tarifs Cloud SaaS (FCFA) — Medicabria' },
  on_premise: {
    en: 'On-Premise Server & Perpetual Licence (HPE ProLiant Gen11) — Medicabria',
    fr: 'Serveur Sur Site & Licence Perpétuelle (HPE ProLiant Gen11) — Medicabria',
  },
  custom_enterprise: {
    en: 'Buy, Own & Build Custom Hospital Software (From 30M FCFA) — Medicabria',
    fr: 'Propriété & Logiciel Hospitalier Sur Mesure (Dès 30M FCFA) — Medicabria',
  },
  about: { en: 'About — Opes Health Systems', fr: 'À propos — Opes Health Systems' },
  help: { en: 'Help Center — Medicabria IHIS', fr: 'Centre d’aide — Medicabria IHIS' },
  contact: { en: 'Contact — Medicabria', fr: 'Contact — Medicabria' },
  terms: { en: 'Terms & Conditions — Medicabria', fr: 'Conditions générales — Medicabria' },
  privacy: { en: 'Privacy Policy — Medicabria', fr: 'Politique de confidentialité — Medicabria' },
  login: { en: 'Sign In — Medicabria Cloud', fr: 'Connexion — Medicabria Cloud' },
  platform: { en: 'Platform Console Sign In — Medicabria', fr: 'Console Plateforme — Medicabria' },
  signup: { en: 'Start 90-Day Cloud Trial — Medicabria', fr: 'Démarrer l’essai cloud 90 jours — Medicabria' },
};

export const PublicSiteRouter: React.FC<PublicSiteRouterProps> = ({
  language,
  onLanguageChange,
  onLoginSuccess,
}) => {
  const [route, setRoute] = useState<PublicRoute>(() => pathToPublicRoute(window.location.pathname));
  const [selectedPlanType, setSelectedPlanType] = useState<FacilityType | undefined>(undefined);

  useEffect(() => {
    const onPopState = () => {
      setRoute(pathToPublicRoute(window.location.pathname));
    };
    window.addEventListener('popstate', onPopState);
    return () => window.removeEventListener('popstate', onPopState);
  }, []);

  useEffect(() => {
    const titles = ROUTE_TITLES[route];
    document.title = language === 'fr' ? titles.fr : titles.en;
  }, [route, language]);

  const navigate = (next: PublicRoute) => {
    const targetPath = ROUTE_TO_PATH[next];
    if (window.location.pathname !== targetPath) {
      window.history.pushState(null, '', targetPath);
    }
    setRoute(next);
  };

  const handleSelectPlan = (ft: FacilityType) => {
    setSelectedPlanType(ft);
    navigate('signup');
    window.scrollTo({ top: 0, behavior: 'smooth' });
  };

  return (
    <PublicShell
      route={route}
      onNavigate={navigate}
      language={language}
      onLanguageChange={onLanguageChange}
    >
      {route === 'landing' && <LandingPage language={language} onNavigate={navigate} />}
      {route === 'features' && <FeaturesPage language={language} onNavigate={navigate} />}
      {route === 'pricing' && (
        <PricingPage language={language} onNavigate={navigate} onSelectPlan={handleSelectPlan} />
      )}
      {route === 'on_premise' && <OnPremisePage language={language} onNavigate={navigate} />}
      {route === 'custom_enterprise' && <CustomEnterprisePage language={language} onNavigate={navigate} />}
      {route === 'about' && <AboutPage language={language} onNavigate={navigate} />}
      {route === 'help' && <HelpCenterPage language={language} onNavigate={navigate} />}
      {route === 'contact' && <ContactPage language={language} onNavigate={navigate} />}
      {route === 'terms' && <TermsPage language={language} onNavigate={navigate} />}
      {route === 'privacy' && <PrivacyPage language={language} onNavigate={navigate} />}
      {route === 'login' && (
        <LoginPage
          language={language}
          onLoginSuccess={onLoginSuccess}
          onNavigate={navigate}
          variant="hospital"
        />
      )}
      {route === 'platform' && (
        <LoginPage
          language={language}
          onLoginSuccess={onLoginSuccess}
          onNavigate={navigate}
          variant="platform"
        />
      )}
      {route === 'signup' && (
        <LoginView
          language={language}
          onLanguageChange={onLanguageChange}
          onLoginSuccess={onLoginSuccess}
          variant="signup"
          initialFacilityType={selectedPlanType}
          embeddedInPublicShell
          onNavigatePublic={navigate}
        />
      )}
    </PublicShell>
  );
};
