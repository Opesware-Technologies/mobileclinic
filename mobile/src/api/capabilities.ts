/**
 * Which server modules are switched on for the signed-in user's clinic (tenant).
 *
 * Every /api/v1 module is behind a per-tenant flag `api.<module>` that defaults OFF; a switched-off module answers 404
 * ("module API not enabled for this tenant"). The app must not show those features as errors: it hides them.
 *
 * Source of truth: GET /api/v1/platform/api-flags ({ flags: { <module>: boolean } }), read once after sign-in and cached.
 * Fallback (endpoint missing, offline, old server): every module is "unknown" = shown, and any flag-off 404 the app meets
 * marks that module off for the rest of the session (runtime learning), so the feature disappears from menus.
 *
 * Kept as a tiny external store (no React) so pure helpers such as canOpen() can consult it; AppProvider subscribes and
 * re-renders consumers when it changes.
 */
import { ApiProblem } from './problem';

/** v1 module switches the mobile app depends on (names as GET /platform/api-flags returns them, without the "api." prefix). */
export type Module =
  | 'patient_access' | 'outpatient_clinical' | 'orders_medication' | 'diagnostics' | 'revenue_cycle' | 'hospital_operations'
  | 'governance' | 'patient_engagement' | 'workforce' | 'mobile_practitioner' | 'secure_comms' | 'emar' | 'clinician_inbox';

/** App features and the module switches each needs (all must be on). */
export const FEATURE_MODULES = {
  patients: ['patient_access'],
  queue: ['outpatient_clinical'],
  encounters: ['outpatient_clinical'],
  emar: ['emar'],
  lab: ['diagnostics'],
  pharmacy: ['orders_medication'],
  worklist: ['hospital_operations'],
  inbox: ['clinician_inbox'],
  staffNotifications: ['patient_engagement'],
  billing: ['revenue_cycle'],
  /** Practitioner backend: role dashboard, notification feed, wristbands/banner, result loop, handovers, progress notes, achievements. */
  practitioner: ['mobile_practitioner'],
  shifts: ['workforce'],
  staffProfile: ['workforce'],
  messaging: ['secure_comms'],
  // patient portal
  portalAppointments: ['outpatient_clinical'],
  portalResults: ['diagnostics'],
  portalPrescriptions: ['orders_medication'],
  portalBills: ['revenue_cycle'],
  portalDocuments: ['governance'],
  portalMessages: ['patient_engagement'],
  portalContact: ['patient_access'],
} as const satisfies Record<string, readonly Module[]>;
export type Feature = keyof typeof FEATURE_MODULES;

export const API_FLAGS_PATH = '/api/v1/platform/api-flags';

type State = { flags: Partial<Record<Module, boolean>>; source: 'none' | 'server' | 'learned' };
let state: State = { flags: {}, source: 'none' };
let version = 0;
const listeners = new Set<() => void>();
const emit = () => { version++; listeners.forEach((l) => l()); };

export function subscribeCapabilities(l: () => void): () => void { listeners.add(l); return () => { listeners.delete(l); }; }
export function capabilitiesVersion(): number { return version; }

/** true = on or unknown (shown); false only when the server said it is off, or a flag-off 404 was seen. */
export function moduleOn(m: Module): boolean { return state.flags[m] !== false; }
export function featureOn(f: Feature): boolean { return FEATURE_MODULES[f].every((m) => moduleOn(m as Module)); }

/** Apply the body of GET /platform/api-flags. Unknown or malformed bodies change nothing. */
export function applyApiFlags(body: unknown): boolean {
  const flags = (body as { flags?: unknown } | null | undefined)?.flags;
  if (!flags || typeof flags !== 'object') return false;
  const next: Partial<Record<Module, boolean>> = {};
  for (const [k, v] of Object.entries(flags as Record<string, unknown>)) if (typeof v === 'boolean') next[k as Module] = v;
  state = { flags: next, source: 'server' };
  emit();
  return true;
}

/** Forget everything (sign-out, another account). */
export function resetCapabilities(): void {
  if (state.source === 'none' && !Object.keys(state.flags).length) return;
  state = { flags: {}, source: 'none' };
  emit();
}

export function snapshotCapabilities(): Readonly<State> { return state; }

/** Server detail of a switched-off module (all module gates use the same sentence). */
const FLAG_OFF_DETAIL = /not enabled/i;

/**
 * A 404 that means "this feature is not switched on / not deployed", as opposed to "this record does not exist":
 * the module gate's detail, or a bare framework 404 (no problem type, or about:blank) for a route the server does not have. 501 too.
 */
export function isFeatureOff(e: unknown): boolean {
  if (!(e instanceof ApiProblem)) return false;
  if (e.status === 501) return true;
  if (e.status !== 404) return false;
  const p = e.problem ?? {};
  const detail = `${p.detail ?? ''} ${p.title ?? ''}`;
  if (FLAG_OFF_DETAIL.test(detail)) return true;
  return !p.type || p.type === 'about:blank';
}

/** Module that owns an /api/v1 path (sub-flags first: they are checked instead of, or before, the module flag). */
const SUB_FLAGS: [RegExp, Module][] = [
  [/^\/api\/v1\/patient-engagement\/clinical-messaging(\/|$)/, 'secure_comms'],
  [/^\/api\/v1\/orders-medication\/emar(\/|$)/, 'emar'],
  [/^\/api\/v1\/outpatient-clinical\/clinician-inbox-tasks(\/|$)/, 'clinician_inbox'],
  [/^\/api\/v1\/outpatient-clinical\/(practitioner-dashboard|lab-results|handovers|progress-notes|patients\/[^/]+\/progress-notes)(\/|$)/, 'mobile_practitioner'],
  [/^\/api\/v1\/patient-access\/(patient-lookup|wristbands|registrations|health-id-tags|patients\/[^/]+\/(banner|wristbands|precautions|emergency-contacts|date-of-birth))(\/|$)/, 'mobile_practitioner'],
  [/^\/api\/v1\/platform\/(my-notifications|my-facilities|my-policy-acceptance|my-privacy-requests|push-devices)(\/|$)/, 'mobile_practitioner'],
  [/^\/api\/v1\/workforce\/my-achievements(\/|$)/, 'mobile_practitioner'],
];
const MODULES: readonly Module[] = ['patient_access', 'outpatient_clinical', 'orders_medication', 'diagnostics', 'revenue_cycle', 'hospital_operations', 'governance', 'patient_engagement', 'workforce'];
export function moduleOfPath(path: string): Module | null {
  const p = path.split('?')[0]!;
  for (const [re, m] of SUB_FLAGS) if (re.test(p)) return m;
  const seg = /^\/api\/v1\/([a-z-]+)\//.exec(p)?.[1]?.replace(/-/g, '_');
  return seg && (MODULES as readonly string[]).includes(seg) ? (seg as Module) : null;
}

/** Runtime learning: the client reports every flag-off 404; the owning module is hidden from then on (unless the server list says it is on). */
export function noteFeatureOff(path: string, e: unknown): void {
  // Only the module gate's own answer is proof; a bare 404 on one route is rendered calmly but does not hide the module.
  if (!(e instanceof ApiProblem) || e.status !== 404 || !FLAG_OFF_DETAIL.test(`${e.problem?.detail ?? ''}`)) return;
  const m = moduleOfPath(path);
  if (!m || state.flags[m] === false) return;
  // A server list that says "on" wins over a guess (a bare 404 on one sub-route is not proof the module is off).
  if (state.source === 'server' && state.flags[m] === true) return;
  state = { flags: { ...state.flags, [m]: false }, source: state.source === 'server' ? 'server' : 'learned' };
  emit();
}
