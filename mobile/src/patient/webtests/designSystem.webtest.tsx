/** Shared design-system components (src/ui): status prefix, quiet KPI tiles, dashboard unavailable line, snackbar with Undo, Reduce Motion. */
import './mocks';
import { act } from 'react';
import { AccessibilityInfo, Text } from 'react-native';
import { Badge, Stat } from '../../ui/components';
import { TileStat, UnavailableTiles } from '../../ui/DashboardTiles';
import { sheetAnimation, useReduceMotion } from '../../ui/motion';
import { SnackbarProvider, useSnackbar } from '../../ui/Snackbar';
import { byLabel, flush, press, render, text } from './harness';

afterEach(() => { document.body.innerHTML = ''; });

describe('Badge', () => {
  it('is announced with a "Status:" prefix in the app language', async () => {
    await render(<Badge text="Overdue" tone="danger" />);
    expect(byLabel('Status: Overdue')).not.toBeNull();
    await render(<Badge text="En retard" tone="danger" />, { lang: 'fr' });
    expect(byLabel('Statut: En retard')).not.toBeNull();
  });
});

describe('Stat / dashboard tiles (D-04, D-05)', () => {
  it('no "On track" noise when nothing is off-nominal', async () => {
    await render(<Stat label="Waiting" value="4" />);
    expect(text()).not.toContain('On track');
  });
  it('shows the chip when off-nominal', async () => {
    await render(<Stat label="Doses" value="3" tone="warning" chip="2 overdue" />);
    expect(text()).toContain('2 overdue');
  });
  it('unavailable server tiles are not drawn as KPI tiles but summarised on one line', async () => {
    const tiles = [
      { key: 'queue_waiting', status: 'ok', count: 3 },
      { key: 'early_warning_alerts', status: 'not_available', count: null },
    ] as never[];
    await render(<>{tiles.map((x: { key: string }) => <TileStat key={x.key} tile={x as never} />)}<UnavailableTiles tiles={tiles} /></>);
    expect(text()).not.toContain('—');
    expect(text()).toMatch(/Not available on this server: /);
  });
  it('renders nothing when every tile is available', async () => {
    await render(<UnavailableTiles tiles={[{ key: 'queue_waiting', status: 'ok', count: 1 }] as never[]} />);
    expect(text()).toBe('');
  });
});

describe('Snackbar with Undo (D-18)', () => {
  let commit: jest.Mock;
  function Fire() {
    const s = useSnackbar();
    return <Text accessibilityRole="button" accessibilityLabel="fire" onPress={() => s.withUndo('Marked as read', commit)}>fire</Text>;
  }
  beforeEach(() => { commit = jest.fn(); });
  it('Undo cancels the change', async () => {
    await render(<SnackbarProvider><Fire /></SnackbarProvider>);
    await press('fire');
    expect(text()).toContain('Marked as read');
    await press('Undo');
    expect(commit).not.toHaveBeenCalled();
    expect(text()).not.toContain('Marked as read');
  });
  it('the change is committed when the snackbar times out', async () => {
    function Short() {
      const s = useSnackbar();
      return <Text accessibilityRole="button" accessibilityLabel="short" onPress={() => s.show({ text: 'Saved', actionLabel: 'Undo', onExpire: commit, durationMs: 30 })}>short</Text>;
    }
    await render(<SnackbarProvider><Short /></SnackbarProvider>);
    await press('short');
    await act(async () => { await new Promise((r) => setTimeout(r, 80)); });
    expect(commit).toHaveBeenCalledTimes(1);
    expect(text()).not.toContain('Saved');
  });
  it('dismiss commits too', async () => {
    await render(<SnackbarProvider><Fire /></SnackbarProvider>);
    await press('fire');
    await press('Dismiss');
    expect(commit).toHaveBeenCalledTimes(1);
  });
  it('outside a provider the change is applied immediately', async () => {
    await render(<Fire />);
    await press('fire');
    expect(commit).toHaveBeenCalledTimes(1);
  });
});

describe('Reduce Motion (D-10)', () => {
  it('useReduceMotion reads the OS setting', async () => {
    const spy = jest.spyOn(AccessibilityInfo, 'isReduceMotionEnabled').mockResolvedValue(true);
    let seen = false;
    function Probe() { seen = useReduceMotion(); return null; }
    await render(<Probe />);
    await flush();
    expect(seen).toBe(true);
    expect(sheetAnimation(true)).toBe('fade');
    expect(sheetAnimation(false)).toBe('slide');
    spy.mockRestore();
  });
});
