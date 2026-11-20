/**
 * Professional card (staff ID + name + photo + department + specialty). STABLE public component: the "My achievements" feature imports it.
 * Shows only card-level data (never date of birth or licence number). Keep ProfileCardProps backwards compatible.
 */
import { Ionicons } from '@expo/vector-icons';
import type { ReactNode } from 'react';
import { Image, Pressable, View } from 'react-native';
import { Avatar, T } from '../ui/components';
import { colors, MIN_TOUCH, radius, space } from '../ui/theme';
import { useSText } from './strings';

export interface ProfileCardProps {
  fullName: string;
  /** e.g. PHARM-000123. Shown prominently. */
  staffId: string;
  department?: string | null;
  specialty?: string | null;
  /** Job title (optional second line). */
  title?: string | null;
  /** An authorised image source for the photo; omitted or null shows initials. */
  photo?: { uri: string; headers?: Record<string, string> } | null;
  /** When given, a copy button is shown next to the staff ID. */
  onCopyStaffId?: (staffId: string) => void;
  /** 'large' for the profile header, 'compact' for lists. */
  size?: 'large' | 'compact';
  /** Optional trailing element (e.g. an achievement badge). */
  right?: ReactNode;
  onPress?: () => void;
  testID?: string;
}

export function ProfileCard({ fullName, staffId, department, specialty, title, photo, onCopyStaffId, size = 'compact', right, onPress, testID }: ProfileCardProps) {
  const s = useSText();
  const large = size === 'large';
  const px = large ? 88 : 48;
  const meta = [department, specialty].filter(Boolean).join(' · ');
  const body = (
    <View testID={testID} style={{ flexDirection: 'row', alignItems: 'center', paddingVertical: space.m }}>
      {photo?.uri
        ? <Image source={{ uri: photo.uri, headers: photo.headers }} accessibilityIgnoresInvertColors style={{ width: px, height: px, borderRadius: px / 2, backgroundColor: colors.bg }}
            accessibilityLabel={s('sp_photo')} />
        : <Avatar name={fullName} size={px} />}
      <View style={{ flex: 1, marginLeft: space.m }}>
        <T variant={large ? 'title' : 'body'} style={{ fontWeight: '700' }} numberOfLines={2}>{fullName}</T>
        <View style={{ flexDirection: 'row', alignItems: 'center', marginTop: 2 }}>
          <View style={{ backgroundColor: colors.bg, borderRadius: radius.s, paddingHorizontal: space.s, paddingVertical: 2 }}
            accessible accessibilityLabel={`${s('sp_staffId')} ${staffId.split('').join(' ')}`}>
            <T variant={large ? 'body' : 'secondary'} num style={{ fontWeight: '700', letterSpacing: 1, color: colors.navy }} selectable>{staffId}</T>
          </View>
          {onCopyStaffId
            ? <Pressable accessibilityRole="button" accessibilityLabel={s('sp_copy')} onPress={() => onCopyStaffId(staffId)} hitSlop={8}
                style={{ minWidth: MIN_TOUCH, minHeight: MIN_TOUCH, alignItems: 'center', justifyContent: 'center' }}>
                <Ionicons name="copy-outline" size={20} color={colors.navy} />
              </Pressable>
            : null}
        </View>
        {title ? <T variant="secondary" muted numberOfLines={1} style={{ marginTop: 2 }}>{title}</T> : null}
        {meta ? <T variant="secondary" muted numberOfLines={2} style={{ marginTop: 2 }}>{meta}</T> : null}
      </View>
      {right ? <View style={{ marginLeft: space.s }}>{right}</View> : null}
    </View>
  );
  return onPress
    ? <Pressable accessibilityRole="button" accessibilityLabel={`${fullName}, ${s('sp_staffId')} ${staffId}${meta ? `, ${meta}` : ''}`} onPress={onPress}>{body}</Pressable>
    : body;
}

export default ProfileCard;
