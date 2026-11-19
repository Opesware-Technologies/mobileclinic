import { describe, it, expect, vi, beforeEach } from 'vitest';
import { emergencyBroadcastService } from '../../services/emergencyBroadcastService.ts';
import { createEmergencyServerSync, fromServer } from '../emergencyBroadcastSync';

vi.mock('../../services/audioAlarmService.ts', () => ({
  audioAlarmService: { playCodeAlarm: vi.fn(), playAcknowledgmentChime: vi.fn(), stopAlarm: vi.fn() },
}));

const flush = () => new Promise((r) => setTimeout(r, 0));

function serverView(over: Record<string, unknown> = {}) {
  return { id: 'srv-1', status: 'active', acknowledgedBy: [{ name: 'Dr A', role: 'doctor', timestamp: '2026-01-01T00:00:00Z' }],
    checklist: [{ id: 'chk-0', label: 'x', checked: false, checkedBy: null, checkedAt: null }], delivery: 'queued', version: 0, ...over };
}

describe('emergency broadcast server mirror', () => {
  beforeEach(() => { emergencyBroadcastService.setServerSync(null); emergencyBroadcastService.standDownBroadcast('reset'); });

  it('flag OFF: purely local, no server calls', () => {
    const b = emergencyBroadcastService.triggerBroadcast({ codeType: 'code_blue', title: 't', location: 'ER', initiatorName: 'Dr A', initiatorRole: 'doctor' });
    expect(emergencyBroadcastService.getActiveBroadcast()?.id).toBe(b.id);
  });

  it('flag ON: local fires first, server state then wins and later actions use the server id', async () => {
    const api = {
      triggerEmergencyBroadcast: vi.fn().mockResolvedValue(serverView()),
      acknowledgeEmergencyBroadcast: vi.fn().mockResolvedValue(serverView({ status: 'acknowledged' })),
      toggleEmergencyChecklistItem: vi.fn().mockResolvedValue(serverView({ checklist: [{ id: 'chk-0', label: 'x', checked: true, checkedBy: 'Dr B', checkedAt: '2026-01-01T00:01:00Z' }] })),
      standDownEmergencyBroadcast: vi.fn().mockResolvedValue(serverView({ status: 'resolved' })),
    };
    emergencyBroadcastService.setServerSync(createEmergencyServerSync(api as never, () => 'fac-1'));
    const b = emergencyBroadcastService.triggerBroadcast({ codeType: 'code_blue', title: 't', location: 'ER', initiatorName: 'Dr A', initiatorRole: 'doctor' });
    expect(emergencyBroadcastService.getActiveBroadcast()?.status).toBe('active');
    expect(api.triggerEmergencyBroadcast.mock.calls[0][0].facilityId).toBe('fac-1');
    await flush();
    emergencyBroadcastService.toggleChecklistItem('chk-0', 'Dr B');
    await flush(); await flush();
    expect(api.toggleEmergencyChecklistItem).toHaveBeenCalledWith('srv-1', 'chk-0', { responderName: 'Dr B' });
    const active = emergencyBroadcastService.getActiveBroadcast();
    expect(active?.id).toBe(b.id);
    expect(active?.checklist[0].checkedBy).toBe('Dr B');
    emergencyBroadcastService.standDownBroadcast('Dr C');
    await flush(); await flush();
    expect(api.standDownEmergencyBroadcast).toHaveBeenCalledWith('srv-1', { resolverName: 'Dr C' });
  });

  it('server failure keeps the local broadcast (offline by design)', async () => {
    const api = { triggerEmergencyBroadcast: vi.fn().mockRejectedValue(new Error('offline')) };
    emergencyBroadcastService.setServerSync(createEmergencyServerSync(api as never, () => 'fac-1'));
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => {});
    const b = emergencyBroadcastService.triggerBroadcast({ codeType: 'trauma', title: 't', location: 'ER', initiatorName: 'Dr A', initiatorRole: 'doctor' });
    await flush();
    expect(emergencyBroadcastService.getActiveBroadcast()?.id).toBe(b.id);
    warn.mockRestore();
  });

  it('maps null server fields to undefined', () => {
    expect(fromServer(serverView() as never).checklist?.[0].checkedBy).toBeUndefined();
  });
});
