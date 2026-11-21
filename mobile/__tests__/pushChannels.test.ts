/** Every channel id the server (PushNotificationSender.ANDROID_CHANNELS) can send must exist on Android, or the push is dropped. */
import { ANDROID_CHANNELS, CHANNEL_NAMES, ensureNotificationChannels, PUSH_CHANNELS, pushTarget } from '../src/push';

// docs/ALERTING_STANDARD.md (server contract on feat/alerting): id, importance, sound, bypassDnd, name EN, name FR
const SERVER_CHANNELS = [
  ['emergency', 'MAX', 'default', true, 'Emergency codes', "Codes d'urgence"],
  ['stat', 'MAX', 'default', false, 'Critical results', 'Résultats critiques'],
  ['urgent', 'HIGH', 'default', false, 'Urgent alerts', 'Alertes urgentes'],
  ['important', 'HIGH', 'default', false, 'Important', 'Important'],
  ['messages', 'HIGH', 'default', false, 'Health Chats', 'Discussions santé'],
  ['shifts', 'HIGH', 'default', false, 'Shifts', 'Gardes'],
  ['default', 'DEFAULT', null, false, 'Medicabria', 'Medicabria'],
] as const;

it('the channel constant is exactly the server list', () => {
  expect(ANDROID_CHANNELS.map((c) => [c.id, c.importance, c.sound, c.bypassDnd, c.en, c.fr])).toEqual(SERVER_CHANNELS.map((c) => [...c]));
  expect([...PUSH_CHANNELS]).toEqual(SERVER_CHANNELS.map((c) => c[0]));
});

it('creates exactly the server channels with EN/FR names, importance, sound and bypassDnd', async () => {
  const calls: Record<string, Record<string, unknown>> = {};
  const n = { AndroidImportance: { DEFAULT: 3, HIGH: 4, MAX: 5 }, AndroidNotificationVisibility: { PRIVATE: 0 },
    setNotificationChannelAsync: async (id: string, c: Record<string, unknown>) => { calls[id] = c; } };
  await ensureNotificationChannels(n, 'android');
  expect(Object.keys(calls).sort()).toEqual(SERVER_CHANNELS.map((c) => c[0]).sort());
  expect(calls.emergency).toMatchObject({ importance: 5, sound: 'default', bypassDnd: true, name: "Emergency codes / Codes d'urgence", enableLights: true, lockscreenVisibility: 0 });
  expect(calls.stat).toMatchObject({ importance: 5, sound: 'default', bypassDnd: false, name: 'Critical results / Résultats critiques' });
  expect(calls.stat!.vibrationPattern).toEqual(expect.any(Array));
  expect(calls.urgent).toMatchObject({ importance: 4, sound: 'default', bypassDnd: false, name: 'Urgent alerts / Alertes urgentes' });
  expect(calls.important).toMatchObject({ importance: 4, name: 'Important' });
  expect(calls.messages).toMatchObject({ importance: 4, name: 'Health Chats / Discussions santé' });
  expect(calls.shifts).toMatchObject({ importance: 4, name: 'Shifts / Gardes' });
  expect(calls.default).toMatchObject({ importance: 3, sound: null, bypassDnd: false, name: 'Medicabria' });
  for (const c of PUSH_CHANNELS) { expect(CHANNEL_NAMES[c].en).toBeTruthy(); expect(CHANNEL_NAMES[c].fr).toBeTruthy(); }
});

it('does nothing on iOS', async () => {
  const set = jest.fn();
  await ensureNotificationChannels({ AndroidImportance: { DEFAULT: 3, HIGH: 4 }, setNotificationChannelAsync: set }, 'ios');
  expect(set).not.toHaveBeenCalled();
});

it('an emergency.* data key opens the active broadcast screen; others do not', () => {
  expect(pushTarget({ key: 'emergency.code_called', severity: 'emergency' })).toBe('/(staff)/emergency');
  expect(pushTarget({ key: 'result.critical_available' })).toBeNull();
  expect(pushTarget(undefined)).toBeNull();
  expect(pushTarget({ key: 42 })).toBeNull();
});
