/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * DataSource switch for the patients list / registration screen.
 *  - mode 'offline' (default, flag api.patient_access OFF or runtime not configured): the screen keeps using offlineDb exactly as before.
 *  - mode 'api' (flag ON for the tenant): reads and registration go through the typed patient_access client.
 * Reads may show the offline copy with a visible banner if the API fails; WRITES NEVER fall back to the offline engine.
 */
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import type { Patient as UiPatient } from '../types/index';
import { useApiFlag } from './apiFlags';
import { getApiRuntime, getApiRuntimeVersion, subscribeApiRuntime } from './apiRuntime';
import { collectAll, toProblemInfo, newIdempotencyKey } from './apiCommon';
import { createPatientAccessApi, type Patient as ApiPatient, type PatientInput } from './patientAccessApi';

export type PatientAccessApi = ReturnType<typeof createPatientAccessApi>;

/** Fields the registration form collects (the server assigns id, clinic number and registration time). */
export interface NewPatientForm {
  fullName: string;
  age: number;
  gender: 'male' | 'female' | 'other';
  phone: string;
  village: string;
  emergencyContact?: string;
  knownAllergies: string[];
  chronicConditions: string[];
}

export function toUiPatient(p: ApiPatient): UiPatient {
  return {
    id: p.id,
    clinicNumber: p.clinicNumber,
    nationalHealthId: p.nationalHealthId ?? undefined,
    fullName: p.fullName,
    age: p.age,
    gender: p.gender,
    phone: p.phone,
    village: p.village,
    region: p.region ?? undefined,
    healthDistrict: p.healthDistrict ?? undefined,
    coordinates: p.coordinates ?? undefined,
    emergencyContact: p.emergencyContact ?? undefined,
    knownAllergies: p.knownAllergies ?? [],
    chronicConditions: p.chronicConditions ?? [],
    preferredLanguage: p.preferredLanguage ?? undefined,
    registeredAt: p.registeredAt,
  };
}

/** facilityId is null (organisation-wide) until the app has a facility selector that maps to server facility ids; the server enforces facility access. */
export function toPatientInput(f: NewPatientForm): PatientInput {
  return {
    facilityId: null,
    fullName: f.fullName,
    age: f.age,
    gender: f.gender,
    phone: f.phone,
    village: f.village,
    emergencyContact: f.emergencyContact ?? null,
    knownAllergies: f.knownAllergies,
    chronicConditions: f.chronicConditions,
  };
}

/** Loads every non-archived patient (cursor-paginated, 200 per page). */
export async function loadAllPatients(api: PatientAccessApi): Promise<UiPatient[]> {
  const all = await collectAll((cursor) => api.listPatients({ cursor, limit: 200 }));
  return all.map(toUiPatient);
}

export interface PatientDirectorySource {
  mode: 'offline' | 'api';
  /** API patients when mode is 'api' (empty while loading); null means the caller uses the offline list (flag OFF or the API read failed). */
  patients: UiPatient[] | null;
  /** Visible message when the API read failed (the screen then shows the offline copy with this banner). */
  loadError: string | null;
  /** The typed client (mode 'api' only). */
  api: PatientAccessApi | null;
  /** Registers via the API. Rejects with the server problem; the caller MUST show it. Retrying the same form reuses the Idempotency-Key. */
  register: (form: NewPatientForm) => Promise<UiPatient>;
  reload: () => void;
}

export function usePatientDirectorySource(): PatientDirectorySource {
  const flagOn = useApiFlag('patient_access');
  const [version, setVersion] = useState(getApiRuntimeVersion());
  useEffect(() => subscribeApiRuntime(() => setVersion(getApiRuntimeVersion())), []);

  const api = useMemo<PatientAccessApi | null>(() => {
    const rt = getApiRuntime();
    return flagOn && rt ? createPatientAccessApi(rt.client) : null;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [flagOn, version]);

  const [patients, setPatients] = useState<UiPatient[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [reloadTick, setReloadTick] = useState(0);
  const pending = useRef<{ fingerprint: string; key: string } | null>(null);

  useEffect(() => {
    if (!api) { setPatients(null); setLoadError(null); return; }
    let live = true;
    loadAllPatients(api).then(
      (list) => { if (live) { setPatients(list); setLoadError(null); } },
      (e) => { if (live) { setPatients(null); setLoadError(toProblemInfo(e).message); } },
    );
    return () => { live = false; };
  }, [api, reloadTick]);

  const reload = useCallback(() => setReloadTick((n) => n + 1), []);

  const register = useCallback(async (form: NewPatientForm): Promise<UiPatient> => {
    if (!api) throw new Error('The patient API is not enabled for this tenant.');
    const input = toPatientInput(form);
    const fingerprint = JSON.stringify(input);
    // Same form => same key, so a retry after a timeout can never create a duplicate patient.
    if (!pending.current || pending.current.fingerprint !== fingerprint) pending.current = { fingerprint, key: newIdempotencyKey() };
    const created = await api.registerPatient(input, pending.current.key);
    pending.current = null;
    setReloadTick((n) => n + 1);
    return toUiPatient(created);
  }, [api]);

  // While the first API read is in flight show an empty list (never the offline copy, which may be a different data set);
  // only a FAILED read falls back to the offline copy, together with the visible loadError banner.
  const shown = api && !loadError && patients === null ? [] : patients;
  return { mode: api ? 'api' : 'offline', patients: shown, loadError, api, register, reload };
}

/** Case-insensitive search over a patient list (same fields as the offline picker search). */
export function searchPatientList(list: UiPatient[], query: string): UiPatient[] {
  const q = query.trim().toLowerCase();
  if (!q) return [...list];
  return list.filter((p) =>
    p.fullName.toLowerCase().includes(q) ||
    p.clinicNumber.toLowerCase().includes(q) ||
    (p.nationalHealthId ?? '').toLowerCase().includes(q) ||
    p.id.toLowerCase().includes(q) ||
    p.village.toLowerCase().includes(q) ||
    (p.phone ?? '').toLowerCase().includes(q),
  );
}

export interface PatientPickerSource {
  mode: 'offline' | 'api';
  /** Server patients (empty while the first read is in flight); null = caller uses the offline list (flag OFF, or the read failed). */
  patients: UiPatient[] | null;
  loadError: string | null;
}

/**
 * READ-ONLY patient list for pickers, lists and scanners. Flag api.patient_access OFF (or no runtime) => no request, patients null.
 * It never writes; callers must not create patients offline while mode is 'api'.
 */
export function usePatientPickerSource(): PatientPickerSource {
  const flagOn = useApiFlag('patient_access');
  const [version, setVersion] = useState(getApiRuntimeVersion());
  useEffect(() => subscribeApiRuntime(() => setVersion(getApiRuntimeVersion())), []);
  const api = useMemo<PatientAccessApi | null>(() => {
    const rt = getApiRuntime();
    return flagOn && rt ? createPatientAccessApi(rt.client) : null;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [flagOn, version]);
  const [patients, setPatients] = useState<UiPatient[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  useEffect(() => {
    if (!api) { setPatients(null); setLoadError(null); return; }
    let live = true;
    loadAllPatients(api).then(
      (list) => { if (live) { setPatients(list); setLoadError(null); } },
      (e) => { if (live) { setPatients(null); setLoadError(toProblemInfo(e).message); } },
    );
    return () => { live = false; };
  }, [api]);
  const shown = api && !loadError && patients === null ? [] : patients;
  return { mode: api ? 'api' : 'offline', patients: shown, loadError };
}
