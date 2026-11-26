/* Shared test harness: fake AppProvider + patient API, router spy, DOM render via react-dom. */
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, type ReactElement } from 'react';
import { createRoot, type Root } from 'react-dom/client';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { ApiProblem } from '../../api/problem';
import { PatientSelectionProvider } from '../hooks';
import { I18nProvider } from '../../i18n';
import { demoServer } from '../demo';
import { normAppointment, normContact, normDocument, normImaging, normInvoice, normMessage, normPayment, normPrescriptions, normResult } from '../api';

(globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }).IS_REACT_ACT_ENVIRONMENT = true;

export const never = () => new Promise<never>(() => undefined);
export const fail500 = () => Promise.reject(new ApiProblem(500, { status: 500, title: 'Server error', detail: 'Something broke on the server' }));
export const fail404 = () => Promise.reject(new ApiProblem(404, { status: 404, title: 'Not Found' }));
/** The exact answer of a module switched off for the tenant (every v1 module gate). */
export const failFlagOff = () => Promise.reject(new ApiProblem(404, { type: 'https://opeshealth.example/problems/not-found', title: 'NOT_FOUND', status: 404, detail: 'module API not enabled for this tenant' }));
export const empty = () => Promise.resolve({ items: [] });
/** The demo server's raw DTOs run through the real normalisers. */
export function demoData() {
  const r = demoServer() as unknown as Record<string, Record<string, unknown>[]> & { contact: Record<string, unknown>; visitTypes: { code: string; nameEn: string; nameFr: string; defaultMinutes: number }[] };
  const pay = r.payments!.map(normPayment);
  return {
    appointments: r.appointments!.map(normAppointment), results: r.labResults!.map(normResult), imaging: r.imagingResults!.map(normImaging),
    prescriptions: r.prescriptions!.flatMap(normPrescriptions), invoices: r.invoices!.map((x) => normInvoice(x, pay)), documents: r.documents!.map(normDocument),
    messages: r.messages!.map(normMessage), contact: normContact(r.contact), visitTypes: r.visitTypes,
    invoiceDetail: (id: string) => normInvoice({ ...r.invoices!.find((x) => x.id === id)!, payments: r.payments!.filter((x) => x.invoiceId === id) }),
  };
}
export const data = demoData;

type Api = Record<string, (...a: never[]) => Promise<unknown>>;
export const fake: { api: Api; prefs: { language: 'en' | 'fr' | null; biometricEnabled: boolean }; setBiometric: jest.Mock } = {
  api: {}, prefs: { language: 'en', biometricEnabled: false }, setBiometric: jest.fn(async () => true),
};
export function setApi(over: Api) {
  const d = demoData();
  fake.api = {
    appointments: () => Promise.resolve({ items: d.appointments }), labResults: () => Promise.resolve({ items: d.results }),
    prescriptions: () => Promise.resolve({ items: d.prescriptions }), invoices: () => Promise.resolve({ items: d.invoices }),
    documents: () => Promise.resolve({ items: d.documents }), messages: () => Promise.resolve({ items: d.messages }),
    imagingResults: () => Promise.resolve({ items: d.imaging }), notifications: () => Promise.resolve({ items: [] }),
    invoice: (async (_p: string, id: string) => d.invoiceDetail(id)) as never, markRead: async () => ({}),
    visitTypes: async () => d.visitTypes, markSeen: async () => ({}), paymentStatus: async () => ({ id: 'c', status: 'successful' }),
    contact: () => Promise.resolve(d.contact), updateContact: (async (_p: string, b: object) => b) as never,
    requestAppointment: async () => ({ id: 'x' }), cancelAppointment: async () => ({ id: 'x' }), rescheduleAppointment: async () => ({ id: 'x' }),
    sendMessage: async () => ({ id: 'x' }), pay: async () => ({ id: 'c', status: 'pending', paymentUrl: null }),
    ...over,
  };
}

let root: Root | null = null;
let host: HTMLDivElement | null = null;
export async function render(el: ReactElement, opts: { width?: number; patients?: () => Promise<unknown>; lang?: 'en' | 'fr' } = {}) {
  setWidth(opts.width ?? 390);
  patientsFn = opts.patients ?? (() => Promise.resolve({ items: [{ id: 'pp1', clinicNumber: 'DEMO-0001', fullName: 'Demo Patient', ageYears: 34, gender: 'female', preferredLanguage: 'en' }] }));
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity } } });
  host = document.createElement('div');
  document.body.appendChild(host);
  root = createRoot(host);
  await act(async () => {
    root!.render(
      <SafeAreaProvider initialMetrics={{ frame: { x: 0, y: 0, width: opts.width ?? 390, height: 844 }, insets: { top: 47, left: 0, right: 0, bottom: 34 } }}>
        <I18nProvider lang={opts.lang ?? 'en'}><QueryClientProvider client={qc}><PatientSelectionProvider>{el}</PatientSelectionProvider></QueryClientProvider></I18nProvider>
      </SafeAreaProvider>,
    );
  });
  await flush();
}
export async function flush(n = 4) { for (let i = 0; i < n; i++) await act(async () => { await new Promise((r) => setTimeout(r, 0)); }); }
export const text = () => document.body.textContent ?? '';
export const byLabel = (l: string) => document.body.querySelector(`[aria-label="${l}"]`) as HTMLElement | null;
export async function press(label: string) {
  const el = byLabel(label);
  if (!el) throw new Error(`no element labelled ${label}`);
  await act(async () => { el.click(); });
  await flush();
}
export async function type(label: string, value: string) {
  const el = byLabel(label) as HTMLInputElement | null;
  if (!el) throw new Error(`no input labelled ${label}`);
  const setter = Object.getOwnPropertyDescriptor(Object.getPrototypeOf(el), 'value')!.set!;
  await act(async () => { setter.call(el, value); el.dispatchEvent(new Event('input', { bubbles: true })); });
  await flush(1);
}
afterEach(() => { act(() => root?.unmount()); host?.remove(); root = null; host = null; jest.clearAllMocks(); });

let patientsFn: () => Promise<unknown> = () => Promise.resolve({ items: [] });
function setWidth(w: number) {
  const h = w > 800 ? 1366 : 844;
  for (const [o, k, v] of [[window, 'innerWidth', w], [window, 'innerHeight', h], [document.documentElement, 'clientWidth', w], [document.documentElement, 'clientHeight', h]] as const) {
    Object.defineProperty(o, k, { configurable: true, value: v });
  }
  window.dispatchEvent(new Event('resize'));
}
export const mockApp = () => ({
  api: {}, ep: { portalPatients: () => patientsFn() }, user: { facilityIds: ['FAC-DEMO-1'] },
  session: { subscribe: () => () => undefined, getPrefs: () => fake.prefs, setBiometric: (v: boolean) => fake.setBiometric(v), setLanguage: (l: 'en' | 'fr') => { fake.prefs.language = l; } },
  signOut: jest.fn(),
});
