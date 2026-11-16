import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import { PatientVitalsTrend } from '../PatientVitalsTrend.tsx';
import { VitalsTrendChart } from '../VitalsTrendChart.tsx';
import { toTrendRows } from '../../api/vitalsHistoryApi';
import { installApi, off } from './wiringTestApi';

afterEach(off);
const P = '/api/v1/outpatient-clinical/patients/p-1/vitals-history';
const pt = (id: string, at: string, v: object) => ({ source: 'triage', id, patientId: 'p-1', recordedAt: at, vitals: v });

describe('vitals history wiring', () => {
  it('toTrendRows: oldest first, null stays a gap (never 0)', () => {
    const rows = toTrendRows([pt('b', '2026-02-02T10:00:00Z', { heartRate: 80, systolicBp: null }) as any, pt('a', '2026-01-01T10:00:00Z', { heartRate: null, systolicBp: 120 }) as any]);
    expect(rows.map((r) => r.date)).toEqual(['2026-01-01', '2026-02-02']);
    expect(rows[0].heartRate).toBeUndefined();
    expect(rows[1].systolicBp).toBeUndefined();
    expect(rows[0].systolicBp).toBe(120);
  });
  it('flag OFF: offline copy, no request to the history endpoint', async () => {
    const reqs = installApi([]);
    render(<PatientVitalsTrend patientId="p-101" language="en" />);
    await new Promise((r) => setTimeout(r, 20));
    expect(reqs.filter((r) => r.path.includes('vitals-history'))).toHaveLength(0);
    expect(screen.queryByTestId('vitals-history-source')).toBeNull();
  });
  it('flag ON: reads the server history and says so (PatientVitalsTrend)', async () => {
    const reqs = installApi(['outpatient_clinical'], { [`GET ${P}`]: () => ({ items: [pt('a', '2026-01-01T10:00:00Z', { heartRate: 70 })] }) });
    render(<PatientVitalsTrend patientId="p-1" language="en" />);
    expect((await screen.findByTestId('vitals-history-source')).textContent).toMatch(/recorded on the server/);
    expect(reqs.some((r) => r.path.startsWith(P))).toBe(true);
  });
  it('flag ON, empty history: says nothing was recorded, no invented data (VitalsTrendChart)', async () => {
    installApi(['outpatient_clinical'], { [`GET ${P}`]: () => ({ items: [] }) });
    render(<VitalsTrendChart patientId="p-1" patientName="Synthetic" />);
    expect((await screen.findByTestId('vitals-history-source')).textContent).toMatch(/No vitals have been recorded/);
  });
  it('flag ON, read fails: visible alert and the offline copy stays', async () => {
    installApi(['outpatient_clinical'], { [`GET ${P.replace('p-1', 'p-101')}`]: () => ({ status: 500, body: { status: 500, detail: 'boom' } }) });
    render(<PatientVitalsTrend patientId="p-101" language="en" />);
    expect(await screen.findByTestId('vitals-history-error')).toHaveTextContent('showing the copy on this device');
  });
});
