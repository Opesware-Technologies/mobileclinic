/**
 * Secure messaging UI: quoted item card (cleared / not cleared), message bubble with priority, structured template card, receipts and acknowledgement,
 * composer (priority, template, "+" Attach from Medicabria) and the attach picker. Nothing here renders clinical content of a quoted item unless the
 * server returned it for THIS reader (cleared = true).
 */
import Ionicons from '@expo/vector-icons/Ionicons';
import { useQuery } from '@tanstack/react-query';
import { useState, type ReactNode } from 'react';
import { Modal, Pressable, ScrollView, TextInput, View } from 'react-native';
import { Badge, Button, Empty, Field, Row, Segmented, T } from '../ui/components';
import { formatDate } from '../ui/format';
import { colors, MIN_TOUCH, radius, space } from '../ui/theme';
import type { ChatMessage, DisclosurePurpose, ItemInput, OpenedItem, Priority, Template } from './api';
import { activePurposes, awaitingMyAck, canSend, needsPurpose, PRIORITIES, purposeOk, systemText, TEMPLATE_FIELDS, TEMPLATES } from './logic';
import { itemLabel, purposeLabel, useMt, type MsgKey } from './strings';

type IconName = keyof typeof Ionicons.glyphMap;
const ITEM_ICON: Record<string, IconName> = {
  lab_result: 'flask-outline', imaging_report: 'scan-outline', prescription: 'medkit-outline', vitals: 'pulse-outline', encounter: 'document-text-outline',
  progress_note: 'create-outline', emar_entry: 'bandage-outline', invoice: 'receipt-outline', appointment: 'calendar-outline', document: 'document-attach-outline',
};
export const itemIcon = (type: string | null | undefined): IconName => (type && ITEM_ICON[type]) || 'lock-closed-outline';

export function PriorityBadge({ p }: { p: Priority }) {
  const { mt } = useMt();
  if (p === 'routine') return null;
  return <Badge text={mt(p === 'stat' ? 'prio_stat' : 'prio_urgent')} tone={p === 'stat' ? 'danger' : 'warning'} />;
}

/** Reference card shown in a message: generic label only; opening re-authorises on the server. */
export function QuotedItemCard({ label, onPress }: { label: string; onPress: () => void }) {
  const { lang, mt } = useMt();
  const type = Object.keys(ITEM_ICON).find((k) => itemLabel('en', k) === label || itemLabel('fr', k) === label) ?? null;
  const shown = type ? itemLabel(lang, type) : label;
  return (
    <Pressable onPress={onPress} accessibilityRole="button" accessibilityLabel={`${shown}. ${mt('open')}`}
      style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, minHeight: MIN_TOUCH, padding: space.s, marginTop: space.xs, borderRadius: radius.m,
        borderWidth: 1, borderColor: colors.border, backgroundColor: colors.white }}>
      <Ionicons name={itemIcon(type)} size={20} color={colors.navy} />
      <T variant="secondary" style={{ flex: 1 }}>{shown}</T>
      <Ionicons name="chevron-forward" size={16} color={colors.textMuted} />
    </Pressable>
  );
}

/** Detail of an opened quoted item: live content when cleared, a fixed generic notice otherwise. */
export function OpenedItemView({ item }: { item: OpenedItem }) {
  const { lang, mt } = useMt();
  if (!item.cleared) {
    return (
      <View accessible accessibilityLabel={`${mt('clinicalItem')}. ${mt('notCleared')}`} style={{ alignItems: 'center', padding: space.xl, gap: space.s }}>
        <View style={{ backgroundColor: colors.white, borderRadius: radius.pill, padding: space.m }}><Ionicons name="lock-closed-outline" size={28} color={colors.navy} /></View>
        <T variant="heading">{mt('clinicalItem')}</T>
        <T muted style={{ textAlign: 'center' }}>{mt('notCleared')}</T>
      </View>
    );
  }
  return (
    <View style={{ gap: space.s }}>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s }}>
        <Ionicons name={itemIcon(item.type)} size={22} color={colors.navy} />
        <T variant="heading" style={{ flex: 1 }}>{item.title ?? itemLabel(lang, item.type)}</T>
      </View>
      <T variant="small" muted>{itemLabel(lang, item.type)}</T>
      {item.changedSinceQuoted ? <Badge text={mt('changedSince')} tone="info" /> : null}
      <ContentView value={item.content ?? {}} />
    </View>
  );
}

function ContentView({ value, depth = 0 }: { value: unknown; depth?: number }): ReactNode {
  if (value === null || value === undefined) return null;
  if (Array.isArray(value)) return <View style={{ gap: space.xs }}>{value.map((v, i) => <View key={i} style={{ paddingLeft: depth ? space.s : 0 }}><ContentView value={v} depth={depth + 1} /></View>)}</View>;
  if (typeof value === 'object') {
    return (
      <View style={{ gap: 2, borderLeftWidth: depth ? 2 : 0, borderLeftColor: colors.hairline, paddingLeft: depth ? space.s : 0 }}>
        {Object.entries(value as Record<string, unknown>).filter(([, v]) => v !== null && v !== undefined && v !== '').map(([k, v]) => (
          typeof v === 'object'
            ? <View key={k}><T variant="small" muted>{humanize(k)}</T><ContentView value={v} depth={depth + 1} /></View>
            : <View key={k} style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s }}><T variant="small" muted>{humanize(k)}</T><T variant="secondary" style={{ flexShrink: 1 }}>{String(v)}</T></View>
        ))}
      </View>
    );
  }
  return <T variant="secondary">{String(value)}</T>;
}
const humanize = (k: string) => k.replace(/([A-Z])/g, ' $1').replace(/_/g, ' ').replace(/^./, (c) => c.toUpperCase());

/** One message. Structured templates render as a card of labelled fields. */
export function MessageBubble({ m, onOpenItem, onAck, onLongPress, onChart, canChart, onResolve, resolving }: {
  m: ChatMessage; onOpenItem: (pos: number) => void; onAck: () => void; onLongPress: () => void; onChart: () => void; canChart: boolean;
  /** Shared patient data: "Mark purpose resolved" / "Not needed" (disclosure log). Omitted = no actions. */
  onResolve?: (status: 'resolved' | 'not_needed') => void; resolving?: boolean;
}) {
  const { lang, mt } = useMt();
  const sys = m.kind === 'system' ? systemText(m.body) : null;
  if (m.kind === 'system') {
    return <T variant="small" muted style={{ textAlign: 'center', marginVertical: space.s }}>{sys ? mt(sys.kind === 'break_glass' ? 'breakGlassUsed' : 'escalatedTo', { name: sys.name }) : (m.body ?? '')}</T>;
  }
  const edge = m.priority === 'stat' ? colors.danger : m.priority === 'urgent' ? colors.urgent : 'transparent';
  return (
    <Pressable onLongPress={onLongPress} accessibilityHint={mt('deleteForMe')}
      style={{ alignSelf: m.mine ? 'flex-end' : 'flex-start', maxWidth: '88%', marginVertical: space.xs, borderRadius: radius.l, padding: space.m,
        backgroundColor: m.mine ? colors.navyTint : colors.white, borderWidth: 1, borderColor: colors.hairline, borderLeftWidth: 4, borderLeftColor: edge === 'transparent' ? colors.hairline : edge }}>
      <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.s, flexWrap: 'wrap' }}>
        <T variant="small" style={{ fontWeight: '600' }}>{m.mine ? mt('you') : m.senderName}</T>
        <T variant="small" muted>{formatDate(m.sentAt, lang, 'relative')}</T>
        <PriorityBadge p={m.priority} />
      </View>
      {m.template ? (
        <View style={{ marginTop: space.xs, gap: 2 }}>
          <T variant="secondary" style={{ fontWeight: '600' }}>{mt(`tpl_${m.template}` as MsgKey)}</T>
          {TEMPLATE_FIELDS[m.template].filter((k) => m.fields?.[k]).map((k) => (
            <View key={k}><T variant="small" muted>{mt(`f_${k}` as MsgKey)}</T><T variant="secondary">{k === 'urgency' ? mt(`prio_${m.fields![k]}` as MsgKey) : m.fields![k]}</T></View>
          ))}
        </View>
      ) : null}
      {m.body ? <T style={{ marginTop: space.xs }}>{m.body}</T> : null}
      {m.items.map((it) => <QuotedItemCard key={it.position} label={it.label} onPress={() => onOpenItem(it.position)} />)}
      <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s, marginTop: space.xs, alignItems: 'center' }}>
        {m.mine && m.readCount > 0 ? <T variant="small" muted>{mt('readBy', { n: m.readCount })}</T> : null}
        {m.acks.map((a) => <T key={a.actorId} variant="small" style={{ color: colors.success }}>{mt('ackedBy', { name: a.name, time: formatDate(a.ackAt, lang, 'time') })}</T>)}
        {m.requiresAck && m.acks.length === 0 ? <Badge text={mt('ackRequired')} tone="warning" /> : null}
        {m.escalated ? <Badge text={mt('escalated')} tone="danger" /> : null}
        {m.chartedNoteId ? <Badge text={mt('savedToChart')} tone="success" /> : null}
      </View>
      {awaitingMyAck(m) ? <Button title={mt('acknowledge')} onPress={onAck} compact style={{ marginTop: space.s }} /> : null}
      {canChart && !m.chartedNoteId ? <Button title={mt('saveToChart')} kind="secondary" onPress={onChart} compact style={{ marginTop: space.s }} /> : null}
      {onResolve ? (
        <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s, marginTop: space.s }}>
          <Button title={mt('purposeResolve')} kind="secondary" icon="checkmark-done-outline" compact busy={resolving} onPress={() => onResolve('resolved')} />
          <Button title={mt('purposeNotNeeded')} kind="tertiary" compact disabled={resolving} onPress={() => onResolve('not_needed')} />
        </View>
      ) : null}
    </Pressable>
  );
}

export interface PickedItem extends ItemInput { label: string }

/** Composer: notice (no orders by chat), priority, template fields, attachments, "+" picker. */
export interface ComposerOutput { text: string; priority: Priority; template: Template | null; fields: Record<string, string>; items: PickedItem[]; purposeCode: string | null; purposeText: string | null }

export function Composer({ onSend, busy, picker, allowPriority = true, purposes, patientId, configuredPurposes = false }: {
  onSend: (x: ComposerOutput) => Promise<boolean>;
  busy?: boolean; picker: (close: () => void, pick: (it: PickedItem) => void) => ReactNode; allowPriority?: boolean;
  /** Disclosure purposes (staff chats). The picker shows when the chat has a patient or an item is quoted; omitted = never (patient portal). */
  purposes?: DisclosurePurpose[]; patientId?: string | null; configuredPurposes?: boolean;
}) {
  const { lang, mt } = useMt();
  const [text, setText] = useState('');
  const [priority, setPriority] = useState<Priority>('routine');
  const [template, setTemplate] = useState<Template | null>(null);
  const [fields, setFields] = useState<Record<string, string>>({});
  const [items, setItems] = useState<PickedItem[]>([]);
  const [showPicker, setShowPicker] = useState(false);
  const [showTpl, setShowTpl] = useState(false);
  const [purposeCode, setPurposeCode] = useState<string | null>(null);
  const [purposeText, setPurposeText] = useState('');
  const plist = purposes ? activePurposes(purposes) : [];
  const askPurpose = !!purposes && needsPurpose(patientId, items.length);
  const chosen = plist.find((p) => p.code === purposeCode);
  const ready = canSend(text, template, fields, items.length) && purposeOk(askPurpose, purposeCode, plist, purposeText) && !busy;
  const send = async () => {
    if (!ready) return;
    const out: ComposerOutput = { text: text.trim(), priority, template, fields, items,
      purposeCode: askPurpose ? purposeCode : null, purposeText: askPurpose && chosen?.requiresText ? purposeText.trim() : null };
    if (await onSend(out)) { setText(''); setFields({}); setTemplate(null); setItems([]); setPriority('routine'); setPurposeCode(null); setPurposeText(''); }
  };
  return (
    <View style={{ borderTopWidth: 1, borderTopColor: colors.hairline, backgroundColor: colors.white, padding: space.s, gap: space.s }}>
      <View style={{ flexDirection: 'row', gap: space.xs, alignItems: 'center' }}>
        <Ionicons name="information-circle-outline" size={16} color={colors.textMuted} />
        <T variant="small" muted style={{ flex: 1 }}>{mt('ordersNotice')}</T>
      </View>
      {allowPriority ? (
        <Segmented label={mt('priority')} value={priority} onChange={setPriority} options={PRIORITIES.map((p) => ({ value: p, label: mt(`prio_${p}` as MsgKey) }))} />
      ) : null}
      {showTpl ? (
        <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ gap: space.s }}>
          {[null, ...TEMPLATES].map((tp) => (
            <Button key={tp ?? 'none'} compact kind={tp === template ? 'primary' : 'secondary'} title={mt(tp ? (`tpl_${tp}` as MsgKey) : 'tpl_none')}
              onPress={() => { setTemplate(tp); setFields(tp === 'consult_request' ? { urgency: 'routine' } : {}); }} />
          ))}
        </ScrollView>
      ) : null}
      {template ? TEMPLATE_FIELDS[template].map((k) => k === 'urgency' ? (
        <Segmented key={k} label={mt('f_urgency')} value={(fields.urgency ?? 'routine') as Priority} onChange={(v) => setFields({ ...fields, urgency: v })}
          options={PRIORITIES.map((p) => ({ value: p, label: mt(`prio_${p}` as MsgKey) }))} />
      ) : (
        <Field key={k} label={mt(`f_${k}` as MsgKey)} value={fields[k] ?? ''} onChangeText={(v) => setFields({ ...fields, [k]: v })} multiline maxLength={2000} />
      )) : null}
      {askPurpose ? (
        <View style={{ gap: space.xs }} testID="purpose-picker">
          <T variant="small" style={{ fontWeight: '600' }}>{mt('purpose')}</T>
          <T variant="small" muted>{mt('purposeHint')}</T>
          <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ gap: space.s }}>
            {plist.map((p) => (
              <Button key={p.code} compact kind={p.code === purposeCode ? 'primary' : 'secondary'} title={purposeLabel(lang, p.code, configuredPurposes ? p.label : null)}
                accessibilityHint={p.code === purposeCode ? `${mt('purpose')} ✓` : mt('purpose')} onPress={() => setPurposeCode(p.code)} />
            ))}
          </ScrollView>
          {chosen?.requiresText ? <Field label={mt('purposeText')} value={purposeText} onChangeText={setPurposeText} maxLength={500} /> : null}
        </View>
      ) : null}
      {items.map((it, i) => (
        <Row key={`${it.type}:${it.id}`} leading={<Ionicons name={itemIcon(it.type)} size={20} color={colors.navy} />} title={itemLabel(lang, it.type)} subtitle={it.label}
          right={<Button compact kind="tertiary" title={mt('remove')} onPress={() => setItems(items.filter((_, j) => j !== i))} />} last={i === items.length - 1} />
      ))}
      <View style={{ flexDirection: 'row', alignItems: 'flex-end', gap: space.s }}>
        <Pressable onPress={() => setShowPicker(true)} accessibilityRole="button" accessibilityLabel={mt('attach')} disabled={items.length >= 5}
          style={{ width: MIN_TOUCH, height: MIN_TOUCH, borderRadius: radius.pill, alignItems: 'center', justifyContent: 'center', backgroundColor: colors.white, borderWidth: 1, borderColor: colors.border }}>
          <Ionicons name="add" size={24} color={colors.navy} />
        </Pressable>
        <Pressable onPress={() => setShowTpl(!showTpl)} accessibilityRole="button" accessibilityLabel={mt('template')}
          style={{ width: MIN_TOUCH, height: MIN_TOUCH, borderRadius: radius.pill, alignItems: 'center', justifyContent: 'center', backgroundColor: colors.white, borderWidth: 1, borderColor: colors.border }}>
          <Ionicons name="list-outline" size={22} color={colors.navy} />
        </Pressable>
        <TextInput value={text} onChangeText={setText} placeholder={mt('composerPlaceholder')} placeholderTextColor={colors.textMuted} multiline maxLength={4000}
          accessibilityLabel={mt('composerPlaceholder')}
          style={{ flex: 1, minHeight: MIN_TOUCH, maxHeight: 140, borderWidth: 1, borderColor: colors.border, borderRadius: radius.input, paddingHorizontal: space.m, paddingVertical: space.s, fontSize: 16, color: colors.text, backgroundColor: colors.white }} />
        <Button title={busy ? mt('sending') : mt('send')} onPress={send} disabled={!ready} compact />
      </View>
      <Modal visible={showPicker} animationType="slide" onRequestClose={() => setShowPicker(false)} presentationStyle="pageSheet">
        <View style={{ flex: 1, backgroundColor: colors.bg }}>
          {picker(() => setShowPicker(false), (it) => { if (!items.some((x) => x.type === it.type && x.id === it.id)) setItems([...items, it].slice(0, 5)); setShowPicker(false); })}
        </View>
      </Modal>
    </View>
  );
}

/** Picker shell: header, hint, type tabs and the list for the selected type. */
export function PickerShell({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  const { mt } = useMt();
  return (
    <ScrollView contentContainerStyle={{ padding: space.l, gap: space.m }} keyboardShouldPersistTaps="handled">
      <View style={{ flexDirection: 'row', alignItems: 'center' }}>
        <T variant="title" style={{ flex: 1 }} accessibilityRole="header">{title}</T>
        <Button title={mt('close')} kind="tertiary" compact onPress={onClose} />
      </View>
      <T variant="small" muted>{mt('attachHint')}</T>
      {children}
    </ScrollView>
  );
}

/** A list of pickable records of one type, loaded on demand. */
export function PickList({ queryKey, load, onPick }: { queryKey: unknown[]; load: () => Promise<PickedItem[]>; onPick: (it: PickedItem) => void }) {
  const { lang, mt } = useMt();
  const q = useQuery({ queryKey, queryFn: load, retry: false });
  if (q.isPending) return <T muted>…</T>;
  if (q.error || !q.data?.length) return <Empty text={mt('noRecords')} icon="file-tray-outline" />;
  return <View>{q.data.map((it, i) => (
    <Row key={`${it.type}:${it.id}`} leading={<Ionicons name={itemIcon(it.type)} size={20} color={colors.navy} />} title={it.label} subtitle={itemLabel(lang, it.type)}
      onPress={() => onPick(it)} last={i === q.data.length - 1} />
  ))}</View>;
}
