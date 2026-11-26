/** Loading / empty / error / not-available / data for every list screen. */
import './mocks';
import type { ReactElement } from 'react';
import { byLabel, empty, fail404, failFlagOff, fail500, never, render, setApi, text } from './harness';
import { DocumentsList, PrescriptionsList, ResultsList } from '../screens/Records';
import { BillsScreen } from '../screens/Bills';
import { InboxScreen } from '../screens/Messages';

const cases: [string, string, () => ReactElement, string, RegExp][] = [
  ['Results', 'labResults', () => <ResultsList />, 'No released results yet', /Full blood count/],
  ['Prescriptions', 'prescriptions', () => <PrescriptionsList />, 'No prescriptions yet', /Amlodipine/],
  ['Documents', 'documents', () => <DocumentsList />, 'No documents yet', /Medical certificate/],
  ['Bills', 'invoices', () => <BillsScreen />, 'No bills', /INV-DEMO-0142/],
  ['Inbox', 'messages', () => <InboxScreen />, 'Chats with your care team appear here', /Your results are ready/],
];

describe.each(cases)('%s list', (_n, key, el, emptyText, dataRe) => {
  it('loading skeleton', async () => { setApi({ [key]: never }); await render(el()); expect(byLabel('Loading…')).not.toBeNull(); });
  it('empty state', async () => { setApi({ [key]: empty }); await render(el()); expect(text()).toContain(emptyText); });
  it('error state with retry', async () => { setApi({ [key]: fail500 }); await render(el()); expect(text()).toContain('Something went wrong on our side'); expect(byLabel('Retry')).not.toBeNull(); });
  it('not available yet', async () => { setApi({ [key]: fail404 }); await render(el()); expect(text()).toContain('switched on for your clinic'); });
  it('module switched off for the clinic: calm state, no raw server text', async () => {
    setApi({ [key]: failFlagOff }); await render(el());
    expect(text()).toContain('switched on for your clinic'); expect(text()).not.toContain('NOT_FOUND'); expect(text()).not.toContain('module API');
  });
  it('data', async () => { setApi({}); await render(el()); expect(text()).toMatch(dataRe); });
  it('data on iPad (two columns)', async () => { setApi({}); await render(el(), { width: 1024 }); expect(text()).toMatch(dataRe); });
});
