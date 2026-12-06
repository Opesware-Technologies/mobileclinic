/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Medication rounds (eMAR, flag api.emar): scheduled doses with patient names, ward and bed, overdue highlighting, a per-patient history,
 * and a per-dose bedside dialog (wristband + barcode, safety check, allergy override, high-alert witness token). Ported from the mobile eMAR.
 * PRN (as-needed) orders are never shown as due: each patient's PRN orders are listed with the last dose and when the next is allowed (server-computed
 * from the prescriber's minimum interval), and "Give now" opens the same bedside dialog, posting to the PRN route.
 * CLINICAL-RISK: the server enforces the identification, the time window, allergy stops and the witness; its refusals are shown, never bypassed.
 * Ordering is offered only to the roles the server accepts (admin, clinician); nurses record administrations only.
 */
import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { KeyRound, Pill } from 'lucide-react';
import type { AppRole, InpatientAdmission } from '../types/index';
import { useModuleApi } from '../api/moduleSource';
import { newIdempotencyKey, toProblemInfo } from '../api/apiCommon';
import {
  createEmarApi, type EmarAdministerRequest, type EmarNotGivenReason, type EmarOrder, type EmarOrderCreateRequest, type EmarPrnAdministerRequest, type EmarPrnSafetyCheck,
  type EmarSafetyCheck, type EmarTask, type EmarWitnessGrant,
} from '../api/clinicalWiringApi';
import { createMasterCatalogueApi, type MasterCandidate } from '../api/masterCatalogueApi';
import { buildSafetyCheckRequest, checkMedicationSafety, findingsOf, isBlockingFinding, localAllergyConflicts } from '../api/medicationSafetyApi';
import { FREQUENCIES, buildSchedule, frequencyLabel, scheduleProblemText, type Frequency } from './ward/medicationSchedule';
import { useInpatientSource } from '../api/inpatientDataSource';
import { usePatientDirectorySource } from '../api/patientDataSource';
import { offlineDb } from '../db/offlineSqlEngine';
import { Badge, Button, EmptyState, FormField, PageHeader, Table, controlCls } from './ui/index.tsx';
import { Page, Panel, Segmented } from './ui/page.tsx';
import { Dialog } from './ui/dialog.tsx';
import { Feedback, nonEmpty, num, useAction } from './wiring/kit.tsx';
import {
  NOT_GIVEN_REASONS, administerBody, doseBucket, emptyBedside, missingLabel, missingStep, reasonLabel, statusLabel, type Bedside, type DoseBucket,
} from './ward/emarBedside';
import { EMAR_GIVE_ROLES, EMAR_ORDER_ROLES, WITNESS_PIN_ROLES, hasAnyRole } from './ward/wardRoles';

type Lang = 'en' | 'fr';
type EmarApi = ReturnType<typeof createEmarApi>;
export interface MedicationRoundsProps {
  language: Lang;
  roles: AppRole[];
  /** Preselects the patient filter (from a bed card's "Medication record"). */
  patientId?: string;
  /** Inside another page: no page header, renders nothing while the flag is OFF. */
  embedded?: boolean;
  testId?: string;
}

const fieldCls = `${controlCls} min-h-10`;
const fmtTime = (iso: string | null | undefined, lang: Lang) => {
  if (!iso) return '—';
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleString(lang === 'fr' ? 'fr-FR' : 'en-GB', { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
};

/** Loads when `api` is set and whenever `key` changes. */
function useLoad<T>(api: EmarApi | null, key: string, load: ((a: EmarApi) => Promise<T>) | null) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [tick, setTick] = useState(0);
  const ref = useRef(load); ref.current = load;
  useEffect(() => {
    if (!api || !ref.current) { setData(null); setError(null); setLoading(false); return; }
    let live = true;
    setLoading(true);
    ref.current(api).then(
      (d) => { if (live) { setData(d); setError(null); setLoading(false); } },
      (e) => { if (live) { setError(toProblemInfo(e).message); setLoading(false); } },
    );
    return () => { live = false; };
  }, [api, key, tick]);
  return { data, error, loading, reload: useCallback(() => setTick((n) => n + 1), []) };
}
const arr = <T,>(v: T[] | null | undefined): T[] => (Array.isArray(v) ? v : []);
/** "4 h" / "90 min" for the prescriber's minimum interval. */
const fmtInterval = (min: number) => (min % 60 === 0 ? `${min / 60} h` : `${min} min`);
/** True when the server says the next PRN dose of this order may be given at `now` (null nextDoseAllowedAt = nothing restricts it). */
const prnAllowedNow = (o: Pick<EmarOrder, 'nextDoseAllowedAt'>, now: number) => !o.nextDoseAllowedAt || !(Date.parse(o.nextDoseAllowedAt) > now);
/** The PRN request carries the bedside evidence only: no event time (the server stamps it) and no late reason (no scheduled time). */
const prnBody = (b: EmarAdministerRequest): EmarPrnAdministerRequest => ({
  identificationMethod: b.identificationMethod, wristbandCode: b.wristbandCode, patientId: b.patientId, identificationOverrideReason: b.identificationOverrideReason,
  identityConfirmed: b.identityConfirmed, productBarcode: b.productBarcode, productOverrideReason: b.productOverrideReason, drugCode: b.drugCode,
  doseValue: b.doseValue, doseUnit: b.doseUnit, route: b.route, witnessToken: b.witnessToken, allergyOverrideReason: b.allergyOverrideReason,
});

export const MedicationRounds: React.FC<MedicationRoundsProps> = ({ language, roles, patientId, embedded, testId = 'medication-rounds' }) => {
  const lang: Lang = language === 'fr' ? 'fr' : 'en';
  const t = (en: string, fr: string) => (lang === 'fr' ? fr : en);
  const api = useModuleApi('emar', createEmarApi);
  const inpatient = useInpatientSource();
  const dir = usePatientDirectorySource();
  const [filter, setFilter] = useState(patientId ?? '');
  useEffect(() => { if (patientId !== undefined) setFilter(patientId); }, [patientId]);
  const [segment, setSegment] = useState<DoseBucket>('due');
  const [open, setOpen] = useState<EmarTask | null>(null);
  const [openPrn, setOpenPrn] = useState<EmarOrder | null>(null);
  const [pinOpen, setPinOpen] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => { const id = setInterval(() => setNow(Date.now()), 60_000); return () => clearInterval(id); }, []);

  const scheduled = useLoad(api, `s:${filter}`, (a) => a.listAdministrations({ patientId: filter || undefined, status: 'scheduled', limit: 200 }));
  const history = useLoad(api, `h:${filter}`, filter ? (a) => a.listAdministrations({ patientId: filter, limit: 200 }) : null);
  const orders = useLoad(api, `o:${filter}`, (a) => a.listOrders(filter || undefined, 200));
  const prnOrders = useLoad(api, `p:${filter}`, (a) => a.listPrnOrders(filter || undefined, 200));
  const config = useLoad(api, 'cfg', (a) => a.getConfig());
  const windowMinutes = config.data?.windowMinutes && config.data.windowMinutes > 0 ? config.data.windowMinutes : 60;

  // Patient names, ward and bed: admissions (server or device), then the patient directory, then the device copy; the id is the last resort.
  const admissions: InpatientAdmission[] = useMemo(() => {
    if (inpatient.mode === 'api' && inpatient.snapshot && !inpatient.loadError) return inpatient.snapshot.admissions;
    try { return offlineDb.getAdmissions(); } catch { return []; }
  }, [inpatient.mode, inpatient.snapshot, inpatient.loadError]);
  const wardsBeds = useMemo(() => {
    if (inpatient.mode === 'api' && inpatient.snapshot && !inpatient.loadError) return { wards: inpatient.snapshot.wards, beds: inpatient.snapshot.beds };
    try { return { wards: offlineDb.getWards(), beds: offlineDb.getBeds() }; } catch { return { wards: [], beds: [] }; }
  }, [inpatient.mode, inpatient.snapshot, inpatient.loadError]);
  const names = useMemo(() => {
    const m = new Map<string, string>();
    try { for (const p of offlineDb.getPatients()) m.set(p.id, p.fullName); } catch { /* no device copy */ }
    for (const p of dir.patients ?? []) m.set(p.id, p.fullName);
    for (const a of admissions) if (a.patientName) m.set(a.patientId, a.patientName);
    return m;
  }, [dir.patients, admissions]);
  const locationOf = useCallback((pid: string) => {
    const a = admissions.find((x) => x.patientId === pid && x.status === 'admitted');
    if (!a) return '';
    const w = wardsBeds.wards.find((x) => x.id === a.wardId)?.name;
    const b = wardsBeds.beds.find((x) => x.id === a.bedId)?.label;
    return [w, b && `${t('Bed', 'Lit')} ${b}`].filter(Boolean).join(' · ');
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [admissions, wardsBeds, lang]);
  const nameOf = (pid: string) => names.get(pid) ?? pid;
  /** Recorded allergies and age for the prescribing safety check (directory first, then the device copy); null when the patient is not loaded. */
  const patientInfo = useCallback((pid: string) => {
    const p = (dir.patients ?? []).find((x) => x.id === pid) ?? (() => { try { return offlineDb.getPatients().find((x) => x.id === pid); } catch { return undefined; } })();
    return p ? { allergies: p.knownAllergies ?? [], age: typeof p.age === 'number' ? p.age : null } : null;
  }, [dir.patients]);

  const orderList = arr(orders.data);
  const orderOf = (id: string) => orderList.find((o) => o.id === id);
  const scheduledList = arr(scheduled.data).filter((x) => !filter || x.patientId === filter).sort((a, b) => a.scheduledAt.localeCompare(b.scheduledAt));
  const doneList = arr(history.data).filter((x) => x.status !== 'scheduled').sort((a, b) => (b.administeredAt ?? b.scheduledAt).localeCompare(a.administeredAt ?? a.scheduledAt));
  const buckets: Record<DoseBucket, EmarTask[]> = { due: [], overdue: [], later: [], done: doneList };
  for (const x of scheduledList) buckets[doseBucket(x, now, windowMinutes)].push(x);

  const patientOptions = useMemo(() => {
    const ids = new Set<string>();
    for (const a of admissions) if (a.status === 'admitted') ids.add(a.patientId);
    for (const x of arr(scheduled.data)) ids.add(x.patientId);
    for (const x of arr(prnOrders.data)) ids.add(x.patientId);
    if (filter) ids.add(filter);
    return [...ids].map((id) => ({ id, label: names.get(id) ?? id })).sort((a, b) => a.label.localeCompare(b.label));
  }, [admissions, scheduled.data, prnOrders.data, names, filter]);

  if (!api) {
    if (embedded) return null;
    return (
      <Page data-testid={testId}>
        <PageHeader title={t('Medication rounds', 'Tournée des médicaments')} />
        <EmptyState title={t('The medication record (eMAR) is not switched on for this clinic.', 'Le dossier d’administration des médicaments (eMAR) n’est pas activé pour cette clinique.')}
          body={t('Ask an administrator to enable it. Doses cannot be recorded on this device without the server.', 'Demandez à un administrateur de l’activer. Les doses ne peuvent pas être enregistrées sur cet appareil sans le serveur.')} />
      </Page>
    );
  }

  const canGive = hasAnyRole(roles, EMAR_GIVE_ROLES);
  const loadError = scheduled.error ?? orders.error ?? (segment === 'done' ? history.error : null);
  const loading = (scheduled.loading && !scheduled.data) || (segment === 'done' && history.loading && !history.data);
  const rows = buckets[segment];
  const reloadAll = () => { scheduled.reload(); history.reload(); orders.reload(); prnOrders.reload(); };
  const prnList = arr(prnOrders.data).filter((o) => o.prn && (!filter || o.patientId === filter));

  const body = (
    <div className="space-y-4">
      <div className="flex flex-col sm:flex-row sm:items-end gap-3">
        <div className="sm:w-80">
          <FormField label={t('Patient', 'Patient')}>
            {(p) => (
              <select {...p} value={filter} onChange={(e) => setFilter(e.target.value)} className={fieldCls}>
                <option value="">{t('All patients', 'Tous les patients')}</option>
                {patientOptions.map((o) => <option key={o.id} value={o.id}>{o.label}</option>)}
              </select>
            )}
          </FormField>
        </div>
        <Segmented
          label={t('Doses', 'Doses')}
          value={segment}
          onChange={setSegment}
          options={[
            { value: 'due', label: t('Due now', 'À donner'), count: buckets.due.length },
            { value: 'overdue', label: t('Overdue', 'En retard'), count: buckets.overdue.length },
            { value: 'later', label: t('Later', 'Plus tard'), count: buckets.later.length },
            { value: 'done', label: t('Given / not given', 'Données / non données'), ...(filter ? { count: buckets.done.length } : {}) },
          ]}
        />
      </div>
      {notice && <div role="status" className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-900">{notice}</div>}
      {loadError && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900 flex flex-wrap items-center gap-2">
          <span className="flex-1 min-w-0">{t('Could not load the medication record', 'Impossible de charger le dossier des médicaments')}: {loadError}</span>
          <Button size="sm" tone="plain" onClick={reloadAll}>{t('Try again', 'Réessayer')}</Button>
        </div>
      )}
      {loading ? (
        <p role="status" className="text-sm text-slate-600">{t('Loading doses…', 'Chargement des doses…')}</p>
      ) : segment === 'done' && !filter ? (
        <EmptyState title={t('Choose a patient to see the doses already given or not given.', 'Choisissez un patient pour voir les doses déjà données ou non données.')} />
      ) : rows.length === 0 ? (
        <EmptyState icon={<Pill className="w-6 h-6" />} title={
          segment === 'due' ? t('No dose is due now.', 'Aucune dose à donner maintenant.')
            : segment === 'overdue' ? t('No overdue dose.', 'Aucune dose en retard.')
              : segment === 'later' ? t('No later dose scheduled.', 'Aucune dose prévue plus tard.')
                : t('No dose recorded yet for this patient.', 'Aucune dose enregistrée pour ce patient.')} />
      ) : (
        <Table label={t('Medication doses', 'Doses de médicaments')}>
          <thead>
            <tr>
              <th scope="col">{segment === 'done' ? t('Recorded', 'Enregistré') : t('Due', 'Prévu')}</th>
              <th scope="col">{t('Patient', 'Patient')}</th>
              <th scope="col">{t('Medicine', 'Médicament')}</th>
              <th scope="col">{t('Dose', 'Dose')}</th>
              <th scope="col">{t('Route', 'Voie')}</th>
              <th scope="col">{t('Status', 'Statut')}</th>
              {segment !== 'done' && canGive && <th scope="col"><span className="sr-only">{t('Actions', 'Actions')}</span></th>}
            </tr>
          </thead>
          <tbody>
            {rows.map((x) => {
              const o = orderOf(x.orderId);
              const b = segment === 'done' ? 'done' : doseBucket(x, now, windowMinutes);
              return (
                <tr key={x.id} data-testid={`dose-${x.id}`} className={b === 'overdue' ? 'bg-red-50/70' : undefined}>
                  <td className="whitespace-nowrap tabular-nums">{fmtTime(segment === 'done' ? (x.administeredAt ?? x.scheduledAt) : x.scheduledAt, lang)}</td>
                  <td className="min-w-40">
                    <span className="font-medium text-slate-900">{nameOf(x.patientId)}</span>
                    {locationOf(x.patientId) && <span className="block text-xs text-slate-600">{locationOf(x.patientId)}</span>}
                  </td>
                  <td className="min-w-32">{o?.drugName || o?.drugCode || t('Order not loaded', 'Prescription non chargée')}</td>
                  <td className="whitespace-nowrap tabular-nums">{o ? `${o.doseValue} ${o.doseUnit}` : '—'}</td>
                  <td>{o?.route ?? '—'}</td>
                  <td className="min-w-28">
                    {b === 'overdue' ? <Badge tone="danger">{t('Overdue', 'En retard')}</Badge>
                      : b === 'done' ? (
                        <>
                          <Badge tone={x.status === 'given' ? 'ok' : 'warn'}>{statusLabel(lang, x.status)}</Badge>
                          {x.reasonCode && <span className="block text-xs text-slate-600">{reasonLabel(lang, x.reasonCode)}{x.reasonNote ? ` · ${x.reasonNote}` : ''}</span>}
                        </>
                      ) : <Badge tone={b === 'due' ? 'info' : 'neutral'}>{b === 'due' ? t('Due', 'À donner') : t('Later', 'Plus tard')}</Badge>}
                  </td>
                  {segment !== 'done' && canGive && (
                    <td className="text-right">
                      <Button size="sm" tone={b === 'later' ? 'plain' : 'primary'} onClick={() => { setNotice(null); setOpen(x); }}>
                        {t('Give or record', 'Administrer ou consigner')}<span className="sr-only"> {o?.drugName ?? ''} {nameOf(x.patientId)} {fmtTime(x.scheduledAt, lang)}</span>
                      </Button>
                    </td>
                  )}
                </tr>
              );
            })}
          </tbody>
        </Table>
      )}
      {(prnList.length > 0 || prnOrders.error) && (
        <PrnSection orders={prnList} error={prnOrders.error} onRetry={prnOrders.reload} now={now} canGive={canGive} language={lang} nameOf={nameOf} locationOf={locationOf}
          onGive={(o) => { setNotice(null); setOpenPrn(o); }} />
      )}
      {hasAnyRole(roles, EMAR_ORDER_ROLES) && (
        <OrderForm language={lang} api={api} patientOptions={patientOptions} defaultPatient={filter} patientInfo={patientInfo} onSaved={() => { orders.reload(); scheduled.reload(); prnOrders.reload(); }} />
      )}
      {openPrn && (
        <DoseDialog
          task={null}
          order={openPrn}
          patientName={nameOf(openPrn.patientId)}
          location={locationOf(openPrn.patientId)}
          late={false}
          api={api}
          language={lang}
          onClose={() => setOpenPrn(null)}
          onDone={(msg) => { setOpenPrn(null); setNotice(msg); reloadAll(); }}
        />
      )}
      {open && (
        <DoseDialog
          task={open}
          order={orderOf(open.orderId)}
          patientName={nameOf(open.patientId)}
          location={locationOf(open.patientId)}
          late={doseBucket(open, Date.now(), windowMinutes) === 'overdue'}
          api={api}
          language={lang}
          onClose={() => setOpen(null)}
          onDone={(msg) => { setOpen(null); setNotice(msg); reloadAll(); }}
        />
      )}
      {pinOpen && <WitnessPinDialog api={api} language={lang} onClose={() => setPinOpen(false)} onSaved={(m) => { setPinOpen(false); setNotice(m); }} />}
    </div>
  );

  const pinButton = hasAnyRole(roles, WITNESS_PIN_ROLES) ? (
    <Button tone="plain" size="sm" onClick={() => setPinOpen(true)}><KeyRound className="w-4 h-4" aria-hidden="true" />{t('Set my witness PIN', 'Définir mon code PIN de témoin')}</Button>
  ) : null;

  if (embedded) {
    return (
      <Panel data-testid={testId} title={t('Medication rounds', 'Tournée des médicaments')} actions={pinButton} lang={lang}>
        {body}
      </Panel>
    );
  }
  return (
    <Page data-testid={testId} lang={lang}>
      <PageHeader
        title={t('Medication rounds', 'Tournée des médicaments')}
        subtitle={t('Scheduled doses for your patients. Each dose is checked at the bedside: wristband, medicine barcode, allergies and, for high-alert medicines, a second checker.',
          'Doses prévues pour vos patients. Chaque dose est vérifiée au lit : bracelet, code-barres du médicament, allergies et, pour les médicaments à haut risque, un second contrôleur.')}
        actions={pinButton}
      />
      <Panel>{body}</Panel>
    </Page>
  );
};

/**
 * "As needed (PRN)" orders per patient: drug, dose, the prescriber's minimum interval, the last dose and when the next is allowed (both from the server).
 * Inside the interval "Give now" is disabled and shows the time it becomes allowed; the server enforces the interval regardless.
 */
const PrnSection: React.FC<{
  orders: EmarOrder[]; error: string | null; onRetry: () => void; now: number; canGive: boolean; language: Lang;
  nameOf: (pid: string) => string; locationOf: (pid: string) => string; onGive: (o: EmarOrder) => void;
}> = ({ orders, error, onRetry, now, canGive, language, nameOf, locationOf, onGive }) => {
  const t = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const byPatient = new Map<string, EmarOrder[]>();
  for (const o of orders) byPatient.set(o.patientId, [...(byPatient.get(o.patientId) ?? []), o]);
  const patients = [...byPatient.keys()].sort((a, b) => nameOf(a).localeCompare(nameOf(b)));
  return (
    <section className="space-y-3" data-testid="prn-section" aria-labelledby="prn-heading">
      <h2 id="prn-heading" className="text-base font-semibold text-slate-900">{t('As needed (PRN)', 'Si besoin (PRN)')}</h2>
      <p className="text-sm text-slate-600">{t('Given only when the patient needs it, never as a scheduled dose. The server refuses a dose inside the prescriber’s minimum interval.', 'Données uniquement quand le patient en a besoin, jamais comme dose prévue. Le serveur refuse une dose avant l’intervalle minimum du prescripteur.')}</p>
      {error && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900 flex flex-wrap items-center gap-2">
          <span className="flex-1 min-w-0">{t('Could not load the PRN orders', 'Impossible de charger les prescriptions PRN')}: {error}</span>
          <Button size="sm" tone="plain" onClick={onRetry}>{t('Try again', 'Réessayer')}</Button>
        </div>
      )}
      {patients.map((pid) => (
        <div key={pid} className="space-y-2" data-testid={`prn-patient-${pid}`}>
          <h3 className="text-sm font-semibold text-slate-900">
            {nameOf(pid)}{locationOf(pid) && <span className="font-normal text-slate-600"> · {locationOf(pid)}</span>}
          </h3>
          <Table label={`${t('As needed (PRN)', 'Si besoin (PRN)')} · ${nameOf(pid)}`}>
            <thead>
              <tr>
                <th scope="col">{t('Medicine', 'Médicament')}</th>
                <th scope="col">{t('Dose', 'Dose')}</th>
                <th scope="col">{t('Minimum interval', 'Intervalle minimum')}</th>
                <th scope="col">{t('Last given', 'Dernière dose')}</th>
                <th scope="col">{t('Next allowed at', 'Prochaine dose possible à')}</th>
                {canGive && <th scope="col"><span className="sr-only">{t('Actions', 'Actions')}</span></th>}
              </tr>
            </thead>
            <tbody>
              {byPatient.get(pid)!.map((o) => {
                const allowed = prnAllowedNow(o, now);
                return (
                  <tr key={o.id} data-testid={`prn-${o.id}`}>
                    <td className="min-w-32">{o.drugName || o.drugCode}</td>
                    <td className="whitespace-nowrap tabular-nums">{`${o.doseValue} ${o.doseUnit}`} · {o.route}</td>
                    <td className="whitespace-nowrap">{typeof o.prnMinIntervalMinutes === 'number' ? fmtInterval(o.prnMinIntervalMinutes) : t('Not set on the order', 'Non précisé sur la prescription')}</td>
                    <td className="whitespace-nowrap tabular-nums">{o.lastGivenAt ? fmtTime(o.lastGivenAt, language) : t('Not given yet', 'Pas encore donnée')}</td>
                    <td className="whitespace-nowrap tabular-nums">{allowed ? <Badge tone="ok">{t('Now', 'Maintenant')}</Badge> : fmtTime(o.nextDoseAllowedAt, language)}</td>
                    {canGive && (
                      <td className="text-right">
                        <Button size="sm" tone="primary" disabled={!allowed} onClick={() => onGive(o)}>
                          {allowed ? t('Give now', 'Donner maintenant') : `${t('Allowed from', 'Possible à partir de')} ${fmtTime(o.nextDoseAllowedAt, language)}`}
                          <span className="sr-only"> {o.drugName ?? o.drugCode} {nameOf(pid)}</span>
                        </Button>
                      </td>
                    )}
                  </tr>
                );
              })}
            </tbody>
          </Table>
        </div>
      ))}
    </section>
  );
};

/**
 * One dose at the bedside: give (five rights + safety check + witness) or record it as not given with a translated reason.
 * task = null: a PRN dose given now for `order` (safety check, witness and give go to the PRN order routes; no time window, no not-given).
 */
const DoseDialog: React.FC<{
  task: EmarTask | null; order: EmarOrder | undefined; patientName: string; location: string; late: boolean; api: EmarApi; language: Lang;
  onClose: () => void; onDone: (msg: string) => void;
}> = ({ task, order, patientName, location, late, api, language, onClose, onDone }) => {
  const t = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const isPrn = task === null;
  const targetId = task ? task.id : order?.id ?? '';
  const patientId = task ? task.patientId : order?.patientId ?? '';
  const [mode, setMode] = useState<'give' | 'not'>('give');
  const [b, setB] = useState<Bedside>(emptyBedside);
  const set = <K extends keyof Bedside>(k: K) => (v: Bedside[K]) => setB((x) => ({ ...x, [k]: v }));
  const [safety, setSafety] = useState<EmarSafetyCheck | EmarPrnSafetyCheck | null>(null);
  const [safetyError, setSafetyError] = useState<string | null>(null);
  const [witnessId, setWitnessId] = useState('');
  const [witnessPin, setWitnessPin] = useState('');
  const [witness, setWitness] = useState<EmarWitnessGrant | null>(null);
  const [witnessBusy, setWitnessBusy] = useState(false);
  const [witnessError, setWitnessError] = useState<string | null>(null);
  const [reason, setReason] = useState<EmarNotGivenReason | ''>('');
  const [note, setNote] = useState('');
  const a = useAction(language);

  const lastAttempt = useRef<{ key: string; bedsideTime: string } | null>(null);
  const bedsideTimeFor = (key: string) => {
    if (lastAttempt.current?.key !== key) lastAttempt.current = { key, bedsideTime: new Date().toISOString() };
    return lastAttempt.current.bedsideTime;
  };

  const loadSafety = useCallback(() => {
    setSafetyError(null);
    (isPrn ? api.prnSafetyCheck(targetId) : api.safetyCheck(targetId)).then(setSafety, (e) => setSafetyError(toProblemInfo(e).message));
  }, [api, targetId, isPrn]);
  useEffect(() => { loadSafety(); }, [loadSafety]);

  const bedside: Bedside = { ...b, witnessToken: witness?.witnessToken ?? null };
  const missing = missingStep(bedside, safety, late);

  const confirmWitness = async () => {
    setWitnessBusy(true); setWitnessError(null);
    try {
      const input = { witnessUserId: witnessId.trim(), pin: witnessPin };
      const g = await (isPrn ? api.prnWitness(targetId, input, newIdempotencyKey()) : api.witness(targetId, input, newIdempotencyKey()));
      setWitness(g);
    } catch (e) {
      setWitnessError(`${t('Witness not confirmed', 'Témoin non confirmé')}: ${toProblemInfo(e).message}`);
    } finally { setWitnessPin(''); setWitnessBusy(false); }
  };

  const give = async () => {
    if (!order) { a.setError(t('The order for this dose is not loaded; close and try again.', 'La prescription de cette dose n’est pas chargée ; fermez et réessayez.')); return; }
    if (missing) { a.setError(missingLabel(language, missing)); return; }
    const body = administerBody(order, patientId, bedside);
    if (isPrn) {
      const pb = prnBody(body);
      const out = await a.run(t('PRN dose not recorded', 'Dose PRN non enregistrée'), { prnOrder: targetId, body: pb }, (key) => api.givePrn(targetId, pb, key));
      if (out) onDone(t(`PRN dose recorded as given: ${order.drugName ?? order.drugCode} for ${patientName}.`, `Dose PRN enregistrée comme administrée : ${order.drugName ?? order.drugCode} pour ${patientName}.`));
      return;
    }
    const out = await a.run(t('Dose not recorded', 'Dose non enregistrée'), { id: targetId, body: { ...body, givenAt: null } }, (key) => api.administer(targetId, { ...body, givenAt: bedsideTimeFor(key) }, key));
    if (out) onDone(t(`Dose recorded as given: ${order.drugName ?? order.drugCode} for ${patientName}.`, `Dose enregistrée comme administrée : ${order.drugName ?? order.drugCode} pour ${patientName}.`));
  };
  const notGiven = async () => {
    if (!reason) { a.setError(t('Choose a reason.', 'Choisissez un motif.')); return; }
    if (reason === 'other' && !note.trim()) { a.setError(t('Add a note for “Other”.', 'Ajoutez une note pour « Autre ».')); return; }
    const body = { reasonCode: reason, note: nonEmpty(note) ?? null };
    if (!task) return;
    const out = await a.run(t('Not-given not recorded', 'Non-administration non enregistrée'), { id: task.id, reason, note }, (key) => api.notGiven(task.id, { ...body, recordedAt: bedsideTimeFor(key) }, key));
    if (out) onDone(t(`Recorded as not given (${reasonLabel('en', reason)}).`, `Enregistré comme non administré (${reasonLabel('fr', reason)}).`));
  };

  const drug = order ? `${order.drugName || order.drugCode} · ${order.doseValue} ${order.doseUnit} · ${order.route}` : t('Order not loaded', 'Prescription non chargée');
  return (
    <Dialog wide title={drug} onClose={onClose} closeLabel={t('Close', 'Fermer')} testId="dose-dialog"
      subtitle={`${patientName}${location ? ` · ${location}` : ''} · ${task ? `${t('due', 'prévu')} ${fmtTime(task.scheduledAt, language)}`
        : `${t('as needed (PRN)', 'si besoin (PRN)')}${typeof order?.prnMinIntervalMinutes === 'number' ? ` · ${t('at least', 'au moins')} ${fmtInterval(order.prnMinIntervalMinutes)} ${t('between doses', 'entre deux doses')}` : ''}`}`}>
      <div className="space-y-4">
        <div className="flex flex-wrap gap-2" aria-live="polite">
          {!safety && !safetyError && <Badge>{t('Checking safety…', 'Contrôle de sécurité…')}</Badge>}
          {safety?.highAlert && <Badge tone="danger">{t('High-alert medicine', 'Médicament à haut risque')}{safety.highAlertLabel ? ` (${safety.highAlertLabel})` : ''}</Badge>}
          {safety?.allergyLevel === 'stop' && <Badge tone="danger">{t('Allergy: do not give', 'Allergie : ne pas administrer')} · {safety.allergyMatches.join(', ')}</Badge>}
          {safety?.allergyLevel === 'warning' && <Badge tone="warn">{t('Allergy warning', 'Alerte allergie')} · {safety.allergyMatches.join(', ')}</Badge>}
          {safety && !safety.allergiesRecorded && <Badge tone="warn">{t('No allergies recorded: ask the patient', 'Aucune allergie consignée : demandez au patient')}</Badge>}
          {safety && safety.allergyLevel === 'none' && !safety.highAlert && <Badge tone="ok">{t('Safety check passed', 'Contrôle de sécurité réussi')}</Badge>}
          {late && <Badge tone="danger">{t('Overdue', 'En retard')}</Badge>}
        </div>
        {safetyError && (
          <div role="alert" className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-900 flex flex-wrap items-center gap-2">
            <span className="flex-1">{t('Safety check failed', 'Échec du contrôle de sécurité')}: {safetyError}</span>
            <Button size="sm" tone="plain" onClick={loadSafety}>{t('Try again', 'Réessayer')}</Button>
          </div>
        )}
        {!isPrn && (
          <Segmented label={t('Action', 'Action')} value={mode} onChange={(m) => { setMode(m); a.setError(null); }}
            options={[{ value: 'give', label: t('Give', 'Administrer') }, { value: 'not', label: t('Not given', 'Non administré') }]} />
        )}
        {mode === 'give' ? (
          <div className="space-y-3">
            <fieldset className="grid gap-3 sm:grid-cols-2">
              <legend className="text-sm font-semibold text-slate-900 mb-2">{t('1. Right patient', '1. Bon patient')}</legend>
              <TextField label={t('Wristband code (scan)', 'Code du bracelet (scan)')} value={b.bandCode} onChange={set('bandCode')} autoFocus />
              <TextField label={t('Reason the wristband was not scanned', 'Motif si le bracelet n’est pas scanné')} value={b.manualIdReason} onChange={set('manualIdReason')} disabled={!!b.bandCode.trim()} />
              <label className="sm:col-span-2 inline-flex items-center gap-2 text-sm min-h-10">
                <input type="checkbox" checked={b.idsConfirmed} onChange={(e) => set('idsConfirmed')(e.target.checked)} className="w-4 h-4 accent-teal-700" />
                {t('Two identifiers confirmed with the patient (name and date of birth or clinic number)', 'Deux identifiants confirmés avec le patient (nom et date de naissance ou numéro de dossier)')}
              </label>
            </fieldset>
            <fieldset className="grid gap-3 sm:grid-cols-2">
              <legend className="text-sm font-semibold text-slate-900 mb-2">{t('2. Right medicine', '2. Bon médicament')}</legend>
              <TextField label={t('Medicine barcode (scan)', 'Code-barres du médicament (scan)')} value={b.productBarcode} onChange={set('productBarcode')} />
              <TextField label={t('Reason the medicine was not scanned', 'Motif si le médicament n’est pas scanné')} value={b.manualMedReason} onChange={set('manualMedReason')} disabled={!!b.productBarcode.trim()} />
            </fieldset>
            {safety?.allergyLevel === 'warning' && (
              <TextField label={t('Allergy override reason', 'Motif de dérogation à l’alerte allergie')} value={b.allergyReason} onChange={set('allergyReason')} required />
            )}
            {safety?.highAlert && (
              <fieldset className="rounded-lg border border-red-200 bg-red-50/40 p-3 space-y-3">
                <legend className="text-sm font-semibold text-red-900 px-1">{t('3. Second checker (high-alert)', '3. Second contrôleur (haut risque)')}</legend>
                {witness ? (
                  <Badge tone="ok">{t('Witnessed by', 'Attesté par')} {witness.witnessUserId}</Badge>
                ) : (
                  <>
                    <p className="text-sm text-slate-700">{t('The second nurse or doctor types their own user ID and witness PIN.', 'Le second infirmier ou médecin saisit son propre identifiant et son code PIN de témoin.')}</p>
                    <div className="grid gap-3 sm:grid-cols-2">
                      <TextField label={t('Witness user ID', 'Identifiant du témoin')} value={witnessId} onChange={setWitnessId} autoComplete="off" />
                      <TextField label={t('Witness PIN', 'Code PIN du témoin')} value={witnessPin} onChange={setWitnessPin} type="password" inputMode="numeric" autoComplete="off" />
                    </div>
                    {witnessError && <p role="alert" className="text-sm text-red-800">{witnessError}</p>}
                    <Button tone="plain" busy={witnessBusy} disabled={!witnessId.trim() || !/^\d{6,12}$/.test(witnessPin)} onClick={confirmWitness}>{t('Confirm witness', 'Confirmer le témoin')}</Button>
                  </>
                )}
              </fieldset>
            )}
            {late && <TextField label={t('Reason for the late dose', 'Motif du retard')} value={b.lateReason} onChange={set('lateReason')} required />}
            {missing && safety && <p className="text-sm text-amber-900" data-testid="missing-step">{missingLabel(language, missing)}</p>}
            <Feedback error={a.error} notice={a.notice} />
            <div className="flex flex-wrap justify-end gap-2">
              <Button tone="plain" onClick={onClose}>{t('Cancel', 'Annuler')}</Button>
              <Button busy={a.busy} disabled={missing !== null || !order} onClick={give}>{t('Record as given', 'Enregistrer comme administré')}</Button>
            </div>
          </div>
        ) : (
          <div className="space-y-3">
            <FormField label={t('Reason not given', 'Motif de non-administration')} required>
              {(p) => (
                <select {...p} value={reason} onChange={(e) => setReason(e.target.value as EmarNotGivenReason)} className={fieldCls}>
                  <option value="">{t('Choose a reason', 'Choisir un motif')}</option>
                  {NOT_GIVEN_REASONS.map((r) => <option key={r} value={r}>{reasonLabel(language, r)}</option>)}
                </select>
              )}
            </FormField>
            <TextField label={t('Note', 'Note')} value={note} onChange={setNote} required={reason === 'other'} />
            <Feedback error={a.error} notice={a.notice} />
            <div className="flex flex-wrap justify-end gap-2">
              <Button tone="plain" onClick={onClose}>{t('Cancel', 'Annuler')}</Button>
              <Button tone="danger" busy={a.busy} onClick={notGiven}>{t('Record as not given', 'Enregistrer comme non administré')}</Button>
            </div>
          </div>
        )}
      </div>
    </Dialog>
  );
};

const TextField: React.FC<{ label: string; value: string; onChange: (v: string) => void; required?: boolean; disabled?: boolean; type?: string; autoFocus?: boolean; autoComplete?: string; inputMode?: 'numeric' }> =
  ({ label, value, onChange, required, disabled, type = 'text', autoFocus, autoComplete, inputMode }) => (
    <FormField label={label} required={required}>
      {(p) => <input {...p} type={type} value={value} disabled={disabled} autoFocus={autoFocus} autoComplete={autoComplete} inputMode={inputMode} onChange={(e) => onChange(e.target.value)} className={`${fieldCls} disabled:bg-slate-50`} />}
    </FormField>
  );

/** PUT /emar/witness-pin: each checker sets their own PIN (current PIN required to change it); only the server verifies it. */
const WitnessPinDialog: React.FC<{ api: EmarApi; language: Lang; onClose: () => void; onSaved: (msg: string) => void }> = ({ api, language, onClose, onSaved }) => {
  const t = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const [cur, setCur] = useState('');
  const [pin, setPin] = useState('');
  const [again, setAgain] = useState('');
  const a = useAction(language);
  const save = async () => {
    if (!/^\d{6,12}$/.test(pin)) { a.setError(t('The PIN must be 6 to 12 digits.', 'Le code PIN doit comporter 6 à 12 chiffres.')); return; }
    if (pin !== again) { a.setError(t('The two PINs do not match.', 'Les deux codes PIN ne correspondent pas.')); return; }
    const out = await a.run(t('PIN not saved', 'Code PIN non enregistré'), { pin: 'x' }, () => api.setWitnessPin({ pin, currentPin: cur || null }).then(() => true));
    if (out) onSaved(t('Your witness PIN is saved.', 'Votre code PIN de témoin est enregistré.'));
  };
  return (
    <Dialog title={t('Set my witness PIN', 'Définir mon code PIN de témoin')} subtitle={t('Used when you witness a high-alert dose given by a colleague.', 'Utilisé quand vous attestez une dose à haut risque donnée par un collègue.')} onClose={onClose} closeLabel={t('Close', 'Fermer')} testId="witness-pin-dialog">
      <div className="space-y-3">
        <TextField label={t('Current PIN (only to change it)', 'Code PIN actuel (seulement pour le changer)')} value={cur} onChange={setCur} type="password" inputMode="numeric" autoComplete="off" />
        <TextField label={t('New PIN (6 to 12 digits)', 'Nouveau code PIN (6 à 12 chiffres)')} value={pin} onChange={setPin} type="password" inputMode="numeric" autoComplete="off" required />
        <TextField label={t('Repeat the new PIN', 'Répétez le nouveau code PIN')} value={again} onChange={setAgain} type="password" inputMode="numeric" autoComplete="off" required />
        <Feedback error={a.error} notice={a.notice} />
        <div className="flex flex-wrap justify-end gap-2">
          <Button tone="plain" onClick={onClose}>{t('Cancel', 'Annuler')}</Button>
          <Button busy={a.busy} onClick={save}>{t('Save PIN', 'Enregistrer le code PIN')}</Button>
        </div>
      </div>
    </Dialog>
  );
};

/** Allergies and age of the patient being prescribed for (from the directory or the device copy); null when unknown. */
export interface PrescribingPatient { allergies: string[]; age?: number | null }

const ROUTES = ['PO', 'IV', 'IM', 'SC', 'PR', 'SL', 'INH', 'TOP', 'NG'];
type SafetyState = { key: string; lines: string[]; blocking: boolean; acknowledged: boolean } | null;

/**
 * Prescribers only (server ORDER_ROLES admin, clinician): one inpatient order with its whole dose schedule (frequency, first dose, duration => 1-200
 * scheduledTimes; STAT; PRN with the prescriber's minimum interval and NO generated time, plus only the fixed times the prescriber adds), the drug from the master formulary when the catalogue is on (free text otherwise),
 * and a safety check before saving: the device allergy check, then the server medication-safety check when it is available. Findings must be
 * acknowledged; nothing is defaulted.
 */
const OrderForm: React.FC<{ language: Lang; api: EmarApi; patientOptions: { id: string; label: string }[]; defaultPatient: string; patientInfo: (id: string) => PrescribingPatient | null; onSaved: () => void }> = ({ language, api, patientOptions, defaultPatient, patientInfo, onSaved }) => {
  const t = (en: string, fr: string) => (language === 'fr' ? fr : en);
  const [o, setO] = useState<Record<string, string>>({});
  const v = (k: string) => o[k] ?? (k === 'patientId' ? defaultPatient : '');
  const set = (k: string) => (x: string) => { setO((p) => ({ ...p, [k]: x })); setSafety(null); };
  const a = useAction(language);
  const formulary = useModuleApi('revenue_cycle', createMasterCatalogueApi);
  const safetyClient = useModuleApi('orders_medication', (c) => c);
  const [hits, setHits] = useState<MasterCandidate[] | null>(null);
  const [searching, setSearching] = useState(false);
  const [safety, setSafety] = useState<SafetyState>(null);
  const [checking, setChecking] = useState(false);
  /** PRN only: fixed dose times the prescriber explicitly adds (datetime-local values); none by default. */
  const [fixedTimes, setFixedTimes] = useState<string[]>([]);

  const freq = v('frequency') as Frequency | '';
  const start = v('scheduledAt') ? new Date(v('scheduledAt')) : null;
  const isPrn = freq === 'PRN';
  const schedule = buildSchedule({ frequency: freq, start, durationDays: num(v('durationDays')) ?? null, fixedTimes: isPrn ? fixedTimes.map((x) => new Date(x)) : undefined });
  const addFixedTime = () => {
    const x = v('fixedTime');
    if (!x || Number.isNaN(new Date(x).getTime())) return;
    setFixedTimes((p) => (p.includes(x) ? p : [...p, x].sort()));
    setO((p) => ({ ...p, fixedTime: '' }));
  };

  const searchFormulary = async () => {
    if (!formulary || !v('drugQuery').trim()) return;
    setSearching(true);
    try { setHits((await formulary.search({ type: 'drug', q: v('drugQuery').trim(), limit: 10 })).items ?? []); } catch (e) { setHits(null); a.setError(`${t('Formulary search failed', 'Recherche dans le formulaire impossible')}: ${toProblemInfo(e).message}`); } finally { setSearching(false); }
  };
  const pickDrug = (c: MasterCandidate) => {
    const it = c.item;
    setO((p) => ({ ...p, drugName: [it.name, it.strength, it.form].filter(Boolean).join(' '), drugCode: it.atcCode || it.id, ...(it.route && !p.route ? { route: it.route } : {}), ...(it.category && !p.drugClass ? { drugClass: it.category } : {}) }));
    setHits(null); setSafety(null);
  };

  const fingerprint = JSON.stringify([v('patientId'), v('drugName'), v('drugCode')]);
  /** Device allergy check, then the server check. Returns true when the order may be saved now. */
  const runSafety = async (): Promise<boolean> => {
    if (safety && safety.key === fingerprint) return !safety.blocking || safety.acknowledged;
    setChecking(true);
    const lines: string[] = [];
    let blocking = false;
    const info = patientInfo(v('patientId'));
    try {
      if (!info) lines.push(t('The patient’s allergies are not loaded on this screen: check them in the chart before ordering.', 'Les allergies du patient ne sont pas chargées ici : vérifiez-les dans le dossier avant de prescrire.'));
      for (const c of localAllergyConflicts([{ medicationName: v('drugName') }], info?.allergies ?? [])) {
        blocking = true;
        lines.push(t(`Allergy: ${c.allergy} (${c.match === 'class' ? `drug class ${c.drugClass}` : 'name match'}).`, `Allergie : ${c.allergy} (${c.match === 'class' ? `classe ${c.drugClass}` : 'même nom'}).`));
      }
      if (safetyClient) {
        const req = buildSafetyCheckRequest({ lines: [{ medicationName: v('drugName') }], allergies: info?.allergies ?? [], age: info?.age ?? null });
        if (!req.body) lines.push(t('The server could not check this drug: its name is not coded.', 'Le serveur n’a pas pu vérifier ce médicament : son nom n’est pas codé.'));
        else {
          try {
            const view = await checkMedicationSafety(safetyClient, req.body);
            for (const f of findingsOf(view)) { if (isBlockingFinding(f)) blocking = true; lines.push(`${f.severity}: ${f.message}`); }
            for (const n of Array.isArray(view?.notChecked) ? view.notChecked : []) lines.push(`${t('Not checked', 'Non vérifié')}: ${n}`);
          } catch (e) {
            blocking = true;
            lines.push(`${t('The server safety check could not run', 'Le contrôle de sécurité du serveur n’a pas pu être fait')}: ${toProblemInfo(e).message}`);
          }
        }
        if (req.uncodedAllergies.length) lines.push(`${t('Allergies not checked by the server (not coded)', 'Allergies non vérifiées par le serveur (non codées)')}: ${req.uncodedAllergies.join(', ')}`);
      } else {
        lines.push(t('The server medication-safety check is not available here: only the recorded allergies were compared.', 'Le contrôle de sécurité du serveur n’est pas disponible ici : seules les allergies enregistrées ont été comparées.'));
      }
    } finally { setChecking(false); }
    const blockingNow = blocking;
    setSafety({ key: fingerprint, lines, blocking: blockingNow, acknowledged: false });
    // Anything to report is shown before saving (a second click saves; a blocking finding also needs the acknowledgement).
    return !blockingNow && lines.length === 0;
  };

  const place = async () => {
    a.setNotice(null);
    const dose = num(v('doseValue'));
    if (!nonEmpty(v('patientId')) || !nonEmpty(v('drugCode')) || !nonEmpty(v('drugName')) || dose === undefined || dose <= 0 || !nonEmpty(v('doseUnit')) || !nonEmpty(v('route'))) {
      a.setError(t('Patient, drug, dose, unit and route are required.', 'Patient, médicament, dose, unité et voie sont obligatoires.')); return;
    }
    if (schedule.problem) { a.setError(scheduleProblemText(language, schedule.problem)); return; }
    const minInterval = num(v('prnMinIntervalMinutes'));
    if (isPrn && (minInterval === undefined || !Number.isInteger(minInterval) || minInterval < 1 || minInterval > 10080)) {
      a.setError(t('Enter the minimum interval between PRN doses (1 to 10080 minutes).', 'Saisissez l’intervalle minimum entre deux doses PRN (1 à 10080 minutes).')); return;
    }
    a.setError(null);
    if (!(await runSafety())) return;
    const body: EmarOrderCreateRequest = {
      patientId: v('patientId').trim(), drugCode: v('drugCode').trim(), drugName: v('drugName').trim(), drugClass: nonEmpty(v('drugClass')) ?? null,
      doseValue: dose, doseUnit: v('doseUnit').trim(), route: v('route').trim(), timeCritical: o.timeCritical === 'true', scheduledTimes: schedule.times,
      ...(isPrn ? { prn: true, prnMinIntervalMinutes: minInterval } : {}),
    };
    const n = schedule.times.length;
    const saved = isPrn && n === 0
      ? t('PRN order saved: no dose is scheduled; nurses give it when needed from the “As needed (PRN)” list.', 'Prescription PRN enregistrée : aucune dose prévue ; les infirmiers la donnent si besoin depuis la liste « Si besoin (PRN) ».')
      : t(`Order saved with ${n} scheduled dose${n === 1 ? '' : 's'}.`, `Prescription enregistrée avec ${n} dose${n === 1 ? '' : 's'} prévue${n === 1 ? '' : 's'}.`);
    const out = await a.run(t('Order not saved', 'Prescription non enregistrée'), body, (key) => api.createOrder(body, key), saved);
    if (out) { setO({}); setFixedTimes([]); setSafety(null); onSaved(); }
  };

  const fmt = (iso: string) => fmtTime(iso, language);
  return (
    <Panel title={t('New medication order', 'Nouvelle prescription')} data-testid="emar-order-form">
      <div className="space-y-4">
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <FormField label={t('Patient', 'Patient')} required>
            {(p) => (
              <select {...p} value={v('patientId')} onChange={(e) => set('patientId')(e.target.value)} className={fieldCls}>
                <option value="">{t('Choose a patient', 'Choisir un patient')}</option>
                {patientOptions.map((x) => <option key={x.id} value={x.id}>{x.label}</option>)}
              </select>
            )}
          </FormField>
          {formulary && (
            <div className="sm:col-span-1 lg:col-span-3 flex flex-wrap items-end gap-2">
              <div className="flex-1 min-w-48"><TextField label={t('Search the formulary', 'Rechercher dans le formulaire')} value={v('drugQuery')} onChange={set('drugQuery')} /></div>
              <Button tone="plain" busy={searching} onClick={searchFormulary}>{t('Search', 'Rechercher')}</Button>
            </div>
          )}
        </div>
        {hits && (
          hits.length === 0 ? <p className="text-sm text-slate-600">{t('No drug found in the formulary: type the drug below.', 'Aucun médicament trouvé : saisissez-le ci-dessous.')}</p> : (
            <ul className="rounded-lg border border-slate-200 divide-y divide-slate-200" aria-label={t('Formulary results', 'Résultats du formulaire')}>
              {hits.map((c) => (
                <li key={c.item.id}>
                  <button type="button" onClick={() => pickDrug(c)} className="w-full text-left px-3 py-2 text-sm hover:bg-slate-50 cursor-pointer">
                    <span className="font-medium text-slate-900">{c.item.name}</span>{' '}
                    <span className="text-slate-600">{[c.item.strength, c.item.form, c.item.route, c.item.atcCode].filter(Boolean).join(' · ')}</span>
                  </button>
                </li>
              ))}
            </ul>
          )
        )}
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <TextField label={t('Drug name', 'Nom du médicament')} value={v('drugName')} onChange={set('drugName')} required />
          <TextField label={t('Drug code', 'Code du médicament')} value={v('drugCode')} onChange={set('drugCode')} required />
          <TextField label={t('Drug class (optional, for example insulin)', 'Classe (facultatif, par exemple insuline)')} value={v('drugClass')} onChange={set('drugClass')} />
          <TextField label={t('Dose', 'Dose')} value={v('doseValue')} onChange={set('doseValue')} required inputMode="numeric" />
          <TextField label={t('Unit', 'Unité')} value={v('doseUnit')} onChange={set('doseUnit')} required />
          <FormField label={t('Route', 'Voie')} required>
            {(p) => (
              <>
                <input {...p} list="emar-routes" value={v('route')} onChange={(e) => set('route')(e.target.value)} className={fieldCls} />
                <datalist id="emar-routes">{ROUTES.map((r) => <option key={r} value={r} />)}</datalist>
              </>
            )}
          </FormField>
          <FormField label={t('Frequency', 'Fréquence')} required>
            {(p) => (
              <select {...p} value={freq} onChange={(e) => set('frequency')(e.target.value)} className={fieldCls}>
                <option value="">{t('Choose', 'Choisir')}</option>
                {FREQUENCIES.map((f) => <option key={f} value={f}>{frequencyLabel(language, f)}</option>)}
              </select>
            )}
          </FormField>
          {!isPrn && <TextField label={t('First dose time', 'Heure de la première dose')} value={v('scheduledAt')} onChange={set('scheduledAt')} type="datetime-local" required />}
          {freq && freq !== 'STAT' && freq !== 'PRN' && (
            <TextField label={t('Duration (days)', 'Durée (jours)')} value={v('durationDays')} onChange={set('durationDays')} required inputMode="numeric" />
          )}
          {isPrn && (
            <TextField label={t('Minimum interval between doses (minutes)', 'Intervalle minimum entre deux doses (minutes)')} value={v('prnMinIntervalMinutes')} onChange={set('prnMinIntervalMinutes')} required inputMode="numeric" />
          )}
          {isPrn && (
            <div className="flex items-end gap-2 sm:col-span-2">
              <div className="flex-1 min-w-48"><TextField label={t('Fixed dose time (optional)', 'Heure de dose fixe (facultatif)')} value={v('fixedTime')} onChange={set('fixedTime')} type="datetime-local" /></div>
              <Button tone="plain" disabled={!v('fixedTime')} onClick={addFixedTime}>{t('Add time', 'Ajouter l’heure')}</Button>
            </div>
          )}
          <label className="inline-flex items-center gap-2 text-sm min-h-10 self-end">
            <input type="checkbox" checked={o.timeCritical === 'true'} onChange={(e) => set('timeCritical')(e.target.checked ? 'true' : 'false')} className="w-4 h-4 accent-teal-700" />
            {t('Time-critical', 'Horaire critique')}
          </label>
        </div>
        {isPrn && fixedTimes.length > 0 && (
          <ul className="flex flex-wrap gap-2" aria-label={t('Fixed dose times', 'Heures de dose fixes')}>
            {fixedTimes.map((x) => (
              <li key={x} className="inline-flex items-center gap-1 rounded-full border border-slate-300 px-3 py-1 text-sm">
                {fmt(new Date(x).toISOString())}
                <button type="button" className="text-slate-600 hover:text-red-700 cursor-pointer" onClick={() => setFixedTimes((p) => p.filter((y) => y !== x))} aria-label={`${t('Remove', 'Retirer')} ${fmt(new Date(x).toISOString())}`}>×</button>
              </li>
            ))}
          </ul>
        )}
        {!schedule.problem && (
          <p className="text-sm text-slate-700" data-testid="emar-order-schedule">
            {isPrn
              ? schedule.times.length === 0
                ? t('PRN: no dose is scheduled; the nurse gives it when needed, no closer than the minimum interval.', 'PRN : aucune dose prévue ; l’infirmier la donne si besoin, pas avant l’intervalle minimum.')
                : t(`PRN, given when needed, plus ${schedule.times.length} fixed dose${schedule.times.length === 1 ? '' : 's'} from ${fmt(schedule.times[0])}.`, `PRN, donnée si besoin, plus ${schedule.times.length} dose${schedule.times.length === 1 ? '' : 's'} fixe${schedule.times.length === 1 ? '' : 's'} dès ${fmt(schedule.times[0])}.`)
              : schedule.times.length === 1
                ? t(`1 dose at ${fmt(schedule.times[0])}.`, `1 dose à ${fmt(schedule.times[0])}.`)
                : t(`${schedule.times.length} doses, from ${fmt(schedule.times[0])} to ${fmt(schedule.times[schedule.times.length - 1])}.`, `${schedule.times.length} doses, du ${fmt(schedule.times[0])} au ${fmt(schedule.times[schedule.times.length - 1])}.`)}
          </p>
        )}
        {safety && safety.key === fingerprint && (
          <div className={`rounded-xl border px-4 py-3 text-sm space-y-1 ${safety.blocking ? 'border-red-300 bg-red-50 text-red-900' : 'border-slate-200 bg-slate-50 text-slate-800'}`} data-testid="emar-order-safety">
            <p className="font-semibold">{safety.blocking ? t('Safety check: review before ordering', 'Contrôle de sécurité : à revoir avant de prescrire') : t('Safety check done', 'Contrôle de sécurité effectué')}</p>
            {safety.lines.length ? <ul className="list-disc pl-5">{safety.lines.map((l, i) => <li key={i}>{l}</li>)}</ul> : <p>{t('No finding. This does not prove the drug is safe for this patient.', 'Aucune alerte. Cela ne prouve pas que le médicament est sûr pour ce patient.')}</p>}
            {safety.blocking && (
              <label className="flex items-center gap-2 min-h-10">
                <input type="checkbox" checked={safety.acknowledged} onChange={(e) => setSafety({ ...safety, acknowledged: e.target.checked })} className="w-4 h-4 accent-teal-700" />
                {t('I have reviewed these findings and still want to order', 'J’ai revu ces alertes et je maintiens la prescription')}
              </label>
            )}
          </div>
        )}
        <div><Button busy={a.busy || checking} onClick={place}>{safety && safety.key === fingerprint ? t('Save order', 'Enregistrer la prescription') : t('Check and save order', 'Vérifier et enregistrer')}</Button></div>
        <Feedback error={a.error} notice={a.notice} />
      </div>
    </Panel>
  );
};
