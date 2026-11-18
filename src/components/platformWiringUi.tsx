/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Small shared pieces for the platform / research / gateway wiring panels: EN/FR translator, panel shell with a labelled
 * heading, and RFC 9457 error / success banners (role=alert / role=status so assistive technology announces them).
 */
import React, { useId } from 'react';
import { platformT, type PlatformLanguage } from '../i18n/platformWiring';

export type PanelLanguage = PlatformLanguage;
export const usePt = (language?: string) => platformT(language);

export const PanelShell: React.FC<{ title: string; testId: string; language?: string; children: React.ReactNode }> = ({ title, testId, language, children }) => {
  const id = useId();
  return (
    <section aria-labelledby={id} data-testid={testId} lang={language === 'fr' ? 'fr' : 'en'} className="p-4 rounded-xl border bg-white dark:bg-slate-900 space-y-3 text-xs">
      <h2 id={id} className="text-sm font-bold">{title}</h2>
      {children}
    </section>
  );
};

export const ErrorBanner: React.FC<{ children: React.ReactNode }> = ({ children }) => (
  <div role="alert" aria-live="assertive" className="p-2 rounded bg-rose-50 border border-rose-200 text-rose-900">{children}</div>
);
export const OkBanner: React.FC<{ children: React.ReactNode }> = ({ children }) => (
  <div role="status" aria-live="polite" className="p-2 rounded bg-emerald-50 border border-emerald-200 text-emerald-900">{children}</div>
);

export const Field: React.FC<{ label: string; children: (id: string) => React.ReactNode }> = ({ label, children }) => {
  const id = useId();
  return <div className="flex flex-col gap-1"><label htmlFor={id} className="font-semibold">{label}</label>{children(id)}</div>;
};

export const inputCls = 'border rounded px-2 py-1 bg-white dark:bg-slate-950';
export const btnCls = 'px-3 py-1 rounded bg-teal-700 text-white font-semibold disabled:opacity-50 focus:outline-none focus-visible:ring-2 focus-visible:ring-teal-500';
