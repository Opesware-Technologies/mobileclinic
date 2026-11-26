/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Specialized User-Type Dashboards & Executive Command Strips:
 * - RadiographerDashboard (dash-radiographer)
 * - ResearchDashboard (dash-research)
 * - PartnerDashboard (dash-partner)
 * - PlatformExecutiveAnalytics (embedded in SaasPlatformAdmin overview)
 * - PatientCommandStrip (embedded in PatientPortal)
 * Clinical-blue & frosted-glass design language; all metrics computed from real local/live records.
 * Developed by Opes Health Systems
 */
import React from 'react';
import {
  ScanLine,
  ScanSearch,
  TestTube2,
  CheckCircle2,
  Clock,
  Activity,
  Microscope,
  DatabaseZap,
  ShieldCheck,
  FileSpreadsheet,
  Network,
  KeyRound,
  RefreshCw,
  Rocket,
  Coins,
  Puzzle,
  ScrollText,
  Server,
  Building2,
  CreditCard,
  QrCode,
  ClipboardPlus,
  HeartPulse,
  CalendarCheck,
  Wallet,
  ShieldAlert,
  AlertTriangle,
} from 'lucide-react';
import { offlineDb } from '../../db/offlineSqlEngine';
import { createDiagnosticsApi } from '../../api/diagnosticsApi';
import { createResearchExportsApi } from '../../api/researchExportsApi';
import { createResearchOpsApi } from '../../api/researchOpsApi';
import { createInteropPartnersApi } from '../../api/interopPartnersApi';
import { createIntegrationGatewayApi } from '../../api/integrationGatewayApi';
import { StatGrid, StatTile } from '../ui/StatGrid';
import { DashboardShell, Widget, PAGE, pageCount, listCount, type DashboardProps, type Tone, type WidgetValue } from './kit';
import {
  RadialGaugeCard,
  TrendChartCard,
  DistributionBarCard,
  QuickActionStrip,
  type QuickActionItem,
} from './analytics';
import { dt } from '../../i18n/dashboards';
import type { ClinicalEncounter, RadiologyStudy, TenantHospital } from '../../types/index';

const simpleCount = (count: number, sub?: string, tone?: Tone): WidgetValue => ({
  count,
  sub,
  tone,
});

/* -------------------------------------------------------------------------- */
/* 1. Radiographer Dashboard (dash-radiographer)                              */
/* -------------------------------------------------------------------------- */

export const RadiographerDashboard: React.FC<DashboardProps> = ({ language, onNavigate, onQuickView }) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);

  const studies = offlineDb.getRadiologyStudies();
  const patientsById = new Map(offlineDb.getPatients().map((p) => [p.id, p]));
  const ordered = studies.filter((s) => s.status === 'ordered');
  const performed = studies.filter((s) => s.status === 'performed');
  const reported = studies.filter((s) => s.status === 'interpreted' || s.status === 'completed');
  const rejected = studies.filter((s) => s.status === 'rejected');
  const completionPct = studies.length > 0 ? Math.round((reported.length / studies.length) * 100) : 100;

  const modalityCounts = [
    { label: 'X-Ray', primary: studies.filter((s) => s.type === 'xray').length },
    { label: tr('Ultrasound', 'Écho'), primary: studies.filter((s) => s.type === 'ultrasound').length },
    { label: 'CT', primary: studies.filter((s) => s.type === 'ct').length },
    { label: 'MRI', primary: studies.filter((s) => s.type === 'mri').length },
  ];

  const quickActions: QuickActionItem[] = [
    { id: 'rad-wl', label: tr('Radiology Worklist', 'Liste de radiologie'), tab: 'radiology', icon: ScanSearch, primary: true },
    { id: 'img-desk', label: tr('Imaging Desk', 'Poste imagerie'), tab: 'desk-imaging', icon: ScanLine },
    { id: 'lab-img', label: tr('Lab & Imaging', 'Labo et imagerie'), tab: 'lab', icon: TestTube2 },
  ];

  const studyLabel = (patientId: string, bodyPart: string) => {
    const p = patientsById.get(patientId);
    return p ? `${p.fullName} · ${bodyPart}` : bodyPart;
  };

  return (
    <DashboardShell
      title={dt(language, 'Radiographer dashboard')}
      subtitle={tr('Imaging acquisition queue, modality workload, and report turnaround.', 'File d’acquisition, charge par modalité et délais d’interprétation.')}
      badge={tr('Medical Imaging', 'Imagerie médicale')}
      language={language}
      testId="dash-radiographer"
      kpiBar={
        <StatGrid className="xl:grid-cols-4">
          <StatTile
            testId="kpi-rad-ordered"
            label={tr('Studies to perform', 'Examens à réaliser')}
            value={ordered.length}
            hint={tr('Ordered acquisition queue', 'File d’acquisition prescrite')}
            icon={ScanLine}
            tone={ordered.length > 5 ? 'warn' : 'info'}
            onClick={() => onNavigate?.('desk-imaging')}
          />
          <StatTile
            testId="kpi-rad-performed"
            label={tr('Awaiting reading', 'En attente de lecture')}
            value={performed.length}
            hint={tr('Performed, pending report', 'Réalisés, à interpréter')}
            icon={Clock}
            tone={performed.length > 3 ? 'warn' : 'ok'}
            onClick={() => onNavigate?.('radiology')}
          />
          <StatTile
            testId="kpi-rad-reported"
            label={tr('Signed reports', 'Comptes rendus validés')}
            value={reported.length}
            hint={tr(`${completionPct}% of ${studies.length} studies`, `${completionPct}% sur ${studies.length} examens`)}
            icon={CheckCircle2}
            tone="ok"
            onClick={() => onNavigate?.('radiology')}
          />
          <StatTile
            testId="kpi-rad-rejected"
            label={tr('Rejected / repeat', 'Rejetés / à reprendre')}
            value={rejected.length}
            hint={tr('Quality assurance retakes', 'Contrôle qualité imagerie')}
            icon={AlertTriangle}
            tone={rejected.length > 0 ? 'danger' : 'ok'}
            onClick={() => onNavigate?.('radiology')}
          />
        </StatGrid>
      }
      quickActions={<QuickActionStrip actions={quickActions} onNavigate={onNavigate} />}
      analytics={
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
          <div className="lg:col-span-4">
            <RadialGaugeCard
              title={tr('Reporting Completion', 'Taux d’interprétation')}
              subtitle={tr('Reported vs total studies', 'Interprétés sur total examens')}
              valuePct={completionPct}
              caption={tr(`${reported.length} of ${studies.length} studies reported`, `${reported.length} sur ${studies.length} examens interprétés`)}
              tone={completionPct >= 75 ? 'ok' : completionPct >= 45 ? 'warn' : 'danger'}
              icon={CheckCircle2}
              language={language}
              onClick={onNavigate ? () => onNavigate('radiology') : undefined}
            />
          </div>
          <div className="lg:col-span-4">
            <DistributionBarCard
              title={tr('Study Pipeline', 'Pipeline des examens')}
              subtitle={tr('Live status across modalities', 'Statut en direct par étape')}
              icon={Activity}
              segments={[
                { label: tr('Ordered (To Acquire)', 'Prescrits (à réaliser)'), count: ordered.length, tone: ordered.length > 4 ? 'warn' : 'blue' },
                { label: tr('Performed (Awaiting Report)', 'Réalisés (à interpréter)'), count: performed.length, tone: performed.length > 3 ? 'warn' : 'blue' },
                { label: tr('Reported / Completed', 'Interprétés / terminés'), count: reported.length, tone: 'ok' },
                { label: tr('Rejected / Repeat', 'Rejetés / à reprendre'), count: rejected.length, tone: rejected.length > 0 ? 'danger' : 'ok' },
              ]}
            />
          </div>
          <div className="lg:col-span-4">
            <TrendChartCard
              title={tr('Workload by Modality', 'Volume par modalité')}
              subtitle={tr('Active imaging orders', 'Examens d’imagerie enregistrés')}
              data={modalityCounts}
              variant="bar"
              primaryName={tr('Studies', 'Examens')}
              icon={ScanLine}
            />
          </div>
        </div>
      }
    >
      <Widget
        title={dt(language, 'Studies to perform')}
        icon={ScanLine}
        tab="desk-imaging"
        testId="rad-to-perform"
        onNavigate={onNavigate}
        onQuickView={onQuickView}
        language={language}
        spec={{
          module: 'diagnostics',
          server: async (c) => {
            const pg = await createDiagnosticsApi(c).listRadiologyStudies({ limit: PAGE });
            const xs = pg.items.filter((s) => s.status === 'ordered');
            return {
              ...listCount(xs, (s) => ({ id: s.id, label: s.bodyPart, detail: s.status, quickViewKind: 'generic' }), xs.length > 5 ? 'warn' : 'normal'),
              more: !!pg.nextCursor,
            };
          },
          offline: () =>
            listCount(
              ordered,
              (s: RadiologyStudy) => ({
                id: s.id,
                label: studyLabel(s.patientId, s.bodyPart),
                detail: `${s.type.toUpperCase()} · ${s.orderedAt.slice(0, 10)}`,
                quickViewKind: 'generic',
              }),
              ordered.length > 5 ? 'warn' : 'normal',
            ),
        }}
      />
      <Widget
        title={dt(language, 'Studies to report')}
        icon={Clock}
        tab="radiology"
        testId="rad-to-report"
        onNavigate={onNavigate}
        onQuickView={onQuickView}
        language={language}
        spec={{
          module: 'diagnostics',
          server: async (c) => {
            const pg = await createDiagnosticsApi(c).listRadiologyStudies({ limit: PAGE });
            const xs = pg.items.filter((s) => s.status === 'performed');
            return {
              ...listCount(xs, (s) => ({ id: s.id, label: s.bodyPart, detail: s.status, quickViewKind: 'generic' }), xs.length > 3 ? 'warn' : 'normal'),
              more: !!pg.nextCursor,
            };
          },
          offline: () =>
            listCount(
              performed,
              (s: RadiologyStudy) => ({
                id: s.id,
                label: studyLabel(s.patientId, s.bodyPart),
                detail: `${s.type.toUpperCase()} · ${tr('Ready for reading', 'Prêt pour lecture')}`,
                quickViewKind: 'generic',
              }),
              performed.length > 3 ? 'warn' : 'normal',
            ),
        }}
      />
      <Widget
        title={tr('Completed & signed reports', 'Comptes rendus validés')}
        icon={CheckCircle2}
        tab="radiology"
        testId="rad-completed"
        onNavigate={onNavigate}
        onQuickView={onQuickView}
        language={language}
        spec={{
          module: 'diagnostics',
          server: async (c) => {
            const pg = await createDiagnosticsApi(c).listRadiologyStudies({ limit: PAGE });
            const xs = pg.items.filter((s) => s.status === 'interpreted' || s.status === 'completed');
            return {
              ...listCount(xs, (s) => ({ id: s.id, label: s.bodyPart, detail: s.status, quickViewKind: 'generic' })),
              more: !!pg.nextCursor,
            };
          },
          offline: () =>
            listCount(reported, (s: RadiologyStudy) => ({
              id: s.id,
              label: studyLabel(s.patientId, s.bodyPart),
              detail: s.interpretation ? s.interpretation.slice(0, 48) : s.type.toUpperCase(),
              quickViewKind: 'generic',
            })),
        }}
      />
    </DashboardShell>
  );
};

/* -------------------------------------------------------------------------- */
/* 2. Research Officer Dashboard (dash-research)                              */
/* -------------------------------------------------------------------------- */

export const ResearchDashboard: React.FC<DashboardProps> = ({ language, onNavigate, onQuickView }) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);

  const patients = offlineDb.getPatients();
  const encounters = offlineDb.getEncounters();
  const labOrders = offlineDb.getLabOrders();
  const inventory = offlineDb.getInventory();
  const pipelines = offlineDb.getDeidentificationPipelines();
  const activePipelines = pipelines.filter((pl) => Object.values(pl.standardRules).some(Boolean)).length;
  const scrubLogs = offlineDb.getScrubbingLogs();
  const passedScrubs = scrubLogs.filter((l) => l.zeroPhiAttested).length;
  const safeHarborPct =
    scrubLogs.length > 0
      ? Math.round((passedScrubs / scrubLogs.length) * 100)
      : pipelines.length > 0
        ? Math.round((activePipelines / pipelines.length) * 100)
        : 0;
  const totalRecords = patients.length + encounters.length + labOrders.length + inventory.length;

  const datasetBars = [
    { label: tr('Patients', 'Patients'), primary: patients.length },
    { label: tr('Encounters', 'Consult.'), primary: encounters.length },
    { label: tr('Labs', 'Labos'), primary: labOrders.length },
    { label: tr('Med Lots', 'Lots Méd.'), primary: inventory.length },
  ];

  const quickActions: QuickActionItem[] = [
    { id: 'deid-exp', label: tr('De-Identified Exports', 'Exports dé-identifiés'), tab: 'deid-exports', icon: FileSpreadsheet, primary: true },
    { id: 'pharm-data', label: tr('Pharmacy Data Engine', 'Moteur données pharmacie'), tab: 'pharmacy-data-engine', icon: DatabaseZap },
  ];

  return (
    <DashboardShell
      title={dt(language, 'Research dashboard')}
      subtitle={tr('Safe Harbor de-identified cohorts, pharmacy analytics, and ethical export governance.', 'Cohortes dé-identifiées Safe Harbor, analyses pharmacie et gouvernance des exports.')}
      badge={tr('Safe Harbor Research', 'Recherche Safe Harbor')}
      language={language}
      testId="dash-research"
      kpiBar={
        <StatGrid className="xl:grid-cols-4">
          <StatTile
            testId="kpi-res-cohorts"
            label={tr('Eligible cohorts', 'Cohortes éligibles')}
            value={patients.length}
            hint={tr('SHA-256 pseudonymised profiles', 'Profils pseudonymisés SHA-256')}
            icon={Microscope}
            tone="info"
            onClick={() => onNavigate?.('deid-exports')}
          />
          <StatTile
            testId="kpi-res-encounters"
            label={tr('Clinical series', 'Séries cliniques')}
            value={encounters.length}
            hint={tr(`${labOrders.length} lab observations linked`, `${labOrders.length} observations labo liées`)}
            icon={FileSpreadsheet}
            tone="ok"
            onClick={() => onNavigate?.('deid-exports')}
          />
          <StatTile
            testId="kpi-res-pipelines"
            label={tr('Active de-ID pipelines', 'Pipelines dé-ID actifs')}
            value={`${activePipelines}/${pipelines.length}`}
            hint={tr(`${scrubLogs.length} scrubbing audit runs`, `${scrubLogs.length} journaux d’anonymisation`)}
            icon={ShieldCheck}
            tone={safeHarborPct >= 90 ? 'ok' : 'warn'}
            onClick={() => onNavigate?.('deid-exports')}
          />
          <StatTile
            testId="kpi-res-pharmacy"
            label={tr('Pharmacy dataset lots', 'Lots données pharmacie')}
            value={inventory.length}
            hint={tr('FEFO consumption signals', 'Signaux de consommation FEFO')}
            icon={DatabaseZap}
            tone="neutral"
            onClick={() => onNavigate?.('pharmacy-data-engine')}
          />
        </StatGrid>
      }
      quickActions={<QuickActionStrip actions={quickActions} onNavigate={onNavigate} />}
      analytics={
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
          <div className="lg:col-span-4">
            <RadialGaugeCard
              title={tr('Safe Harbor De-ID Readiness', 'Conformité dé-identification')}
              subtitle={tr('Verified scrub runs & active pipelines', 'Pipelines actifs et audits vérifiés')}
              valuePct={safeHarborPct}
              caption={tr(`${totalRecords.toLocaleString()} eligible de-identified records`, `${totalRecords.toLocaleString()} enregistrements éligibles`)}
              tone={safeHarborPct >= 90 ? 'ok' : safeHarborPct >= 60 ? 'warn' : 'danger'}
              icon={ShieldCheck}
              language={language}
              onClick={onNavigate ? () => onNavigate('deid-exports') : undefined}
            />
          </div>
          <div className="lg:col-span-4">
            <DistributionBarCard
              title={tr('Cohort Dataset Composition', 'Composition des cohortes')}
              subtitle={tr('Structured clinical & pharmacy tables', 'Tables cliniques et pharmacie structurées')}
              icon={Microscope}
              segments={[
                { label: tr('De-ID Patient Profiles', 'Profils patients anonymisés'), count: patients.length, tone: 'blue' },
                { label: tr('Clinical Encounters', 'Consultations cliniques'), count: encounters.length, tone: 'ok' },
                { label: tr('Laboratory Observations', 'Résultats de laboratoire'), count: labOrders.length, tone: 'blue' },
                { label: tr('Pharmacy Dispensing Lots', 'Lots de dispensation pharmacie'), count: inventory.length, tone: 'ok' },
              ]}
            />
          </div>
          <div className="lg:col-span-4">
            <TrendChartCard
              title={tr('Exportable Volume by Domain', 'Volume exportable par domaine')}
              subtitle={tr('Available records in tenant store', 'Enregistrements disponibles')}
              data={datasetBars}
              variant="bar"
              primaryName={tr('Records', 'Enregistrements')}
              icon={DatabaseZap}
            />
          </div>
        </div>
      }
    >
      <Widget
        title={tr('Eligible patient cohorts', 'Cohortes patients éligibles')}
        icon={Microscope}
        tab="deid-exports"
        testId="research-cohorts"
        onNavigate={onNavigate}
        onQuickView={onQuickView}
        language={language}
        spec={{
          module: 'research_ctms',
          server: async (c) =>
            pageCount(await createResearchOpsApi(c).listAgreements({ limit: PAGE }), (a) => ({
              id: a.id,
              label: a.facilityName || a.facilityCode || a.facilityId,
              detail: a.status,
              tone: a.status === 'active' ? undefined : 'warn',
            })),
          offline: () =>
            simpleCount(
              patients.length,
              tr('Ready for SHA-256 pseudonymised CSV / NDJSON export', 'Prêt pour export CSV / NDJSON pseudonymisé SHA-256'),
            ),
        }}
      />
      <Widget
        title={tr('Clinical encounter series', 'Séries de consultations')}
        icon={FileSpreadsheet}
        tab="deid-exports"
        testId="research-encounters"
        onNavigate={onNavigate}
        onQuickView={onQuickView}
        language={language}
        spec={{
          module: 'research_ctms',
          server: async (c) =>
            pageCount(await createResearchExportsApi(c).listPharmacyExports(), (j) => ({
              id: j.id,
              label: j.irbProtocol || j.exportCategory,
              detail: `${j.recordCount} · ${j.status}`,
              tone: j.status === 'failed' ? 'warn' : undefined,
            })),
          offline: () =>
            simpleCount(
              encounters.length,
              tr('Diagnoses, vitals & therapeutic regimens without PII', 'Diagnostics, constantes et schémas thérapeutiques sans PII'),
            ),
        }}
      />
      <Widget
        title={tr('Pharmacy market & stock lots', 'Lots pharmacie et dispensation')}
        icon={DatabaseZap}
        tab="pharmacy-data-engine"
        testId="research-pharmacy"
        onNavigate={onNavigate}
        onQuickView={onQuickView}
        language={language}
        spec={{
          module: 'research_ctms',
          server: async (c) => {
            const pg = await createResearchExportsApi(c).listPharmacyExports();
            const attested = pg.items.filter((j) => j.zeroPhiAttested);
            return listCount(
              attested,
              (j) => ({
                id: j.id,
                label: j.exportCategory,
                detail: `${j.recordCount} · zero-PHI`,
                tone: j.status === 'failed' ? 'warn' : undefined,
              }),
            );
          },
          offline: () =>
            simpleCount(
              inventory.length,
              tr('Aggregated consumption & FEFO supply signals', 'Signaux agrégés de consommation et FEFO'),
            ),
        }}
      />
    </DashboardShell>
  );
};

/* -------------------------------------------------------------------------- */
/* 3. FHIR Partner Dashboard (dash-partner)                                   */
/* -------------------------------------------------------------------------- */

export const PartnerDashboard: React.FC<DashboardProps> = ({ language, onNavigate, onQuickView }) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);

  const patients = offlineDb.getPatients();
  const encounters = offlineDb.getEncounters();
  const labOrders = offlineDb.getLabOrders();
  const invoices = offlineDb.getInvoices();
  const syncQueue = offlineDb.getSyncQueue();
  const gatewayNodes = offlineDb.getGatewayNodes();
  const activeNodes = gatewayNodes.filter((n) => n.status === 'healthy').length;
  const deadLetters = offlineDb.getFhirDeadLetters();
  const syncedCount = syncQueue.filter((q) => q.status === 'synced').length;
  const pendingCount = syncQueue.filter((q) => q.status !== 'synced').length;
  const syncHealthPct = syncQueue.length > 0 ? Math.round((syncedCount / syncQueue.length) * 100) : 100;

  const fhirResourceData = [
    { label: 'Patient', primary: patients.length },
    { label: 'Encounter', primary: encounters.length },
    { label: 'Diagnostic', primary: labOrders.length },
    { label: 'Invoice', primary: invoices.length },
  ];

  const quickActions: QuickActionItem[] = [
    { id: 'fhir-gw', label: tr('Open FHIR R4 Gateway', 'Ouvrir passerelle FHIR R4'), tab: 'gateway', icon: Network, primary: true },
  ];

  return (
    <DashboardShell
      title={dt(language, 'Interoperability dashboard')}
      subtitle={tr('SMART on FHIR R4 resource availability, OAuth 2.0 client scopes, and outbound sync status.', 'Disponibilité des ressources FHIR R4, scopes SMART OAuth 2.0 et état de synchronisation.')}
      badge={tr('SMART on FHIR R4', 'SMART on FHIR R4')}
      language={language}
      testId="dash-partner"
      kpiBar={
        <StatGrid className="xl:grid-cols-4">
          <StatTile
            testId="kpi-part-nodes"
            label={tr('Connected FHIR nodes', 'Nœuds FHIR connectés')}
            value={`${activeNodes}/${gatewayNodes.length}`}
            hint={tr('Active integration endpoints', 'Points de terminaison actifs')}
            icon={Network}
            tone={activeNodes > 0 ? 'ok' : 'warn'}
            onClick={() => onNavigate?.('gateway')}
          />
          <StatTile
            testId="kpi-part-bundles"
            label={tr('FHIR Patient bundles', 'Bundles Patient FHIR')}
            value={patients.length}
            hint={tr(`${encounters.length} encounters · ${labOrders.length} labs`, `${encounters.length} consult. · ${labOrders.length} labos`)}
            icon={KeyRound}
            tone="info"
            onClick={() => onNavigate?.('gateway')}
          />
          <StatTile
            testId="kpi-part-sync"
            label={tr('Outbox sync health', 'Santé synchro sortante')}
            value={`${syncHealthPct}%`}
            hint={tr(`${pendingCount} pending envelopes`, `${pendingCount} enveloppes en attente`)}
            icon={RefreshCw}
            tone={syncHealthPct >= 85 ? 'ok' : 'warn'}
            onClick={() => onNavigate?.('gateway')}
          />
          <StatTile
            testId="kpi-part-dlq"
            label={tr('Dead-letter payloads', 'Messages en échec (DLQ)')}
            value={deadLetters.length}
            hint={tr('Failed webhook / FHIR retries', 'Échecs webhook / FHIR')}
            icon={AlertTriangle}
            tone={deadLetters.length > 0 ? 'danger' : 'ok'}
            onClick={() => onNavigate?.('gateway')}
          />
        </StatGrid>
      }
      quickActions={<QuickActionStrip actions={quickActions} onNavigate={onNavigate} />}
      analytics={
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
          <div className="lg:col-span-4">
            <RadialGaugeCard
              title={tr('FHIR Outbox Sync Health', 'Santé synchro FHIR')}
              subtitle={tr('Delivered vs queued outbound payloads', 'Livrés sur total file sortante')}
              valuePct={syncHealthPct}
              caption={tr(`${syncedCount} of ${syncQueue.length} sync envelopes confirmed`, `${syncedCount} sur ${syncQueue.length} enveloppes confirmées`)}
              tone={syncHealthPct >= 85 ? 'ok' : syncHealthPct >= 60 ? 'warn' : 'danger'}
              icon={RefreshCw}
              language={language}
              onClick={onNavigate ? () => onNavigate('gateway') : undefined}
            />
          </div>
          <div className="lg:col-span-4">
            <DistributionBarCard
              title={tr('Exposed FHIR R4 Resources', 'Ressources FHIR R4 exposées')}
              subtitle={tr('Scoped via system/*.read & patient/*.read', 'Autorisées via scopes SMART on FHIR')}
              icon={Network}
              segments={[
                { label: 'Patient', count: patients.length, tone: 'blue' },
                { label: 'Encounter', count: encounters.length, tone: 'ok' },
                { label: 'DiagnosticReport / Observation', count: labOrders.length, tone: 'blue' },
                { label: 'Claim / Invoice', count: invoices.length, tone: 'ok' },
              ]}
            />
          </div>
          <div className="lg:col-span-4">
            <TrendChartCard
              title={tr('Resource Counts by Profile', 'Volumes par profil FHIR')}
              subtitle={tr('Live tenant resource inventory', 'Inventaire en direct')}
              data={fhirResourceData}
              variant="bar"
              primaryName={tr('Resources', 'Ressources')}
              icon={KeyRound}
            />
          </div>
        </div>
      }
    >
      <Widget
        title={tr('FHIR R4 Patient bundles', 'Bundles Patient FHIR R4')}
        icon={Network}
        tab="gateway"
        testId="partner-patients"
        onNavigate={onNavigate}
        onQuickView={onQuickView}
        language={language}
        spec={{
          module: 'interop_partners',
          server: async (c) =>
            pageCount(await createInteropPartnersApi(c).listPartners({ limit: PAGE }), (pt) => ({
              id: pt.id,
              label: pt.name,
              detail: pt.protocol,
              tone: pt.active ? undefined : 'warn',
            })),
          offline: () => simpleCount(patients.length, tr('GET /api/v1/fhir/Patient · R4 JSON', 'GET /api/v1/fhir/Patient · JSON R4')),
        }}
      />
      <Widget
        title={tr('Configured gateway nodes', 'Nœuds passerelle configurés')}
        icon={KeyRound}
        tab="gateway"
        testId="partner-oauth"
        onNavigate={onNavigate}
        onQuickView={onQuickView}
        language={language}
        spec={{
          module: 'integration_gateway',
          server: async (c) =>
            listCount(await createIntegrationGatewayApi(c).listNodes(), (n) => ({
              id: n.id,
              label: n.name,
              detail: `${n.kind} · ${n.enabled ? 'enabled' : 'disabled'}`,
              tone: n.enabled ? undefined : 'warn',
            })),
          offline: () =>
            listCount(
              gatewayNodes,
              (n) => ({
                id: n.id,
                label: n.name,
                detail: `${n.role} · ${n.latencyMs}ms`,
                tone: n.status === 'offline' || n.status === 'degraded' ? 'warn' : undefined,
              }),
              deadLetters.length > 0 ? 'warn' : undefined,
            ),
        }}
      />
      <Widget
        title={tr('Pending sync envelopes', 'Enveloppes en attente')}
        icon={RefreshCw}
        tab="gateway"
        testId="partner-sync"
        onNavigate={onNavigate}
        onQuickView={onQuickView}
        language={language}
        spec={{
          module: 'integration_gateway',
          server: async (c) => {
            const nodes = await createIntegrationGatewayApi(c).listNodes();
            const disabled = nodes.filter((n) => !n.enabled);
            return listCount(
              disabled,
              (n) => ({ id: n.id, label: n.name, detail: n.kind, tone: 'warn' }),
              disabled.length > 0 ? 'warn' : undefined,
            );
          },
          offline: () => {
            const pending = syncQueue.filter((q) => q.status !== 'synced');
            return simpleCount(
              pending.length,
              pending.length === 0 ? tr('All outbound bundles up to date', 'Tous les flux sortants sont à jour') : tr('Awaiting acknowledgement', 'En attente d’accusé'),
              pending.length > 5 ? 'warn' : 'normal',
            );
          },
        }}
      />
    </DashboardShell>
  );
};

/* -------------------------------------------------------------------------- */
/* 4. Platform Operator Executive Analytics Strip (SaasPlatformAdmin)         */
/* -------------------------------------------------------------------------- */

export const PlatformExecutiveAnalytics: React.FC<{
  language: string;
  tenants: TenantHospital[];
  revenueByPlan: Array<{ plan: string; count: number; fee: number }>;
  onSelectTab: (tab: string) => void;
}> = ({ language, tenants, revenueByPlan, onSelectTab }) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);

  const total = tenants.length;
  const healthy = tenants.filter((t) => t.subscriptionStatus === 'active' || t.subscriptionStatus === 'trial').length;
  const healthPct = total > 0 ? Math.round((healthy / total) * 100) : 100;

  const hospitals = tenants.filter((t) => !t.facilityType || t.facilityType === 'hospital').length;
  const clinics = tenants.filter((t) => t.facilityType === 'clinic' || t.facilityType === 'health_centre').length;
  const pharmacies = tenants.filter((t) => t.facilityType === 'pharmacy').length;
  const diagnostics = tenants.filter((t) => t.facilityType === 'laboratory' || t.facilityType === 'imaging_centre').length;

  const planChartData =
    revenueByPlan.length > 0
      ? revenueByPlan.map((r) => ({
          label: r.plan.length > 10 ? `${r.plan.slice(0, 9)}…` : r.plan,
          primary: Math.round(r.fee / 1000),
        }))
      : [{ label: tr('No plans', 'Aucun'), primary: 0 }];

  const quickActions: QuickActionItem[] = [
    { id: 'plat-onboard', label: tr('Onboard Tenant', 'Intégrer établissement'), tab: 'tenant-onboarding', icon: Rocket, primary: true },
    { id: 'plat-pricing', label: tr('Plans & Pricing', 'Offres et tarifs'), tab: 'platform-pricing', icon: Coins },
    { id: 'plat-flags', label: tr('Feature Flags', 'Fonctionnalités'), tab: 'platform-features', icon: Puzzle },
    { id: 'plat-audit', label: tr('Audit Log', 'Journal d’audit'), tab: 'platform-audit', icon: ScrollText },
    { id: 'plat-rbac-audit', label: tr('Access Audit Log', 'Audit des accès'), tab: 'access-audit-log', icon: ShieldAlert },
  ];

  return (
    <div className="space-y-4">
      <QuickActionStrip actions={quickActions} onNavigate={onSelectTab} />

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <div className="lg:col-span-4">
          <RadialGaugeCard
            title={tr('Tenant Fleet Health', 'Santé du parc locataires')}
            subtitle={tr('Active & trial vs total facilities', 'Actifs et essai sur total')}
            valuePct={healthPct}
            caption={tr(`${healthy} of ${total} facilities in good standing`, `${healthy} sur ${total} établissements en règle`)}
            tone={healthPct >= 85 ? 'ok' : healthPct >= 65 ? 'warn' : 'danger'}
            icon={Building2}
            language={language}
            onClick={() => onSelectTab('platform-hospitals')}
          />
        </div>
        <div className="lg:col-span-4">
          <DistributionBarCard
            title={tr('Tenants by Facility Type', 'Répartition par type d’établissement')}
            subtitle={tr('Across hospitals, clinics, pharmacies & labs', 'Hôpitaux, cliniques, pharmacies et labos')}
            icon={Activity}
            segments={[
              { label: tr('Hospitals', 'Hôpitaux'), count: hospitals, tone: 'blue' },
              { label: tr('Clinics & Health Centres', 'Cliniques & centres de santé'), count: clinics, tone: 'ok' },
              { label: tr('Pharmacies', 'Pharmacies'), count: pharmacies, tone: 'blue' },
              { label: tr('Labs & Imaging Centres', 'Labos & centres d’imagerie'), count: diagnostics, tone: 'ok' },
            ]}
          />
        </div>
        <div className="lg:col-span-4">
          <TrendChartCard
            title={tr('Monthly Revenue by Plan', 'Revenu mensuel par formule')}
            subtitle={tr('Active subscriptions (k XAF)', 'Abonnements actifs (k XAF)')}
            data={planChartData}
            variant="bar"
            primaryName={tr('MRR (k XAF)', 'MRR (k XAF)')}
            valueSuffix="k"
            icon={CreditCard}
          />
        </div>
      </div>
    </div>
  );
};

/* -------------------------------------------------------------------------- */
/* 5. Patient Health Command Strip (PatientPortal)                            */
/* -------------------------------------------------------------------------- */

export const PatientCommandStrip: React.FC<{
  language: string;
  patientId: string;
  encounters: ClinicalEncounter[];
  onShowQr: () => void;
  onStartSelfCheckIn: () => void;
}> = ({ language, patientId, encounters, onShowQr, onStartSelfCheckIn }) => {
  const fr = language === 'fr';
  const tr = (en: string, frText: string) => (fr ? frText : en);

  const followUps = offlineDb.getFollowUps().filter((f) => f.patientId === patientId);
  const completedFollowUps = followUps.filter((f) => f.status === 'contacted' || f.status === 'resolved').length;
  const readinessPct = followUps.length > 0 ? Math.round((completedFollowUps / followUps.length) * 100) : 100;

  const invoices = offlineDb.getInvoices().filter((inv) => inv.patientId === patientId);
  const openBalanceXaf = invoices.reduce((sum, inv) => sum + Math.max(0, inv.balanceDue), 0);

  const latestEncounter = encounters[0];
  const vitals = latestEncounter?.vitals;
  const bpText = vitals?.systolicBp && vitals?.diastolicBp ? `${vitals.systolicBp}/${vitals.diastolicBp}` : '—';
  const hrText = vitals?.heartRate ? `${vitals.heartRate} bpm` : '—';
  const spo2Text = vitals?.spO2Percent ? `${vitals.spO2Percent}%` : '—';

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center gap-2" role="toolbar" aria-label={tr('Patient quick actions', 'Actions rapides patient')}>
        <button
          type="button"
          onClick={onShowQr}
          className="inline-flex items-center gap-2 min-h-10 px-3.5 rounded-xl bg-[#1d4f91] text-white text-sm font-medium hover:bg-[#173f75] transition-colors cursor-pointer"
        >
          <QrCode className="w-4 h-4 shrink-0" aria-hidden="true" />
          <span>{tr('My QR Health Card', 'Ma carte santé QR')}</span>
        </button>
        <button
          type="button"
          onClick={onStartSelfCheckIn}
          className="glass inline-flex items-center gap-2 min-h-10 px-3.5 rounded-xl text-sm font-medium text-slate-800 hover:border-[#1d4f91]/50 hover:text-[#1d4f91] transition-colors cursor-pointer"
        >
          <ClipboardPlus className="w-4 h-4 shrink-0 text-[#1d4f91]" aria-hidden="true" />
          <span>{tr('Self Check-In for Visit', 'Pré-enregistrement visite')}</span>
        </button>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
        <RadialGaugeCard
          title={tr('Care Plan Adherence', 'Suivi du plan de soins')}
          subtitle={tr('Confirmed & completed follow-ups', 'Rendez-vous confirmés et effectués')}
          valuePct={readinessPct}
          caption={
            followUps.length > 0
              ? tr(`${completedFollowUps} of ${followUps.length} follow-ups on track`, `${completedFollowUps} sur ${followUps.length} suivis à jour`)
              : tr('No overdue follow-ups', 'Aucun suivi en retard')
          }
          tone={readinessPct >= 80 ? 'ok' : readinessPct >= 50 ? 'warn' : 'danger'}
          icon={CalendarCheck}
          language={language}
        />

        <section className="glass rounded-2xl p-5 flex flex-col justify-between gap-3">
          <div className="flex items-start justify-between gap-2">
            <div>
              <h3 className="text-sm font-semibold text-slate-900">{tr('Latest Recorded Vitals', 'Dernières constantes')}</h3>
              <p className="text-xs text-slate-500 mt-0.5">
                {latestEncounter ? latestEncounter.date.slice(0, 10) : tr('No visit vitals yet', 'Aucune constante enregistrée')}
              </p>
            </div>
            <span aria-hidden="true" className="w-8 h-8 rounded-lg bg-[#1d4f91]/8 text-[#1d4f91] inline-flex items-center justify-center">
              <HeartPulse className="w-4 h-4" />
            </span>
          </div>
          <div className="grid grid-cols-3 gap-2 pt-1">
            <div className="rounded-xl bg-white/70 border border-slate-200/80 p-2.5">
              <div className="text-xs text-slate-500">BP</div>
              <div className="text-sm font-semibold text-slate-900 tabular-nums mt-0.5">{bpText}</div>
            </div>
            <div className="rounded-xl bg-white/70 border border-slate-200/80 p-2.5">
              <div className="text-xs text-slate-500">HR</div>
              <div className="text-sm font-semibold text-slate-900 tabular-nums mt-0.5">{hrText}</div>
            </div>
            <div className="rounded-xl bg-white/70 border border-slate-200/80 p-2.5">
              <div className="text-xs text-slate-500">SpO₂</div>
              <div className="text-sm font-semibold text-slate-900 tabular-nums mt-0.5">{spo2Text}</div>
            </div>
          </div>
        </section>

        <section className="glass rounded-2xl p-5 flex flex-col justify-between gap-3">
          <div className="flex items-start justify-between gap-2">
            <div>
              <h3 className="text-sm font-semibold text-slate-900">{tr('Visits & Account Balance', 'Visites et solde')}</h3>
              <p className="text-xs text-slate-500 mt-0.5">
                {tr(`${encounters.length} recorded clinic visit(s)`, `${encounters.length} visite(s) enregistrée(s)`)}
              </p>
            </div>
            <span aria-hidden="true" className="w-8 h-8 rounded-lg bg-[#1d4f91]/8 text-[#1d4f91] inline-flex items-center justify-center">
              <Wallet className="w-4 h-4" />
            </span>
          </div>
          <div className="space-y-1">
            <div className={`text-2xl font-bold tracking-tight tabular-nums ${openBalanceXaf > 0 ? 'text-amber-700' : 'text-emerald-700'}`}>
              {openBalanceXaf.toLocaleString()} XAF
            </div>
            <p className="text-xs text-slate-500">
              {openBalanceXaf > 0
                ? tr('Open balance payable via MTN MoMo or Orange Money', 'Solde ouvert payable via MTN MoMo ou Orange Money')
                : tr('All bills settled — zero balance due', 'Toutes les factures sont réglées')}
            </p>
          </div>
        </section>
      </div>
    </div>
  );
};
