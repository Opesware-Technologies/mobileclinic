/**
 * "Continue on another device" on the phone: the Continue-on-PC sheet, the "Now editing on PC" banner with take-over, the editing-lease heartbeat, server
 * autosave with If-Match, and the poller that offers work sent from the PC ("Send to phone"). JS only (no native change).
 */
import Ionicons from '@expo/vector-icons/Ionicons';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import * as Device from 'expo-device';
import { router } from 'expo-router';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { AppState, Platform, View } from 'react-native';
import { useApp } from '../AppProvider';
import { canOpen } from '../auth/roles';
import { Button, ProblemView, Row, Avatar, T } from '../ui/components';
import { Sheet } from '../pharmacy/Sheet';
import { useSnackbar } from '../ui/Snackbar';
import { colors, radius, space } from '../ui/theme';
import { handoffEndpoints, type Draft, type ResourceType } from './api';
import { defaultLink, leaseState, saveDraftOnce, transferRoute } from './logic';
import { useHo, type HoKey } from './strings';

/** How this phone names itself to its owner on the PC ("iPhone 15", "Pixel 8"). No identifier, no serial. */
export function phoneLabel(): string {
  const m = Device.modelName;
  return (m && m.length <= 60 ? m : null) ?? (Platform.OS === 'ios' ? 'iPhone' : 'Android phone');
}

export function useHandoff() {
  const { api } = useApp();
  return useMemo(() => handoffEndpoints(api), [api]);
}

/** The caller's active links (refreshed every minute); empty for roles without handoff. */
export function useLinks(enabled = true) {
  const { user } = useApp();
  const ho = useHandoff();
  const allowed = !!user && canOpen(user.roles, 'handoff');
  return useQuery({ queryKey: ['handoffLinks'], queryFn: () => ho.links(), enabled: allowed && enabled, staleTime: 60_000, refetchInterval: 60_000 });
}

/**
 * "Continue on PC": saves first (beforeSend returns the version now on the server), then sends the transfer to the chosen linked PC.
 * Without a linked PC it offers pairing.
 */
export function ContinueOnPcSheet({ visible, onClose, type, step, beforeSend }: {
  visible: boolean; onClose: () => void; type: ResourceType; step: string | null; beforeSend: () => Promise<{ id: string; version: number }>;
}) {
  const { h } = useHo();
  const ho = useHandoff();
  const snack = useSnackbar();
  const links = useLinks(visible);
  const items = (links.data?.items ?? []).filter((l) => !l.revokedAt);
  const send = useMutation({
    mutationFn: async (linkId: string) => {
      const { id, version } = await beforeSend();
      return ho.send({ linkId, target: 'pc', resource: { type, id, version }, step });
    },
    onSuccess: (_t, linkId) => {
      onClose();
      snack.show({ text: h('sentToPc', { pc: items.find((l) => l.linkId === linkId)?.pcLabel ?? 'PC' }) });
    },
  });
  return (
    <Sheet visible={visible} title={h('continueOnPc')} confirmLabel={h('pairNewPc')} onConfirm={() => { onClose(); router.push('/pair'); }} onCancel={onClose}>
      <T variant="secondary" muted>{h('continueOnPcIntro')}</T>
      {links.isPending ? <T muted>{h('saving')}</T> : null}
      {!links.isPending && items.length === 0 ? <T>{h('noLinkedDevices')}</T> : null}
      {items.map((l, i) => (
        <Row key={l.linkId} last={i === items.length - 1} leading={<Avatar icon="desktop-outline" />} title={h('sendTo', { pc: l.pcLabel })}
          subtitle={send.isPending && send.variables === l.linkId ? h('saving') : undefined} accessibilityLabel={h('sendTo', { pc: l.pcLabel })}
          onPress={() => !send.isPending && send.mutate(l.linkId)} />
      ))}
      {send.error ? <ProblemView error={send.error} /> : null}
    </Sheet>
  );
}

/** "Now editing on PC" with "Take over here". Shown only while another device holds the lease. */
export function EditingBanner({ holder, onTakeOver, busy }: { holder: string; onTakeOver: () => void; busy?: boolean }) {
  const { h } = useHo();
  return (
    <View accessibilityRole="alert" style={{ borderWidth: 1, borderColor: colors.warning, backgroundColor: colors.warningBg, borderRadius: radius.m, padding: space.m, gap: space.s }}>
      <View style={{ flexDirection: 'row', gap: space.s, alignItems: 'center' }}>
        <Ionicons name="desktop-outline" size={20} color={colors.warning} />
        <T variant="label" style={{ flex: 1 }}>{h('nowEditingOn', { device: holder })}</T>
      </View>
      <T variant="small" muted>{h('nowEditingHint')}</T>
      <Button kind="secondary" compact title={h('takeOverHere')} onPress={onTakeOver} busy={busy} style={{ alignSelf: 'flex-start' }} />
    </View>
  );
}

/**
 * Editing lease for one server draft. While a PC is linked: reads the draft's lease every 15 s, heartbeats every 20 s while this phone holds it (the
 * server lease lasts 60 s), and exposes the holder's label when another device has it. Without a linked PC it does nothing.
 */
export function useEditingLease(type: ResourceType, id: string | null) {
  const ho = useHandoff();
  const links = useLinks(!!id);
  // times are those of the last fetch (render stays pure); both queries refresh on their own interval
  const link = defaultLink(links.data?.items ?? [], links.dataUpdatedAt);
  const linkId = link?.linkId ?? null;
  const q = useQuery({ queryKey: ['draftLease', type, id], queryFn: () => ho.getDraft(type, id!), enabled: !!id && !!linkId, refetchInterval: 15_000 });
  const state = leaseState(q.data?.lease, linkId, q.dataUpdatedAt);
  const qc = useQueryClient();
  const { mutate, isPending } = useMutation({
    mutationFn: (takeOver: boolean) => ho.lease(type, id!, linkId!, takeOver),
    onSuccess: () => qc.invalidateQueries({ queryKey: ['draftLease', type, id] }),
  });
  useEffect(() => {
    if (!id || !linkId || state === 'other') return;
    mutate(false);   // take a free lease / renew ours
    const iv = setInterval(() => { if (AppState.currentState === 'active') mutate(false); }, 20_000);
    return () => clearInterval(iv);
  }, [id, linkId, state, mutate]);
  return {
    linked: !!linkId,
    holder: state === 'other' ? q.data?.lease?.deviceLabel ?? 'PC' : null,
    takeOver: () => mutate(true),
    takingOver: isPending,
  };
}

export type AutosaveState = 'idle' | 'saving' | 'saved' | 'offline' | 'conflict';

/**
 * Server autosave of a draft while online (debounced), with If-Match = the last version this phone saw. Offline, the screen's encrypted local draft keeps
 * the text and this pushes it on reconnect. A 412 stops autosave and asks to reload the version saved on the other device.
 */
export function useServerAutosave<F>(type: ResourceType, id: string | null, initialVersion: number | null, value: F, step: string | null, dirty: boolean, delayMs = 1500) {
  const { online } = useApp();
  const ho = useHandoff();
  const version = useRef<number | null>(initialVersion);
  const [state, setState] = useState<AutosaveState>('idle');
  useEffect(() => { if (initialVersion != null) version.current = initialVersion; }, [initialVersion]);

  const flush = useCallback(async (): Promise<number> => {
    if (!id || version.current == null) throw new Error('not saved');
    if (state === 'conflict') throw new Error('conflict');
    setState('saving');
    const out = await saveDraftOnce<F>((v) => ho.putDraft<F>(type, id, { step, form: value }, v), version.current);
    if (out.kind === 'saved') { version.current = out.draft.version; setState('saved'); return out.draft.version; }
    if (out.kind === 'offline') { setState('offline'); throw new Error('offline'); }
    if (out.kind === 'conflict') { setState('conflict'); throw new Error('conflict'); }
    setState('idle');
    throw out.error;
  }, [ho, id, type, step, value, state]);

  // offline: nothing is sent (the encrypted local draft keeps the text); `online` is a dependency, so reconnecting pushes it with If-Match
  useEffect(() => {
    if (!dirty || !id || !online || state === 'conflict') return;
    const t = setTimeout(() => { flush().catch(() => undefined); }, delayMs);
    return () => clearTimeout(t);
  }, [value, step, dirty, online, id]); // eslint-disable-line react-hooks/exhaustive-deps

  const reload = useCallback(async (): Promise<Draft<F> | null> => {
    if (!id) return null;
    const d = await ho.getDraft<F>(type, id);
    version.current = d.version;
    setState('saved');
    return d;
  }, [ho, id, type]);

  const shown: AutosaveState = state === 'conflict' ? 'conflict' : !online && dirty && !!id ? 'offline' : state;
  return { state: shown, flush, reload, version: () => version.current };
}

const WHAT: Record<ResourceType, HoKey> = { encounter: 'what_encounter', treatment: 'what_treatment', progress_note: 'what_progress_note' };

/** Mounted once in the staff stack: offers work the PC sent to this phone ("Send to phone"), polling only while a PC is linked and the app is open. */
export function IncomingTransfers() {
  const { h } = useHo();
  const { online } = useApp();
  const ho = useHandoff();
  const snack = useSnackbar();
  const links = useLinks();
  const linked = (links.data?.items ?? []).some((l) => !l.revokedAt);
  const q = useQuery({ queryKey: ['handoffPending'], queryFn: () => ho.pending('phone'), enabled: linked && online, refetchInterval: 10_000 });
  const shown = useRef(new Set<string>());
  useEffect(() => {
    for (const t of q.data?.items ?? []) {
      if (shown.current.has(t.transferId)) continue;
      shown.current.add(t.transferId);
      snack.show({
        text: `${h('incomingTitle')}: ${h('incomingBody', { what: h(WHAT[t.resource.type]) })}`, actionLabel: h('open'), durationMs: 15_000,
        onAction: () => {
          ho.accept(t.transferId).then((a) => {
            const r = transferRoute(a);
            if (r) router.push(r as never);
            else snack.show({ text: h('notOnMobile'), tone: 'warning' });
          }).catch(() => snack.show({ text: h('openFailed'), tone: 'danger' }));
        },
      });
    }
  }, [q.data, h, ho, snack]);
  return null;
}
