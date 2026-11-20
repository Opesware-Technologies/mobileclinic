/** Every channel id the server (ExpoPushNotificationSender) can send must exist on Android, or the push is dropped. */
import { CHANNEL_NAMES, ensureNotificationChannels, PUSH_CHANNELS } from '../src/push';

const SERVER_CHANNELS = ['default', 'shifts', 'stat', 'urgent', 'messages'];

it('creates every server channel with EN/FR names and the right importance', async () => {
  const calls: Record<string, Record<string, unknown>> = {};
  const n = { AndroidImportance: { DEFAULT: 3, HIGH: 4, MAX: 5 }, AndroidNotificationVisibility: { PRIVATE: 0 },
    setNotificationChannelAsync: async (id: string, c: Record<string, unknown>) => { calls[id] = c; } };
  await ensureNotificationChannels(n, 'android');
  for (const id of SERVER_CHANNELS) expect(calls[id]).toBeDefined();
  expect([...PUSH_CHANNELS].sort()).toEqual([...SERVER_CHANNELS].sort());
  expect(calls.stat).toMatchObject({ importance: 5, sound: 'default', enableLights: true, lockscreenVisibility: 0, name: 'Critical alerts / Alertes critiques' });
  expect(calls.stat!.vibrationPattern).toEqual(expect.any(Array));
  expect(calls.urgent).toMatchObject({ importance: 4, sound: 'default' });
  expect(calls.messages).toMatchObject({ importance: 4, name: 'Health Chats / Discussions santé' });
  for (const c of PUSH_CHANNELS) { expect(CHANNEL_NAMES[c].en).toBeTruthy(); expect(CHANNEL_NAMES[c].fr).toBeTruthy(); }
});
