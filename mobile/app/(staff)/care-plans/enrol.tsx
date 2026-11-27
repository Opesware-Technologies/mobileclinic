import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { router, Stack } from 'expo-router';
import { useState } from 'react';
import { useApp } from '../../../src/AppProvider';
import { Button, Card, Field, ProblemView, Screen, Segmented, Skeleton, T } from '../../../src/ui/components';
import { useSnackbar } from '../../../src/ui/Snackbar';
import { carePlanEndpoints } from '../../../src/careplans/api';
import { WEEKDAYS } from '../../../src/careplans/logic';
import { useCp } from '../../../src/careplans/strings';

/** Enrol a patient (clinician or admin): plan, facility, "their day" (weekday + time). Visits are booked through the clinic schedule (its rules apply). Online only. */
export default function EnrolPatient() {
  const { api, facilityId, user } = useApp();
  const { s, lang } = useCp();
  const qc = useQueryClient();
  const snack = useSnackbar();
  const cp = carePlanEndpoints(api);
  const tpl = useQuery({ queryKey: ['carePlans', 'templates'], queryFn: cp.templates });
  const [patientId, setPatientId] = useState('');
  const [templateId, setTemplateId] = useState<string | null>(null);
  const [fac, setFac] = useState(facilityId ?? user?.facilityIds?.[0] ?? '');
  const [weekday, setWeekday] = useState<string>('MONDAY');
  const [time, setTime] = useState('09:00');
  const timeOk = /^([01]\d|2[0-3]):[0-5]\d$/.test(time);
  const enrol = useMutation({
    mutationFn: () => cp.enrol({ patientId: patientId.trim(), templateId: templateId!, facilityId: fac.trim(), dayRule: { weekday, monthDay: null, time, timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC' } }),
    onSuccess: (d) => { qc.invalidateQueries({ queryKey: ['carePlans'] }); snack.show({ text: s('enrolDone'), tone: 'success' }); router.replace(`/(staff)/care-plans/${d.enrolment.id}`); },
  });
  const ok = patientId.trim() && templateId && fac.trim() && timeOk;
  return (
    <>
      <Stack.Screen options={{ title: s('enrol') }} />
      <Screen footer>
        <Card>
          <Field label={s('patientId')} value={patientId} onChangeText={setPatientId} autoCapitalize="none" required />
          {tpl.isPending ? <Skeleton rows={1} /> : tpl.error ? <ProblemView error={tpl.error} onRetry={() => tpl.refetch()} /> : (
            <Segmented label={s('plan')} value={templateId ?? ''} onChange={(v) => setTemplateId(v || null)}
              options={(tpl.data?.items ?? []).map((t) => ({ value: t.id, label: lang === 'fr' ? t.nameFr : t.nameEn }))} />
          )}
          <Field label={s('facility')} value={fac} onChangeText={setFac} autoCapitalize="none" required />
          <Segmented label={s('weekday')} value={weekday} onChange={setWeekday} options={WEEKDAYS.slice(0, 5).map((d) => ({ value: d, label: d.slice(0, 3) }))} />
          <Field label={s('time')} value={time} onChangeText={setTime} error={timeOk ? undefined : s('invalid')} />
          <T variant="small" muted>{s('enrolDone')}</T>
          <Button title={s('enrol')} disabled={!ok} busy={enrol.isPending} onPress={() => enrol.mutate()} />
          {enrol.error ? <ProblemView error={enrol.error} /> : null}
        </Card>
      </Screen>
    </>
  );
}
