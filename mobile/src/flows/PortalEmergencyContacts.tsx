import { useQuery } from '@tanstack/react-query';
import { useApp } from '../AppProvider';
import { useI18n } from '../i18n';
import { usePid } from '../patient/hooks';
import { KeyValue, Section, T } from '../ui/components';
import { flowEndpoints } from './api';
import { flowLabel, useFt } from './strings';

/** Patient portal "Me": the patient's emergency contacts as recorded by the clinic (read-only). Hidden when the server does not offer them. */
export function PortalEmergencyContacts() {
  const { lang } = useI18n();
  const ft = useFt();
  const { api } = useApp();
  const pid = usePid();
  const q = useQuery({ queryKey: ['portal', pid, 'emergencyContacts'], queryFn: () => flowEndpoints(api).portalEmergencyContacts(pid!), enabled: !!pid, retry: false });
  if (!q.data) return null;
  const items = Array.isArray(q.data.items) ? q.data.items : [];   // a malformed answer shows "no contacts", never a crash of the whole profile
  return (
    <Section title={ft('emergencyContacts')}>
      {items.length === 0 ? <T muted>{ft('noContacts')}</T> : items.map((c, i) => (
        <KeyValue key={c.id} k={`${flowLabel(lang, 'rel_', c.relationship)}${c.primary ? ` · ${ft('primaryContact')}` : ''}`} v={`${c.fullName} · ${c.phone}`} last={i === items.length - 1} />
      ))}
    </Section>
  );
}
