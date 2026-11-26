import React from 'react';
import { describe, it, expect, vi, afterEach } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { PatientVitalsTrend } from '../PatientVitalsTrend';
import { escapeHtml } from '../../../lib/escapeHtml';
import type { Patient } from '../../../types/index';

const XSS = '<img src=x onerror=alert(1)>';

describe('PatientVitalsTrend print report', () => {
  afterEach(() => vi.restoreAllMocks());

  it('escapes patient fields and detaches the opener', () => {
    let written = '';
    const fakeWin: { opener: unknown; document: { write: (h: string) => void; close: () => void } } = {
      opener: window,
      document: { write: (h: string) => { written += h; }, close: () => {} },
    };
    vi.spyOn(window, 'open').mockReturnValue(fakeWin as unknown as Window);
    const patient = { id: 'p-x', fullName: XSS, clinicNumber: `"><script>alert(2)</script>`, gender: XSS, age: 40 } as unknown as Patient;
    render(<PatientVitalsTrend patient={patient} language="en" />);
    fireEvent.click(screen.getByTestId('export-vitals-pdf-btn'));

    expect(fakeWin.opener).toBeNull();
    expect(written).not.toContain(XSS);
    expect(written).not.toContain('<script>alert(2)');
    expect(written).toContain(escapeHtml(XSS));

    // Parsed as a document, the name is text, not an element.
    const doc = new DOMParser().parseFromString(written, 'text/html');
    expect(doc.querySelector('img[onerror]')).toBeNull();
    expect(doc.body.textContent).toContain(XSS);
  });
});
