import { describe, it, expect, vi } from 'vitest';
import React from 'react';
import { render, screen, fireEvent } from '@testing-library/react';
import { WhatsAppContact, whatsAppLink, WHATSAPP_NUMBER } from '../WhatsAppContact';

describe('WhatsApp contact', () => {
  it('builds a click-to-chat link to the Medicabria line with the facility type and topic', () => {
    const url = whatsAppLink('en', 'pharmacy', 'trial', 'Awa');
    expect(url.startsWith(`https://wa.me/${WHATSAPP_NUMBER}?text=`)).toBe(true);
    const text = decodeURIComponent(url.split('text=')[1]);
    expect(text).toContain('my name is Awa');
    expect(text).toContain('pharmacy or dispensary');
    expect(text).toContain('starting the 90-day cloud trial');
  });

  it('writes the message in French on the French site', () => {
    const text = decodeURIComponent(whatsAppLink('fr', 'hospital', '', '').split('text=')[1]);
    expect(text).toContain('Bonjour Medicabria');
    expect(text).toContain('Hôpital (district ou référence)');
  });

  it('asks for the facility type and the name before opening WhatsApp', () => {
    const open = vi.spyOn(window, 'open').mockImplementation(() => null);
    render(<WhatsAppContact language="en" />);
    fireEvent.click(screen.getByTestId('whatsapp-button'));
    const send = screen.getByTestId('whatsapp-send') as HTMLButtonElement;
    expect(send.disabled).toBe(true);
    fireEvent.click(screen.getByText('Laboratory'));
    expect(send.disabled).toBe(true); // the name is required
    fireEvent.change(screen.getByTestId('whatsapp-name'), { target: { value: 'Awa Ndiaye' } });
    expect(send.disabled).toBe(false);
    fireEvent.click(send);
    expect(open).toHaveBeenCalledTimes(1);
    expect(String(open.mock.calls[0][0])).toContain(`wa.me/${WHATSAPP_NUMBER}`);
    expect(decodeURIComponent(String(open.mock.calls[0][0]))).toContain('laboratory');
    open.mockRestore();
  });
});
