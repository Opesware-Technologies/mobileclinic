/** Home shift card (staff): compact, one action, responsive at 320 pt and with long French labels. Lives with the RNW web tests (DOM layout). */
import './mocks';
import { render, text } from './harness';
import { TodayShiftTile } from '../../shifts/ui';

const day = (h: number, m = 0) => { const x = new Date(); x.setHours(h, m, 0, 0); return x.toISOString(); };
let mockToday: unknown = null;
jest.mock('../../shifts/api', () => ({
  ...jest.requireActual('../../shifts/api'),
  shiftEndpoints: () => ({
    today: async () => mockToday,
    myShifts: async () => ({ items: [{ id: 'sh2', facilityId: null, startTime: new Date(Date.now() + 86_400_000).toISOString(), endTime: new Date(Date.now() + 86_400_000 + 8 * 3600_000).toISOString(), role: 'triage_nurse', assignedArea: 'Ward B night (demo)', status: 'scheduled', version: 1 }], nextCursor: null }),
    clockIn: jest.fn(),
  }),
}));

const detail = (o: Partial<{ start: string; end: string; status: string; canClockIn: boolean }> = {}) => ({ shift: {
  shift: { id: 'sh1', facilityId: 'FAC-DEMO-1', startTime: o.start ?? day(0, 1), endTime: o.end ?? day(23, 59), role: 'triage_nurse', assignedArea: 'Paediatric emergency and observation unit, ground floor east wing (demo)', status: o.status ?? 'scheduled', version: 1 },
  attendance: null, flags: { late: null, lateMinutes: null, earlyLeave: null, earlyLeaveMinutes: null }, colleagues: ['Colleague Example A (demo)', 'Colleague Example B (demo)'],
  clockEnabled: true, canClockIn: o.canClockIn ?? true, canClockOut: false } });

/** No fixed pixel widths inside the card: everything flexes / wraps. */
function fixedWidths() {
  return [...document.querySelectorAll<HTMLElement>('div')].filter((el) => /(^|;)\s*width:\s*\d+px/.test(el.getAttribute('style') ?? '') && el.offsetParent !== null && (el.getAttribute('style') ?? '').includes('width') && !(el.getAttribute('style') ?? '').includes('height'));
}
const lineClamped = (s: string) => [...document.querySelectorAll<HTMLElement>('div')].some((el) => el.textContent === s && /line-clamp|text-overflow: ellipsis/.test(el.getAttribute('style') ?? ''));

describe('home shift card', () => {
  it('on shift now at 320 pt: time range, ward, chip and ONE primary action (Clock in); colleagues moved to detail', async () => {
    mockToday = detail();
    await render(<TodayShiftTile />, { width: 320 });
    const s = text();
    expect(s).toContain('On shift now');
    expect(s).toMatch(/00:01–23:59/);
    expect(s).toContain('Paediatric emergency');
    expect(s).not.toContain('Colleague Example');
    expect(document.querySelectorAll('[role="button"]')).toHaveLength(1);
    expect(document.querySelector('[aria-label="Clock in"]')).not.toBeNull();
    expect(lineClamped('00:01–23:59')).toBe(false); // the time is never truncated
    expect(fixedWidths()).toEqual([]);
  });
  it('starts later: "Starts in" chip and View shift when clock-in is not open yet (French, 320 pt)', async () => {
    const start = new Date(Date.now() + 2 * 3600_000); const end = new Date(Date.now() + 10 * 3600_000);
    mockToday = detail({ start: start.toISOString(), end: end.toISOString(), canClockIn: false });
    await render(<TodayShiftTile />, { width: 320, lang: 'fr' });
    expect(text()).toContain('Commence dans 2 h');
    expect(document.querySelector('[aria-label="Voir la garde"]')).not.toBeNull();
    expect(document.querySelectorAll('[role="button"]')).toHaveLength(1);
  });
  it('off today: shows the next shift instead', async () => {
    mockToday = { shift: null };
    await render(<TodayShiftTile />, { width: 320 });
    expect(text()).toContain('Off today');
    expect(text()).toContain('Ward B night (demo)');
    expect(document.querySelector('[aria-label="View shift"]')).not.toBeNull();
  });
});
