import { CHECK_THROTTLE_MS, releaseFromManifest, restartBlock, shouldCheck, shouldShowWhatsNew, showBanner, SNOOZE_MS } from '../updatePolicy';

const ready = { phase: 'ready' as const, unsavedForms: 0, replaying: false, pendingWrites: 0, online: true };

describe('shouldCheck', () => {
  const base = { now: 10 * CHECK_THROTTLE_MS, lastCheckAt: null, phase: 'idle' as const, enabled: true, online: true };
  it('checks on first launch', () => expect(shouldCheck(base)).toBe(true));
  it('throttles foreground checks', () => {
    expect(shouldCheck({ ...base, lastCheckAt: base.now - CHECK_THROTTLE_MS + 1 })).toBe(false);
    expect(shouldCheck({ ...base, lastCheckAt: base.now - CHECK_THROTTLE_MS })).toBe(true);
  });
  it('a manual check ignores the throttle', () => expect(shouldCheck({ ...base, lastCheckAt: base.now - 1, force: true })).toBe(true));
  it('never while offline, disabled, busy or already ready', () => {
    expect(shouldCheck({ ...base, online: false, force: true })).toBe(false);
    expect(shouldCheck({ ...base, enabled: false, force: true })).toBe(false);
    for (const phase of ['checking', 'downloading', 'ready'] as const) expect(shouldCheck({ ...base, phase, force: true })).toBe(false);
  });
});

describe('restart is held while unsaved or syncing', () => {
  it('ready and idle: restart allowed', () => expect(restartBlock(ready)).toBeNull());
  it('not before the download finished', () => expect(restartBlock({ ...ready, phase: 'downloading' })).toBe('notReady'));
  it('not while a form has unsaved input', () => expect(restartBlock({ ...ready, unsavedForms: 1 })).toBe('unsaved'));
  it('not while the offline queue is replaying', () => expect(restartBlock({ ...ready, replaying: true })).toBe('syncing'));
  it('not while writes are pending and the device is online (they are about to send)', () => expect(restartBlock({ ...ready, pendingWrites: 2 })).toBe('syncing'));
  it('pending writes while OFFLINE do not block: they survive the restart encrypted on the device', () =>
    expect(restartBlock({ ...ready, pendingWrites: 2, online: false })).toBeNull());
  it('unsaved wins over syncing', () => expect(restartBlock({ ...ready, unsavedForms: 1, replaying: true })).toBe('unsaved'));
});

describe('showBanner', () => {
  const b = { ...ready, snoozedUntil: null, now: 1_000 };
  it('shows when ready', () => expect(showBanner(b)).toBe(true));
  it('hidden while a form is unsaved', () => expect(showBanner({ ...b, unsavedForms: 2 })).toBe(false));
  it('shown (with restart held) while syncing', () => {
    expect(showBanner({ ...b, replaying: true })).toBe(true);
    expect(restartBlock({ ...b, replaying: true })).toBe('syncing');
  });
  it('hidden while snoozed, back after', () => {
    expect(showBanner({ ...b, snoozedUntil: b.now + SNOOZE_MS })).toBe(false);
    expect(showBanner({ ...b, snoozedUntil: b.now - 1 })).toBe(true);
  });
  it('nothing before ready', () => expect(showBanner({ ...b, phase: 'idle' })).toBe(false));
});

describe('releaseFromManifest', () => {
  const release = { version: '1.0.1', en: ['Faster search'], fr: ['Recherche plus rapide'] };
  it('reads EAS (expo-updates) manifests', () => expect(releaseFromManifest({ id: 'u1', extra: { expoClient: { extra: { release } } } })).toEqual(release));
  it('reads classic manifests', () => expect(releaseFromManifest({ extra: { release } })).toEqual({ ...release }));
  it('tolerates missing or malformed data', () => {
    expect(releaseFromManifest(null)).toBeNull();
    expect(releaseFromManifest({ extra: { expoClient: { extra: {} } } })).toBeNull();
    expect(releaseFromManifest({ extra: { expoClient: { extra: { release: { version: 3, en: 'x', fr: [1, 'ok'] } } } } })).toEqual({ version: null, en: [], fr: ['ok'] });
  });
});

describe("What's new", () => {
  it('shows once after an update applied', () => {
    expect(shouldShowWhatsNew('u2', 'embedded', false)).toBe(true);
    expect(shouldShowWhatsNew('u2', 'u1', false)).toBe(true);
    expect(shouldShowWhatsNew('u2', 'u2', false)).toBe(false);
  });
  it('not on a fresh install, the embedded bundle, or before storage was read', () => {
    expect(shouldShowWhatsNew('u2', null, false)).toBe(false);
    expect(shouldShowWhatsNew(null, 'u1', true)).toBe(false);
    expect(shouldShowWhatsNew('u2', undefined, false)).toBe(false);
  });
});
