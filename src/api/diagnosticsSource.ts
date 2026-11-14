/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DataSource switch for the LAB and RADIOLOGY screens.
 *  - mode 'offline' (default: flag api.diagnostics OFF or runtime not configured): screens keep using offlineDb exactly as before.
 *  - mode 'api' (flag ON for the tenant): order, specimen steps, results, cancel and radiology order/complete go through the typed client.
 * Reads may show the offline copy with a visible banner if the API fails; WRITES NEVER fall back to the offline engine.
 * The server owns critical-result flagging (`hasCriticalResult`); the client only displays it.
 */
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import type { LabOrderRequest as UiLabOrder, RadiologyStudy as UiRadiologyStudy, LabResultItem } from '../types/index';
import { useApiFlag } from './apiFlags';
import { getApiRuntime, getApiRuntimeVersion, subscribeApiRuntime } from './apiRuntime';
import { collectAll, toProblemInfo, newIdempotencyKey } from './apiCommon';
import {
  createDiagnosticsApi, type LabOrder, type RadiologyStudy, type LabOrderRequest, type RadiologyRequest,
} from './diagnosticsApi';

export type DiagnosticsApi = ReturnType<typeof createDiagnosticsApi>;

/** UI rows = the offline shapes plus the server-owned critical flag / names. */
export type DiagLabOrder = UiLabOrder & { hasCriticalResult?: boolean };
export type DiagRadiologyStudy = UiRadiologyStudy & { patientName?: string; studyNumber?: string };

/** Critical = the server flag when present, else the per-result flag (offline rows). Never derived from reference ranges. */
export function isCriticalOrder(o: DiagLabOrder): boolean {
  return o.hasCriticalResult !== undefined ? o.hasCriticalResult || !!o.results?.some((r) => r.flag === 'critical') : !!o.results?.some((r) => r.flag === 'critical');
}

export function toUiLabOrder(o: LabOrder): DiagLabOrder {
  return {
    id: o.id,
    accessionNumber: o.accessionNumber,
    patientId: o.patientId,
    patientName: o.patientName ?? '',
    clinicNumber: o.clinicNumber ?? '',
    testCategory: o.testCategory,
    testName: o.testName,
    specimenType: o.specimenType,
    specimenStatus: o.specimenStatus,
    urgency: o.urgency,
    clinicalIndication: o.clinicalIndication ?? '',
    requestedBy: o.requestedBy ?? '',
    requestedAt: o.requestedAt ?? '',
    collectedAt: o.collectedAt ?? undefined,
    receivedAt: o.receivedAt ?? undefined,
    completedAt: o.completedAt ?? undefined,
    status: o.status,
    results: (o.results ?? []).map((r) => ({ parameter: r.parameter, value: r.value, unit: r.unit, referenceRange: r.referenceRange, flag: r.flag ?? undefined })),
    interpretation: o.interpretation ?? undefined,
    performedBy: o.performedBy ?? undefined,
    verifiedBy: o.verifiedBy ?? undefined,
    hasCriticalResult: o.hasCriticalResult,
  };
}

export function toUiRadiologyStudy(s: RadiologyStudy): DiagRadiologyStudy {
  return {
    id: s.id,
    studyNumber: s.studyNumber,
    patientId: s.patientId,
    patientName: s.patientName,
    type: s.studyType,
    bodyPart: s.bodyPart,
    orderedAt: s.orderedAt ?? '',
    status: s.status,
    findings: s.findings ?? undefined,
    interpretation: s.interpretation ?? undefined,
  };
}

export interface DiagnosticsSource {
  mode: 'offline' | 'api';
  /** API rows when mode is 'api' (empty while loading); null = use the offline list (flag OFF or the API read failed). */
  labOrders: DiagLabOrder[] | null;
  radiologyStudies: DiagRadiologyStudy[] | null;
  loadError: string | null;
  api: DiagnosticsApi | null;
  /** Every write rejects with the server error; the caller MUST show it. Creates reuse the Idempotency-Key on retry of the same form. */
  orderLab: (input: LabOrderRequest) => Promise<DiagLabOrder>;
  updateSpecimen: (id: string, specimenStatus: UiLabOrder['specimenStatus'], note?: string) => Promise<DiagLabOrder>;
  recordResults: (id: string, results: LabResultItem[], interpretation: string, performedBy: string) => Promise<DiagLabOrder>;
  cancelLab: (id: string, reason?: string) => Promise<DiagLabOrder>;
  orderRadiology: (input: RadiologyRequest) => Promise<DiagRadiologyStudy>;
  completeRadiology: (id: string, findings: string, interpretation: string) => Promise<DiagRadiologyStudy>;
  reload: () => void;
}

export function useDiagnosticsSource(): DiagnosticsSource {
  const flagOn = useApiFlag('diagnostics');
  const [rtVersion, setRtVersion] = useState(getApiRuntimeVersion());
  useEffect(() => subscribeApiRuntime(() => setRtVersion(getApiRuntimeVersion())), []);

  const api = useMemo<DiagnosticsApi | null>(() => {
    const rt = getApiRuntime();
    return flagOn && rt ? createDiagnosticsApi(rt.client) : null;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [flagOn, rtVersion]);

  const [labOrders, setLabOrders] = useState<DiagLabOrder[] | null>(null);
  const [radiologyStudies, setRadiologyStudies] = useState<DiagRadiologyStudy[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [tick, setTick] = useState(0);
  const pending = useRef<{ fingerprint: string; key: string } | null>(null);

  useEffect(() => {
    if (!api) { setLabOrders(null); setRadiologyStudies(null); setLoadError(null); return; }
    let live = true;
    Promise.all([
      collectAll((cursor) => api.listLabOrders({ cursor, limit: 200 })),
      collectAll((cursor) => api.listRadiologyStudies({ cursor, limit: 200 })),
    ]).then(
      ([labs, rads]) => { if (live) { setLabOrders(labs.map(toUiLabOrder)); setRadiologyStudies(rads.map(toUiRadiologyStudy)); setLoadError(null); } },
      (e) => { if (live) { setLabOrders(null); setRadiologyStudies(null); setLoadError(toProblemInfo(e).message); } },
    );
    return () => { live = false; };
  }, [api, tick]);

  const reload = useCallback(() => setTick((n) => n + 1), []);

  const need = (): DiagnosticsApi => {
    if (!api) throw new Error('The diagnostics API is not enabled for this tenant.');
    return api;
  };
  const keyFor = (input: unknown) => {
    const fingerprint = JSON.stringify(input);
    if (!pending.current || pending.current.fingerprint !== fingerprint) pending.current = { fingerprint, key: newIdempotencyKey() };
    return pending.current.key;
  };

  const orderLab = useCallback(async (input: LabOrderRequest) => {
    const o = await need().orderLabTest(input, keyFor(input));
    pending.current = null; reload();
    return toUiLabOrder(o);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [api, reload]);

  const updateSpecimen = useCallback(async (id: string, specimenStatus: UiLabOrder['specimenStatus'], note?: string) => {
    const o = await need().updateLabSpecimen(id, { specimenStatus, note: note ?? null });
    reload();
    return toUiLabOrder(o);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [api, reload]);

  const recordResults = useCallback(async (id: string, results: LabResultItem[], interpretation: string, performedBy: string) => {
    const o = await need().recordLabResults(id, {
      results: results.map((r) => ({ parameter: r.parameter, value: r.value, unit: r.unit, referenceRange: r.referenceRange, flag: r.flag ?? null })),
      interpretation: interpretation || null,
      performedBy: performedBy || null,
    });
    reload();
    return toUiLabOrder(o);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [api, reload]);

  const cancelLab = useCallback(async (id: string, reason?: string) => {
    const o = await need().cancelLabOrder(id, { reason: reason ?? null });
    reload();
    return toUiLabOrder(o);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [api, reload]);

  const orderRadiology = useCallback(async (input: RadiologyRequest) => {
    const s = await need().orderRadiologyStudy(input, keyFor(input));
    pending.current = null; reload();
    return toUiRadiologyStudy(s);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [api, reload]);

  const completeRadiology = useCallback(async (id: string, findings: string, interpretation: string) => {
    const s = await need().completeRadiologyStudy(id, { findings, interpretation });
    reload();
    return toUiRadiologyStudy(s);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [api, reload]);

  const waiting = api && !loadError && labOrders === null;
  return {
    mode: api ? 'api' : 'offline',
    labOrders: waiting ? [] : labOrders,
    radiologyStudies: waiting ? [] : radiologyStudies,
    loadError, api, orderLab, updateSpecimen, recordResults, cancelLab, orderRadiology, completeRadiology, reload,
  };
}
