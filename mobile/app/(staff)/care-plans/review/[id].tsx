import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { router, Stack, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { useApp } from '../../../../src/AppProvider';
import { Button, Card, Field, ProblemView, Screen, Skeleton, T } from '../../../../src/ui/components';
import { useSnackbar } from '../../../../src/ui/Snackbar';
import { carePlanEndpoints } from '../../../../src/careplans/api';
import { useCp } from '../../../../src/careplans/strings';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

/** Monthly review (clinician of the care team): opens this month's review, summary + decisions, optional follow-up (outpatient follow-up, origin care plan). */
export default function CarePlanReview() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { api } = useApp();
  const { s } = useCp();
  const qc = useQueryClient();
  const snack = useSnackbar();
  const cp = carePlanEndpoints(api);
  const r = useQuery({ queryKey: ['carePlans', 'review', id], queryFn: () => cp.openReview(id!) });
  const [summary, setSummary] = useState('');
  const [decisions, setDecisions] = useState('');
  const [due, setDue] = useState('');
  const [reason, setReason] = useState('');
  const dueOk = due === '' || DATE.test(due);
  const fuOk = (due === '') === (reason.trim() === '');
  const sign = useMutation({
    mutationFn: () => cp.signReview(r.data!, { summary: summary.trim(), decisions: decisions.trim() || null, followUpDue: due || null, followUpReason: reason.trim() || null }),
    onSuccess: () => { qc.invalidateQueries({ queryKey: ['carePlans'] }); snack.show({ text: s('signed'), tone: 'success' }); router.back(); },
  });
  if (r.isPending) return <Screen><Skeleton rows={4} /></Screen>;
  if (r.error || !r.data) return <Screen><ProblemView error={r.error} onRetry={() => r.refetch()} /></Screen>;
  return (
    <>
      <Stack.Screen options={{ title: `${s('review')} ${r.data.period}` }} />
      <Screen footer>
        {r.data.status === 'signed' ? <Card title={s('signed')}><T>{r.data.summary}</T>{r.data.decisions ? <T muted>{r.data.decisions}</T> : null}</Card> : (
          <Card>
            <Field label={s('summary')} value={summary} onChangeText={setSummary} multiline required maxLength={4000} />
            <Field label={s('decisions')} value={decisions} onChangeText={setDecisions} multiline maxLength={4000} />
            <Field label={s('followUpDue')} value={due} onChangeText={setDue} error={dueOk && fuOk ? undefined : s('invalid')} />
            <Field label={s('followUpReason')} value={reason} onChangeText={setReason} maxLength={600} />
            <Button title={s('signReview')} disabled={!summary.trim() || !dueOk || !fuOk} busy={sign.isPending} onPress={() => sign.mutate()} />
            {sign.error ? <ProblemView error={sign.error} /> : null}
          </Card>
        )}
      </Screen>
    </>
  );
}
