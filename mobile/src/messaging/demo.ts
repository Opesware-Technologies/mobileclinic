/** Synthetic demo responses for secure messaging (EXPO_PUBLIC_DEMO builds and the UI audit). No real people or patients. */
const iso = (minAgo: number) => new Date(Date.now() - minAgo * 60_000).toISOString();

const conv = {
  id: 'cv1', facilityId: 'FAC-DEMO-1', kind: 'care_team', title: 'Care team', patientId: 'p2', encounterId: null, department: null, createdBy: 'demo-user', createdAt: iso(300), lastMessageAt: iso(4), version: 1, muted: false,
  members: [{ actorId: 'demo-user', displayName: 'Demo User', joinedAt: iso(300), joinedReason: 'creator', muted: false }, { actorId: 'rn1', displayName: 'Nurse Demo (synthetic)', joinedAt: iso(300), joinedReason: 'care_team', muted: false }],
  routedTo: [],
};
const messages = [
  { id: 'cm1', conversationId: 'cv1', seq: 1, senderActor: 'rn1', senderName: 'Nurse Demo (synthetic)', kind: 'user', body: null, priority: 'urgent', template: 'sbar',
    fields: { situation: 'Synthetic: NEWS2 rose to 6.', background: 'Synthetic: day 2 post-op.', assessment: 'Synthetic: possible sepsis.', recommendation: 'Synthetic: review within 30 min.' },
    requiresAck: true, sentAt: iso(30), mine: false, readCount: 1, acks: [], myReadAt: iso(20), myAckAt: null, escalated: false, chartedNoteId: null, chartedAt: null, items: [{ position: 0, label: 'Vitals / NEWS2' }] },
  { id: 'cm2', conversationId: 'cv1', seq: 2, senderActor: 'demo-user', senderName: 'Demo User', kind: 'user', body: 'Coming now. Result attached (synthetic).', priority: 'routine', template: null, fields: null,
    requiresAck: false, sentAt: iso(4), mine: true, readCount: 1, acks: [], myReadAt: iso(4), myAckAt: null, escalated: false, chartedNoteId: null, chartedAt: null, items: [{ position: 0, label: 'Lab result' }],
    attachments: [
      { id: 'att-demo-1', conversationId: 'cv1', messageId: 'cm2', kind: 'image', contentType: 'image/jpeg', fileName: 'wound-day2-synthetic.jpg', byteSize: 412_000, width: 1600, height: 1200,
        uploaderActor: 'demo-user', uploaderName: 'Demo User', uploadedAt: iso(5), hasThumbnail: true, canShare: false },
      { id: 'att-demo-2', conversationId: 'cv1', messageId: 'cm2', kind: 'document', contentType: 'application/pdf', fileName: 'Discharge summary (synthetic).pdf', byteSize: 184_000, width: null, height: null,
        uploaderActor: 'demo-user', uploaderName: 'Demo User', uploadedAt: iso(5), hasThumbnail: false, canShare: false },
    ] },
];

export const messagingDemoRoutes: [RegExp, () => unknown][] = [
  [/clinical-messaging\/conversations$/, () => ({ items: [
    { id: 'cv1', kind: 'care_team', title: 'Care team', patientId: 'p2', department: null, lastMessageAt: iso(4), unread: 1, unreadUrgent: 1, muted: false, lastSenderName: 'Demo User', lastPriority: 'routine' },
    { id: 'cv2', kind: 'consult', title: 'Cardiology consult', patientId: null, department: 'Cardiology', lastMessageAt: iso(90), unread: 0, unreadUrgent: 0, muted: false, lastSenderName: 'Dr Demo (synthetic)', lastPriority: 'routine' },
    { id: 'cv3', kind: 'direct', title: 'Direct', patientId: null, department: null, lastMessageAt: iso(600), unread: 0, unreadUrgent: 0, muted: true, lastSenderName: 'Pharmacist Demo', lastPriority: 'routine' },
  ], nextCursor: null, totalUnread: 1 })],
  [/clinical-messaging\/conversations\/[^/]+\/messages$/, () => ({ items: [...messages].reverse(), oldestSeq: 1, newestSeq: 2 })],
  [/clinical-messaging\/conversations\/[^/]+$/, () => conv],
  [/clinical-messaging\/messages\/[^/]+\/items\/\d+$/, () => ({ cleared: false, type: null, label: 'Clinical item', id: null, quotedVersion: null, currentVersion: null, changedSinceQuoted: null, title: null, content: null })],
  [/clinical-messaging\/directory$/, () => [{ actorId: 'rn1', displayName: 'Nurse Demo (synthetic)', title: 'Triage Nurse', department: 'Clinical OPD', staffNumber: 'DEMO-N1', facilityId: 'FAC-DEMO-1' }]],
  [/clinical-messaging\/on-call$/, () => []],
  [/clinical-messaging\/attachment-policy$/, () => ({ maxBytes: 10 * 1024 * 1024, imagesEnabled: true, documentsEnabled: true, imageTypes: ['image/jpeg', 'image/png'], documentTypes: ['application/pdf'],
    maxPerMessage: 5, maxImageSide: 4096, sharePatientData: false, shareOther: false, updatedBy: null, updatedAt: null, version: 0 })],
  // built-in purpose list (tenant not configured); POST .../disclosures/resolution and /platform/my-telemetry use the generic demo 201
  [/clinical-messaging\/disclosure-purposes$/, () => ({ version: 0, configured: false, purposes: ['consult', 'second_opinion', 'handover', 'referral', 'medication_query', 'result_review', 'other']
    .map((code, position) => ({ code, label: code, requiresText: code === 'other', active: true, position })) })],
];
