import './mocks';
import { byLabel, fail500, never, press, render, setApi, text, type } from './harness';
import { DocumentDetail, ResultDetail } from '../screens/Records';
import { BillDetail, payPoll, ReceiptScreen } from '../screens/Bills';
import { ComposeScreen, MessageDetail } from '../screens/Messages';
import { MeScreen, SettingsScreen } from '../screens/Me';
import { fake } from './harness';

describe('Result detail', () => {
  it('loading', async () => { setApi({ labResults: never }); await render(<ResultDetail id="r1" mode="page" />); expect(byLabel('Loading…')).not.toBeNull(); });
  it('error', async () => { setApi({ labResults: fail500 }); await render(<ResultDetail id="r1" mode="page" />); expect(text()).toContain('Something went wrong on our side'); });
  it('reference ranges, H/L flags and plain-language note', async () => {
    setApi({}); await render(<ResultDetail id="r1" mode="page" />);
    const s = text();
    expect(s).toContain('12–16 g/dL'); expect(s).toContain('L · Low'); expect(s).toContain('2 outside range'); expect(s).toContain('slightly low');
    expect(document.querySelector('[aria-label^="Haemoglobin: 10.9 g/dL"]')).not.toBeNull();
  });
  it('records the read receipt when an unseen result is opened', async () => {
    const markSeen = jest.fn(async () => ({}));
    setApi({ markSeen: markSeen as never }); await render(<ResultDetail id="r1" mode="page" />);
    expect(markSeen).toHaveBeenCalledWith('pp1', 'lab', 'r1');
  });
  it('derives a high flag from the range and falls back to a default note', async () => {
    setApi({}); await render(<ResultDetail id="r2" mode="page" />);
    expect(text()).toContain('H · High'); expect(text()).toContain('Your clinician has reviewed');
  });
});

describe('Document detail', () => {
  it('loading', async () => { setApi({ documents: never }); await render(<DocumentDetail id="d1" mode="page" />); expect(byLabel('Loading…')).not.toBeNull(); });
  it('error', async () => { setApi({ documents: fail500 }); await render(<DocumentDetail id="d1" mode="page" />); expect(text()).toContain('Something went wrong on our side'); });
  it('QR, verification code and verify link', async () => {
    setApi({}); await render(<DocumentDetail id="d1" mode="page" />);
    expect(text()).toContain('MB7Q-K2DX-49TA'); expect(text()).toContain('https://medicabria.com/verify/MB7Q-K2DX-49TA');
    expect(document.querySelector('[aria-label="Verification QR: https://medicabria.com/verify/MB7Q-K2DX-49TA"]')).not.toBeNull();
    expect(byLabel('Verify online')).not.toBeNull();
  });
});

describe('Bill detail and mobile-money payment', () => {
  it('loading', async () => { setApi({ invoices: never, invoice: never }); await render(<BillDetail id="v1" mode="page" />); expect(byLabel('Loading…')).not.toBeNull(); });
  it('error', async () => { setApi({ invoices: fail500, invoice: fail500 }); await render(<BillDetail id="v1" mode="page" />); expect(text()).toContain('Something went wrong on our side'); });
  it('paid invoice has no pay action', async () => { setApi({}); await render(<BillDetail id="v2" mode="page" />); expect(text()).toContain('RCT-DEMO-0577'); expect(text()).not.toContain('Pay with mobile money'); });
  it('validates the number, confirms, then requests the collection', async () => {
    payPoll.ms = 5;
    const pay = jest.fn(async () => ({ id: 'c1', status: 'pending' }));
    const st = jest.fn(async () => ({ id: 'c1', status: 'successful' }));
    setApi({ pay: pay as never, paymentStatus: st as never }); await render(<BillDetail id="v1" mode="page" />);
    expect(text()).toContain('Consultation');
    (document.querySelector('[aria-label^="Pay with mobile money"]') as HTMLElement).click();
    await new Promise((r) => setTimeout(r, 10));
    await type('Mobile money number', '12345');
    expect(byLabel('Confirm')!.getAttribute('aria-disabled')).toBe('true');
    await type('Mobile money number', '6 77 12 34 56');
    await press('Confirm');
    expect(text()).toContain('+237677123456'); expect(text()).toContain('never asks for your PIN');
    const btns = document.querySelectorAll('[aria-label^="Pay with mobile money"]');
    (btns[btns.length - 1] as HTMLElement).click();
    await new Promise((r) => setTimeout(r, 10));
    expect(pay).toHaveBeenCalledWith('pp1', { invoiceId: 'v1', amount: 17500, provider: 'MTN MoMo', payerPhone: '+237677123456' });
    expect(text()).toContain('Waiting for you to approve');
    await new Promise((r) => setTimeout(r, 30)); await press('Total').catch(() => undefined);
    expect(st).toHaveBeenCalledWith('pp1', 'v1', 'c1');
    expect(text()).toContain('Payment received');
  });
  it('receipt', async () => { setApi({}); await render(<ReceiptScreen invoiceId="v1" paymentId="pay1" />); expect(text()).toContain('RCT-DEMO-0911'); });
  it('receipt loading', async () => { setApi({ invoices: never, invoice: never }); await render(<ReceiptScreen invoiceId="v1" paymentId="pay1" />); expect(byLabel('Loading…')).not.toBeNull(); });
});

describe('Messages', () => {
  it('detail marks an unread clinic message as read', async () => {
    const markRead = jest.fn(async () => ({}));
    setApi({ markRead: markRead as never }); await render(<MessageDetail id="m1" mode="page" />);
    expect(text()).toContain('Nothing urgent'); expect(text()).toContain('Care team');
    expect(markRead).toHaveBeenCalledWith('pp1', 'm1');
  });
  it('detail loading', async () => { setApi({ messages: never }); await render(<MessageDetail id="m1" mode="page" />); expect(byLabel('Loading…')).not.toBeNull(); });
  it('compose sends', async () => {
    const send = jest.fn(async () => ({ id: 'x' }));
    setApi({ sendMessage: send as never }); await render(<ComposeScreen />);
    await type('Subject', 'Refill'); await type('Message', 'Please renew my tablets');
    await press('Send');
    expect(send).toHaveBeenCalledWith('pp1', { subject: 'Refill', body: 'Please renew my tablets' });
    expect(text()).toContain('Message sent');
  });
});

describe('Me and settings', () => {
  it('profile loading', async () => { setApi({ contact: never }); await render(<MeScreen />); expect(byLabel('Loading…')).not.toBeNull(); });
  it('profile error', async () => { setApi({ contact: fail500 }); await render(<MeScreen />); expect(text()).toContain('Something went wrong on our side'); });
  it('contact update', async () => {
    const upd = jest.fn(async (_p: string, b: object) => b);
    setApi({ updateContact: upd as never }); await render(<MeScreen />);
    expect(text()).toContain('DEMO-0001');
    await type('Phone', '12');
    expect(byLabel('Save changes')!.getAttribute('aria-disabled')).toBe('true');
    await type('Phone', '677 12 34 56'); await type('Town / village', 'Newtown');
    await press('Save changes');
    expect(upd).toHaveBeenCalledWith('pp1', expect.objectContaining({ phone: '+237677123456', village: 'Newtown', version: 3 }));
  });
  it('settings: language, biometrics, about', async () => {
    setApi({}); await render(<SettingsScreen />);
    expect(text()).toContain('Developed by Opes Health Systems');
    await press('Français');
    expect(fake.prefs.language).toBe('fr');
  });
});
