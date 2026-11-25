/**
 * Share flow: choose 3–6 counts, toggles (staff ID, organisation), format (story / square), live preview, then the server freezes the snapshot
 * (POST shares; the counts are recomputed server-side) and the captured PNG goes to the OS share sheet.
 */
import Ionicons from '@expo/vector-icons/Ionicons';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useMemo, useRef, useState } from 'react';
import { Pressable, Switch, View, useWindowDimensions } from 'react-native';
import { useApp } from '../AppProvider';
import { Button, Card, Field, Segmented, T } from '../ui/components';
import { colors, space } from '../ui/theme';
import { achievementEndpoints, DISTINCT_PATIENTS, type AchievementShare, type AchievementSummary } from './api';
import { shareCard } from './share';
import { ShareCard, type CardFormat, type CardHandle } from './ShareCard';
import type { StaffProfileFields } from './profile';
import { metricLabel, useAch } from './strings';
import { heroLabel, periodLabel } from './format';
import { hashSeed } from './guilloche';

export interface ComposerProps {
  summary: AchievementSummary; fallbackName: string; photoUri?: string | null; width?: number;
  /** Test seam: replaces capture + OS share. */
  onShareImage?: typeof shareCard;
}

/** The counts a user may put on the card: distinct patients first, then every metric with a count above zero (falls back to all). */
export function shareableKeys(s: AchievementSummary): { key: string; count: number }[] {
  const all = [{ key: DISTINCT_PATIENTS, count: s.distinctPatients }, ...s.metrics.map((m) => ({ key: m.key, count: m.count }))];
  const nonZero = all.filter((c) => c.count > 0);
  return nonZero.length >= 3 ? nonZero : all;
}

export function defaultSelection(s: AchievementSummary): string[] {
  return shareableKeys(s).slice(0, 4).map((c) => c.key);
}

export function ShareComposer({ summary, fallbackName, photoUri, width, onShareImage = shareCard }: ComposerProps) {
  const { api } = useApp();
  const { a, lang } = useAch();
  const qc = useQueryClient();
  const win = useWindowDimensions();
  const options = useMemo(() => shareableKeys(summary), [summary]);
  const [selected, setSelected] = useState<string[]>(() => defaultSelection(summary));
  const [staffId, setStaffId] = useState(false);
  const [org, setOrg] = useState(false);
  const [format, setFormat] = useState<CardFormat>('story');
  const [name, setName] = useState(summary.staff?.displayName ?? fallbackName);
  const [created, setCreated] = useState<AchievementShare | null>(null);
  const [note, setNote] = useState<string | null>(null);
  const ref = useRef<CardHandle | null>(null);
  const toggle = (k: string) => { setCreated(null); setSelected((s) => (s.includes(k) ? s.filter((x) => x !== k) : s.length >= 6 ? s : [...s, k])); };
  const valid = selected.length >= 3 && selected.length <= 6 && name.trim().length > 0;
  const [nonce] = useState(() => `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`);
  // one Idempotency-Key per distinct request in this composer: a retry repeats it, a changed choice gets a new one
  const idemKey = `ach-${nonce}-${hashSeed([summary.period.key, ...selected, staffId, org, summary.staff ? '' : name.trim()].join('|')).toString(36)}`;
  const share = useMutation({
    mutationFn: async () => {
      const s = created ?? await achievementEndpoints(api).createShare({ period: summary.period.key, metricKeys: selected, includeStaffNumber: staffId, includeOrganisation: org,
        ...(summary.staff ? {} : { displayName: name.trim() }) }, idemKey);
      setCreated(s);
      await new Promise((r) => setTimeout(r, 50));   // let the preview re-render with the real QR before capture
      return onShareImage(ref, format, a('share'));
    },
    onSuccess: (r) => { setNote(r.result === 'unavailable' ? a('shareUnavailable') : null); qc.invalidateQueries({ queryKey: ['achievement-shares'] }).catch(() => undefined); },
  });
  const counts = (created?.metrics ?? selected.map((k) => options.find((o) => o.key === k) ?? { key: k, count: 0 }));
  const hero = counts.find((c) => c.key === DISTINCT_PATIENTS) ?? counts[0] ?? null;
  const rest = counts.filter((c) => c !== hero);
  const profile: StaffProfileFields = { name: created?.displayName ?? name, photoUri, roleLabel: summary.staff?.roleLabel ?? null, department: summary.staff?.department ?? null,
    staffId: staffId ? created?.staffNumber ?? summary.staff?.staffNumber ?? null : null };
  const previewWidth = Math.min(width ?? win.width - 2 * space.l, 420);
  const message = created ? (lang === 'fr' ? created.message.fr : created.message.en)
    : (summary.milestones.filter((m) => m.reachedInPeriod).map((m) => (lang === 'fr' ? m.message.fr : m.message.en)).pop() ?? (lang === 'fr' ? summary.thankYou.fr : summary.thankYou.en));
  return (
    <View style={{ gap: space.l }} testID="share-composer">
      <Card title={a('chooseCounts')} right={<T variant="small" muted>{a('chosen', { n: selected.length })}</T>}>
        {options.map((o) => {
          const on = selected.includes(o.key);
          return (
            <Pressable key={o.key} onPress={() => toggle(o.key)} accessibilityRole="checkbox" accessibilityState={{ checked: on }} accessibilityLabel={`${metricLabel(lang, o.key)}: ${o.count}`}
              style={{ flexDirection: 'row', alignItems: 'center', minHeight: 44, gap: space.m }} testID={`pick-${o.key}`}>
              <Ionicons name={on ? 'checkbox' : 'square-outline'} size={22} color={on ? colors.teal : colors.textMuted} />
              <T style={{ flex: 1 }}>{metricLabel(lang, o.key)}</T>
              <T num muted>{o.count}</T>
            </Pressable>
          );
        })}
      </Card>
      <Card>
        {!summary.staff ? <Field label={a('staffName')} hint={a('nameRequired')} value={name} onChangeText={setName} maxLength={200} /> : null}
        <View style={{ flexDirection: 'row', alignItems: 'center', minHeight: 44 }}>
          <T style={{ flex: 1 }}>{a('showStaffId')}</T>
          <Switch value={staffId} onValueChange={(v) => { setStaffId(v); setCreated(null); }} accessibilityLabel={a('showStaffId')} disabled={!summary.staff?.staffNumber} testID="toggle-staff-id" />
        </View>
        <View style={{ flexDirection: 'row', alignItems: 'center', minHeight: 44 }}>
          <T style={{ flex: 1 }}>{a('showOrganisation')}</T>
          <Switch value={org} onValueChange={(v) => { setOrg(v); setCreated(null); }} accessibilityLabel={a('showOrganisation')} testID="toggle-org" />
        </View>
        <Segmented label={a('format')} value={format} onChange={setFormat} options={[{ value: 'story', label: a('story') }, { value: 'square', label: a('square') }]} />
        <T variant="small" muted style={{ marginTop: space.s }}>{a('privacyNote')} {a('verifyNote')}</T>
      </Card>
      <View accessibilityLabel={a('sharePreview')} style={{ alignItems: 'center' }}>
        <ShareCard ref={ref} format={format} width={previewWidth} lang={lang} profile={profile} periodLabel={periodLabel(lang, summary.period.key, summary.period.from, summary.zone)}
          heroLabel={heroLabel(lang, summary.period.key)} hero={hero} counts={rest} message={message}
          verificationUrl={created?.verificationUrl ?? 'https://medicabria.com/verify/achievement/'} organisationName={created?.organisationName ?? null}
          seed={`${created?.code ?? 'preview'}|${summary.period.key}|${summary.period.from}|${name}`} />
      </View>
      {note ? <T muted>{note}</T> : null}
      {share.error ? <T style={{ color: colors.danger }}>{String((share.error as Error).message ?? share.error)}</T> : null}
      <Button title={share.isPending ? a('sharing') : a('shareCreate')} icon="share-outline" busy={share.isPending} disabled={!valid || share.isPending} onPress={() => share.mutate()} />
    </View>
  );
}

