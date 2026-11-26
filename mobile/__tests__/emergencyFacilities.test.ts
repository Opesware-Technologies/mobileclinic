/** Codex #354: active emergencies are fetched across all authorised facilities and each card names its facility. */
import { activeBroadcastsQuery, broadcastFacilityName, EM_ACTIVE_KEY } from '../src/emergency/logic';


const names = [{ facilityId: 'FAC-A', name: 'Hospital A' }, { facilityId: 'FAC-B', name: 'Health Centre B' }];

describe('active emergency broadcasts', () => {
  it('never filters by the selected facility: one query for every authorised facility', async () => {
    const emergencyActive = jest.fn(async () => ({ items: [] }));
    const q = activeBroadcastsQuery({ emergencyActive });
    expect(q.queryKey).toEqual([EM_ACTIVE_KEY]);
    await q.queryFn();
    expect(emergencyActive).toHaveBeenCalledWith(undefined);
  });
  it('each card shows its own facility name, whether one facility, "All facilities" or none is selected', () => {
    expect(broadcastFacilityName({ facilityId: 'FAC-B' }, names)).toBe('Health Centre B');
    expect(broadcastFacilityName({ facilityId: 'FAC-A' }, names)).toBe('Hospital A');
    expect(broadcastFacilityName({ facilityId: 'FAC-X' }, names)).toBe('FAC-X'); // name list not loaded / unknown: the id
    expect(broadcastFacilityName({ facilityId: 'FAC-B' }, undefined)).toBe('FAC-B');
  });
});
