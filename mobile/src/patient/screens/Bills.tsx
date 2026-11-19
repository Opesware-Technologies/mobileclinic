import { router } from 'expo-router';
import { useEffect, useState } from 'react';
import { ActivityIndicator, View } from 'react-native';
import { Avatar, Button, Card, Field, KeyValue, NotAvailable, ProblemView, Row, Screen, Section, Segmented, Skeleton, Stat, Stepper, T, Toast, useWide } from '../../ui/components';
import { colors, space } from '../../ui/theme';
import { date, money, normaliseMsisdn } from '../format';
import * as WebBrowser from 'expo-web-browser';
import { useInvoice, useInvoices, useItem, usePay } from '../hooks';
import { usePT } from '../strings';
import type { Invoice, MoMoProvider } from '../types';
import { DetailFrame, DetailHeader, InvoiceBadge, isUnavailable, ListState, SelectPrompt, Sheet, SplitView, type Mode } from '../ui';

export const totalDue = (items: Invoice[]) => items.filter((i) => i.status !== 'void').reduce((s, i) => s + Math.max(0, i.balanceDue), 0);

export function BillsScreen() {
  const { t, lang } = usePT();
  const q = useInvoices();
  const wide = useWide();
  const [sel, setSel] = useState<string | null>(null);
  const open = (id: string) => (wide ? setSel(id) : router.push(`/(patient)/bill/${id}`));
  const items = q.data?.items ?? [];
  const cur = sel ?? items.find((i) => i.balanceDue > 0)?.id ?? items[0]?.id;
  const due = totalDue(items);
  return (
    <Screen title={t('bills')} onRefresh={() => q.refetch()} refreshing={q.isRefetching}>
      {q.data ? <Stat label={t('amountDue')} value={money(due, lang)} icon="wallet-outline" tone={due > 0 ? 'warning' : 'success'} chip={due > 0 ? t('balance') : undefined} okText={t('allPaid')} /> : null}
      <SplitView
        list={<ListState q={q} empty={t('noBills')} emptyIcon="receipt-outline" what={t('bills')}>{(list) => (
          <Section>{list.map((i, n) => (
            <Row key={i.id} title={i.invoiceNumber} subtitle={`${date(i.issuedAt, lang)} · ${t('total')} ${money(i.totalAmount, lang, i.currency)}`} onPress={() => open(i.id)} last={n === list.length - 1}
              leading={<Avatar icon="receipt-outline" />}
              right={<View style={{ alignItems: 'flex-end', gap: 4 }}>
                {i.balanceDue > 0 ? <T num style={{ fontWeight: '600' }}>{money(i.balanceDue, lang, i.currency)}</T> : null}
                <InvoiceBadge status={i.status} />
              </View>} />
          ))}</Section>
        )}</ListState>}
        detail={cur ? <BillDetail id={cur} mode="inline" /> : <SelectPrompt />} />
    </Screen>
  );
}

export function BillDetail({ id, mode }: { id: string; mode: Mode }) {
  const { t, lang } = usePT();
  const q = useInvoice(id);
  const [pay, setPay] = useState(false);
  const [toast, setToast] = useState<string | null>(null);
  const inv = q.data;
  if (!inv) return <DetailFrame mode={mode}>{q.isPending ? <Card><Skeleton rows={4} /></Card> : <ProblemView error={q.error ?? new Error(t('noBills'))} onRetry={() => q.refetch()} />}</DetailFrame>;
  const actions = inv.balanceDue > 0 && inv.status !== 'void'
    ? <Button title={`${t('payNow')} · ${money(inv.balanceDue, lang, inv.currency)}`} icon="phone-portrait-outline" onPress={() => setPay(true)} />
    : null;
  return (
    <DetailFrame mode={mode} actions={actions} onRefresh={() => q.refetch()}>
      {toast ? <Toast text={toast} /> : null}
      <DetailHeader overline={`${t('invoice')}${inv.facilityName ? ` · ${inv.facilityName}` : ''}`} title={inv.invoiceNumber} subtitle={`${t('issued')} ${date(inv.issuedAt, lang)}`} icon="receipt" chip={<InvoiceBadge status={inv.status} />} />
      <Section>
        <KeyValue k={t('total')} v={money(inv.totalAmount, lang, inv.currency)} num />
        <KeyValue k={t('paid')} v={money(inv.paidAmount, lang, inv.currency)} num />
        <View style={{ flexDirection: 'row', alignItems: 'center', minHeight: 56 }} accessible accessibilityLabel={`${t('balance')}: ${money(inv.balanceDue, lang, inv.currency)}`}>
          <T variant="heading" style={{ flex: 1 }}>{t('balance')}</T>
          <T variant="title" num style={{ color: inv.balanceDue > 0 ? colors.navy : colors.success }}>{money(inv.balanceDue, lang, inv.currency)}</T>
        </View>
        {inv.dueAt && inv.balanceDue > 0 ? <KeyValue k={t('due')} v={date(inv.dueAt, lang)} last /> : null}
      </Section>
      <Section title={t('items')}>
        {inv.lines.map((l, i) => (
          <View key={i} style={{ flexDirection: 'row', paddingVertical: space.m, gap: space.m, borderBottomWidth: i === inv.lines.length - 1 ? 0 : 1, borderBottomColor: colors.hairline }}
            accessible accessibilityLabel={`${l.description}, ${l.quantity} × ${money(l.unitPrice, lang)}, ${money(l.amount, lang)}`}>
            <View style={{ flex: 1 }}>
              <T>{l.description}</T>
              {l.quantity !== 1 ? <T variant="small" muted num>{l.quantity} × {money(l.unitPrice, lang)}</T> : null}
            </View>
            <T num>{money(l.amount, lang, inv.currency)}</T>
          </View>
        ))}
      </Section>
      <Section title={t('receipts')}>
        {inv.payments.length === 0 ? <View style={{ paddingVertical: space.l }}><T muted>{t('noPayments')}</T></View> : inv.payments.map((p, i) => (
          <Row key={p.id} title={p.receiptNumber} subtitle={`${p.method} · ${date(p.paidAt, lang)}`} last={i === inv.payments.length - 1}
            leading={<Avatar icon="checkmark-done-outline" tone="teal" />} right={<T num>{money(p.amount, lang)}</T>}
            onPress={() => router.push({ pathname: '/(patient)/receipt/[id]', params: { id: p.id, invoice: inv.id } })} />
        ))}
      </Section>
      <PaySheet visible={pay} inv={inv} onClose={() => setPay(false)} onDone={(msg) => { setPay(false); setToast(msg); }} />
    </DetailFrame>
  );
}

/** Exposed for tests. */
export const payPoll = { ms: 4000 };
const POLL_MS_get = () => payPoll.ms;
export function PaySheet({ visible, inv, onClose, onDone }: { visible: boolean; inv: Invoice; onClose: () => void; onDone: (msg: string) => void }) {
  const { t, lang } = usePT();
  const { start, status } = usePay();
  const [provider, setProvider] = useState<MoMoProvider>('MTN MoMo');
  const [phone, setPhone] = useState('');
  const [amount, setAmount] = useState(String(inv.balanceDue));
  const [step, setStep] = useState<'form' | 'confirm' | 'waiting' | 'failed'>('form');
  const [colId, setColId] = useState<string | null>(null);
  const msisdn = normaliseMsisdn(phone);
  const amt = Number(amount.replace(/[^\d]/g, ''));
  const amtOk = amt >= 1 && amt <= inv.balanceDue;

  useEffect(() => {
    if (step !== 'waiting' || !colId) return;
    let n = 0;
    const iv = setInterval(() => {
      n += 1;
      status(inv.id, colId).then((st) => {
        if (st === 'paid') { clearInterval(iv); reset(); onDone(t('paySuccess')); }
        else if (st === 'failed' || n > 30) { clearInterval(iv); setStep('failed'); }
      }).catch(() => undefined);
    }, POLL_MS_get());
    return () => clearInterval(iv);
  }, [step, colId]); // eslint-disable-line react-hooks/exhaustive-deps

  function reset() { setStep('form'); start.reset(); }
  const close = () => { reset(); onClose(); };
  const go = () => { start.mutate({ invoiceId: inv.id, amount: amt, provider, payerPhone: msisdn! }, {
    onSuccess: (c) => {
      if (c.status === 'failed') { setStep('failed'); return; }
      setColId(c.id);
      if (c.paymentUrl) WebBrowser.openBrowserAsync(c.paymentUrl).catch(() => undefined);
      setStep('waiting');
    },
  }); };

  return (
    <Sheet visible={visible} onClose={close} title={step === 'confirm' ? t('payConfirmTitle') : t('payTitle')}
      body={step === 'confirm' ? t('payConfirmBody', { phone: msisdn ?? '' }) : undefined}>
      {step !== 'failed' ? <Stepper steps={[t('payerPhone'), t('confirm'), t('payPending').replace('…', '')]} current={step === 'form' ? 0 : step === 'confirm' ? 1 : 2} /> : null}
      {step === 'form' ? (
        <>
          <T variant="label">{t('provider')}</T>
          <Segmented label={t('provider')} value={provider} onChange={setProvider} options={[{ value: 'MTN MoMo', label: t('mtn') }, { value: 'Orange Money', label: t('orange') }]} />
          {provider === 'Orange Money' ? <T variant="small" muted>{t('orangeRedirect')}</T> : null}
          <View style={{ height: space.s }} />
          <Field label={t('payerPhone')} value={phone} onChangeText={setPhone} keyboardType="phone-pad" textContentType="telephoneNumber" autoComplete="tel" placeholder="6XX XX XX XX" error={msisdn ? null : t('phoneInvalid')} />
          <Field label={t('amount')} unit="FCFA" value={amount} onChangeText={setAmount} keyboardType="number-pad" error={amtOk ? null : t('amountInvalid')} />
          <Button title={t('confirm')} disabled={!msisdn || !amtOk} onPress={() => setStep('confirm')} />
          <Button kind="tertiary" title={t('cancel')} onPress={close} />
        </>
      ) : step === 'confirm' ? (
        <>
          <Section>
            <KeyValue k={t('invoice')} v={inv.invoiceNumber} />
            <KeyValue k={t('provider')} v={provider === 'MTN MoMo' ? t('mtn') : t('orange')} />
            <KeyValue k={t('payerPhone')} v={msisdn} num />
            <KeyValue k={t('amount')} v={money(amt, lang)} num last />
          </Section>
          {start.error ? (isUnavailable(start.error) || (start.error as { status?: number }).status === 403 ? <Card><T>{t('payUnavailable')}</T></Card> : <ProblemView error={start.error} />) : null}
          <Button title={`${t('payNow')} · ${money(amt, lang)}`} haptic busy={start.isPending} onPress={go} />
          <Button kind="tertiary" title={t('back')} onPress={() => { start.reset(); setStep('form'); }} />
        </>
      ) : step === 'waiting' ? (
        <View style={{ alignItems: 'center', gap: space.m, paddingVertical: space.xl }} accessibilityLiveRegion="polite">
          <ActivityIndicator color={colors.navy} size="large" />
          <T style={{ textAlign: 'center' }}>{t('payPending')}</T>
          <Button kind="tertiary" title={t('close')} onPress={close} />
        </View>
      ) : (
        <>
          <Toast tone="danger" text={t('payFailed')} />
          <Button title={t('retry')} onPress={() => setStep('confirm')} />
          <Button kind="tertiary" title={t('close')} onPress={close} />
        </>
      )}
    </Sheet>
  );
}

export function ReceiptScreen({ invoiceId, paymentId }: { invoiceId: string; paymentId: string }) {
  const { t, lang } = usePT();
  const q = useInvoice(invoiceId);
  const p = q.data?.payments.find((x) => x.id === paymentId);
  if (!q.data || !p) return <Screen>{q.isPending ? <Card><Skeleton /></Card> : <ProblemView error={q.error ?? new Error(t('noPayments'))} onRetry={() => q.refetch()} />}</Screen>;
  return (
    <Screen>
      <DetailHeader overline={t('receipt')} title={money(p.amount, lang)} subtitle={`${t('paidOn')} ${date(p.paidAt, lang)}`} icon="checkmark-done" />
      <Section>
        <KeyValue k={t('receiptNo')} v={p.receiptNumber} num />
        <KeyValue k={t('invoice')} v={q.data.invoiceNumber} />
        <KeyValue k={t('method')} v={p.method} />
        <KeyValue k={t('paidOn')} v={date(p.paidAt, lang)} />
        <KeyValue k={t('balance')} v={money(q.data.balanceDue, lang)} num last />
      </Section>
      {q.data.facilityName ? <T variant="small" muted style={{ textAlign: 'center' }}>{q.data.facilityName}</T> : null}
    </Screen>
  );
}
