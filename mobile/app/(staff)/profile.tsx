import { useQuery, useQueryClient } from '@tanstack/react-query';
import * as Clipboard from 'expo-clipboard';
import * as ImagePicker from 'expo-image-picker';
import { Stack } from 'expo-router';
import { useEffect, useMemo, useRef, useState } from 'react';
import { View } from 'react-native';
import { useApp } from '../../src/AppProvider';
import { newIdempotencyKey } from '../../src/api/client';
import { ApiProblem } from '../../src/api/problem';
import { useI18n } from '../../src/i18n';
import { Button, Card, Empty, Field, KeyValue, ProblemView, Screen, Skeleton, T, useWide } from '../../src/ui/components';
import { useSnackbar } from '../../src/ui/Snackbar';
import { formatDate } from '../../src/ui/format';
import { space } from '../../src/ui/theme';
import { staffApi, staffPaths } from '../../src/staff/api';
import { checkPhoto, photoSource, uploadMyPhoto } from '../../src/staff/photo';
import { ProfileCard } from '../../src/staff/ProfileCard';
import { ABOUT_MAX, draftOf, toUpdate, validate, type ProfileDraft } from '../../src/staff/profileForm';
import { useSText, type SKey } from '../../src/staff/strings';
import type { StaffProfileView } from '../../src/staff/types';

/** "My profile": staff ID (copyable), professional card, HR-managed facts (read-only) and the self-editable sections. iPad: two columns. */
export default function MyProfile() {
  const s = useSText();
  const { lang } = useI18n();
  const { api, session } = useApp();
  const qc = useQueryClient();
  const snack = useSnackbar();
  const wide = useWide();
  const sa = useMemo(() => staffApi(api), [api]);
  const q = useQuery({ queryKey: ['staff-profile', 'me'], queryFn: () => sa.me() });
  const [token, setToken] = useState<string | null>(null);
  const [editing, setEditing] = useState(false);
  const [draft, setDraft] = useState<ProfileDraft | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const key = useRef<string>(newIdempotencyKey());

  useEffect(() => { let live = true; session.getAccessToken().then((t) => { if (live) setToken(t); }).catch(() => undefined); return () => { live = false; }; }, [session, q.dataUpdatedAt]);

  const p = q.data;
  const errs = draft ? validate(draft) : {};
  const err = (k: string) => (errs[k] ? s(errs[k] as SKey) : null);

  function set(next: ProfileDraft) { setDraft(next); key.current = newIdempotencyKey(); }
  function put(v: StaffProfileView) { qc.setQueryData(['staff-profile', 'me'], v); }

  async function save() {
    if (!p || !draft || p.version == null || Object.keys(errs).length) return;
    setBusy(true); setError(null);
    try {
      put(await sa.updateMe(p.version, toUpdate(draft), key.current));
      setEditing(false); setDraft(null);
      snack.show({ text: s('sp_saved') });
    } catch (e) {
      if (e instanceof ApiProblem && (e.status === 409 || e.status === 412)) { await q.refetch(); snack.show({ text: s('sp_conflict') }); setEditing(false); setDraft(null); }
      else setError(e);
    } finally { setBusy(false); }
  }

  async function changePhoto() {
    if (!p || p.version == null) return;
    const perm = await ImagePicker.requestMediaLibraryPermissionsAsync();
    if (!perm.granted) { snack.show({ text: s('sp_photoPermission') }); return; }
    const r = await ImagePicker.launchImageLibraryAsync({ mediaTypes: ['images'], allowsEditing: true, aspect: [1, 1], quality: 0.8, exif: false });
    if (r.canceled || !r.assets?.[0]) return;
    const a = r.assets[0];
    const c = checkPhoto({ uri: a.uri, mimeType: a.mimeType, fileSize: a.fileSize });
    if (!c.ok) { snack.show({ text: c.reason === 'size' ? s('sp_photoTooBig') : s('sp_photoHint') }); return; }
    setBusy(true); setError(null);
    try { put(await uploadMyPhoto(a, c.type, p.version, await session.getAccessToken())); snack.show({ text: s('sp_saved') }); }
    catch (e) { if (e instanceof ApiProblem && e.status === 409) { await q.refetch(); snack.show({ text: s('sp_conflict') }); } else setError(e); }
    finally { setBusy(false); }
  }

  async function copy(id: string) { await Clipboard.setStringAsync(id); snack.show({ text: s('sp_copied') }); }

  if (q.isPending) return <Screen title={s('sp_myProfile')}><Skeleton rows={6} /></Screen>;
  if (q.error) {
    const notLinked = q.error instanceof ApiProblem && q.error.status === 404;
    return <Screen title={s('sp_myProfile')}>{notLinked ? <Empty text={s('sp_notLinked')} icon="id-card-outline" /> : <ProblemView error={q.error} onRetry={() => q.refetch()} />}</Screen>;
  }
  if (!p) return null;
  const fmtDate = (d: string | null) => (d ? formatDate(`${d}T12:00:00`, lang, 'date') : s('sp_notSet'));

  const left = (
    <View style={{ flex: 1 }}>
      <Card>
        <ProfileCard size="large" fullName={p.fullName} staffId={p.staffId} department={p.department} specialty={p.specialty} title={p.title}
          photo={p.hasPhoto ? photoSource(staffPaths.myPhoto, token, p.version) : null} onCopyStaffId={copy} testID="my-profile-card" />
        <T variant="small" muted>{s('sp_idNote')}</T>
        <View style={{ marginTop: space.m }}>
          <Button kind="secondary" compact icon="camera-outline" title={s('sp_changePhoto')} onPress={changePhoto} disabled={busy} accessibilityHint={s('sp_photoHint')} />
        </View>
      </Card>
      <Card title={s('sp_license')}>
        <KeyValue k={s('sp_department')} v={p.department ?? s('sp_notSet')} />
        <KeyValue k={s('sp_specialty')} v={p.specialty ?? s('sp_notSet')} />
        <KeyValue k={s('sp_licenseNumber')} v={p.licenseNumber ?? s('sp_notSet')} />
        <KeyValue k={s('sp_licenseBody')} v={p.licenseIssuingBody ?? s('sp_notSet')} />
        <KeyValue k={s('sp_licenseExpiry')} v={fmtDate(p.licenseExpiresOn)} />
        <KeyValue k={s('sp_dob')} v={fmtDate(p.dateOfBirth)} last />
        <T variant="small" muted style={{ marginTop: space.s }}>{`${s('sp_private')} ${s('sp_adminManaged')}`}</T>
      </Card>
    </View>
  );

  const d = draft;
  const right = editing && d ? (
    <View style={{ flex: 1 }}>
      <Card title={s('sp_about')}>
        <Field label={s('sp_about')} value={d.about} onChangeText={(v) => set({ ...d, about: v })} multiline maxLength={ABOUT_MAX + 50} hint={`${s('sp_aboutHint')} ${d.about.length}/${ABOUT_MAX}`} error={err('about')} forceError />
      </Card>
      <Card title={s('sp_education')}>
        {d.education.map((e, i) => (
          <View key={`e${i}`} style={{ marginBottom: space.m }}>
            <Field label={s('sp_degree')} value={e.degree} required requiredText={s('sp_required')} error={err(`edu.${i}.degree`)} onChangeText={(v) => set({ ...d, education: d.education.map((x, j) => (j === i ? { ...x, degree: v } : x)) })} />
            <Field label={s('sp_institution')} value={e.institution} required requiredText={s('sp_required')} error={err(`edu.${i}.institution`)} onChangeText={(v) => set({ ...d, education: d.education.map((x, j) => (j === i ? { ...x, institution: v } : x)) })} />
            <Field label={s('sp_year')} value={e.year} keyboardType="number-pad" error={err(`edu.${i}.year`)} onChangeText={(v) => set({ ...d, education: d.education.map((x, j) => (j === i ? { ...x, year: v } : x)) })} />
            <Button kind="secondary" compact icon="trash-outline" title={s('sp_remove')} onPress={() => set({ ...d, education: d.education.filter((_, j) => j !== i) })} />
          </View>
        ))}
        <Button kind="secondary" compact icon="add-outline" title={s('sp_addEducation')} onPress={() => set({ ...d, education: [...d.education, { degree: '', institution: '', year: '' }] })} />
      </Card>
      <Card title={s('sp_experience')}>
        <Field label={s('sp_years')} value={d.years} keyboardType="number-pad" error={err('years')} onChangeText={(v) => set({ ...d, years: v })} />
        <T variant="label" style={{ marginBottom: space.s }}>{s('sp_workHistory')}</T>
        {d.work.map((w, i) => (
          <View key={`w${i}`} style={{ marginBottom: space.m }}>
            <Field label={s('sp_employer')} value={w.employer} required requiredText={s('sp_required')} error={err(`work.${i}.employer`)} onChangeText={(v) => set({ ...d, work: d.work.map((x, j) => (j === i ? { ...x, employer: v } : x)) })} />
            <Field label={s('sp_role')} value={w.role} required requiredText={s('sp_required')} error={err(`work.${i}.role`)} onChangeText={(v) => set({ ...d, work: d.work.map((x, j) => (j === i ? { ...x, role: v } : x)) })} />
            <Field label={s('sp_from')} value={w.from} required requiredText={s('sp_required')} error={err(`work.${i}.from`)} onChangeText={(v) => set({ ...d, work: d.work.map((x, j) => (j === i ? { ...x, from: v } : x)) })} />
            <Field label={s('sp_to')} value={w.to} error={err(`work.${i}.to`)} onChangeText={(v) => set({ ...d, work: d.work.map((x, j) => (j === i ? { ...x, to: v } : x)) })} />
            <Button kind="secondary" compact icon="trash-outline" title={s('sp_remove')} onPress={() => set({ ...d, work: d.work.filter((_, j) => j !== i) })} />
          </View>
        ))}
        <Button kind="secondary" compact icon="add-outline" title={s('sp_addWork')} onPress={() => set({ ...d, work: [...d.work, { employer: '', role: '', from: '', to: '' }] })} />
      </Card>
      <Card title={s('sp_languages')}>
        <Field label={s('sp_languages')} value={d.languages} hint={s('sp_languagesHint')} onChangeText={(v) => set({ ...d, languages: v })} />
      </Card>
      {error ? <ProblemView error={error} /> : null}
      <View style={{ flexDirection: 'row', gap: space.m }}>
        <Button style={{ flex: 1 }} kind="secondary" title={s('sp_cancel')} onPress={() => { setEditing(false); setDraft(null); setError(null); }} disabled={busy} />
        <Button style={{ flex: 1 }} title={s('sp_save')} onPress={save} busy={busy} disabled={busy || Object.keys(errs).length > 0} />
      </View>
    </View>
  ) : (
    <View style={{ flex: 1 }}>
      <Card title={s('sp_about')} right={<Button kind="secondary" compact icon="create-outline" title={s('sp_edit')} onPress={() => { setDraft(draftOf(p)); setEditing(true); key.current = newIdempotencyKey(); }} />}>
        <T>{p.about ?? s('sp_notSet')}</T>
      </Card>
      <Card title={s('sp_education')}>
        {(p.education ?? []).length === 0 ? <T muted>{s('sp_notSet')}</T> : (p.education ?? []).map((e, i, a) => (
          <KeyValue key={`e${i}`} k={e.year != null ? String(e.year) : '—'} v={`${e.degree} · ${e.institution}`} last={i === a.length - 1} />
        ))}
      </Card>
      <Card title={s('sp_experience')}>
        <KeyValue k={s('sp_years')} v={p.yearsOfExperience ?? s('sp_notSet')} num />
        {(p.workHistory ?? []).map((w, i, a) => (
          <KeyValue key={`w${i}`} k={`${w.from} – ${w.to ?? s('sp_present')}`} v={`${w.role} · ${w.employer}`} last={i === a.length - 1} />
        ))}
      </Card>
      <Card title={s('sp_languages')}>
        <T>{(p.languages ?? []).length ? (p.languages ?? []).join(', ') : s('sp_notSet')}</T>
      </Card>
      {error ? <ProblemView error={error} /> : null}
    </View>
  );

  return (
    <Screen title={s('sp_myProfile')} onRefresh={() => q.refetch()} refreshing={q.isRefetching}>
      <Stack.Screen options={{ title: s('sp_myProfile') }} />
      {wide
        ? <View style={{ flexDirection: 'row', gap: space.xl, alignItems: 'flex-start' }}>{left}{right}</View>
        : <View>{left}{right}</View>}
    </Screen>
  );
}
