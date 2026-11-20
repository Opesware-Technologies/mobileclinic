import type { StaffEducation, StaffProfileView, StaffSelfUpdate, StaffWork } from './types';
import type { SKey } from './strings';

/** Editable draft of the self-service part of a profile (strings, as typed). */
export interface ProfileDraft {
  about: string;
  years: string;
  languages: string;
  education: { degree: string; institution: string; year: string }[];
  work: { employer: string; role: string; from: string; to: string }[];
}

export const ABOUT_MAX = 1000;
const MONTH = /^\d{4}-(0[1-9]|1[0-2])$/;

export function draftOf(p: StaffProfileView): ProfileDraft {
  return {
    about: p.about ?? '',
    years: p.yearsOfExperience == null ? '' : String(p.yearsOfExperience),
    languages: (p.languages ?? []).join(', '),
    education: (p.education ?? []).map((e) => ({ degree: e.degree, institution: e.institution, year: e.year == null ? '' : String(e.year) })),
    work: (p.workHistory ?? []).map((w) => ({ employer: w.employer, role: w.role, from: w.from, to: w.to ?? '' })),
  };
}

export type DraftErrors = Record<string, SKey>;

/** Client-side checks mirroring the server (which re-validates). Keys: about, years, edu.<i>.<field>, work.<i>.<field>. */
export function validate(d: ProfileDraft, currentYear = new Date().getFullYear()): DraftErrors {
  const err: DraftErrors = {};
  if (d.about.trim().length > ABOUT_MAX) err.about = 'sp_aboutTooLong';
  if (d.years.trim() && !/^\d{1,2}$/.test(d.years.trim())) err.years = 'sp_badYear';
  d.education.forEach((e, i) => {
    if (!e.degree.trim()) err[`edu.${i}.degree`] = 'sp_required';
    if (!e.institution.trim()) err[`edu.${i}.institution`] = 'sp_required';
    const y = e.year.trim();
    if (y && (!/^\d{4}$/.test(y) || Number(y) < 1900 || Number(y) > currentYear + 6)) err[`edu.${i}.year`] = 'sp_badYear';
  });
  d.work.forEach((w, i) => {
    if (!w.employer.trim()) err[`work.${i}.employer`] = 'sp_required';
    if (!w.role.trim()) err[`work.${i}.role`] = 'sp_required';
    if (!MONTH.test(w.from.trim())) err[`work.${i}.from`] = 'sp_badMonth';
    if (w.to.trim() && (!MONTH.test(w.to.trim()) || w.to.trim() < w.from.trim())) err[`work.${i}.to`] = 'sp_badMonth';
  });
  return err;
}

export function toUpdate(d: ProfileDraft): StaffSelfUpdate {
  const languages = Array.from(new Set(d.languages.split(',').map((s) => s.trim()).filter(Boolean)));
  const education: StaffEducation[] = d.education.map((e) => ({ degree: e.degree.trim(), institution: e.institution.trim(), year: e.year.trim() ? Number(e.year.trim()) : null }));
  const workHistory: StaffWork[] = d.work.map((w) => ({ employer: w.employer.trim(), role: w.role.trim(), from: w.from.trim(), to: w.to.trim() || null }));
  return { about: d.about.trim() || null, education, workHistory, languages, yearsOfExperience: d.years.trim() ? Number(d.years.trim()) : null };
}
