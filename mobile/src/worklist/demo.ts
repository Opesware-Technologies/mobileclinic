/** Synthetic demo responses for "My worklist" (EXPO_PUBLIC_DEMO builds and the UI audit). No real people or patients. */
const iso = (minAgo: number) => new Date(Date.now() - minAgo * 60_000).toISOString();

const item = (id: string, status: string, sourceType: string, priority: string, origin: string, minAgo: number, extra: Record<string, unknown> = {}) => ({
  id, facilityId: 'FAC-DEMO-1', patientId: 'p2', sourceType, sourceId: `src-${id}`, sourceVersion: '1', origin, priority, status, legacyTaskType: sourceType === 'lab_result' ? 'result_sign_off' : 'follow_up',
  summaryEn: ({ lab_result: 'Lab result to follow up', imaging_result: 'Imaging result to follow up', handover_item: 'Handover item to follow up' } as Record<string, string>)[sourceType] ?? 'Task to follow up',
  summaryFr: ({ lab_result: 'Résultat de laboratoire à suivre', imaging_result: 'Résultat d’imagerie à suivre', handover_item: 'Élément de relève à suivre' } as Record<string, string>)[sourceType] ?? 'Tâche à suivre',
  conversationId: origin === 'chat' ? 'cv1' : null, chatMessageId: origin === 'chat' ? 'cm1' : null, acknowledgedAt: iso(minAgo), acknowledgedBy: 'demo-user',
  startedAt: null, completedAt: null, completedBy: null, completionNote: null, createdAt: iso(minAgo), updatedAt: iso(minAgo), version: 1, ...extra,
});

export const DEMO_WORKLIST = [
  item('wl1', 'TODO', 'lab_result', 'critical', 'chat', 12),
  item('wl2', 'TODO', 'handover_item', 'routine', 'chat', 95),
  item('wl3', 'IN_PROGRESS', 'imaging_result', 'high', 'result_loop', 240, { startedAt: iso(30), version: 2 }),
  item('wl4', 'DONE', 'lab_result', 'routine', 'result_loop', 2000, { completedAt: iso(1500), completedBy: 'demo-user', completionNote: 'Synthetic: reviewed, no action.', version: 3 }),
];

export const worklistDemoRoutes: [RegExp, () => unknown][] = [
  [/worklist\/mine\/[^/]+$/, () => ({ item: DEMO_WORKLIST[0], chat: { conversationId: 'cv1', messageId: 'cm1', href: '' }, source: { type: 'lab_result', id: 'src-wl1', version: '1', href: null }, links: [] })],
  [/worklist\/mine$/, () => ({ items: DEMO_WORKLIST, nextCursor: null })],
];
