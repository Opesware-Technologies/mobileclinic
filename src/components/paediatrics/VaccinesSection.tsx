/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Vaccination history (GET /immunisation-cold-chain/vaccinations?subjectRef=<patient>) and due vaccines (POST /due-calculation with the
 * child's date of birth, today and subjectRef, so the server also counts the register) from the clinic's imported EPI schedule.
 * Recording a dose reuses ImmunisationAdministrationForm with this child preselected. Flag api.immunisation_cold_chain OFF: "needs server mode".
 */
import React, { useEffect, useState } from 'react';
import type { Patient } from '../../types/index.ts';
import { toProblemInfo } from '../../api/apiCommon';
import { type createImmunisationApi, type DueItem, type EpiSchedule, type VaccinationRow, toVaccinationRow } from '../../api/immunisationApi';
import { formatDate, todayIso } from '../../hooks';
import { Badge, Table, type BadgeTone } from '../ui/index.tsx';
import { Panel } from '../ui/page.tsx';
import { tr } from '../../i18n/wiringScreens';
import { dueStatusLabel } from './labels.ts';
import { ImmunisationAdministrationForm } from '../PaediatricsPanel.tsx';

const DUE_TONE: Record<string, BadgeTone> = { OVERDUE: 'danger', DUE: 'warn', UPCOMING: 'info', GIVEN: 'ok' };

export const VaccinesSection: React.FC<{
  language: 'en' | 'fr'; patient: Patient; dob: string; api: ReturnType<typeof createImmunisationApi> | null; canWrite: boolean;
}> = ({ language, patient, dob, api, canWrite }) => {
  const t = tr(language);
  const [rows, setRows] = useState<VaccinationRow[] | null>(null);
  const [rowsError, setRowsError] = useState<string | null>(null);
  const [due, setDue] = useState<DueItem[] | null>(null);
  const [dueError, setDueError] = useState<string | null>(null);
  const [schedule, setSchedule] = useState<EpiSchedule | null>(null);
  const [scheduleError, setScheduleError] = useState<string | null>(null);
  const [tick, setTick] = useState(0);

  useEffect(() => {
    if (!api) return undefined;
    let live = true;
    api.schedule().then((s) => { if (live) { setSchedule({ ...s, doses: Array.isArray(s?.doses) ? s.doses : [] }); setScheduleError(null); } }, (e) => { if (live) setScheduleError(toProblemInfo(e).message); });
    return () => { live = false; };
  }, [api]);

  useEffect(() => {
    if (!api) return undefined;
    let live = true;
    setRows(null); setRowsError(null);
    (async () => {
      const out: VaccinationRow[] = [];
      let cursor: string | undefined;
      for (let i = 0; i < 10; i++) {
        const p = await api.vaccinations(patient.id, cursor);
        out.push(...(p.items ?? []).map(toVaccinationRow));
        if (!p.nextCursor) break;
        cursor = p.nextCursor;
      }
      return out;
    })().then((r) => { if (live) setRows(r); }, (e) => { if (live) setRowsError(toProblemInfo(e).message); });
    return () => { live = false; };
  }, [api, patient.id, tick]);

  useEffect(() => {
    if (!api || !dob) { setDue(null); setDueError(null); return undefined; }
    let live = true;
    setDue(null); setDueError(null);
    api.due({ dateOfBirth: dob, asOf: todayIso(), subjectRef: patient.id }).then(
      (r) => { if (live) setDue(Array.isArray(r?.items) ? r.items : []); },
      (e) => { if (live) setDueError(toProblemInfo(e).message); },
    );
    return () => { live = false; };
  }, [api, dob, patient.id, tick]);

  if (!api) {
    return (
      <Panel title={t('Vaccinations', 'Vaccinations')} data-testid="paed-vaccines">
        <p className="text-sm text-slate-700" data-testid="paed-vaccines-device">{t('Needs server mode: the vaccination register and due vaccines come from the server (immunisation module), which is not enabled.', 'Nécessite le mode serveur : le registre des vaccinations et les vaccins dus viennent du serveur (module vaccination), qui n’est pas activé.')}</p>
      </Panel>
    );
  }
  const actionable = (due ?? []).filter((d) => d.status === 'OVERDUE' || d.status === 'DUE');
  return (
    <Panel title={t('Vaccinations', 'Vaccinations')} data-testid="paed-vaccines">
      <div className="space-y-4">
        <section aria-label={t('Due vaccines', 'Vaccins dus')} className="space-y-2">
          <h3 className="text-sm font-semibold text-slate-900">{t('Due vaccines', 'Vaccins dus')}</h3>
          {!dob ? <p className="text-sm text-slate-600">{t('Enter the date of birth (Growth) to calculate the due vaccines.', 'Saisissez la date de naissance (Croissance) pour calculer les vaccins dus.')}</p>
            : dueError ? <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-sm">{t('Due vaccines could not be calculated', 'Les vaccins dus n’ont pas pu être calculés')}: {dueError}</div>
            : due === null ? <p role="status" className="text-sm text-slate-600">{t('Loading…', 'Chargement…')}</p>
            : due.length === 0 ? <p className="text-sm text-slate-600">{t('No dose in the imported schedule.', 'Aucune dose dans le calendrier importé.')}</p>
            : (
              <>
                <p className="text-sm text-slate-700" data-testid="paed-due-summary">
                  {actionable.length === 0 ? t('Nothing due today.', 'Rien à faire aujourd’hui.') : t(`${actionable.length} dose(s) due or overdue.`, `${actionable.length} dose(s) à faire ou en retard.`)}
                </p>
                <Table label={t('Due vaccines', 'Vaccins dus')}>
                  <thead><tr><th>{t('Vaccine', 'Vaccin')}</th><th>{t('Dose', 'Dose')}</th><th>{t('Status', 'Statut')}</th><th>{t('Due from', 'À partir du')}</th><th>{t('Overdue from', 'En retard dès')}</th><th>{t('Given on', 'Administré le')}</th></tr></thead>
                  <tbody>
                    {due.map((d) => (
                      <tr key={`${d.vaccine}-${d.dose}`}>
                        <td>{d.name || d.vaccine}</td><td>{d.dose}</td>
                        <td><Badge tone={DUE_TONE[d.status] ?? 'neutral'}>{dueStatusLabel(d.status, language)}</Badge></td>
                        <td>{d.dueFrom ? formatDate(d.dueFrom, language) : '—'}</td>
                        <td>{d.overdueFrom ? formatDate(d.overdueFrom, language) : '—'}</td>
                        <td>{d.givenOn ? formatDate(d.givenOn, language) : '—'}</td>
                      </tr>
                    ))}
                  </tbody>
                </Table>
              </>
            )}
        </section>

        <section aria-label={t('Vaccination history', 'Historique des vaccinations')} className="space-y-2">
          <h3 className="text-sm font-semibold text-slate-900">{t('Vaccination history', 'Historique des vaccinations')}</h3>
          {rowsError ? <div role="alert" className="p-2 rounded border border-red-300 bg-red-50 text-red-900 text-sm">{t('Vaccination history could not be loaded', 'L’historique des vaccinations n’a pas pu être chargé')}: {rowsError}</div>
            : rows === null ? <p role="status" className="text-sm text-slate-600">{t('Loading…', 'Chargement…')}</p>
            : rows.length === 0 ? <p className="text-sm text-slate-600">{t('No vaccination recorded on the server for this child.', 'Aucune vaccination enregistrée sur le serveur pour cet enfant.')}</p>
            : (
              <Table label={t('Vaccination history', 'Historique des vaccinations')}>
                <thead><tr><th>{t('Date given', 'Date')}</th><th>{t('Vaccine', 'Vaccin')}</th><th>{t('Dose', 'Dose')}</th><th>{t('Lot', 'Lot')}</th><th>{t('Recorded by', 'Enregistré par')}</th></tr></thead>
                <tbody>
                  {rows.map((r) => (
                    <tr key={r.id}><td>{r.administeredOn ? formatDate(r.administeredOn, language) : '—'}</td><td>{r.vaccine}</td><td>{r.dose ?? '—'}</td><td>{r.lotNumber ?? '—'}</td><td>{r.recordedBy ?? '—'}</td></tr>
                  ))}
                </tbody>
              </Table>
            )}
        </section>

        {canWrite && (
          <ImmunisationAdministrationForm language={language} api={api} schedule={schedule} scheduleError={scheduleError}
            patient={{ id: patient.id, ...(dob ? { dateOfBirth: dob } : {}) }} onRecorded={() => setTick((n) => n + 1)} />
        )}
      </div>
    </Panel>
  );
};
