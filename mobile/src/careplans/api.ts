/**
 * Care plans (backend module care_plans, flag api.care_plans). Staff: caseload, due / overdue visits, monthly reviews, enrolment. Patient (portal, own linked
 * patient only): my plans, "your day", tasks, education, progress, subscribe / unsubscribe, pay (mobile money), Health Chat with the care team (NOT emergencies).
 * Writes carry an Idempotency-Key; state changes an If-Match version. In demo mode (EXPO_PUBLIC_DEMO=1) a synthetic client answers.
 */
import { newIdempotencyKey, type ApiClient } from '../api/client';
import { DEMO } from '../demo/demo';
import { carePlanDemoClient } from './demo';

const e = encodeURIComponent;
const B = '/api/v1/care-plans';
const P = (pid: string) => `${B}/portal/patients/${e(pid)}`;
export const carePlanPaths = {
  enrolments: `${B}/enrolments`,
  enrolment: (id: string) => `${B}/enrolments/${e(id)}`,
  transition: (id: string) => `${B}/enrolments/${e(id)}/transitions`,
  acceptance: (id: string) => `${B}/enrolments/${e(id)}/acceptance`,
  visitTransition: (id: string, vid: string) => `${B}/enrolments/${e(id)}/visits/${e(vid)}/transitions`,
  progress: (id: string) => `${B}/enrolments/${e(id)}/progress`,
  reviews: (id: string) => `${B}/enrolments/${e(id)}/reviews`,
  sign: (rid: string) => `${B}/reviews/${e(rid)}/sign`,
  reviewsDue: `${B}/reviews/due`,
  due: `${B}/caseload/due`,
  overdue: `${B}/caseload/overdue`,
  summary: `${B}/caseload/summary`,
  templates: `${B}/templates`,
  staffChat: (id: string) => `${B}/enrolments/${e(id)}/chat/messages`,
  myPlans: (pid: string) => P(pid),
  catalogue: (pid: string) => `${P(pid)}/catalogue`,
  subscribe: (pid: string) => `${P(pid)}/subscriptions`,
  pay: (pid: string, sid: string) => `${P(pid)}/subscriptions/${e(sid)}/payments`,
  renew: (pid: string, sid: string) => `${P(pid)}/subscriptions/${e(sid)}/renewal`,
  unsubscribe: (pid: string, eid: string) => `${P(pid)}/enrolments/${e(eid)}/unsubscribe`,
  myProgress: (pid: string, eid: string) => `${P(pid)}/enrolments/${e(eid)}/progress`,
  education: (pid: string, eid: string) => `${P(pid)}/enrolments/${e(eid)}/education`,
  myVisits: (pid: string, eid: string) => `${P(pid)}/enrolments/${e(eid)}/visits`,
  chat: (pid: string, eid: string) => `${P(pid)}/enrolments/${e(eid)}/chat`,
  chatMessages: (pid: string, eid: string) => `${P(pid)}/enrolments/${e(eid)}/chat/messages`,
} as const;

export type EnrolmentStatus = 'pending_acceptance' | 'pending_payment' | 'active' | 'paused' | 'completed' | 'withdrawn' | 'discharged' | 'declined';
export type VisitStatus = 'planned' | 'booked' | 'attended' | 'missed' | 'excused' | 'cancelled';
export interface DayRule { weekday: string | null; monthDay: number | null; time: string; timeZone: string }
export interface Enrolment {
  id: string; facilityId: string; patientId: string; templateId: string; templateVersionNo: number; origin: 'clinician' | 'self_subscribe'; status: EnrolmentStatus;
  primaryClinicianId: string | null; careTeam: string[]; dayRule: DayRule | null; startDate: string | null; endDate: string | null; nextVisitAt: string | null; lastVisitAt: string | null;
  missedCount: number; registryKind: string | null; registryRef: string | null; version: number;
}
export interface Visit { id: string; enrolmentId: string; seq: number; plannedAt: string; appointmentId: string | null; status: VisitStatus; bookingError: string | null; escalationStep: number; followUpId: string | null; version: number }
export interface Subscription { id: string; enrolmentId: string; status: 'pending_payment' | 'active' | 'past_due' | 'cancelled'; amountXaf: number | null; billingPeriod: string | null; periodStart: string | null; periodEnd: string | null; invoiceId: string | null; paidInvoiceId: string | null; version: number }
export interface Template { id: string; code: string; nameEn: string; nameFr: string; conditionTag: string; visibility: string; status: string; publishedVersionNo: number | null; version: number }
export interface Task { kind: 'visit' | 'refill' | 'education' | 'payment'; titleEn: string; titleFr: string; dueAt: string | null }
export interface MyPlan { enrolment: Enrolment; template: Template; subscription: Subscription | null; nextVisitAt: string | null; tasks: Task[]; chatOpen: boolean; patientMayOpenChat: boolean }
export interface CatalogueItem { offeringId: string; templateId: string; nameEn: string; nameFr: string; conditionTag: string; priceXaf: number | null; billingPeriod: string | null; durationMonths: number | null; facilityId: string }
export interface Point { at: string; valueNum: number | null; valueText: string | null; source: string }
export interface Trend { code: string; labelEn: string; labelFr: string; kind: string; unit: string | null; targetLow: number | null; targetHigh: number | null; targetNote: string | null; verificationRequired: boolean; points: Point[] }
export interface Progress { enrolmentId: string; visitsDue: number; visitsAttended: number; visitsMissed: number; attendancePercent: number | null; refillsDue: number; refillsCollected: number; refillsMissed: number; refillAdherencePercent: number | null; targetsVerified: boolean; trends: Trend[] }
export interface Education { titleEn: string; titleFr: string; bodyEn: string | null; bodyFr: string | null }
export interface ChatMessage { id: string; direction: 'patient_to_clinic' | 'clinic_to_patient'; body: string; senderActor: string; shareKind: string | null; shareRef: string | null; sentAt: string; readAt: string | null }
export interface ChatView { enrolmentId: string; open: boolean; bannerEn: string | null; bannerFr: string | null; emergencyNumber: string | null; replyTimeEn: string | null; replyTimeFr: string | null; messages: { items: ChatMessage[]; nextCursor: string | null } }
export interface CaseloadItem { visit: Visit; patientId: string; templateId: string; primaryClinicianId: string | null; enrolmentStatus: EnrolmentStatus }
export interface Review { id: string; enrolmentId: string; period: string; status: 'due' | 'signed'; summary: string | null; decisions: string | null; followUpId: string | null; signedBy: string | null; signedAt: string | null; version: number }
export interface Summary { dueToday: number; overdue: number; reviewsDue: number; pendingAcceptance: number }
export interface EnrolmentDetail { enrolment: Enrolment; visits: Visit[]; subscription: Subscription | null; chatOpen: boolean }
export interface Payment { collectionId: string; invoiceId: string; amount: number; status: string; paymentUrl: string | null }
type Items<T> = { items: T[] };
type Page<T> = { items: T[]; nextCursor: string | null };

export function carePlanEndpoints(real: ApiClient, key: () => string = newIdempotencyKey) {
  const c = DEMO ? carePlanDemoClient() : real;
  return {
    // staff
    summary: () => c.get<Summary>(carePlanPaths.summary),
    caseload: (status?: EnrolmentStatus) => c.get<Page<Enrolment>>(carePlanPaths.enrolments, { status, mine: true, limit: 50 }),
    enrolment: (id: string) => c.get<EnrolmentDetail>(carePlanPaths.enrolment(id)),
    due: () => c.get<Items<CaseloadItem>>(carePlanPaths.due),
    overdue: () => c.get<Items<CaseloadItem>>(carePlanPaths.overdue),
    reviewsDue: () => c.get<Items<Review>>(carePlanPaths.reviewsDue),
    templates: () => c.get<Page<Template>>(carePlanPaths.templates, { status: 'published', limit: 50 }),
    progress: (id: string) => c.get<Progress>(carePlanPaths.progress(id)),
    enrol: (body: { patientId: string; templateId: string; facilityId: string; dayRule: DayRule; careTeam?: string[]; startDate?: string | null }) =>
      c.request<EnrolmentDetail>('POST', carePlanPaths.enrolments, { body, idempotencyKey: key() }),
    accept: (en: Enrolment, dayRule: DayRule) => c.request<EnrolmentDetail>('POST', carePlanPaths.acceptance(en.id), { body: { dayRule }, ifMatch: en.version }),
    visitTransition: (v: Visit, action: 'attended' | 'missed' | 'excused') => c.request<Visit>('POST', carePlanPaths.visitTransition(v.enrolmentId, v.id), { body: { action }, ifMatch: v.version }),
    openReview: (id: string) => c.request<Review>('POST', carePlanPaths.reviews(id), { body: {} }),
    signReview: (r: Review, body: { summary: string; decisions?: string | null; followUpDue?: string | null; followUpReason?: string | null }) =>
      c.request<Review>('POST', carePlanPaths.sign(r.id), { body, ifMatch: r.version }),
    staffChat: (id: string) => c.get<ChatView>(carePlanPaths.staffChat(id)),
    staffOpenChat: (id: string) => c.request<ChatView>('POST', `${B}/enrolments/${e(id)}/chat`),
    staffPost: (id: string, body: string) => c.request<ChatMessage>('POST', carePlanPaths.staffChat(id), { body: { body }, idempotencyKey: key() }),
    // patient
    myPlans: (pid: string) => c.get<Items<MyPlan>>(carePlanPaths.myPlans(pid)),
    catalogue: (pid: string) => c.get<Items<CatalogueItem>>(carePlanPaths.catalogue(pid)),
    subscribe: (pid: string, offeringId: string) => c.request<MyPlan>('POST', carePlanPaths.subscribe(pid), { body: { offeringId }, idempotencyKey: key() }),
    unsubscribe: (pid: string, en: Enrolment) => c.request<MyPlan>('POST', carePlanPaths.unsubscribe(pid, en.id), { ifMatch: en.version }),
    pay: (pid: string, sid: string, provider: string, payerPhone: string, idem: string = key()) =>
      c.request<Payment>('POST', carePlanPaths.pay(pid, sid), { body: { provider, payerPhone }, idempotencyKey: idem }),
    renew: (pid: string, sid: string) => c.request<Subscription>('POST', carePlanPaths.renew(pid, sid), { idempotencyKey: key() }),
    myProgress: (pid: string, eid: string) => c.get<Progress>(carePlanPaths.myProgress(pid, eid)),
    education: (pid: string, eid: string) => c.get<Items<Education>>(carePlanPaths.education(pid, eid)),
    myVisits: (pid: string, eid: string) => c.get<Items<Visit>>(carePlanPaths.myVisits(pid, eid)),
    chat: (pid: string, eid: string) => c.get<ChatView>(carePlanPaths.chat(pid, eid), { limit: 50 }),
    openChat: (pid: string, eid: string) => c.request<ChatView>('POST', carePlanPaths.chat(pid, eid)),
    post: (pid: string, eid: string, body: string, share?: { kind: 'lab_result' | 'imaging_result'; id: string } | null) =>
      c.request<ChatMessage>('POST', carePlanPaths.chatMessages(pid, eid), { body: { body, share: share ?? null }, idempotencyKey: key() }),
  };
}
export type CarePlanEndpoints = ReturnType<typeof carePlanEndpoints>;
