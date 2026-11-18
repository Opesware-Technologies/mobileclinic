/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 * Shared form hooks: unsaved-changes guard, submit guard (double submit + stable key), inline validation, formatting,
 * vitals plausibility, and the default Idempotency-Key of moduleCalls.create.
 */
import React, { useState } from 'react';
import { describe, it, expect, afterEach, vi } from 'vitest';
import { render, screen, fireEvent, act, cleanup, renderHook } from '@testing-library/react';
import { useUnsavedChanges, hasUnsavedChanges, confirmDiscardChanges, isDraftDirty, useSubmitGuard, useFieldErrors, formatDate, formatNumber, vitalProblem, vitalInputAttrs } from '..';
import { moduleCalls, _resetPendingIdempotencyKeys, type Client } from '../../api/apiCommon';

afterEach(() => { cleanup(); vi.restoreAllMocks(); });

describe('useUnsavedChanges', () => {
  const Form: React.FC = () => {
    const [v, setV] = useState('');
    const { confirmDiscard } = useUnsavedChanges(v !== '');
    const [log, setLog] = useState('');
    return <><input aria-label="x" value={v} onChange={(e) => setV(e.target.value)} /><button onClick={() => setLog(confirmDiscard() ? 'ok' : 'kept')}>leave</button><span data-testid="log">{log}</span></>;
  };
  it('clean form: no prompt, no beforeunload block', () => {
    const confirm = vi.spyOn(window, 'confirm');
    render(<Form />);
    fireEvent.click(screen.getByText('leave'));
    expect(confirm).not.toHaveBeenCalled();
    expect(screen.getByTestId('log').textContent).toBe('ok');
    const ev = new Event('beforeunload', { cancelable: true });
    window.dispatchEvent(ev);
    expect(ev.defaultPrevented).toBe(false);
    expect(hasUnsavedChanges()).toBe(false);
  });
  it('dirty form: beforeunload is blocked and in-app discard asks; cancel keeps the draft', () => {
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);
    render(<Form />);
    fireEvent.change(screen.getByLabelText('x'), { target: { value: 'draft' } });
    const ev = new Event('beforeunload', { cancelable: true });
    window.dispatchEvent(ev);
    expect(ev.defaultPrevented).toBe(true);
    fireEvent.click(screen.getByText('leave'));
    expect(confirm).toHaveBeenCalledTimes(1);
    expect(screen.getByTestId('log').textContent).toBe('kept');
    expect(hasUnsavedChanges()).toBe(true);
    expect(confirmDiscardChanges('fr')).toBe(false);
    expect(confirm.mock.calls[1][0]).toMatch(/non enregistrées/);
  });
  it('unmount unregisters', () => {
    const { unmount } = render(<Form />);
    fireEvent.change(screen.getByLabelText('x'), { target: { value: 'd' } });
    unmount();
    expect(hasUnsavedChanges()).toBe(false);
  });
  it('isDraftDirty ignores empty defaults and compares to a baseline', () => {
    expect(isDraftDirty({ a: '', b: false, c: [] })).toBe(false);
    expect(isDraftDirty({ a: 'x' })).toBe(true);
    expect(isDraftDirty({ n: 3 }, { n: 3 })).toBe(false);
  });
});

describe('useSubmitGuard', () => {
  it('runs one submission at a time and reuses the key for a retry of the same input', async () => {
    const { result } = renderHook(() => useSubmitGuard());
    let release!: () => void;
    const keys: string[] = [];
    const fn = vi.fn((k: string) => { keys.push(k); return new Promise<string>((res, rej) => { release = () => (keys.length === 1 ? rej(new Error('net')) : res('ok')); }); });
    let p1!: Promise<unknown>; let p2!: Promise<unknown>;
    act(() => { p1 = result.current.run({ a: 1 }, fn); p2 = result.current.run({ a: 1 }, fn); });
    expect(fn).toHaveBeenCalledTimes(1);
    expect(await p2).toBeUndefined();
    expect(result.current.busy).toBe(true);
    await act(async () => { release(); await p1.catch(() => undefined); });
    expect(result.current.busy).toBe(false);
    let p3!: Promise<unknown>;
    act(() => { p3 = result.current.run({ a: 1 }, fn); });
    await act(async () => { release(); await p3; });
    expect(keys[1]).toBe(keys[0]);
    let p4!: Promise<unknown>;
    act(() => { p4 = result.current.run({ a: 1 }, fn); });
    await act(async () => { release(); await p4; });
    expect(keys[2]).not.toBe(keys[0]);
  });
  it('a changed input gets a new key', async () => {
    const { result } = renderHook(() => useSubmitGuard());
    const keys: string[] = [];
    await act(async () => { await result.current.run({ a: 1 }, async (k) => { keys.push(k); throw new Error('x'); }).catch(() => undefined); });
    await act(async () => { await result.current.run({ a: 2 }, async (k) => { keys.push(k); }); });
    expect(keys[1]).not.toBe(keys[0]);
  });
});

describe('useFieldErrors', () => {
  const F: React.FC = () => {
    const fe = useFieldErrors();
    return (<form>
      <input aria-label="a" {...fe.fieldProps('a')} /><fe.ErrorFor name="a" />
      <input aria-label="b" {...fe.fieldProps('b')} /><fe.ErrorFor name="b" />
      <button type="button" onClick={() => fe.validate({ b: 'B wrong', a: 'A wrong' })}>go</button>
    </form>);
  };
  it('marks fields invalid, links the message and focuses the first invalid field in DOM order', () => {
    render(<F />);
    fireEvent.click(screen.getByText('go'));
    const a = screen.getByLabelText('a');
    expect(a.getAttribute('aria-invalid')).toBe('true');
    expect(document.getElementById(a.getAttribute('aria-describedby')!)!.textContent).toBe('A wrong');
    expect(document.activeElement).toBe(a);
  });
});

describe('formatters and vitals', () => {
  it('formats dates per language (FR dd/mm/yyyy) and numbers via Intl', () => {
    expect(formatDate('2026-03-04', 'fr')).toBe('04/03/2026');
    expect(formatDate('2026-03-04', 'en')).toBe('04/03/2026');
    expect(formatNumber(1234.5, 'fr').replace(/\s/g, ' ')).toBe('1 234,5');
    expect(formatNumber(1234.5, 'en')).toBe('1,234.5');
  });
  it('vitals: plausibility only, with attributes', () => {
    expect(vitalProblem('temperatureC', '37.5')).toBeNull();
    expect(vitalProblem('temperatureC', '375')).toMatch(/plausible range \(25–45 °C\)/);
    expect(vitalProblem('heartRate', '72.5')).toMatch(/whole number/);
    expect(vitalProblem('spO2Percent', '')).toBeNull();
    expect(vitalInputAttrs('temperatureC')).toMatchObject({ min: 25, max: 45, step: 0.1 });
  });
});

describe('moduleCalls.create default Idempotency-Key', () => {
  it('is stable across retries of the same (path, body) and fresh after success', async () => {
    _resetPendingIdempotencyKeys();
    const keys: string[] = [];
    let fail = true;
    const client = { call: vi.fn(async (_m: string, _p: string, _b: unknown, h: Record<string, string>) => { keys.push(h['Idempotency-Key']); if (fail) throw new TypeError('net'); return 'ok'; }) } as unknown as Client;
    const m = moduleCalls(client, '/api/v1/x');
    await expect(m.create('/r', { b: 1, a: 2 })).rejects.toThrow();
    fail = false;
    await m.create('/r', { a: 2, b: 1 });
    await m.create('/r', { a: 2, b: 1 });
    expect(keys[1]).toBe(keys[0]);
    expect(keys[2]).not.toBe(keys[0]);
    await m.create('/r', { a: 2 }, 'explicit');
    expect(keys[3]).toBe('explicit');
  });
});
