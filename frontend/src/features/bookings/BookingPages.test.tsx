import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { describe, expect, it } from 'vitest';
import App from '../../app/App';
import { apiError, charger, json, mockApi, profile, tokens, type Call } from '../../test/mockApi';

const detail = {
  ...charger,
  numberOfConnectors: 1,
  tetheredCable: true,
  parkingType: 'DRIVEWAY',
  amenities: [],
  host: { displayName: 'Priya', memberSince: '2026-01-01' },
  bookingRules: { minDurationMinutes: 30, maxDurationMinutes: 720 },
  photoIds: [5, 6],
};
const car = {
  id: 4,
  manufacturer: 'Tata',
  model: 'Nexon EV',
  connectorTypes: ['CCS2'],
  compatibleConnectorTypes: ['CCS2', 'TYPE_2'],
  isDefault: true,
};
const scooter = { ...car, id: 3, manufacturer: 'Ather', model: '450X', compatibleConnectorTypes: ['OTHER'] };

/** 12:30 UTC is 6 pm at the charger. */
const SIX = { startAt: '2030-01-05T12:30:00Z', localStart: '2030-01-05T18:00:00', maxDurationMinutes: 120 };
const HALF_PAST = { startAt: '2030-01-05T13:00:00Z', localStart: '2030-01-05T18:30:00', maxDurationMinutes: 90 };
const availability = (...slots: object[]) =>
  json(200, {
    timeZone: 'Asia/Kolkata',
    rules: { minDurationMinutes: 30, advanceBookingDays: 30 },
    days: [
      { date: '2030-01-04', slots: [] },
      { date: '2030-01-05', slots },
    ],
  });

const cancellationPolicy = { fullRefundMinHours: 24, partialRefundMinHours: 2, partialRefundPercent: 50 };
const priceItems = [
  { type: 'TIME_CHARGE', description: 'Charging time', quantity: 1.5, unitAmount: 80, amount: 120 },
  { type: 'MINIMUM_PRICE_ADJUSTMENT', description: 'Minimum price per booking', quantity: 1, unitAmount: 30, amount: 30 },
];
const quote = {
  connectorType: 'TYPE_2',
  localStart: SIX.localStart,
  localEnd: '2030-01-05T19:30:00',
  currency: 'INR',
  totalAmount: 150,
  priceItems,
  cancellationPolicy,
};
const summary = {
  reference: 'EVS-ABC234',
  status: 'PENDING_PAYMENT',
  chargerId: 1,
  chargerName: 'Driveway wall box',
  area: 'Indiranagar',
  city: 'Bengaluru',
  startAt: SIX.startAt,
  localStart: SIX.localStart,
  localEnd: '2030-01-05T19:30:00',
  timeZone: 'Asia/Kolkata',
  vehicle: 'Tata Nexon EV',
  currency: 'INR',
  totalAmount: 150,
};
const booking = (status: string, extra: object = {}) => ({
  booking: { ...summary, status },
  hostName: 'Priya',
  connectorType: 'TYPE_2',
  priceItems,
  cancellationPolicy,
  refunds: [],
  statusHistory: [{ to: 'PENDING_PAYMENT', by: 'DRIVER', at: '2030-01-01T10:00:00Z' }],
  ...extra,
});
const inTenMinutes = () => new Date(Date.now() + 10 * 60_000).toISOString();

function open(path: string, handlers: Parameters<typeof mockApi>[0] = {}, loggedIn = true) {
  const calls = mockApi({
    ...(loggedIn && { 'POST /auth/refresh': () => tokens() }),
    'GET /chargers/1': () => json(200, detail),
    'GET /chargers/1/availability': () => availability(SIX, HALF_PAST),
    'GET /vehicles': () => json(200, [scooter, car]),
    'POST /bookings/quote': () => json(200, quote),
    ...handlers,
  });
  render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  );
  return { calls, user: userEvent.setup() };
}

const sent = (calls: Call[], key: string) => calls.filter((call) => call.key === key);
const reserve = () => screen.findByRole('button', { name: 'Reserve and go to payment' });

describe('booking a charger', () => {
  it('goes from real free times to a started payment, with every price from the backend', async () => {
    const held = booking('PENDING_PAYMENT', { payBefore: inTenMinutes() });
    const { calls, user } = open('/chargers/1', {
      'POST /bookings': () => json(201, held),
      'GET /bookings/EVS-ABC234': () => json(200, held),
      'POST /bookings/EVS-ABC234/payment': () =>
        json(200, { provider: 'FAKE', orderId: 'o1', amount: 150, currency: 'INR', checkout: { testPaymentId: 'p1', testSignature: 's1' } }),
      'POST /bookings/EVS-ABC234/payment/verify': () =>
        json(200, booking('CONFIRMED', { site: { addressLine1: '12 MG Road', city: 'Bengaluru', pinCode: '560038' } })),
    });
    expect(await screen.findByRole('radio', { name: /4 Jan.*not free/ })).toBeDisabled();
    expect(screen.getByRole('radio', { name: /5 Jan.*free 6 pm to 8 pm/i })).toBeChecked();
    await user.click(screen.getByRole('radio', { name: /^6 pm$/i }));
    await user.selectOptions(await screen.findByLabelText('Length'), '90');

    const panel = screen.getByRole('region', { name: 'Your booking' });
    await waitFor(() => expect(panel).toHaveTextContent(/6 pm to 7:30 pm/i));
    await waitFor(() => expect(panel).toHaveTextContent('Charging time, 1.5 hours at ₹80₹120'));
    expect(panel).toHaveTextContent('Minimum price per booking₹30');
    expect(panel).toHaveTextContent('Total₹150');
    expect(within(panel).getByRole('option', { name: 'Ather 450X, does not fit' })).toBeDisabled();

    await user.click(await reserve());
    expect(await screen.findByText('Waiting for payment')).toBeInTheDocument();
    expect(screen.getByRole('timer')).toHaveTextContent(/(10:00|9:5\d) left to pay/);
    // No amount is sent: the backend would ignore it.
    expect(sent(calls, 'POST /bookings')[0]?.body).toEqual({
      chargerId: 1,
      vehicleId: 4,
      startAt: SIX.startAt,
      durationMinutes: 90,
    });

    await user.click(screen.getByRole('button', { name: 'Pay ₹150' }));
    expect(await screen.findByText(/The payment of ₹150 has started/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Complete the test payment' }));
    expect(await screen.findByText('Confirmed')).toBeInTheDocument();
    expect(screen.getByText(/12 MG Road/)).toBeInTheDocument();
    expect(sent(calls, 'POST /bookings/EVS-ABC234/payment/verify')[0]?.body).toEqual({
      orderId: 'o1',
      paymentId: 'p1',
      signature: 's1',
    });
  });

  it('explains when someone else takes the time first, and offers what is free now', async () => {
    let taken = false;
    const { calls, user } = open(`/chargers/1?date=2030-01-05&start=${SIX.startAt}`, {
      'GET /chargers/1/availability': () => (taken ? availability(HALF_PAST) : availability(SIX, HALF_PAST)),
      'POST /bookings': () => {
        taken = true;
        return apiError(409, 'SLOT_UNAVAILABLE');
      },
    });
    await user.click(await reserve());
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(/This time has just been taken.*you were not charged/);
    expect(alert).toHaveFocus();
    expect(await screen.findByRole('radio', { name: /^6:30 pm$/i })).not.toBeChecked();
    expect(screen.queryByRole('radio', { name: /^6 pm$/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Reserve and go to payment' })).not.toBeInTheDocument();
    expect(calls.filter(({ key }) => key.startsWith('GET /chargers/1/availability'))).toHaveLength(2);
  });

  it('notices a taken time already when the price is checked', async () => {
    open(`/chargers/1?date=2030-01-05&start=${SIX.startAt}`, {
      'POST /bookings/quote': () => apiError(422, 'LEAD_TIME_TOO_SHORT'),
    });
    expect(await screen.findByText(/Message for LEAD_TIME_TOO_SHORT. Nothing was booked or charged/)).toBeInTheDocument();
  });

  it('says that a start time from an old link is gone', async () => {
    open('/chargers/1?date=2030-01-05&start=2030-01-05T04:00:00Z');
    expect(await screen.findByText(/start time you chose is no longer free/)).toBeInTheDocument();
  });

  it('repeats a lost request with the same idempotency key', async () => {
    const keys: (string | null)[] = [];
    const { user } = open(`/chargers/1?date=2030-01-05&start=${SIX.startAt}`);
    const mocked = globalThis.fetch;
    globalThis.fetch = async (url, init) => {
      if (url !== '/api/v1/bookings') return mocked(url, init);
      keys.push(new Headers(init?.headers).get('Idempotency-Key'));
      throw new TypeError('offline');
    };
    await user.click(await reserve());
    expect(await screen.findByText(/We can’t reach EVShare/)).toBeInTheDocument();
    await user.click(await reserve());
    await waitFor(() => expect(keys).toHaveLength(2));
    expect(keys[0]).toMatch(/^[0-9a-f]{32}$/);
    expect(keys[1]).toBe(keys[0]);
  });

  it('links to the profile when the backend needs a mobile number', async () => {
    const { user } = open(`/chargers/1?date=2030-01-05&start=${SIX.startAt}`, {
      'POST /bookings': () => apiError(422, 'PHONE_REQUIRED'),
    });
    await user.click(await reserve());
    expect(await screen.findByRole('link', { name: 'Add your mobile number' })).toHaveAttribute('href', '/account/profile');
  });

  it('keeps the choice of a visitor through the login', async () => {
    const { calls, user } = open('/chargers/1', { 'POST /auth/login': () => tokens() }, false);
    await user.click(await screen.findByRole('radio', { name: /^6 pm$/i }));
    await user.click(await screen.findByRole('link', { name: 'Log in to book' }));
    expect(sent(calls, 'POST /bookings/quote')).toHaveLength(0);
    await user.type(screen.getByLabelText('Email'), 'asha@example.com');
    await user.type(screen.getByLabelText('Password'), 'charge2go{Enter}');
    await reserve();
    expect(screen.getByRole('radio', { name: /^6 pm$/i })).toBeChecked();
  });

  it('asks for a fitting vehicle', async () => {
    open('/chargers/1', { 'GET /vehicles': () => json(200, [scooter]) });
    expect(await screen.findByText(/None of your vehicles fits this charger \(Type 2\)/)).toBeInTheDocument();
  });
});

describe('a booking', () => {
  const path = '/bookings/EVS-ABC234';

  it.each([
    ['CONFIRMED', 'Confirmed', {}, 'The charger is yours for this time.'],
    ['EXPIRED', 'Expired, not paid', {}, 'It was not paid in time'],
    // The hold is over, but the backend's clean-up has not run yet.
    ['PENDING_PAYMENT', 'Expired, not paid', {}, 'The time to pay has run out'],
    [
      'REFUND_PENDING',
      'Refund on its way',
      {
        cancellation: { at: '2030-01-02T10:00:00Z', by: 'HOST', reason: 'Power cut' },
        refunds: [{ amount: 150, currency: 'INR', percent: 100, status: 'PROCESSING' }],
      },
      'Cancelled by the host. Your refund of ₹150 (100%) is being processed.',
    ],
  ])('shows %s as it is', async (status, label, extra, text) => {
    open(path, { [`GET ${path}`]: () => json(200, booking(status, extra)) });
    expect(await screen.findByText(label)).toBeInTheDocument();
    expect(screen.getByRole('main')).toHaveTextContent(text);
    expect(screen.queryByRole('heading', { name: 'Pay to confirm' })).not.toBeInTheDocument();
  });

  it('shows the real state when the time to pay ends before the payment starts', async () => {
    let expired = false;
    const { user } = open(path, {
      [`GET ${path}`]: () => json(200, expired ? booking('EXPIRED') : booking('PENDING_PAYMENT', { payBefore: inTenMinutes() })),
      [`POST ${path}/payment`]: () => {
        expired = true;
        return apiError(409, 'BOOKING_HOLD_EXPIRED');
      },
    });
    await user.click(await screen.findByRole('button', { name: 'Pay ₹150' }));
    expect(await screen.findByText('Message for BOOKING_HOLD_EXPIRED.')).toBeInTheDocument();
    expect(await screen.findByText('Expired, not paid')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Pay ₹150' })).not.toBeInTheDocument();
  });

  it('cancels after showing the refund', async () => {
    const { calls, user } = open(path, {
      [`GET ${path}`]: () => json(200, booking('CONFIRMED')),
      [`GET ${path}/cancellation-preview`]: () =>
        json(200, { currency: 'INR', paidAmount: 150, refundPercent: 50, refundAmount: 75 }),
      [`POST ${path}/cancel`]: () =>
        json(200, booking('REFUNDED', {
          cancellation: { at: '2030-01-02T10:00:00Z', by: 'DRIVER' },
          refunds: [{ amount: 75, currency: 'INR', percent: 50, status: 'SUCCEEDED' }],
        })),
    });
    await user.click(await screen.findByRole('button', { name: 'Cancel booking' }));
    expect(await screen.findByText('You paid ₹150. Cancelling now refunds ₹75 (50%).')).toBeInTheDocument();
    expect(sent(calls, `POST ${path}/cancel`)).toHaveLength(0);
    await user.type(screen.getByLabelText('Reason (optional)'), 'Plans changed');
    await user.click(screen.getByRole('button', { name: 'Yes, cancel booking' }));
    expect(await screen.findByText('Your booking has been cancelled.')).toBeInTheDocument();
    expect(screen.getByText('Cancelled by you. ₹75 (50%) was refunded.')).toBeInTheDocument();
    expect(sent(calls, `POST ${path}/cancel`)[0]?.body).toEqual({ reason: 'Plans changed' });
  });
});

describe('lists', () => {
  const page = (items: object[], extra: object = {}) =>
    json(200, { items, page: 0, size: 10, totalItems: items.length, totalPages: 1, ...extra });

  it('separates upcoming, past and all bookings, and pages through them', async () => {
    const { calls, user } = open('/bookings', {
      'GET /bookings': ({ key }) =>
        key.includes('PAST')
          ? page([{ ...summary, chargerName: 'Old one', status: 'COMPLETED' }], { totalItems: 11, totalPages: 2 })
          : page([{ ...summary, status: 'CONFIRMED' }]),
    });
    expect(await screen.findByText('Driveway wall box')).toBeInTheDocument();
    expect(calls.at(-1)?.key).toBe(
      'GET /bookings?page=0&size=10&period=UPCOMING&status=PENDING_PAYMENT,CONFIRMED,IN_PROGRESS,DISPUTED',
    );
    await user.click(screen.getByRole('link', { name: 'Past' }));
    expect(await screen.findByText('Completed')).toBeInTheDocument();
    expect(screen.queryByText('Driveway wall box')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Next' }));
    await screen.findByText('Page 2 of 2');
    expect(calls.at(-1)?.key).toBe('GET /bookings?page=1&size=10&period=PAST');
    await user.click(screen.getByRole('link', { name: 'All' }));
    await waitFor(() => expect(calls.at(-1)?.key).toBe('GET /bookings?page=0&size=10'));
  });

  it('starts the dashboard with what needs attention', async () => {
    open('/dashboard', {
      'GET /vehicles': () => json(200, []),
      'GET /profile': () => json(200, { ...profile, phone: null }),
      'GET /bookings': ({ key }) => page(key.endsWith('status=PENDING_PAYMENT') ? [summary] : []),
    });
    expect(await screen.findByRole('heading', { name: 'Hello, Asha' })).toBeInTheDocument();
    const todo = screen.getByRole('region', { name: 'Needs your attention' });
    expect(within(todo).getByRole('link', { name: 'Go to payment for Driveway wall box' })).toHaveAttribute('href', '/bookings/EVS-ABC234');
    expect(within(todo).getByText('Add your mobile number')).toBeInTheDocument();
    expect(within(todo).getByText('Add your vehicle')).toBeInTheDocument();
    expect(screen.getByText('You have no confirmed bookings ahead.')).toBeInTheDocument();
  });
});
