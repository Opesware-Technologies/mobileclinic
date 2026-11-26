/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Facility overview: the key numbers of the facility, ward occupancy, waiting patients and health alerts.
 */

import React from 'react';
import { AppRole, Language } from '../types/index.ts';
import { useAuth } from '../context/AuthContext.tsx';
import { canSeeTab } from '../navigation/permissions';
import { useWardReads } from '../api/overviewReadSource';
import { useApiRead, useModuleApi } from '../api/moduleSource';
import { createWorkflowApi } from '../api/workflowApi';
import { createOutpatientApi } from '../api/outpatientApi';
import { offlineDb } from '../db/offlineSqlEngine.ts';
import { Badge, Button, PageHeader } from './ui/index.tsx';
import { Page, Panel, StatGrid, StatTile } from './ui/page.tsx';
import { Pagination, usePagination } from './ui/list.tsx';

interface FacilityOverviewProps {
  language: Language;
  onOpenEmergencyModal?: () => void;
  onSelectTab?: (tab: string) => void;
}

export const FacilityOverview: React.FC<FacilityOverviewProps> = ({
  language,
  onOpenEmergencyModal,
  onSelectTab,
}) => {
  const tr = (en: string, fr: string) => (language === 'fr' ? fr : en);

  // Gather Data
  const encounters = offlineDb.getEncounters();
  const shifts = offlineDb.getStaffShifts();
  // api.inpatient_acute ON => server ward/bed board (D153); OFF => offlineDb exactly as before.
  const remoteWards = useWardReads();
  const wards = remoteWards.data?.wards ?? offlineDb.getWards();
  const beds = remoteWards.data?.beds ?? offlineDb.getBeds();
  const alerts = offlineDb.getPublicHealthAlerts();

  // Waiting patients: the server triage desk queue (api.hospital_operations) when ON, else the server preconsult queue
  // (api.outpatient_clinical), else the device queue. The tile and the panel read the same source.
  const opsApi = useModuleApi('hospital_operations', createWorkflowApi);
  const opdApi = useModuleApi('outpatient_clinical', createOutpatientApi);
  const deskQueue = useApiRead(opsApi, async (api) => (await api.listQueue('triage', { status: 'open', limit: 200 })).items);
  const preQueue = useApiRead(opsApi ? null : opdApi, async (api) => (await api.listWaitingPreconsults({ limit: 200 })).items);
  type Waiting = { acuity: 'emergency' | 'urgent' | 'routine' };
  const waiting: { rows: Waiting[]; source: 'desk' | 'server' | 'device'; loading: boolean; error: string | null } = deskQueue.items
    ? { rows: deskQueue.items.map((w) => ({ acuity: w.priority === 'stat' ? 'emergency' : w.priority === 'urgent' ? 'urgent' : 'routine' })), source: 'desk', loading: deskQueue.loading, error: null }
    : preQueue.items
      ? { rows: preQueue.items.map((e) => ({ acuity: (e.latestVitals?.acuity ?? e.preconsult.triageAcuity) as Waiting['acuity'] })), source: 'server', loading: preQueue.loading, error: null }
      : {
          rows: offlineDb.getPreconsultQueue().map((q) => ({ acuity: q.triageAcuity })),
          source: 'device',
          loading: false,
          error: deskQueue.loadError ?? preQueue.loadError,
        };

  // Visits today: only encounters dated today (never "all encounters" when there are none today).
  const today = new Date().toISOString().split('T')[0];
  const todayEncounters = encounters.filter((e) => (e.date ?? '').slice(0, 10) === today).length;

  const totalBeds = beds.length;
  const occupiedBeds = beds.filter((b) => b.status === 'occupied').length;
  const occupancyRate = totalBeds > 0 ? Math.round((occupiedBeds / totalBeds) * 100) : 0;

  const activeShifts = shifts.filter((s) => s.status === 'active').length;
  const scheduledShifts = shifts.filter((s) => s.status === 'scheduled').length;

  const urgentAlerts = alerts.filter((a) => a.severity === 'critical' || a.severity === 'high');
  const alertsPg = usePagination(urgentAlerts, { pageSize: 10 });

  const emergencyTriageCount = waiting.rows.filter((q) => q.acuity === 'emergency').length;
  const urgentTriageCount = waiting.rows.filter((q) => q.acuity === 'urgent').length;
  const routineTriageCount = waiting.rows.filter((q) => q.acuity === 'routine').length;

  // Shortcuts to the admin screens the original overview linked to, shown only when this account may open them.
  let myRoles: AppRole[] = [];
  try { myRoles = useAuth().roles; } catch { myRoles = []; }
  /** Navigation only to screens this account may open; otherwise the tile/button is not clickable (or not shown). */
  const go = (tab: string): (() => void) | undefined =>
    onSelectTab && myRoles.length > 0 && canSeeTab(myRoles, tab) ? () => onSelectTab(tab) : undefined;
  const waitingHint = waiting.loading
    ? tr('Loading…', 'Chargement…')
    : waiting.source === 'desk'
      ? tr('Triage desk queue (server)', 'File du poste de triage (serveur)')
      : waiting.source === 'server'
        ? tr('Triage queue (server)', 'File de triage (serveur)')
        : tr('Triage queue on this device', 'File de triage sur cet appareil');
  const shortcuts = [
    { tab: 'facility-settings', label: tr('Facility settings', 'Paramètres de l’établissement'), hint: tr('Departments, beds, hours and numbering', 'Services, lits, horaires et numérotation') },
    { tab: 'admin-hub', label: tr('Onboarding and setup', 'Mise en service'), hint: tr('Set up a facility step by step', 'Configurer un établissement étape par étape') },
    { tab: 'hr-management', label: tr('Staff records', 'Dossiers du personnel'), hint: tr('Staff, rosters, leave and licences', 'Personnel, plannings, congés et licences') },
    { tab: 'pricing-ledger', label: tr('Tariffs and accounting', 'Tarifs et comptabilité'), hint: tr('Price schedules and journal entries', 'Grilles tarifaires et écritures') },
    { tab: 'sync', label: tr('Sync queue', 'File de synchronisation'), hint: tr('Records waiting to reach the server', 'Enregistrements en attente d’envoi') },
    { tab: 'platform-admin', label: tr('Platform console', 'Console de la plateforme'), hint: tr('All hospitals on the platform', 'Tous les hôpitaux de la plateforme') },
  ].filter((sc) => myRoles.length === 0 ? false : canSeeTab(myRoles, sc.tab));

  const dateLine = new Date().toLocaleDateString(language === 'fr' ? 'fr-FR' : 'en-GB', {
    weekday: 'long', year: 'numeric', month: 'long', day: 'numeric',
  });
  const barTone = (percent: number) => (percent > 90 ? 'bg-red-600' : percent > 75 ? 'bg-amber-500' : 'bg-emerald-600');

  return (
    <Page>
      <PageHeader
        title={tr('Facility overview', "Vue d'ensemble")}
        subtitle={dateLine.charAt(0).toUpperCase() + dateLine.slice(1)}
        actions={onOpenEmergencyModal ? (
          <Button tone="danger" onClick={onOpenEmergencyModal}>{tr('Send emergency alert', "Envoyer une alerte d'urgence")}</Button>
        ) : undefined}
      />

      {remoteWards.loadError && (
        <div role="alert" className="rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">
          {tr(
            `Server ward board unavailable (${remoteWards.loadError}). Showing the copy saved on this device.`,
            `Tableau des services du serveur indisponible (${remoteWards.loadError}). Affichage de la copie enregistrée sur cet appareil.`,
          )}
        </div>
      )}

      {waiting.error && (
        <div role="alert" className="rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">
          {tr(
            `Server queue unavailable (${waiting.error}). Showing the copy saved on this device.`,
            `File du serveur indisponible (${waiting.error}). Affichage de la copie enregistrée sur cet appareil.`,
          )}
        </div>
      )}

      <StatGrid>
        <StatTile
          label={tr('Bed occupancy', 'Occupation des lits')}
          value={`${occupancyRate}%`}
          hint={tr(`${occupiedBeds} of ${totalBeds} beds`, `${occupiedBeds} sur ${totalBeds} lits`)}
          tone={occupancyRate > 90 ? 'danger' : occupancyRate > 70 ? 'warn' : 'neutral'}
          onClick={go('ipd')}
          testId="overview-tile-beds"
        />
        <StatTile
          label={tr('Staff on duty', 'Personnel en poste')}
          value={activeShifts}
          hint={tr(`${scheduledShifts} scheduled`, `${scheduledShifts} planifiés`)}
          onClick={go('scheduling')}
          testId="overview-tile-staff"
        />
        <StatTile
          label={tr('Visits today', "Consultations aujourd'hui")}
          value={todayEncounters}
          hint={tr('Recorded on this device', 'Enregistrées sur cet appareil')}
          onClick={go('consult')}
          testId="overview-tile-visits"
        />
        <StatTile
          label={tr('Patients waiting', 'Patients en attente')}
          value={waiting.loading ? '…' : waiting.rows.length}
          hint={emergencyTriageCount > 0 ? `${tr(`${emergencyTriageCount} emergency`, `${emergencyTriageCount} en urgence`)} · ${waitingHint}` : waitingHint}
          tone={emergencyTriageCount > 0 ? 'danger' : 'neutral'}
          onClick={go('triage')}
          testId="overview-tile-waiting"
        />
        <StatTile
          label={tr('Urgent health alerts', 'Alertes sanitaires urgentes')}
          value={urgentAlerts.length}
          tone={urgentAlerts.length > 0 ? 'danger' : 'neutral'}
          onClick={go('alerts')}
          testId="overview-tile-alerts"
        />
      </StatGrid>

      {shortcuts.length > 0 && (
        <Panel title={tr('Quick access', 'Accès rapide')}>
          <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 gap-2">
            {shortcuts.map((sc) => (
              <button
                key={sc.tab}
                type="button"
                data-testid={`overview-shortcut-${sc.tab}`}
                onClick={go(sc.tab)}
                className="min-h-14 px-3 py-2 rounded-xl border border-slate-200/80 bg-white/70 hover:bg-white hover:border-teal-700 text-left transition-colors cursor-pointer"
              >
                <span className="block text-sm font-medium text-slate-900">{sc.label}</span>
                <span className="block text-xs text-slate-500">{sc.hint}</span>
              </button>
            ))}
          </div>
        </Panel>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6 items-start">
        <Panel
          className="lg:col-span-2"
          title={tr('Ward occupancy', 'Occupation des services')}
          actions={go('ipd') && <Button tone="plain" size="sm" onClick={go('ipd')}>{tr('Open wards', 'Ouvrir les services')}</Button>}
        >
          {wards.length === 0 ? (
            <p className="text-sm text-slate-500">{tr('No wards yet.', 'Aucun service pour le moment.')}</p>
          ) : (
            <ul className="space-y-4">
              {wards.map((ward) => {
                const wardBeds = beds.filter((b) => b.wardId === ward.id);
                const occupied = wardBeds.filter((b) => b.status === 'occupied').length;
                const percent = wardBeds.length > 0 ? Math.round((occupied / wardBeds.length) * 100) : 0;

                return (
                  <li key={ward.id} className="space-y-1.5">
                    <div className="flex items-baseline justify-between gap-3 text-sm">
                      <span className="font-medium text-slate-900 min-w-0 break-words">{ward.name}</span>
                      <span className="shrink-0 text-slate-600 tabular-nums">
                        {tr(`${occupied} of ${wardBeds.length} beds`, `${occupied} sur ${wardBeds.length} lits`)} · {percent}%
                      </span>
                    </div>
                    <div className="w-full h-2 rounded-full bg-slate-200/70 overflow-hidden" aria-hidden="true">
                      <div className={`h-full rounded-full ${barTone(percent)}`} style={{ width: `${percent}%` }} />
                    </div>
                  </li>
                );
              })}
            </ul>
          )}
        </Panel>

        <Panel
          title={tr('Patients waiting', 'Patients en attente')}
          actions={go('triage') && <Button tone="plain" size="sm" onClick={go('triage')}>{tr('Open triage', 'Ouvrir le triage')}</Button>}
        >
          <ul className="divide-y divide-slate-200/70 text-sm">
            <li className="min-h-11 flex items-center justify-between gap-3">
              <Badge tone="danger">{tr('Emergency', 'Urgence vitale')}</Badge>
              <span className="text-base font-semibold text-slate-900 tabular-nums">{emergencyTriageCount}</span>
            </li>
            <li className="min-h-11 flex items-center justify-between gap-3">
              <Badge tone="warn">{tr('Urgent', 'Urgent')}</Badge>
              <span className="text-base font-semibold text-slate-900 tabular-nums">{urgentTriageCount}</span>
            </li>
            <li className="min-h-11 flex items-center justify-between gap-3">
              <Badge tone="ok">{tr('Routine', 'Courant')}</Badge>
              <span className="text-base font-semibold text-slate-900 tabular-nums">{routineTriageCount}</span>
            </li>
          </ul>
        </Panel>
      </div>

      <Panel
        title={tr(`Urgent health alerts (${urgentAlerts.length})`, `Alertes sanitaires urgentes (${urgentAlerts.length})`)}
        actions={go('alerts') && <Button tone="plain" size="sm" onClick={go('alerts')}>{tr('View all alerts', 'Voir toutes les alertes')}</Button>}
      >
        {urgentAlerts.length === 0 ? (
          <p className="text-sm text-slate-500">{tr('No urgent alerts.', 'Aucune alerte urgente.')}</p>
        ) : (
          <ul className="divide-y divide-slate-200/70">
            {alertsPg.pageItems.map((alert) => {
              const body = (
                <>
                  <Badge tone={alert.severity === 'critical' ? 'danger' : 'warn'} className="mt-0.5 shrink-0">
                    {alert.severity === 'critical' ? tr('Critical', 'Critique') : tr('High', 'Élevée')}
                  </Badge>
                  <span className="min-w-0 flex-1">
                    <span className="block text-sm font-medium text-slate-900">{alert.title}</span>
                    <span className="block text-sm text-slate-600 line-clamp-2">{alert.description}</span>
                  </span>
                  <span className="shrink-0 text-xs text-slate-500 tabular-nums whitespace-nowrap">{alert.publishedDate}</span>
                </>
              );
              const openAlerts = go('alerts');
              return (
                <li key={alert.id}>
                  {openAlerts ? (
                    <button type="button" onClick={openAlerts} className="w-full text-left py-3 flex items-start gap-3 cursor-pointer rounded-lg hover:bg-white/60">
                      {body}
                    </button>
                  ) : (
                    <div className="w-full py-3 flex items-start gap-3">{body}</div>
                  )}
                </li>
              );
            })}
          </ul>
        )}
        <Pagination {...alertsPg.bar} language={language} />
      </Panel>
    </Page>
  );
};
