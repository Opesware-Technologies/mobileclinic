import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useRef, useState } from 'react';
import { useApp } from '../../../src/AppProvider';
import { newIdempotencyKey } from '../../../src/api/client';
import { canOpen } from '../../../src/auth/roles';
import { codeLabel, isFeatureOff, LOCATION_MAX, raisableCodes, raiseBody, validateRaise, type RaiseError } from '../../../src/emergency/logic';
import { useEm } from '../../../src/emergency/strings';
import { EM_ACTIVE_KEY } from '../../../src/emergency/ui';
import { facilityLabel } from '../../../src/shell/api';
import { useFacilityNames } from '../../../src/shell/hooks';
import { ConfirmSheet } from '../../../src/ui/ConfirmSheet';
import { useSnackbar } from '../../../src/ui/Snackbar';
import { Button, Card, Empty, Field, NotAvailable, ProblemView, Row, Screen, Skeleton, T } from '../../../src/ui/components';
import { colors, space } from '../../../src/ui/theme';

/**
 * Raise an emergency code: pick a code from the tenant catalogue (only codes for my role), a facility and the location as text.
 * No patient data is asked for or sent. A confirmation step states who is alerted before anything is sent.
 */
export default function RaiseEmergency() {
  const { e, lang } = useEm();
  const { ep, user, facilityId: selected } = useApp();
  const roles = user?.roles ?? [];
  const names = useFacilityNames();
  const snack = useSnackbar();
  const qc = useQueryClient();
  const codes = useQuery({ queryKey: ['emergencyCodes'], queryFn: ep.emergencyCodes, enabled: canOpen(roles, 'emergencyCodes'), retry: false });
  const facilities = (user?.facilityIds ?? []).filter((f) => f !== '*');
  const allFacilities = (user?.facilityIds ?? []).includes('*') ? (names.data ?? []).map((f) => f.facilityId) : facilities;
  const [codeId, setCodeId] = useState<string | null>(null);
  const [facilityId, setFacilityId] = useState<string | null>(selected && selected !== '*' ? selected : allFacilities.length === 1 ? allFacilities[0]! : null);
  const [locationText, setLocation] = useState('');
  const [err, setErr] = useState<RaiseError>(null);
  const [confirm, setConfirm] = useState(false);
  const key = useRef(newIdempotencyKey());
  const raise = useMutation({
    mutationFn: () => ep.raiseEmergency(codeId!, raiseBody(facilityId!, locationText), key.current),
    onSuccess: () => {
      key.current = newIdempotencyKey(); setConfirm(false);
      qc.invalidateQueries({ queryKey: [EM_ACTIVE_KEY] });
      snack.show({ text: e('raised'), tone: 'success' });
      router.replace('/(staff)/emergency' as never);
    },
  });

  if (isFeatureOff(codes.error)) return <Screen><NotAvailable what={e('title')} /></Screen>;
  if (codes.isPending && codes.fetchStatus !== 'idle') return <Screen><Skeleton rows={3} /></Screen>;
  if (codes.error) return <Screen><ProblemView error={codes.error} onRetry={() => codes.refetch()} /></Screen>;
  const mine = raisableCodes(codes.data?.items, roles);
  if (!mine.length) return <Screen><Empty text={e('noCodes')} icon="megaphone-outline" /></Screen>;
  const code = mine.find((c) => c.id === codeId);
  const fName = facilityLabel(facilityId, names.data, '');

  function review() {
    const v = validateRaise({ codeId, facilityId, locationText });
    setErr(v);
    if (!v) setConfirm(true);
  }
  return (
    <Screen title={e('raiseTitle')} footer actionBar={<Button kind="danger" icon="megaphone-outline" title={e('review')} onPress={review} />}>
      <Card title={e('pickCode')} flush>
        {mine.map((c, i) => (
          <Row key={c.id} last={i === mine.length - 1} title={`${c.code} · ${codeLabel(c, lang)}`}
            right={<T accessibilityElementsHidden>{c.id === codeId ? '●' : '○'}</T>}
            accessibilityLabel={`${c.code} ${codeLabel(c, lang)}${c.id === codeId ? ', ✓' : ''}`} onPress={() => { setCodeId(c.id); setErr(null); }} />
        ))}
        {err === 'code' ? <T variant="small" style={{ color: colors.danger, padding: space.m }}>{e('err_code')}</T> : null}
      </Card>
      {allFacilities.length > 1 || !facilityId ? (
        <Card title={e('pickFacility')} flush>
          {allFacilities.map((f, i) => (
            <Row key={f} last={i === allFacilities.length - 1} title={facilityLabel(f, names.data, f)} right={<T accessibilityElementsHidden>{f === facilityId ? '●' : '○'}</T>}
              accessibilityLabel={`${facilityLabel(f, names.data, f)}${f === facilityId ? ', ✓' : ''}`} onPress={() => { setFacilityId(f); setErr(null); }} />
          ))}
          {err === 'facility' ? <T variant="small" style={{ color: colors.danger, padding: space.m }}>{e('err_facility')}</T> : null}
        </Card>
      ) : null}
      <Field label={e('locationLabel')} hint={e('locationHint')} value={locationText} onChangeText={(v) => { setLocation(v); setErr(null); }}
        maxLength={LOCATION_MAX} required requiredText={lang === 'fr' ? 'obligatoire' : 'required'} error={err === 'location' ? e('err_location') : null} autoCorrect={false} />
      {raise.error ? <ProblemView error={raise.error} /> : null}
      <ConfirmSheet visible={confirm} destructive busy={raise.isPending} title={e('confirmTitle')} confirmLabel={e('confirm')}
        message={e('confirmBody', { code: code ? `${code.code} ${codeLabel(code, lang)}` : '', location: locationText.trim(), facility: fName })}
        onConfirm={() => raise.mutate()} onCancel={() => setConfirm(false)} />
    </Screen>
  );
}
