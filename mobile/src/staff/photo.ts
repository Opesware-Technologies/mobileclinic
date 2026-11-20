import { API_BASE_URL } from '../config';
import { newIdempotencyKey } from '../api/client';
import { ApiProblem } from '../api/problem';
import { PHOTO_MAX_BYTES, photoTypeOf, staffPaths } from './api';
import type { StaffProfileView } from './types';

export type PickedPhoto = { uri: string; mimeType?: string | null; fileSize?: number | null };
export type PhotoCheck = { ok: true; type: 'image/jpeg' | 'image/png' } | { ok: false; reason: 'type' | 'size' };

/** Pre-checks before upload (the server re-checks magic bytes and size, and re-encodes to drop EXIF). */
export function checkPhoto(p: PickedPhoto): PhotoCheck {
  const type = photoTypeOf(p.mimeType, p.uri);
  if (!type) return { ok: false, reason: 'type' };
  if (p.fileSize != null && p.fileSize > PHOTO_MAX_BYTES) return { ok: false, reason: 'size' };
  return { ok: true, type };
}

/** Authorised image source for a staff photo (bearer token in headers; never in the URL). */
export function photoSource(path: string, token: string | null, version: number | null): { uri: string; headers?: Record<string, string> } {
  return { uri: `${API_BASE_URL}${path}${version != null ? `?v=${version}` : ''}`, headers: token ? { Authorization: `Bearer ${token}` } : undefined };
}

/** Uploads the picked photo as raw bytes with If-Match (profile version). */
export async function uploadMyPhoto(p: PickedPhoto, type: string, version: number, token: string | null, fetchImpl: typeof fetch = fetch): Promise<StaffProfileView> {
  const blob = await (await fetchImpl(p.uri)).blob();
  if (blob.size > PHOTO_MAX_BYTES) throw new ApiProblem(400, { status: 400, title: 'INVALID', detail: 'the photo is larger than 2 MB' });
  const res = await fetchImpl(`${API_BASE_URL}${staffPaths.myPhoto}`, {
    method: 'PUT',
    headers: { 'Content-Type': type, 'If-Match': `"${version}"`, 'Idempotency-Key': newIdempotencyKey(), Accept: 'application/json, application/problem+json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: blob,
  });
  const text = await res.text();
  if (!res.ok) {
    let body: Record<string, unknown> = {};
    try { body = text ? JSON.parse(text) : {}; } catch { /* not JSON */ }
    throw new ApiProblem(res.status, { status: res.status, ...body });
  }
  return JSON.parse(text) as StaffProfileView;
}
