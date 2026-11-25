/**
 * Staff profile fields the share card shows. INTEGRATION NOTE: mirrors the props of mobile/src/staff/ProfileCard.tsx being built on branch
 * feat/staff-id-profile (staff photo, staff ID, department, specialty); not on origin yet when this was written. When it lands, replace this
 * interface with `import type { ProfileCardProps } from '../staff/ProfileCard'`.
 */
export interface StaffProfileFields {
  name: string;
  photoUri?: string | null;
  staffId?: string | null;
  roleLabel?: string | null;
  department?: string | null;
  specialty?: string | null;
}

export function initials(name: string): string {
  const parts = name.trim().split(/\s+/).filter((w) => /^\p{L}/u.test(w));
  return ((parts[0]?.[0] ?? '') + (parts.length > 1 ? parts[parts.length - 1]![0] : '')).toUpperCase() || '·';
}

/**
 * The card-level fields of ProfileCardProps (origin/feat/staff-id-profile: mobile/src/staff/ProfileCard.tsx), typed structurally so this branch
 * builds without it. After both branches merge: `fromProfileCard(props satisfies ProfileCardProps)`.
 */
export interface ProfileCardFields {
  fullName: string; staffId: string; department?: string | null; specialty?: string | null; title?: string | null;
  photo?: { uri: string; headers?: Record<string, string> } | null;
}

export function fromProfileCard(p: ProfileCardFields): StaffProfileFields {
  return { name: p.fullName, staffId: p.staffId, department: p.department ?? null, specialty: p.specialty ?? null, roleLabel: p.title ?? null, photoUri: p.photo?.uri ?? null };
}
