/**
 * Patient screen building blocks. The generic patterns (Sheet, ListState, SplitView, DetailFrame, LeadIcon, …) now live in
 * src/ui/patterns.tsx as the single source shared with staff screens (D-06); they are re-exported here so existing imports keep working.
 * Only the patient status → label/tone maps stay here, built on the shared StatusBadge.
 */
import type { Tone } from '../ui/components';
import { StatusBadge } from '../ui/patterns';
import { usePT, type PKey } from './strings';
import type { AppointmentStatus, Flag, InvoiceStatus, Prescription } from './types';

export {
  AmountDue, DateLeaf, DetailFrame, DetailHeader, EqualRows, isUnavailable, LeadIcon, ListState, QRCode, SelectPrompt, Sheet, SplitView, type Mode,
} from '../ui/patterns';

const FLAG: Record<Flag, Tone> = { H: 'warning', L: 'warning', HH: 'danger', LL: 'danger', N: 'success' };
export function FlagBadge({ flag }: { flag: Flag }) {
  const { t } = usePT();
  const text: Record<Flag, string> = { H: `H · ${t('high')}`, L: `L · ${t('low')}`, HH: `HH · ${t('critHigh')}`, LL: `LL · ${t('critLow')}`, N: t('normal') };
  return <StatusBadge status={flag} text={text[flag]} tones={FLAG} />;
}

export const APPT_TONE: Record<AppointmentStatus, Tone> = { requested: 'info', booked: 'success', checked_in: 'info', completed: 'neutral', cancelled: 'neutral', no_show: 'warning', rescheduled: 'neutral' };
export function ApptBadge({ status }: { status: AppointmentStatus }) {
  const { t } = usePT();
  return <StatusBadge status={status} text={t(`st_${status}` as PKey)} tones={APPT_TONE} />;
}
export const INVOICE_TONE: Record<InvoiceStatus, Tone> = { issued: 'warning', partially_paid: 'warning', paid: 'success', void: 'neutral', overdue: 'danger' };
export function InvoiceBadge({ status }: { status: InvoiceStatus }) {
  const { t } = usePT();
  return <StatusBadge status={status} text={t(`inv_${status}` as PKey)} tones={INVOICE_TONE} />;
}
export const RX_TONE: Record<Prescription['status'], Tone> = { active: 'success', dispensed: 'info', completed: 'neutral', stopped: 'neutral' };
export function RxBadge({ status }: { status: Prescription['status'] }) {
  const { t } = usePT();
  return <StatusBadge status={status} text={t(`rx_${status}` as PKey)} tones={RX_TONE} />;
}
