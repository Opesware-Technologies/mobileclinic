import { createContext, useContext, useMemo, type ReactNode } from 'react';
import { en, fr, type StringKey } from './strings';

export type Lang = 'en' | 'fr';
export function translate(lang: Lang, key: StringKey): string {
  return (lang === 'fr' ? fr : en)[key] ?? en[key];
}

const Ctx = createContext<{ lang: Lang; t: (k: StringKey) => string }>({ lang: 'en', t: (k) => en[k] });

export function I18nProvider({ lang, children }: { lang: Lang; children: ReactNode }) {
  const value = useMemo(() => ({ lang, t: (k: StringKey) => translate(lang, k) }), [lang]);
  return <Ctx.Provider value={value}>{children}</Ctx.Provider>;
}
export const useI18n = () => useContext(Ctx);
export type { StringKey };
