import { beforeEach, expect, it, vi } from 'vitest';
import { mapServerRoles, primaryRole } from '../../navigation/roles';

const firebase = vi.hoisted(() => ({ profile: vi.fn(), write: vi.fn() }));
vi.mock('firebase/auth', () => ({
  signInWithPopup: async () => ({user: {uid: 'synthetic-user', getIdToken: async () => 'synthetic-test-token'}}),
  signOut: vi.fn(), onAuthStateChanged: vi.fn(),
}));
vi.mock('firebase/firestore', () => ({
  doc: vi.fn(), getDoc: firebase.profile, setDoc: firebase.write, serverTimestamp: () => 0,
}));
vi.mock('../firebase.ts', () => ({auth: {}, db: {}, googleAuthProvider: {}, testFirestoreConnection: vi.fn()}));
import { signInWithGoogle } from '../firebaseLogin';

beforeEach(() => { vi.clearAllMocks(); });

it('a missing Firebase assignment cannot provision or restore a clinician role', async () => {
  firebase.profile.mockResolvedValue({exists: () => false});
  const first = await signInWithGoogle();
  expect(first.storedRole).toBeNull();
  expect(primaryRole(mapServerRoles(first.storedRole ? [first.storedRole] : []))).toBe('unassigned');
  expect(firebase.write).not.toHaveBeenCalled();
});

it('a failed lookup leaves the identity unassigned and does not write a role', async () => {
  firebase.profile.mockRejectedValue(new Error('synthetic unavailable configuration'));
  expect((await signInWithGoogle()).storedRole).toBeNull();
  expect(firebase.write).not.toHaveBeenCalled();
});

it('retains a role explicitly present in a pre-provisioned Firebase profile', async () => {
  firebase.profile.mockResolvedValue({exists: () => true, data: () => ({role: 'ward_nurse'})});
  expect((await signInWithGoogle()).storedRole).toBe('ward_nurse');
  expect(firebase.write).not.toHaveBeenCalled();
});
