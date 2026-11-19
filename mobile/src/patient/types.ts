/**
 * Patient-portal shapes. List endpoints are the ones in src/api/endpoints.ts (portalPaths); the backend currently
 * returns them as open objects, so every field the UI reads is optional-tolerant and normalised in api.ts.
 */
export type AppointmentStatus = 'requested' | 'booked' | 'checked_in' | 'completed' | 'cancelled' | 'no_show';
export interface Appointment {
  id: string; startsAt: string; endsAt?: string | null; visitType: string; providerName?: string | null; location?: string | null;
  status: AppointmentStatus; reason?: string | null; canCancel?: boolean; canReschedule?: boolean;
}
export type Flag = 'H' | 'L' | 'HH' | 'LL' | 'N';
export interface Observation { name: string; value: string; unit?: string | null; refLow?: number | null; refHigh?: number | null; refText?: string | null; flag?: Flag | null }
export interface LabResult {
  id: string; testName: string; releasedAt: string; orderedBy?: string | null; observations: Observation[]; results?: string | null;
  note?: string | null; hasCriticalResult?: boolean; seen?: boolean;
}
export interface Prescription {
  id: string; drugName: string; dose?: string | null; frequency?: string | null; duration?: string | null; instructions?: string | null;
  status: 'active' | 'dispensed' | 'completed' | 'stopped'; prescriber?: string | null; createdAt: string; refillsRemaining?: number | null;
}
export interface InvoiceLine { description: string; quantity: number; unitPrice: number; amount: number }
export interface Payment { id: string; amount: number; method: string; paidAt: string; receiptNumber: string }
export type InvoiceStatus = 'issued' | 'partially_paid' | 'paid' | 'void' | 'overdue';
export interface Invoice {
  id: string; invoiceNumber: string; status: InvoiceStatus; totalAmount: number; paidAmount: number; balanceDue: number; currency: string;
  issuedAt: string; dueAt?: string | null; facilityName?: string | null; lines: InvoiceLine[]; payments: Payment[];
}
export interface PortalDocument { id: string; title: string; kind?: string | null; issuedAt: string; issuedBy?: string | null; verificationCode: string }
export interface Message { id: string; subject: string; from: string; sentAt: string; body: string; read: boolean; outgoing?: boolean }
export interface Contact { phone?: string | null; email?: string | null; address?: string | null }
export type MoMoProvider = 'MTN_MOMO' | 'ORANGE_MONEY';
export interface Collection { id: string; invoiceId: string; provider: string; amount: number; currency: string; status: 'pending' | 'succeeded' | 'failed' | string; failureReason?: string | null; paymentId?: string | null }
export interface List<T> { items: T[] }
