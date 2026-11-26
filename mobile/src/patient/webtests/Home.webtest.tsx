import './mocks';
import { fail500, never, render, setApi, text } from './harness';
import { HomeScreen } from '../screens/Home';

describe('Patient home', () => {
  it('shows skeletons while loading', async () => {
    setApi({ appointments: never, labResults: never, invoices: never, messages: never });
    await render(<HomeScreen />);
    expect(document.querySelector('[aria-label="Loading…"]')).not.toBeNull();
  });
  it('shows next visit, new results, amount due and quick actions', async () => {
    setApi({});
    await render(<HomeScreen />);
    const s = text();
    expect(s).toContain('Demo');
    expect(s).toContain('Next visit');
    expect(s).toContain('Follow-up'); expect(s).toContain('Outpatient clinic · Room 4');
    expect(s).toMatch(/new results/i);
    expect(s).toMatch(/17 500 FCFA/);
    expect(s).toContain('Request a visit');
  });
  it('shows an instructive empty state when nothing is upcoming', async () => {
    setApi({ appointments: async () => ({ items: [] }), invoices: async () => ({ items: [] }) });
    await render(<HomeScreen />);
    expect(text()).toContain('No upcoming visit');
    expect(text()).toContain('All paid');
  });
  it('shows an error with retry when the visits call fails', async () => {
    setApi({ appointments: fail500 });
    await render(<HomeScreen />);
    expect(text()).toContain('Something went wrong on our side');
  });
  it('shows an error when the linked-records call fails', async () => {
    setApi({});
    await render(<HomeScreen />, { patients: fail500 });
    expect(text()).toContain('Something went wrong on our side');
  });
  it('renders in French', async () => {
    setApi({});
    await render(<HomeScreen />, { lang: 'fr' });
    expect(text()).toContain('Prochain rendez-vous');
    expect(text()).toContain('Demander un rendez-vous');
  });
});
