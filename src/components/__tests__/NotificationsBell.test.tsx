import React from 'react';
import { describe, it, expect, afterEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { NotificationsBell, badgeText, notificationTitle, notificationTab } from '../NotificationsBell';
import { installApi, off } from './wiringTestApi';

afterEach(off);
const P = '/api/v1/platform/my-notifications';
const feed = {
  unread: 2,
  items: [
    { id: 'n1', category: 'result', messageKey: 'result.critical_available', createdAt: new Date().toISOString(), readAt: null, version: 1, severity: 'urgent' },
    { id: 'n2', category: 'system', messageKey: 'shift.reminder', refType: 'shift', refId: 's1', createdAt: new Date().toISOString(), readAt: null, version: 4 },
    { id: 'n3', category: 'task', messageKey: 'some.new_key', createdAt: '2026-01-01T08:00:00Z', readAt: '2026-01-01T09:00:00Z', version: 2 },
  ],
};

describe('NotificationsBell', () => {
  it('device-only mode (no server runtime): renders nothing and sends nothing', () => {
    const { container } = render(<NotificationsBell language="en" />);
    expect(container).toBeEmptyDOMElement();
  });

  it('flag OFF: renders nothing and never calls the feed', async () => {
    const reqs = installApi(['workforce']);
    const { container } = render(<NotificationsBell language="en" />);
    await new Promise((r) => setTimeout(r, 30));
    expect(container).toBeEmptyDOMElement();
    expect(reqs.some((r) => r.path.startsWith(P))).toBe(false);
  });

  it('shows the unread badge, opens the list, marks one read with If-Match, and Escape closes', async () => {
    const reqs = installApi(['mobile_practitioner'], {
      [`GET ${P}`]: () => feed,
      [`POST ${P}/n1/read`]: () => ({ ...feed.items[0], readAt: new Date().toISOString(), version: 2 }),
    });
    const opened: string[] = [];
    render(<NotificationsBell language="en" onNavigate={(t) => opened.push(t)} canOpen={(t) => t === 'my-shifts'} />);
    const bell = await screen.findByRole('button', { name: 'Notifications, 2 unread' });
    expect(screen.getByTestId('notifications-badge')).toHaveTextContent('2');
    expect(bell).toHaveAttribute('aria-expanded', 'false');
    fireEvent.click(bell);
    expect(bell).toHaveAttribute('aria-expanded', 'true');
    const dialog = screen.getByRole('dialog', { name: 'Notifications' });
    expect(dialog).toHaveTextContent('New critical result');
    expect(dialog).toHaveTextContent('Upcoming shift');
    expect(dialog).toHaveTextContent('Some new key');
    expect(screen.getAllByTestId('notification-item')).toHaveLength(3);
    fireEvent.click(screen.getAllByRole('button', { name: 'Mark as read' })[0]);
    await waitFor(() => expect(reqs.some((r) => r.method === 'POST' && r.path === `${P}/n1/read`)).toBe(true));
    expect(reqs.find((r) => r.path === `${P}/n1/read`)!.headers['If-Match']).toBe('1');
    expect(reqs.find((r) => r.path.startsWith(`${P}?`))!.path).toBe(`${P}?limit=20`);
    fireEvent.keyDown(window, { key: 'Escape' });
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(bell).toHaveAttribute('aria-expanded', 'false');
    // "Open" only for a screen the user may open
    fireEvent.click(bell);
    fireEvent.click(screen.getByRole('button', { name: 'Open' }));
    expect(opened).toEqual(['my-shifts']);
  });

  it('empty feed: no badge and an "all caught up" message; French labels', async () => {
    installApi(['mobile_practitioner'], { [`GET ${P}`]: () => ({ items: [], unread: 0 }) });
    render(<NotificationsBell language="fr" />);
    const bell = await screen.findByRole('button', { name: 'Notifications' });
    await waitFor(() => expect(screen.queryByText('Chargement…')).not.toBeInTheDocument());
    expect(screen.queryByTestId('notifications-badge')).not.toBeInTheDocument();
    fireEvent.click(bell);
    expect(await screen.findByText('Vous êtes à jour')).toBeInTheDocument();
  });

  it('a 403 from the feed hides the bell (the account has no feed)', async () => {
    installApi(['mobile_practitioner'], { [`GET ${P}`]: () => ({ status: 403, body: { status: 403, detail: 'forbidden' } }) });
    const { container } = render(<NotificationsBell language="en" />);
    await waitFor(() => expect(container).toBeEmptyDOMElement());
  });

  it('helpers: badge text, titles and targets', () => {
    expect(badgeText(0)).toBeNull();
    expect(badgeText(3)).toBe('3');
    expect(badgeText(12)).toBe('9+');
    expect(notificationTitle('time_off.approved', 'fr')).toBe('Congé approuvé');
    expect(notificationTab({ refType: 'time_off_request' })).toBe('my-shifts');
    expect(notificationTab({ refType: 'payslip' })).toBeNull();
  });
});
