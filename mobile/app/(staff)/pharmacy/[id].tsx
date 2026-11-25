import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import * as Haptics from 'expo-haptics';
import { router, useLocalSearchParams } from 'expo-router';
import { useEffect, useMemo, useRef, useState } from 'react';
import { View } from 'react-native';
import { newIdempotencyKey } from '../../../src/api/client';
import { useApp } from '../../../src/AppProvider';
import { pharmacyApi } from '../../../src/pharmacy/api';
import { canDispense, canVerify, emptyDraft, lineFullySupplied, missingOverrides, MIN_REASON, orderForItem, scanMatches, severityTone, totalPrice, undoSecondsLeft, validateDrafts, type LineDraft } from '../../../src/pharmacy/logic';
import { awaitProductScan } from '../../../src/pharmacy/scanBus';
import { Sheet } from '../../../src/pharmacy/Sheet';
import { usePharmacyT, type PKey } from '../../../src/pharmacy/strings';
import { translate, useI18n } from '../../../src/i18n';
import type { RxDispensing, RxReview } from '../../../src/pharmacy/types';
import { bannerFrom, PatientBanner } from '../../../src/ui/PatientBanner';
import { Badge, Button, Card, Empty, Field, KeyValue, ProblemView, QueryView, Row, Screen, Section, T, Toast } from '../../../src/ui/components';
import { RequireScreen } from '../../../src/ui/nav';
import { space } from '../../../src/ui/theme';

/**
 * C-14 pharmacist page for one dispensing-queue item: patient banner (age, weight, allergies), all active medications, medication-safety alerts with severity and
 * required override reasons, verification, then per line quantity (partial allowed), FEFO lot, price and product scan, a confirm sheet, and undo within the window.
 */
export default function PharmacyItem() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { api, ep, user } = useApp();
  const ph = useMemo(() => pharmacyApi(api), [api]);
  const p = usePharmacyT();
  const qc = useQueryClient();
  const isPharmacist = !!user?.roles.includes('pharmacist');
  const item = useQuery({ queryKey: ['work', 'pharmacy'], queryFn: () => ep.workQueue('pharmacy') });
  const w = item.data?.items.find((x) => x.id === id);
  const detail = (w?.detail ?? {}) as Record<string, string | undefined>;
  const orders = useQuery({ queryKey: ['rx', 'enc', detail.encounterId], queryFn: () => ph.ordersForEncounter(detail.encounterId!), enabled: !!detail.encounterId });
  const order = orders.data ? orderForItem(orders.data.items, detail.medicationId) : null;
  const review = useQuery({ queryKey: ['rx', 'review', order?.id], queryFn: () => ph.review(order!.id), enabled: !!order });
  const refresh = () => { qc.invalidateQueries({ queryKey: ['rx'] }); qc.invalidateQueries({ queryKey: ['work', 'pharmacy'] }); };

  return (
    <RequireScreen id="pharmacyQueue">
      <Screen onRefresh={refresh} refreshing={review.isFetching}>
        {item.error ? <ProblemView error={item.error} /> : null}
        {orders.error ? <ProblemView error={orders.error} /> : null}
        {(orders.data && !order) || (item.data && (!w || !detail.encounterId)) ? <Empty text={p('ph_noOrder')} /> : null}
        {order ? <QueryView q={review}>{(r) => <ReviewBody r={r} ph={ph} itemId={id} medicationId={detail.medicationId} isPharmacist={isPharmacist} onChanged={refresh} />}</QueryView> : null}
      </Screen>
    </RequireScreen>
  );
}

function ReviewBody({ r, ph, itemId, medicationId, isPharmacist, onChanged }: { r: RxReview; ph: ReturnType<typeof pharmacyApi>; itemId: string; medicationId?: string; isPharmacist: boolean; onChanged: () => void }) {
  const { lang } = useI18n();
  const p = usePharmacyT();
  const [reasons, setReasons] = useState<Record<string, string>>({});
  const [drafts, setDrafts] = useState<Record<number, LineDraft>>({});
  const [selected, setSelected] = useState<Record<number, boolean>>(() => Object.fromEntries(r.lines.filter((l) => l.remaining > 0 && (!medicationId || r.order.lines.find((x) => x.lineNo === l.lineNo)?.medicationId === medicationId)).map((l) => [l.lineNo, true])));
  const [confirming, setConfirming] = useState(false);
  const [undoing, setUndoing] = useState<RxDispensing | null>(null);
  const [undoReason, setUndoReason] = useState('');
  const [toast, setToast] = useState<string | null>(null);
  const [now, setNow] = useState(() => Date.now());
  const key = useRef(newIdempotencyKey());
  useEffect(() => { const h = setInterval(() => setNow(Date.now()), 1000); return () => clearInterval(h); }, []);
  const draft = (lineNo: number, remaining: number) => drafts[lineNo] ?? emptyDraft(remaining);
  const setDraft = (lineNo: number, remaining: number, patch: Partial<LineDraft>) => setDrafts((d) => ({ ...d, [lineNo]: { ...draft(lineNo, remaining), ...patch } }));

  const missing = missingOverrides(r.safety.alerts, reasons);
  const verify = useMutation({
    mutationFn: () => ph.verify(r.order.id, r.order.version, r.safety.alerts.filter((a) => (reasons[a.key] ?? '').trim()).map((a) => ({ alertKey: a.key, reason: reasons[a.key]!.trim() }))),
    onSuccess: () => { setToast(p('ph_verified')); onChanged(); },
  });
  const { items, problems } = validateDrafts(r.lines, drafts, selected);
  const total = totalPrice(r, items);
  const dispense = useMutation({
    mutationFn: () => ph.dispense(r.order.id, r.order.version, items, key.current),
    onSuccess: async (out) => {
      key.current = newIdempotencyKey();
      setConfirming(false);
      Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success).catch(() => undefined);
      setToast(out.missing > 0 ? p('ph_partial') : p('ph_dispensed'));
      if (lineFullySupplied(out.order, medicationId)) { try { await ph.closeWorkItem(itemId); } catch { /* the queue shows it until the server agrees */ } }
      onChanged();
    },
  });
  const undo = useMutation({
    mutationFn: (d: RxDispensing) => ph.voidDispensing(r.order.id, d.id, r.order.version, undoReason.trim(), key.current),
    onSuccess: () => { key.current = newIdempotencyKey(); setUndoing(null); setUndoReason(''); setToast(p('ph_undone')); onChanged(); },
  });
  const scan = (lineNo: number, remaining: number) => { awaitProductScan((code) => setDraft(lineNo, remaining, { barcode: code })); router.push('/(staff)/pharmacy/scan'); };
  const pt = r.patient;
  const lineOf = (n: number) => r.order.lines.find((l) => l.lineNo === n)!;

  return (
    <View style={{ gap: space.l }}>
      {toast ? <Toast text={toast} /> : null}
      {pt ? <PatientBanner p={bannerFrom({ fullName: pt.fullName, ageYears: pt.ageYears ?? 0, sex: pt.sex, mrn: pt.mrn, allergies: pt.allergies, allergiesRecorded: pt.allergiesRecorded })} /> : null}
      {pt ? <Card><KeyValue k={p('ph_age')} v={pt.ageYears == null ? '—' : `${pt.ageYears} ${p('ph_years')}`} /><KeyValue k={p('ph_weight')} v={pt.weightKg == null ? p('ph_weightNone') : `${pt.weightKg} kg`} last /></Card> : null}
      {!isPharmacist ? <T variant="secondary" muted>{p('ph_notPharmacist')}</T> : null}

      <Section title={p('ph_activeMeds')}>
        {r.activeMedications.length === 0 ? <T variant="secondary" muted>{p('ph_noActiveMeds')}</T>
          : r.activeMedications.map((m, i) => <Row key={`${m.orderId}-${i}`} title={m.medicationName} subtitle={`${m.dosage} · ${m.frequency}`} right={<Badge text={m.state} />} last={i === r.activeMedications.length - 1} />)}
      </Section>

      <Section title={p('ph_safety')}>
        <T variant="secondary" muted={r.safety.status === 'checked'}>{p(`ph_status_${r.safety.status}` as PKey) ?? r.safety.status}</T>
        {r.safety.alerts.length === 0 ? <T variant="secondary" muted>{p('ph_noAlerts')}</T> : r.safety.alerts.map((a) => {
          const done = r.overrides.find((o) => o.alertKey === a.key);
          const tone = severityTone(a.severity);
          return (
            <Card key={a.key} title={a.type} right={<Badge text={a.severity} tone={tone === 'critical' ? 'danger' : tone === 'warning' ? 'warning' : 'neutral'} />}>
              <T variant="body">{a.message}</T>
              {done ? <T variant="small" muted>{`${p('ph_overridden')}: ${done.reason}`}</T>
                : a.overrideRequired && canVerify(r.order) && isPharmacist ? <Field label={p('ph_overrideReason')} hint={p('ph_overrideHint')} value={reasons[a.key] ?? ''} onChangeText={(v) => setReasons((s) => ({ ...s, [a.key]: v }))} multiline /> : null}
            </Card>
          );
        })}
        {r.safety.notChecked.length ? <Card title={p('ph_notChecked')}>{r.safety.notChecked.map((n, i) => <T key={i} variant="small" muted>{`• ${n}`}</T>)}</Card> : null}
        <T variant="small" muted>{r.safety.review}</T>
      </Section>

      {canVerify(r.order) && isPharmacist ? (
        <View style={{ gap: space.s }}>
          {missing.length ? <T variant="small" muted>{p('ph_verifyBlocked')}</T> : null}
          {verify.error ? <ProblemView error={verify.error} /> : null}
          <Button title={p('ph_verify')} icon="shield-checkmark-outline" onPress={() => verify.mutate()} disabled={missing.length > 0} busy={verify.isPending} haptic />
        </View>
      ) : null}

      {canDispense(r.order) && isPharmacist ? (
        <Section title={p('ph_lines')}>
          {r.lines.filter((l) => l.remaining > 0).map((l) => {
            const ol = lineOf(l.lineNo);
            const d = draft(l.lineNo, l.remaining);
            const match = d.barcode ? scanMatches(l, d.barcode) : null;
            const prob = (k: string) => problems.some((x) => x.lineNo === l.lineNo && x.problem === k);
            return (
              <Card key={l.lineNo} title={ol.medicationName} right={<Button compact kind={selected[l.lineNo] ? 'secondary' : 'ghost'} title={selected[l.lineNo] ? '✓' : '+'} accessibilityLabel={`${ol.medicationName}: ${selected[l.lineNo] ? translate(lang, 'selectedLine') : translate(lang, 'selectLine')}`} onPress={() => setSelected((s) => ({ ...s, [l.lineNo]: !s[l.lineNo] }))} />}>
                <KeyValue k={p('ph_dose')} v={`${ol.dosage} · ${ol.frequency}`} />
                <KeyValue k={p('ph_remaining')} v={`${l.remaining} ${l.unit ?? ''}`} num />
                <KeyValue k={p('ph_fefo')} v={l.suggestedLot ? `${l.suggestedLot.batchNumber} · ${p('ph_expires')} ${l.suggestedLot.expiryDate} · ${l.suggestedLot.onHand} ${p('ph_onHand')}` : p('ph_noLot')} />
                <KeyValue k={p('ph_price')} v={l.unitPriceXaf == null ? p('ph_unpriced') : `${l.unitPriceXaf} XAF`} num last />
                {selected[l.lineNo] ? (
                  <View style={{ gap: space.s }}>
                    <Field label={p('ph_quantity')} keyboardType="number-pad" value={d.quantity} onChangeText={(v) => setDraft(l.lineNo, l.remaining, { quantity: v })} error={prob('quantity') ? p('ph_quantityBad') : undefined} />
                    <Button kind="secondary" icon="barcode-outline" title={d.barcode ? `${p('ph_scanned')}: ${d.barcode}` : p('ph_scan')} onPress={() => scan(l.lineNo, l.remaining)} />
                    {match === false ? <T variant="small">{p('ph_scanWrong')}</T> : d.barcode && match === null ? <T variant="small" muted>{p('ph_scanUnknown')}</T> : null}
                    {!d.barcode ? <Field label={p('ph_skipReason')} value={d.skipReason} onChangeText={(v) => setDraft(l.lineNo, l.remaining, { skipReason: v })} error={prob('scan') ? p('ph_scanRequired') : undefined} /> : null}
                  </View>
                ) : null}
              </Card>
            );
          })}
          <Button title={p('ph_review')} icon="checkmark-done-outline" onPress={() => setConfirming(true)} disabled={items.length === 0 || problems.length > 0 || items.some((i) => { const l = r.lines.find((x) => x.lineNo === i.lineNo)!; return i.barcode != null && scanMatches(l, i.barcode) === false; })} />
        </Section>
      ) : null}

      {r.voidable.length && isPharmacist ? (
        <Section title={p('ph_dispensed')}>
          {r.voidable.map((d, i) => {
            const left = undoSecondsLeft(d, r.voidWindowMinutes, now);
            return <Row key={d.id} title={`${lineOf(d.lineNo).medicationName} ×${d.quantity}`} subtitle={left > 0 ? `${Math.floor(left / 60)}:${String(left % 60).padStart(2, '0')} ${p('ph_undoLeft')}` : undefined}
              right={left > 0 ? <Button compact kind="secondary" title={p('ph_undo')} onPress={() => setUndoing(d)} /> : undefined} last={i === r.voidable.length - 1} />;
          })}
        </Section>
      ) : null}

      <Sheet visible={confirming} title={p('ph_confirmTitle')} confirmLabel={p('ph_confirm')} busy={dispense.isPending} onConfirm={() => dispense.mutate()} onCancel={() => setConfirming(false)}>
        {pt ? <KeyValue k={p('ph_patient')} v={`${pt.fullName} · ${pt.mrn}${pt.ageYears == null ? '' : ` · ${pt.ageYears} ${p('ph_years')}`}`} /> : null}
        {items.map((i) => {
          const l = r.lines.find((x) => x.lineNo === i.lineNo)!;
          const ol = lineOf(i.lineNo);
          return (
            <Card key={i.lineNo} title={ol.medicationName}>
              <KeyValue k={p('ph_dose')} v={`${ol.dosage} · ${ol.frequency}`} />
              <KeyValue k={p('ph_quantity')} v={`${i.quantity} ${l.unit ?? ''}`} num />
              <KeyValue k={p('ph_lot')} v={l.suggestedLot ? `${l.suggestedLot.batchNumber} (${p('ph_expires')} ${l.suggestedLot.expiryDate})` : p('ph_noLot')} />
              <KeyValue k={p('ph_scan')} v={i.barcode ?? i.scanSkippedReason ?? ''} />
              <KeyValue k={p('ph_price')} v={l.unitPriceXaf == null ? p('ph_unpriced') : `${l.unitPriceXaf * i.quantity} XAF`} num last />
            </Card>
          );
        })}
        <KeyValue k={p('ph_total')} v={total == null ? p('ph_unpriced') : `${total} XAF`} num last />
        {dispense.error ? <ProblemView error={dispense.error} /> : null}
      </Sheet>

      <Sheet visible={!!undoing} title={p('ph_undoTitle')} confirmLabel={p('ph_undo')} destructive busy={undo.isPending} disabled={undoReason.trim().length < MIN_REASON}
        onConfirm={() => undoing && undo.mutate(undoing)} onCancel={() => setUndoing(null)}>
        <T variant="body" muted>{p('ph_undoBody')}</T>
        <Field label={p('ph_undoReason')} value={undoReason} onChangeText={setUndoReason} multiline />
        {undo.error ? <ProblemView error={undo.error} /> : null}
      </Sheet>
    </View>
  );
}
