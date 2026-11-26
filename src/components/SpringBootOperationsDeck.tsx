/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Server operations (tab 'vps-operations'): a read-only view for the platform operator (saas_admin, platform_admin).
 * It only reads what the Spring Boot backend already exposes; nothing here changes a setting, a flag or a tenant.
 *  - backend health: GET /actuator/health/liveness and /actuator/health/readiness (anonymous; prod shows only UP/DOWN, no details);
 *  - version / build: GET /actuator/info (JWT; whatever build/git fields the server publishes, else "not published");
 *  - API flags: tenant totals (control-plane metrics) and one tenant's api.<module> flags (control plane, api.platform_admin);
 *  - backups: the backend has no backup-status endpoint, so the screen says so instead of guessing (docs/OPERATIONS.md, RUNBOOK).
 * Developed by Opes Health Systems
 */
import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { HeartPulse, Activity, Building2, Flag, RefreshCw } from 'lucide-react';
import { Page, Panel, StatGrid } from './ui/page';
import { PageHeader, Button, Badge, Table, controlCls, type BadgeTone } from './ui/index';
import { getApiRuntime, getApiRuntimeVersion, subscribeApiRuntime } from '../api/apiRuntime';
import { useModuleApi } from '../api/moduleSource';
import { ApiProblem } from '../api/opesClient';
import { toProblemInfo } from '../api/apiCommon';
import { createControlPlaneApi, type CpMetrics, type CpTenant, type CpTenantFlags } from '../api/controlPlaneApi';

type Lang = 'en' | 'fr';
export type ProbeState = 'up' | 'down' | 'unreachable' | 'unknown';
export interface Probe { state: ProbeState; ms: number | null; detail?: string }

/** Reads one actuator health group. A 503 with {status:"DOWN"} is DOWN; a network failure is unreachable. */
async function probe(path: string): Promise<Probe> {
  const rt = getApiRuntime();
  if (!rt) return { state: 'unknown', ms: null };
  const start = performance.now();
  try {
    const body = await rt.client.call<{ status?: string }>('GET', path);
    const ms = Math.round(performance.now() - start);
    return { state: body?.status === 'UP' ? 'up' : 'down', ms, detail: body?.status };
  } catch (e) {
    const ms = Math.round(performance.now() - start);
    if (e instanceof ApiProblem) return { state: 'down', ms, detail: `HTTP ${e.status}` };
    return { state: 'unreachable', ms: null, detail: toProblemInfo(e).message };
  }
}

type Info = Record<string, unknown>;
/** Flattens the actuator info body to the fields an operator reads (build.*, git.*, app.*). */
export function infoRows(info: Info | null): [string, string][] {
  if (!info) return [];
  const out: [string, string][] = [];
  const walk = (o: unknown, prefix: string, depth: number) => {
    if (o === null || o === undefined) return;
    if (typeof o !== 'object') { out.push([prefix, String(o)]); return; }
    if (depth > 3) return;
    for (const [k, v] of Object.entries(o as Record<string, unknown>)) walk(v, prefix ? `${prefix}.${k}` : k, depth + 1);
  };
  walk(info, '', 0);
  return out.slice(0, 40);
}

export const SpringBootOperationsDeck: React.FC<{ language?: Lang }> = ({ language = 'en' }) => {
  const fr = language === 'fr';
  const t = (en: string, frText: string) => (fr ? frText : en);
  const [rtVersion, setRtVersion] = useState(getApiRuntimeVersion());
  useEffect(() => subscribeApiRuntime(() => setRtVersion(getApiRuntimeVersion())), []);
  const rt = useMemo(() => getApiRuntime(), [rtVersion]);
  const cp = useModuleApi('platform_admin', createControlPlaneApi);

  const [tick, setTick] = useState(0);
  const [checking, setChecking] = useState(false);
  const [checkedAt, setCheckedAt] = useState<Date | null>(null);
  const [live, setLive] = useState<Probe>({ state: 'unknown', ms: null });
  const [ready, setReady] = useState<Probe>({ state: 'unknown', ms: null });
  const [info, setInfo] = useState<Info | null>(null);
  const [infoError, setInfoError] = useState<string | null>(null);
  const [metrics, setMetrics] = useState<CpMetrics | null>(null);
  const [tenants, setTenants] = useState<CpTenant[]>([]);
  const [cpError, setCpError] = useState<string | null>(null);
  const [tenantId, setTenantId] = useState<string>('');
  const [flags, setFlags] = useState<CpTenantFlags | null>(null);
  const [flagsError, setFlagsError] = useState<string | null>(null);

  useEffect(() => {
    if (!rt) return;
    let on = true;
    setChecking(true);
    Promise.all([
      probe('/actuator/health/liveness'),
      probe('/actuator/health/readiness'),
      rt.client.call<Info>('GET', '/actuator/info').then((b) => ({ ok: true as const, b }), (e) => ({ ok: false as const, e: toProblemInfo(e).message })),
    ]).then(([l, r, i]) => {
      if (!on) return;
      setLive(l); setReady(r);
      if (i.ok) { setInfo(i.b ?? {}); setInfoError(null); } else { setInfo(null); setInfoError(i.e); }
      setCheckedAt(new Date());
      setChecking(false);
    });
    return () => { on = false; };
  }, [rt, tick]);

  useEffect(() => {
    if (!cp) { setMetrics(null); setTenants([]); return; }
    let on = true;
    Promise.all([cp.getMetrics(), cp.listTenants({ limit: 100 })]).then(
      ([m, p]) => {
        if (!on) return;
        setMetrics(m); setTenants(p.items ?? []); setCpError(null);
        setTenantId((cur) => cur || p.items?.[0]?.tenantId || '');
      },
      (e) => { if (on) setCpError(toProblemInfo(e).message); },
    );
    return () => { on = false; };
  }, [cp, tick]);

  useEffect(() => {
    if (!cp || !tenantId) { setFlags(null); return; }
    let on = true;
    cp.getTenantFlags(tenantId).then(
      (f) => { if (on) { setFlags(f); setFlagsError(null); } },
      (e) => { if (on) { setFlags(null); setFlagsError(toProblemInfo(e).message); } },
    );
    return () => { on = false; };
  }, [cp, tenantId, tick]);

  const refresh = useCallback(() => setTick((n) => n + 1), []);

  const probeBadge = (p: Probe) => {
    const map: Record<ProbeState, [BadgeTone, string]> = {
      up: ['ok', t('UP', 'OPÉRATIONNEL')], down: ['danger', t('DOWN', 'EN PANNE')],
      unreachable: ['danger', t('Unreachable', 'Injoignable')], unknown: ['neutral', t('Not checked', 'Non vérifié')],
    };
    const [tone, txt] = map[p.state];
    return <Badge tone={tone}>{txt}</Badge>;
  };
  const onFlags = flags?.flags.filter((f) => f.enabled) ?? [];
  const rows = infoRows(info);

  return (
    <Page lang={language} data-testid="vps-operations">
      <PageHeader
        title={t('Server operations', 'Exploitation du serveur')}
        subtitle={t('Read-only view of the Spring Boot backend: health, version, module flags and backups.', 'Vue en lecture seule du serveur Spring Boot : santé, version, modules activés et sauvegardes.')}
        actions={rt ? <Button tone="plain" size="sm" onClick={refresh} busy={checking}><RefreshCw className="w-4 h-4" aria-hidden="true" />{t('Check again', 'Vérifier à nouveau')}</Button> : undefined}
      />

      {!rt && (
        <p role="status" className="text-sm text-slate-700 border border-slate-200 rounded-xl bg-white/60 px-3 py-2">
          {t('The server API is not configured in this app, so there is no backend to check. Set VITE_OPES_API_BASE_URL for this build.',
            'L’API serveur n’est pas configurée dans cette application : aucun serveur à vérifier. Définissez VITE_OPES_API_BASE_URL pour cette version.')}
        </p>
      )}

      <StatGrid ariaLabel={t('Backend summary', 'Synthèse du serveur')} items={[
        { id: 'live', label: t('Liveness', 'Disponibilité'), value: probeBadge(live), hint: live.ms !== null ? `${live.ms} ms` : live.detail, icon: HeartPulse, testId: 'ops-liveness' },
        { id: 'ready', label: t('Readiness', 'Prêt à servir'), value: probeBadge(ready), hint: ready.ms !== null ? `${ready.ms} ms` : ready.detail, icon: Activity, testId: 'ops-readiness' },
        { id: 'tenants', label: t('Hospitals (active / total)', 'Hôpitaux (actifs / total)'), value: metrics ? `${metrics.activeHospitals} / ${metrics.totalHospitals}` : '—', icon: Building2 },
        { id: 'flags', label: t('Modules ON for the selected tenant', 'Modules activés pour le locataire choisi'), value: flags ? onFlags.length : '—', icon: Flag },
      ]} />
      {checkedAt && <p className="text-xs text-slate-500">{t('Last checked', 'Dernière vérification')}: {checkedAt.toLocaleString(fr ? 'fr-FR' : 'en-GB')}</p>}

      <div className="grid gap-6 lg:grid-cols-2">
        <Panel title={t('Version and build', 'Version et compilation')}>
          {!rt ? <p className="text-sm text-slate-600">—</p>
            : infoError ? <p role="alert" className="text-sm text-red-700">{t('Build information could not be read:', 'Les informations de compilation n’ont pas pu être lues :')} {infoError}</p>
            : rows.length === 0 ? <p className="text-sm text-slate-600" data-testid="ops-info-empty">{t('The server does not publish build or version details.', 'Le serveur ne publie pas de détails de version ou de compilation.')}</p>
            : (
              <Table label={t('Version and build', 'Version et compilation')} data-testid="ops-info">
                <tbody>{rows.map(([k, v]) => <tr key={k}><th scope="row" className="font-mono font-normal">{k}</th><td className="break-all">{v}</td></tr>)}</tbody>
              </Table>
            )}
          <p className="mt-3 text-xs text-slate-500">{t('Web app build mode', 'Mode de compilation de l’application web')}: <span className="font-mono">{import.meta.env.MODE}</span></p>
        </Panel>

        <Panel title={t('Backups', 'Sauvegardes')}>
          <div className="flex items-center gap-2 mb-2"><Badge tone="neutral">{t('Not exposed by the backend', 'Non exposé par le serveur')}</Badge></div>
          <p className="text-sm text-slate-600" data-testid="ops-backup">
            {t('The backend has no backup-status endpoint, so this screen cannot show the last backup. Check backups on the database host as described in the operations runbook.',
              'Le serveur n’a pas de point d’accès sur l’état des sauvegardes ; cet écran ne peut donc pas afficher la dernière sauvegarde. Vérifiez les sauvegardes sur l’hôte de la base de données selon le guide d’exploitation.')}
          </p>
        </Panel>
      </div>

      <Panel title={t('API module flags', 'Modules API activés')}>
        {!cp ? (
          <p className="text-sm text-slate-600" role="status">{t('The platform control plane is not available (server API not configured or api.platform_admin is OFF).', 'Le plan de contrôle de la plateforme n’est pas disponible (API non configurée ou api.platform_admin désactivé).')}</p>
        ) : cpError ? (
          <p role="alert" className="text-sm text-red-700">{cpError}</p>
        ) : (
          <div className="space-y-3">
            {metrics && (
              <p className="text-sm text-slate-700">
                {t('Hospitals', 'Hôpitaux')}: {metrics.totalHospitals} · {t('active', 'actifs')} {metrics.activeHospitals} · {t('trial', 'essai')} {metrics.trialHospitals} · {t('past due', 'impayés')} {metrics.pastDueHospitals}
              </p>
            )}
            <label className="block text-sm font-medium text-slate-800">
              {t('Tenant', 'Locataire')}
              <select className={`${controlCls} mt-1 max-w-md`} value={tenantId} onChange={(e) => setTenantId(e.target.value)} aria-label={t('Tenant', 'Locataire')}>
                {tenants.map((x) => <option key={x.tenantId} value={x.tenantId}>{x.displayName}</option>)}
              </select>
            </label>
            {flagsError && <p role="alert" className="text-sm text-red-700">{flagsError}</p>}
            {flags && (
              onFlags.length === 0
                ? <p className="text-sm text-slate-600">{t('Every module is OFF for this tenant (default).', 'Tous les modules sont désactivés pour ce locataire (par défaut).')}</p>
                : <ul className="flex flex-wrap gap-1.5" data-testid="ops-flags-on">{onFlags.map((f) => <li key={f.module}><Badge tone="ok"><span className="font-mono">api.{f.module}</span></Badge></li>)}</ul>
            )}
            {flags && <p className="text-xs text-slate-500">{t(`${onFlags.length} of ${flags.flags.length} modules ON. Flags are changed in Features, not here.`, `${onFlags.length} modules activés sur ${flags.flags.length}. Les modules se modifient dans Fonctionnalités, pas ici.`)}</p>}
          </div>
        )}
      </Panel>
    </Page>
  );
};

export default SpringBootOperationsDeck;
