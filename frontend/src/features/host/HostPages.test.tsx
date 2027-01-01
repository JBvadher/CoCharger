import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import App from '../../app/App';
import { apiError, json, mockApi, profile, tokens } from '../../test/mockApi';
import type { Listing, Onboarding } from './api';

const LISTING = '/host/chargers/5';

const listing = (changes: Partial<Listing> = {}): Listing => ({
  id: 5,
  name: 'Indiranagar driveway',
  status: 'DRAFT',
  description: 'Easy to reach.',
  propertyType: 'HOUSE',
  address: {
    addressLine1: '12, 4th Cross',
    city: 'Bengaluru',
    state: 'Karnataka',
    pinCode: '560038',
    country: 'IN',
    latitude: 12.9784,
    longitude: 77.6408,
  },
  chargerType: 'AC',
  connectorTypes: ['TYPE_2'],
  powerKw: 7.4,
  numberOfConnectors: 1,
  tetheredCable: false,
  parkingType: 'DRIVEWAY',
  amenities: [{ code: 'CCTV', name: 'CCTV / security camera' }],
  pricing: { currency: 'INR', hourlyRate: 80 },
  photos: [{ id: 3, cover: true }],
  missingFields: [],
  canSubmit: true,
  ...changes,
});

const onboarding = (changes: Partial<Onboarding> = {}): Onboarding => ({
  status: 'VERIFIED',
  hostType: 'INDIVIDUAL',
  displayName: 'Asha',
  business: {},
  agreement: { currentVersion: 'v1', upToDate: true },
  verifications: [],
  progress: { steps: [], canSubmit: false },
  ...changes,
});

const steps = (...done: string[]) =>
  (['HOST_PROFILE', 'BUSINESS_DETAILS', 'IDENTITY_DOCUMENT', 'PAYOUT_DETAILS', 'HOST_AGREEMENT', 'SUBMISSION'] as const).map(
    (step) => ({ step, complete: done.includes(step) }),
  );

const availability = {
  timeZone: 'Asia/Kolkata',
  configured: false,
  weeklyWindows: [],
  bookingRules: {},
  platformLimits: { minDurationMinutes: 30, maxDurationMinutes: 720, advanceBookingDays: 30, minNoticeMinutes: 30 },
  blocks: [],
  bookingsOutsideSchedule: 0,
};

function open(path: string, handlers: Parameters<typeof mockApi>[0] = {}, host = true) {
  const calls = mockApi({
    'POST /auth/refresh': () => tokens('token-1', { roles: host ? ['DRIVER', 'HOST'] : ['DRIVER'] }),
    'GET /host/onboarding': () => json(200, onboarding()),
    [`GET ${LISTING}`]: () => json(200, listing()),
    [`GET ${LISTING}/photos/3`]: () => new Response(new Blob(['x'], { type: 'image/jpeg' })),
    [`GET ${LISTING}/availability`]: () => json(200, availability),
    ...handlers,
  });
  render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  );
  return { calls, user: userEvent.setup() };
}

const sent = (calls: ReturnType<typeof mockApi>, key: string) => calls.filter((call) => call.key === key).at(-1)?.body;

beforeEach(() => {
  // jsdom has no object URLs.
  URL.createObjectURL = vi.fn(() => 'blob:photo');
  URL.revokeObjectURL = vi.fn();
});

describe('becoming a host', () => {
  it('says what is missing before a driver can start', async () => {
    open('/host/onboarding', {}, false);
    expect(await screen.findByRole('link', { name: 'Add your mobile number' })).toHaveAttribute('href', '/account/profile');
    expect(screen.queryByRole('button', { name: 'Start hosting' })).not.toBeInTheDocument();
  });

  it('adds the host role to the account and shows the steps', async () => {
    let host = false;
    const { calls, user } = open('/host/onboarding', {
      'POST /auth/refresh': () => tokens('token-1', { roles: host ? ['DRIVER', 'HOST'] : ['DRIVER'] }),
      'GET /profile': () => json(200, { ...profile, phone: '+919876543210' }),
      'POST /users/me/host-capability': () => {
        host = true;
        return json(200, {});
      },
      'GET /host/onboarding': () =>
        json(200, onboarding({ status: 'DRAFT', progress: { steps: steps('HOST_PROFILE'), canSubmit: false } })),
    });
    await user.type(await screen.findByLabelText('Name drivers will see'), 'Asha');
    await user.click(screen.getByRole('button', { name: 'Start hosting' }));
    expect(await screen.findByText('1 of 5 steps done')).toBeInTheDocument();
    expect(sent(calls, 'POST /users/me/host-capability')).toEqual({ hostType: 'INDIVIDUAL', displayName: 'Asha', bio: null });
  });

  it('checks and uploads a document, then opens the next step', async () => {
    const draft = onboarding({ status: 'DRAFT', progress: { steps: steps(), canSubmit: false } });
    const { calls, user } = open('/host/onboarding/identity', {
      'GET /host/onboarding': () => json(200, draft),
      'POST /host/onboarding/documents': () => json(200, draft),
    });
    await user.click(await screen.findByRole('button', { name: 'Upload and continue' }));
    expect(screen.getByText('Choose a file.')).toBeInTheDocument();
    await user.selectOptions(screen.getByLabelText('Document'), 'PAN');
    await user.type(screen.getByLabelText(/^Last 4/), '123F');
    await user.upload(screen.getByLabelText('File'), new File(['%PDF'], 'pan.pdf', { type: 'application/pdf' }));
    await user.click(screen.getByRole('button', { name: 'Upload and continue' }));
    expect(await screen.findByRole('heading', { name: 'Bank account' })).toBeInTheDocument();
    expect(sent(calls, 'POST /host/onboarding/documents')).toMatchObject({ documentType: 'PAN', documentLast4: '123F' });
  });

  it('shows why the details were rejected and submits them again', async () => {
    const { user } = open('/host/onboarding', {
      'GET /host/onboarding': () =>
        json(
          200,
          onboarding({ status: 'REJECTED', rejectionReason: 'Blurry PAN', progress: { steps: steps(), canSubmit: true } }),
        ),
      'POST /host/onboarding/submit': () => json(200, onboarding({ status: 'SUBMITTED' })),
    });
    expect(await screen.findByText('Blurry PAN')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Submit for verification' }));
    expect(await screen.findByText('Waiting for review')).toBeInTheDocument();
    expect(screen.queryByRole('navigation', { name: 'Host verification steps' })).not.toBeInTheDocument();
  });
});

describe('dashboard and list', () => {
  const row = { id: 5, name: 'Indiranagar driveway', status: 'REJECTED', updatedAt: '2027-01-01T08:00:00Z' };
  const page = (items: object[]) => json(200, { items, page: 0, size: 10, totalItems: items.length, totalPages: 1 });

  it('keeps drivers out', async () => {
    open('/host', {}, false);
    expect(await screen.findByText(/only open to hosts/)).toBeInTheDocument();
  });

  it('shows the rejection reason with a way to fix it', async () => {
    open('/host', {
      'GET /host/chargers': () => page([row]),
      [`GET ${LISTING}`]: () => json(200, listing({ status: 'REJECTED', rejectionReason: 'No parking photo' })),
    });
    expect(await screen.findByText('Not approved: No parking photo')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Fix and resubmit Indiranagar driveway' })).toHaveAttribute('href', LISTING);
  });

  it('publishes an approved listing and archives only after confirmation', async () => {
    let status = 'APPROVED';
    const { calls, user } = open('/host/chargers', {
      'GET /host/chargers': () => page([{ ...row, status }]),
      [`POST ${LISTING}/resume`]: () => {
        status = 'PUBLISHED';
        return json(200, listing({ status: 'PUBLISHED' }));
      },
      [`POST ${LISTING}/archive`]: () => apiError(409, 'CHARGER_HAS_ACTIVE_BOOKINGS'),
    });
    await user.click(await screen.findByRole('button', { name: 'Go live: Indiranagar driveway' }));
    expect(await screen.findByText('“Indiranagar driveway” is live now.')).toBeInTheDocument();

    await user.click(await screen.findByRole('button', { name: 'Archive: Indiranagar driveway' }));
    expect(calls.some(({ key }) => key.endsWith('/archive'))).toBe(false);
    await user.click(screen.getByRole('button', { name: 'Yes, archive' }));
    expect(await screen.findByText('Message for CHARGER_HAS_ACTIVE_BOOKINGS.')).toBeInTheDocument();
  });
});

describe('listing form', () => {
  it('only lets verified hosts start, and creates a draft', async () => {
    const { calls, user } = open('/host/chargers/new', {
      'POST /host/chargers': () => json(201, listing({ address: undefined, missingFields: ['address'] })),
      [`GET ${LISTING}`]: () => json(200, listing({ address: undefined, missingFields: ['address'] })),
    });
    await user.type(await screen.findByLabelText('Name of the listing'), 'Home');
    await user.click(screen.getByRole('button', { name: 'Save and continue' }));
    expect(screen.getByText('Enter a name of at least 5 characters.')).toBeInTheDocument();
    await user.type(screen.getByLabelText('Name of the listing'), ' charger');
    expect(screen.queryByText('Enter a name of at least 5 characters.')).not.toBeInTheDocument();
    await user.selectOptions(screen.getByLabelText('Where is the charger?'), 'HOUSE');
    await user.type(screen.getByLabelText('Description'), 'Nice');
    await user.click(screen.getByRole('button', { name: 'Save and continue' }));
    expect(await screen.findByRole('heading', { name: 'Location' })).toBeInTheDocument();
    expect(sent(calls, 'POST /host/chargers')).toEqual({ name: 'Home charger', propertyType: 'HOUSE', description: 'Nice' });
  });

  it('sends hosts who are not verified to the verification', async () => {
    open('/host/chargers/new', { 'GET /host/onboarding': () => json(200, onboarding({ status: 'SUBMITTED' })) });
    expect(await screen.findByRole('link', { name: 'Go to your host verification' })).toBeInTheDocument();
  });

  it('keeps the rest of the listing when one step is saved', async () => {
    const { calls, user } = open(`${LISTING}/price`, { [`PUT ${LISTING}`]: () => json(200, listing()) });
    const rate = await screen.findByLabelText('Price per hour (₹)');
    await user.clear(rate);
    await user.type(rate, '80.505');
    await user.click(screen.getByRole('button', { name: 'Save and continue' }));
    expect(screen.getByText(/^Enter an amount from/)).toBeInTheDocument();
    await user.type(rate, '{Backspace}');
    await user.click(screen.getByRole('button', { name: 'Save and continue' }));
    expect(await screen.findByRole('heading', { name: 'Photos' })).toBeInTheDocument();
    expect(sent(calls, `PUT ${LISTING}`)).toMatchObject({
      pinCode: '560038',
      latitude: 12.9784,
      connectorTypes: ['TYPE_2'],
      amenities: ['CCTV'],
      pricing: { hourlyRate: '80.50' },
    });
  });

  it('offers connectors that fit the charger type and checks the power range', async () => {
    const { user } = open(`${LISTING}/specifications`);
    expect(await screen.findByRole('checkbox', { name: 'Type 2' })).toBeChecked();
    await user.click(screen.getByRole('radio', { name: /^DC/ }));
    expect(screen.queryByRole('checkbox', { name: 'Type 2' })).not.toBeInTheDocument();
    expect(screen.getByRole('checkbox', { name: 'CCS Combo 2' })).not.toBeChecked();
    const power = screen.getByLabelText('Power in kW');
    await user.clear(power);
    await user.type(power, '400');
    await user.click(screen.getByRole('button', { name: 'Save and continue' }));
    expect(screen.getByText(/^Enter 5 to 350 kW for DC/)).toBeInTheDocument();
    expect(screen.getByText('Choose at least one connector.')).toBeInTheDocument();
  });

  it('asks before unsaved entries are lost', async () => {
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);
    const { user } = open(`${LISTING}/price`);
    await user.type(await screen.findByLabelText('Price per hour (₹)'), '5');
    await user.click(screen.getByRole('link', { name: /Basics/ }));
    expect(confirm).toHaveBeenCalledOnce();
    expect(screen.getByRole('heading', { name: 'Price' })).toBeInTheDocument();
    confirm.mockRestore();
  });

  it('uploads photos one by one and names the file that was refused', async () => {
    let uploads = 0;
    const { user } = open(`${LISTING}/photos`, {
      [`POST ${LISTING}/photos`]: () =>
        ++uploads === 1
          ? json(200, listing({ photos: [{ id: 3, cover: true }, { id: 4, cover: false }] }))
          : apiError(400, 'VALIDATION_FAILED', {
              fieldErrors: [{ field: 'file', code: 'IMAGE_TOO_SMALL', message: 'Too small.' }],
            }),
      [`GET ${LISTING}/photos/4`]: () => new Response(new Blob(['y'])),
    });
    await user.upload(await screen.findByLabelText('Add photos'), [
      new File(['a'], 'a.jpg', { type: 'image/jpeg' }),
      new File(['b'], 'b.jpg', { type: 'image/jpeg' }),
    ]);
    expect(await screen.findByText('b.jpg: Too small.')).toBeInTheDocument();
    expect(screen.getByText('Photo added.')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: '2 of 10 photos' })).toBeInTheDocument();
  });

  it('saves weekly hours after checking them', async () => {
    const { calls, user } = open(`${LISTING}/availability`, {
      [`PUT ${LISTING}/availability`]: () => json(200, { ...availability, configured: true }),
    });
    await user.click(await screen.findByRole('button', { name: 'Save and continue' }));
    expect(await screen.findByText('Add opening hours for at least one day.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Add hours on Monday' }));
    await user.click(screen.getByRole('button', { name: 'Add hours on Monday' }));
    await user.click(screen.getByRole('button', { name: 'Save and continue' }));
    expect(screen.getByText('These hours overlap with others on Monday.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Remove Monday, hours 1' }));
    expect(screen.queryByText('These hours overlap with others on Monday.')).not.toBeInTheDocument();
    await user.selectOptions(screen.getByLabelText('Shortest booking'), '60');
    await user.click(screen.getByRole('button', { name: 'Save and continue' }));
    expect(await screen.findByRole('heading', { name: 'Check and submit' })).toBeInTheDocument();
    expect(sent(calls, `PUT ${LISTING}/availability`)).toEqual({
      customWindows: [{ dayOfWeek: 'MONDAY', start: '08:00', end: '22:00' }],
      minBookingMinutes: 60,
    });
  });
});

describe('approval', () => {
  it('lists what is missing instead of a submit button', async () => {
    open(LISTING, {
      [`GET ${LISTING}`]: () => json(200, listing({ canSubmit: false, missingFields: ['photos'], photos: [] })),
    });
    const content = await screen.findByRole('region', { name: 'Check and submit' });
    expect(within(content).getByRole('link', { name: 'Photos' })).toHaveAttribute('href', `${LISTING}/photos`);
    expect(screen.queryByRole('button', { name: 'Submit for approval' })).not.toBeInTheDocument();
  });

  it('shows the rejection reason and locks the listing after it is submitted again', async () => {
    const { user } = open(LISTING, {
      [`GET ${LISTING}`]: () => json(200, listing({ status: 'REJECTED', rejectionReason: 'No parking photo' })),
      [`POST ${LISTING}/submit`]: () => json(200, listing({ status: 'SUBMITTED', canSubmit: false })),
    });
    expect(await screen.findByText('No parking photo')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Submit again' }));
    expect(await screen.findByText('Your listing has been submitted for approval.')).toBeInTheDocument();
    expect(screen.queryByText('No parking photo')).not.toBeInTheDocument();
    const nav = within(screen.getByRole('navigation', { name: 'Listing steps' }));
    expect(nav.queryByRole('link', { name: /Price/ })).not.toBeInTheDocument();
    expect(nav.getByRole('link', { name: /Availability/ })).toBeInTheDocument();
  });

  it('says when a change to a live listing sends it back to review', async () => {
    const { user } = open(`${LISTING}/specifications`, {
      [`GET ${LISTING}`]: () => json(200, listing({ status: 'PUBLISHED' })),
      [`PUT ${LISTING}`]: () => json(200, listing({ status: 'SUBMITTED' })),
    });
    expect(await screen.findByText(/^If you change the type/)).toBeInTheDocument();
    await user.click(await screen.findByRole('button', { name: 'Save changes' }));
    expect(await screen.findByText(/^Your changes are saved. Because/)).toBeInTheDocument();
    expect(screen.getByText('Waiting for review')).toBeInTheDocument();
  });
});
