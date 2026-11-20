import { bandTone, draftComplete, emptyDraft, flowProblem, NEWS2_STRINGS, toObservations, trendPoints, type News2 } from '../src/news2/news2';

const computed = (score: number, triggerCode: News2['triggerCode']): News2 => ({
  status: 'computed', reason: null, score, riskLevel: triggerCode === 'HIGH' ? 'high' : triggerCode === 'MEDIUM' ? 'medium' : 'low', triggerCode, redParameters: [],
  escalationResponder: null, escalationResponseTime: null, responsibleClinicianNotified: false, policyVersion: 0, policyLabel: 'synthetic', notice: 'n',
});

describe('NEWS2 inputs (C-10)', () => {
  it('requires every explicit choice and never defaults one', () => {
    const d = emptyDraft();
    expect(draftComplete(d)).toBe(false);
    expect(toObservations(d)).toBeNull();
    const full = { ...d, consciousness: 'C' as const, onSupplementalO2: false, spo2Scale: 'SCALE_1' as const, pregnancyStatus: 'NOT_PREGNANT' as const };
    expect(draftComplete(full)).toBe(true);
    expect(draftComplete({ ...full, spo2Scale: null })).toBe(false);
    expect(draftComplete({ ...full, pregnancyStatus: null })).toBe(false);
  });

  it('sends device and flow only when on oxygen', () => {
    const base = { ...emptyDraft(), consciousness: 'A' as const, spo2Scale: 'SCALE_2' as const, pregnancyStatus: 'NOT_PREGNANT' as const };
    expect(toObservations({ ...base, onSupplementalO2: false, o2Device: 'venturi_mask', o2Flow: '4' })).toMatchObject({ onSupplementalO2: false, o2Device: null, o2FlowLPerMin: null });
    expect(toObservations({ ...base, onSupplementalO2: true, o2Device: 'venturi_mask', o2Flow: '4,5' })).toMatchObject({ onSupplementalO2: true, o2Device: 'venturi_mask', o2FlowLPerMin: 4.5 });
    expect(flowProblem('101')).toBe('flowInvalid');
    expect(flowProblem('')).toBeNull();
  });
});

describe('NEWS2 display', () => {
  it('maps the server trigger to a band tone', () => {
    expect(bandTone(computed(7, 'HIGH'))).toBe('danger');
    expect(bandTone(computed(5, 'MEDIUM'))).toBe('warning');
    expect(bandTone(computed(3, 'RED_SINGLE_PARAMETER'))).toBe('warning');
    expect(bandTone(computed(1, 'LOW'))).toBe('success');
    expect(bandTone({ status: 'not_enabled', triggerCode: null })).toBe('neutral');
  });

  it('trend keeps computed scores only, oldest first', () => {
    const pts = trendPoints([
      { recordedAt: '2026-11-19T10:00:00Z', news2: computed(6, 'MEDIUM') },
      { recordedAt: '2026-11-19T08:00:00Z', news2: computed(2, 'LOW') },
      { recordedAt: '2026-11-19T09:00:00Z', news2: { ...computed(0, 'LOW'), status: 'not_applicable', score: null } },
      { recordedAt: '2026-11-19T07:00:00Z' },
    ]);
    expect(pts.map((p) => p.score)).toEqual([2, 6]);
  });

  it('has every string in EN and FR', () => {
    expect(Object.keys(NEWS2_STRINGS.fr).sort()).toEqual(Object.keys(NEWS2_STRINGS.en).sort());
    Object.values(NEWS2_STRINGS.fr).forEach((v) => expect(v.length).toBeGreaterThan(0));
  });
});
