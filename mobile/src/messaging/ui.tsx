/**
 * Secure messaging UI: quoted item card (cleared / not cleared), message bubble with priority, structured template card, receipts and acknowledgement,
 * composer (priority, template, "+" Attach from Medicabria) and the attach picker. Nothing here renders clinical content of a quoted item unless the
 * server returned it for THIS reader (cleared = true).
 */
import Ionicons from '@expo/vector-icons/Ionicons';
import { useQuery } from '@tanstack/react-query';
import { useState, type ReactNode } from 'react';
import { Modal, Pressable, ScrollView, TextInput, useWindowDimensions, View } from 'react-native';
import { Badge, Button, Empty, Field, Row, Segmented, T } from '../ui/components';
import { formatDate } from '../ui/format';
import { colors, MAX_FONT_SCALE, MIN_TOUCH, radius, space } from '../ui/theme';
import { useComposerBottomPadding } from './chatLayout';
import type { AttachmentPolicy, AttachmentView, ChatMessage, DisclosurePurpose, ItemInput, OpenedItem, Priority, Template } from './api';
import { activePurposes, awaitingMyAck, canSend, needsPurpose, PRIORITIES, purposeOk, systemText, TEMPLATE_FIELDS, TEMPLATES, type PurposeListState } from './logic';
import { allUploaded, type PendingFile } from './attachments';
import { AttachMenu, MessageAttachments, PendingFileRow, type AttachSource } from './attachmentsUi';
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
export function MessageBubble({ m, onOpenItem, onAck, onLongPress, onChart, canChart, onResolve, resolving, token = null, onOpenImage, onOpenDocument }: {
  m: ChatMessage; onOpenItem: (pos: number) => void; onAck: () => void; onLongPress: () => void; onChart: () => void; canChart: boolean;
  /** Shared patient data: "Mark purpose resolved" / "Not needed" (disclosure log). Omitted = no actions. */
  onResolve?: (status: 'resolved' | 'not_needed') => void; resolving?: boolean;
  token?: string | null; onOpenImage?: (a: AttachmentView) => void; onOpenDocument?: (a: AttachmentView) => void;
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
      {m.attachments?.length ? <MessageAttachments files={m.attachments} token={token} onOpenImage={(a) => onOpenImage?.(a)} onOpenDocument={(a) => onOpenDocument?.(a)} /> : null}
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
/** Chat-is-not-an-order-channel notice: shown at the top of the thread (not in the composer, where it cost two to four lines of space). */
export function OrdersNotice() {
  const { mt } = useMt();
  return (
    <View style={{ flexDirection: 'row', gap: space.xs, alignItems: 'flex-start' }} testID="orders-notice">
      <Ionicons name="information-circle-outline" size={16} color={colors.textMuted} style={{ marginTop: 2 }} />
      <T variant="small" muted style={{ flex: 1 }}>{mt('ordersNotice')}</T>
    </View>
  );
}

/** Composer text: 16 pt, 22 pt lines, OS text size honoured up to MAX_FONT_SCALE; grows to 5 lines, then scrolls. */
export const COMPOSER_LINE = 22;
export const COMPOSER_MAX_LINES = 5;
export function composerMaxHeight(fontScale: number): number {
  const s = Math.min(Math.max(fontScale || 1, 1), MAX_FONT_SCALE);
  return Math.round(COMPOSER_LINE * s * COMPOSER_MAX_LINES + 2 * space.s);
}

/**
 * The one chat composer (Health Chat threads). Always visible: [options] [input] [send], each control >= 44 pt; the input takes all the
 * remaining width, so it stays usable at 320 dp and at the largest text size. Priority, template, attach and template fields live in a
 * collapsible panel (scrolls if taller than a third of the screen). Bottom padding = max(safe-area inset, 8) with the keyboard hidden;
 * keyboard avoidance is done by the surrounding ChatFrame.
 */
/** File attachments of the composer (owned by the screen: upload, progress, outbox). Absent = files not offered (e.g. the patient portal). */
export interface ComposerFiles {
  policy: AttachmentPolicy; documentAvailable: boolean; pending: PendingFile[]; online: boolean;
  add: (s: Exclude<AttachSource, 'record'>) => void; cancel: (id: string) => void; retry: (id: string) => void; remove: (id: string) => void;
}

export interface ComposerOutput { text: string; priority: Priority; template: Template | null; fields: Record<string, string>; items: PickedItem[]; files: PendingFile[]; purposeCode: string | null; purposeText: string | null }

export function Composer({ onSend, busy, picker, allowPriority = true, files, purposes, purposesState = 'ready', onRetryPurposes, patientId, configuredPurposes = false }: {
  onSend: (x: ComposerOutput) => Promise<boolean>;
  busy?: boolean; picker: (close: () => void, pick: (it: PickedItem) => void) => ReactNode; allowPriority?: boolean; files?: ComposerFiles;
  /**
   * Disclosure purposes (staff chats). The picker shows when the chat has a patient or an item is quoted; omitted = never (patient portal).
   * With purposes, patientId undefined = the conversation is not loaded yet: sending waits (a patient chat needs a purpose on every message,
   * file-only ones included); null = no patient.
   */
  purposes?: DisclosurePurpose[]; patientId?: string | null; configuredPurposes?: boolean;
  /** Tenant purpose list state: while loading or failed (network / 5xx), a required purpose shows that state and blocks sending. */
  purposesState?: PurposeListState; onRetryPurposes?: () => void;
}) {
  const { lang, mt } = useMt();
  const { height, fontScale } = useWindowDimensions();
  const bottom = useComposerBottomPadding();
  const [text, setText] = useState('');
  const [priority, setPriority] = useState<Priority>('routine');
  const [template, setTemplate] = useState<Template | null>(null);
  const [fields, setFields] = useState<Record<string, string>>({});
  const [items, setItems] = useState<PickedItem[]>([]);
  const [showPicker, setShowPicker] = useState(false);
  const [showOptions, setShowOptions] = useState(false);
  const [showAttach, setShowAttach] = useState(false);
  const [purposeCode, setPurposeCode] = useState<string | null>(null);
  const [purposeText, setPurposeText] = useState('');
  const pending = files?.pending ?? [];
  // offline: files wait and go out with the message on reconnect; online: every file must be uploaded first
  const filesReady = pending.length === 0 || (files?.online ? allUploaded(pending) : pending.every((f) => f.status !== 'uploading'));
  const plist = purposes && purposesState === 'ready' ? activePurposes(purposes) : [];
  const askPurpose = !!purposes && needsPurpose(patientId, items.length);
  const chosen = plist.find((p) => p.code === purposeCode);
  // a required purpose blocks sending until the tenant list is loaded and one is chosen (never a guessed built-in list on a network error / 5xx)
  const contextKnown = !purposes || patientId !== undefined;
  const ready = contextKnown && canSend(text, template, fields, items.length + pending.length) && purposeOk(askPurpose, purposeCode, plist, purposeText) && !busy && filesReady;
  const send = async () => {
    if (!ready) return;
    const out: ComposerOutput = { text: text.trim(), priority, template, fields, items, files: pending,
      purposeCode: askPurpose ? purposeCode : null, purposeText: askPurpose && chosen?.requiresText ? purposeText.trim() : null };
    if (await onSend(out)) { setText(''); setFields({}); setTemplate(null); setItems([]); setPriority('routine'); setShowOptions(false); setPurposeCode(null); setPurposeText(''); }
  };
  const pickSource = (src: AttachSource) => {
    setShowAttach(false);
    if (src === 'record') setShowPicker(true); else files?.add(src);
  };
  const round = { width: MIN_TOUCH, height: MIN_TOUCH, borderRadius: radius.pill, alignItems: 'center', justifyContent: 'center' } as const;
  const flagged = priority !== 'routine' || template !== null || items.length > 0 || pending.length > 0;
  return (
    <View testID="composer" style={{ borderTopWidth: 1, borderTopColor: colors.hairline, backgroundColor: colors.white, paddingTop: space.s, paddingHorizontal: space.s, paddingBottom: bottom, gap: space.s }}>
      {showOptions ? (
        <ScrollView testID="composer-options" style={{ maxHeight: Math.round(height * 0.35) }} contentContainerStyle={{ gap: space.s }} keyboardShouldPersistTaps="handled">
          {allowPriority ? (
            <Segmented label={mt('priority')} value={priority} onChange={setPriority} options={PRIORITIES.map((p) => ({ value: p, label: mt(`prio_${p}` as MsgKey) }))} />
          ) : null}
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.s }}>
            <Button compact kind="secondary" icon="attach" title={files ? mt('attachMenu') : mt('attach')}
              onPress={() => (files ? setShowAttach(true) : setShowPicker(true))} disabled={items.length >= 5 && (!files || pending.length >= files.policy.maxPerMessage)} />
            {[null, ...TEMPLATES].map((tp) => (
              <Button key={tp ?? 'none'} compact kind={tp === template ? 'primary' : 'secondary'} title={mt(tp ? (`tpl_${tp}` as MsgKey) : 'tpl_none')}
                onPress={() => { setTemplate(tp); setFields(tp === 'consult_request' ? { urgency: 'routine' } : {}); }} />
            ))}
          </View>
          {template ? TEMPLATE_FIELDS[template].map((k) => k === 'urgency' ? (
            <Segmented key={k} label={mt('f_urgency')} value={(fields.urgency ?? 'routine') as Priority} onChange={(v) => setFields({ ...fields, urgency: v })}
              options={PRIORITIES.map((p) => ({ value: p, label: mt(`prio_${p}` as MsgKey) }))} />
          ) : (
            <Field key={k} label={mt(`f_${k}` as MsgKey)} value={fields[k] ?? ''} onChangeText={(v) => setFields({ ...fields, [k]: v })} multiline maxLength={2000} />
          )) : null}
          {items.map((it, i) => (
            <Row key={`${it.type}:${it.id}`} leading={<Ionicons name={itemIcon(it.type)} size={20} color={colors.navy} />} title={itemLabel(lang, it.type)} subtitle={it.label}
              right={<Button compact kind="tertiary" title={mt('remove')} onPress={() => setItems(items.filter((_, j) => j !== i))} />} last={i === items.length - 1} />
          ))}
        </ScrollView>
      ) : flagged ? (
        <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.xs }}>
          {priority !== 'routine' ? <PriorityBadge p={priority} /> : null}
          {template ? <Badge text={mt(`tpl_${template}` as MsgKey)} tone="neutral" /> : null}
          {items.length ? <Badge text={`${mt('attach')} · ${items.length}`} tone="neutral" /> : null}
        </View>
      ) : null}
      {pending.length ? (
        <View testID="composer-files" style={{ gap: space.xs }}>
          {pending.map((f) => <PendingFileRow key={f.localId} f={f} onCancel={() => files?.cancel(f.localId)} onRetry={() => files?.retry(f.localId)} onRemove={() => files?.remove(f.localId)} />)}
          {!files?.online ? <T variant="small" muted>{mt('filesQueued')}</T> : !filesReady ? <T variant="small" muted>{mt('filesPending')}</T> : null}
        </View>
      ) : null}
      {askPurpose ? (
        <View style={{ gap: space.xs }} testID="purpose-picker">
          <T variant="small" style={{ fontWeight: '600' }}>{mt('purpose')}</T>
          {purposesState === 'loading' ? <T variant="small" muted testID="purpose-loading">{mt('purposeLoading')}</T>
            : purposesState === 'error' ? (
              <View style={{ flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: space.s }} testID="purpose-error">
                <T variant="small" muted style={{ flex: 1 }}>{mt('purposeUnavailable')}</T>
                {onRetryPurposes ? <Button compact kind="secondary" title={mt('retry')} onPress={onRetryPurposes} /> : null}
              </View>
            ) : (
              <>
                <T variant="small" muted>{mt('purposeHint')}</T>
                <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ gap: space.s }}>
                  {plist.map((p) => (
                    <Button key={p.code} compact kind={p.code === purposeCode ? 'primary' : 'secondary'} title={purposeLabel(lang, p.code, configuredPurposes ? p.label : null)}
                      accessibilityHint={p.code === purposeCode ? `${mt('purpose')} ✓` : mt('purpose')} onPress={() => setPurposeCode(p.code)} />
                  ))}
                </ScrollView>
                {chosen?.requiresText ? <Field label={mt('purposeText')} value={purposeText} onChangeText={setPurposeText} maxLength={500} /> : null}
              </>
            )}
        </View>
      ) : null}
      <View style={{ flexDirection: 'row', alignItems: 'flex-end', gap: space.s }}>
        <Pressable onPress={() => setShowOptions(!showOptions)} accessibilityRole="button" accessibilityLabel={mt('composerOptions')} accessibilityState={{ expanded: showOptions }}
          testID="composer-options-toggle" hitSlop={4}
          style={[round, { backgroundColor: showOptions || flagged ? colors.fill : colors.white, borderWidth: 1, borderColor: colors.border }]}>
          <Ionicons name={showOptions ? 'close' : 'add'} size={24} color={colors.navy} />
        </Pressable>
        <TextInput testID="composer-input" value={text} onChangeText={setText} placeholder={mt('composerPlaceholder')} placeholderTextColor={colors.textMuted} multiline maxLength={4000}
          accessibilityLabel={mt('composerPlaceholder')} allowFontScaling maxFontSizeMultiplier={MAX_FONT_SCALE} scrollEnabled textAlignVertical="top"
          style={{ flex: 1, minWidth: 0, minHeight: MIN_TOUCH, maxHeight: composerMaxHeight(fontScale), borderWidth: 1, borderColor: colors.border, borderRadius: radius.input,
            paddingHorizontal: space.m, paddingTop: space.s, paddingBottom: space.s, fontSize: 16, lineHeight: COMPOSER_LINE, color: colors.text, backgroundColor: colors.white }} />
        <Pressable testID="composer-send" onPress={send} disabled={!ready} accessibilityRole="button" accessibilityLabel={busy ? mt('sending') : mt('send')}
          accessibilityState={{ disabled: !ready, busy: !!busy }} hitSlop={4}
          style={({ pressed }) => [round, { backgroundColor: colors.navy, opacity: !ready ? 0.4 : pressed ? 0.85 : 1 }]}>
          <Ionicons name={busy ? 'hourglass-outline' : 'send'} size={20} color={colors.white} />
        </Pressable>
      </View>
      {showAttach && files ? <AttachMenu policy={files.policy} documentAvailable={files.documentAvailable} onPick={pickSource} onClose={() => setShowAttach(false)} /> : null}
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
