import type { StaffNotification } from '../api/endpoints';
import type { StringKey } from '../i18n';

/** Where a staff notification leads, from its record type and id (the app then fetches the details itself). */
export function routeFor(n: Pick<StaffNotification, 'refType' | 'refId' | 'messageKey'>): string | null {
  switch (n.refType) {
    case 'lab_order': return n.refId ? `/(staff)/result/${n.refId}` : '/(staff)/lab';
    case 'radiology_study': return '/(staff)/worklist/imaging';
    case 'clinician_inbox_task': return '/(staff)/(tabs)/inbox';
    case 'emar_administration': case 'emar_task': return '/(staff)/emar';
    case 'patient': return n.refId ? `/(staff)/patient/${n.refId}` : null;
    case 'shift': return n.refId ? `/(staff)/shifts/${n.refId}` : '/(staff)/shifts';
    case 'shift_swap_request': return '/(staff)/shifts/swaps';
    case 'time_off_request': return '/(staff)/shifts/time-off';
    case 'worklist_item': return '/(staff)/(tabs)/tasks';
    default: return null; // referral, payslip: no mobile screen (web only)
  }
}
/** Localised title for a generic message key (falls back to the key itself). */
export function messageTitle(key: string, t: (k: StringKey) => string): string {
  const k = `msg_${key.replace(/\./g, '_')}` as StringKey;
  return t(k) ?? key.replace(/[._]/g, ' ');
}
