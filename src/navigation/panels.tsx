/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Panels shown instead of a screen the account may not open, or a screen id that does not exist.
 * Developed by Opes Health Systems
 */
import React from 'react';
import { Lock, SearchX } from 'lucide-react';

const TXT = {
  en: {
    forbidTitle: 'Not authorised',
    forbidBody: 'Your role does not give access to this screen. Ask your facility administrator if you need it.',
    missTitle: 'Page not found',
    missBody: 'This screen does not exist. Check the link or go back to your dashboard.',
    home: 'Go to my dashboard',
  },
  fr: {
    forbidTitle: 'Accès non autorisé',
    forbidBody: 'Votre rôle ne donne pas accès à cet écran. Demandez à l’administrateur de l’établissement si vous en avez besoin.',
    missTitle: 'Page introuvable',
    missBody: 'Cet écran n’existe pas. Vérifiez le lien ou revenez à votre tableau de bord.',
    home: 'Aller à mon tableau de bord',
  },
};

const Panel: React.FC<{ testId: string; icon: React.ReactNode; title: string; body: string; home: string; onHome?: () => void }> = ({ testId, icon, title, body, home, onHome }) => (
  <section data-testid={testId} role="alert" className="max-w-xl mx-auto my-12 p-6 bg-white border border-slate-200 rounded-xl text-slate-900">
    <div className="flex items-center gap-3 mb-2 text-slate-700">
      {icon}
      <h1 className="text-lg font-bold">{title}</h1>
    </div>
    <p className="text-sm text-slate-700">{body}</p>
    {onHome && (
      <button onClick={onHome} className="mt-4 px-4 py-2 rounded-lg bg-teal-700 text-white text-sm font-semibold hover:bg-teal-800 cursor-pointer">
        {home}
      </button>
    )}
  </section>
);

export const NotAuthorisedPanel: React.FC<{ language?: string; onHome?: () => void }> = ({ language, onHome }) => {
  const t = language === 'fr' ? TXT.fr : TXT.en;
  return <Panel testId="not-authorised" icon={<Lock className="w-5 h-5" />} title={t.forbidTitle} body={t.forbidBody} home={t.home} onHome={onHome} />;
};

export const NotFoundPanel: React.FC<{ language?: string; onHome?: () => void }> = ({ language, onHome }) => {
  const t = language === 'fr' ? TXT.fr : TXT.en;
  return <Panel testId="not-found" icon={<SearchX className="w-5 h-5" />} title={t.missTitle} body={t.missBody} home={t.home} onHome={onHome} />;
};

export const MODULE_OFF = { en: 'Module not enabled', fr: 'Module non activé' };
