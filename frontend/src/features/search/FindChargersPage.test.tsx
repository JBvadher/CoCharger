import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, useLocation } from 'react-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { apiError, charger, chargerPage, json, mockApi, type Call } from '../../test/mockApi';
import FindChargersPage from './FindChargersPage';

const pune = {
  ...charger,
  id: 2,
  name: 'Car park fast charger',
  area: 'Koregaon Park',
  city: 'Pune',
  approximateLocation: { latitude: 18.5384, longitude: 73.8915, radiusMeters: 500 },
  chargerType: 'DC',
  connectorTypes: ['CCS2', 'CHADEMO'],
  powerKw: 30,
  pricing: { currency: 'INR', hourlyRate: 350.5 },
  averageRating: 4.46,
  reviewCount: 12,
  coverPhotoId: 9,
  distanceKm: 2.3,
  nextAvailable: { startAt: '2030-01-05T02:30:00Z', localStart: '2030-01-05T08:00:00', timeZone: 'Asia/Kolkata' },
};

function Address() {
  return <output data-testid="address">{useLocation().search}</output>;
}

function open(search = '') {
  render(
    <MemoryRouter initialEntries={[`/chargers${search}`]}>
      <FindChargersPage />
      <Address />
    </MemoryRouter>,
  );
}

const address = () => new URLSearchParams(screen.getByTestId('address').textContent!);
const searches = (calls: Call[]) =>
  calls.filter(({ key }) => key.startsWith('GET /chargers?')).map(({ key }) => new URLSearchParams(key.split('?')[1]));
const lastSearch = (calls: Call[]) => Object.fromEntries(searches(calls).at(-1)!);

/** The location prompt, answered with a position or an error code. */
function answerLocation(answer: { latitude: number; longitude: number } | number) {
  const getCurrentPosition = vi.fn((success: PositionCallback, failure: PositionErrorCallback) => {
    if (typeof answer === 'number') failure({ code: answer } as GeolocationPositionError);
    else success({ coords: answer } as GeolocationPosition);
  });
  vi.stubGlobal('navigator', Object.assign(Object.create(navigator), { geolocation: { getCurrentPosition } }));
  return getCurrentPosition;
}

describe('results', () => {
  it('shows what the API returned on each card', async () => {
    mockApi({ 'GET /chargers': () => chargerPage([pune, charger]) });
    open('?latitude=18.53&longitude=73.87&origin=me');
    expect(await screen.findByRole('heading', { name: '2 chargers within 10 km of your location' })).toBeInTheDocument();
    const [first, second] = within(screen.getByRole('region', { name: 'Results' })).getAllByRole('listitem');

    expect(first).toHaveTextContent('Car park fast charger');
    expect(first).toHaveTextContent('Koregaon Park, Pune, about 2.3 km away');
    await waitFor(() => expect(first).toHaveTextContent('30 kW DC, CCS Combo 2, CHADEMO'));
    expect(first).toHaveTextContent('★ 4.5 (12 reviews)');
    expect(first).toHaveTextContent(/Free Sat, 5 Jan.* from 8 am/i);
    expect(first).toHaveTextContent('₹350.50 per hour');
    expect(first!.querySelector('img')).toHaveAttribute('src', '/api/v1/chargers/2/photos/9');

    expect(second).toHaveTextContent('7.4 kW AC, Type 2');
    expect(second).toHaveTextContent('No reviews yet');
    expect(second).toHaveTextContent('No free times in the next 7 days');
    expect(second).toHaveTextContent('No photo');
    expect(second).not.toHaveTextContent('away');
  });

  it('moves through the pages and starts again at page 1 when the sorting changes', async () => {
    const user = userEvent.setup();
    const calls = mockApi({
      'GET /chargers': ({ key }) => chargerPage([key.includes('page=1') ? pune : charger], { totalItems: 13, totalPages: 2 }),
    });
    open('?place=Pune');
    expect(await screen.findByText('Page 1 of 2')).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Previous' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('link', { name: 'Next' }));
    expect(await screen.findByText('Page 2 of 2')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Car park fast charger' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: '13 chargers for “Pune”' })).toHaveFocus();
    expect(lastSearch(calls)).toMatchObject({ city: 'Pune', page: '1', size: '12' });

    await user.selectOptions(screen.getByLabelText('Sort by'), 'Lowest price');
    expect(await screen.findByText('Page 1 of 2')).toBeInTheDocument();
    expect(lastSearch(calls)).toMatchObject({ city: 'Pune', page: '0', sort: 'price' });
  });

  it('explains errors: retry when the server fails, clear when the address is invalid', async () => {
    const user = userEvent.setup();
    let fail = true;
    mockApi({
      'GET /chargers': ({ key }) => {
        if (key.includes('minPrice=abc')) {
          return apiError(400, 'VALIDATION_FAILED', {
            fieldErrors: [{ field: 'minPrice', code: 'INVALID', message: 'minPrice is not valid.' }],
          });
        }
        return fail ? apiError(500, 'INTERNAL_ERROR') : chargerPage([charger]);
      },
    });
    open('?minPrice=abc');
    expect(await screen.findByRole('alert')).toHaveTextContent('minPrice is not valid.');
    await user.click(screen.getByRole('button', { name: 'Clear search' }));
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(/Something went wrong on our side/));
    fail = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('heading', { name: '1 charger' })).toBeInTheDocument();
  });

  it('ignores a slow answer to an earlier search', async () => {
    const user = userEvent.setup();
    let answerFirst!: (response: Response) => void;
    mockApi({
      'GET /chargers': ({ key }) =>
        key.includes('city=Slow') ? new Promise((resolve) => (answerFirst = resolve)) : chargerPage([charger]),
    });
    open('?place=Slow');
    const field = screen.getByLabelText('City, area or PIN code');
    await user.clear(field);
    await user.type(field, 'Bengaluru{Enter}');
    expect(await screen.findByRole('link', { name: 'Driveway wall box' })).toBeInTheDocument();
    answerFirst(chargerPage([pune]));
    await new Promise((resolve) => setTimeout(resolve));
    expect(screen.queryByRole('link', { name: 'Car park fast charger' })).not.toBeInTheDocument();
  });
});

describe('where to search', () => {
  it.each([
    ['Pune', [{ city: 'Pune' }, { area: 'Pune' }]],
    ['Koregaon Park, Pune', [{ area: 'Koregaon Park', city: 'Pune' }, { city: 'Koregaon Park' }, { area: 'Koregaon Park' }]],
    ['411001', [{ pinCode: '411001' }]],
    ['Pune 411001', [{ pinCode: '411001' }]],
  ])('looks for %s as city, area or PIN code until something matches', async (typed, expected) => {
    const user = userEvent.setup();
    const calls = mockApi({ 'GET /chargers': () => chargerPage([]) });
    open();
    await user.type(screen.getByLabelText('City, area or PIN code'), `${typed}{Enter}`);
    expect(await screen.findByText(/No charger is shared here yet/)).toBeInTheDocument();
    expect(searches(calls).slice(1).map((query) => Object.fromEntries(query))).toEqual(
      expected.map((place) => ({ ...place, page: '0', size: '12' })),
    );
  });

  it('sets a distance around a typed place, measured from the chargers found there', async () => {
    const user = userEvent.setup();
    const calls = mockApi();
    open('?place=Indiranagar&chargerType=AC');
    await screen.findByRole('heading', { name: '1 charger for “Indiranagar”' });
    await user.selectOptions(screen.getByLabelText('Distance'), 'Within 5 km');
    expect(await screen.findByRole('heading', { name: '1 charger within 5 km of Indiranagar' })).toBeInTheDocument();
    expect(lastSearch(calls)).toEqual({
      latitude: '12.974',
      longitude: '77.640',
      radiusKm: '5',
      chargerType: 'AC',
      page: '0',
      size: '12',
    });
  });

  it('asks for the location only on request, rounds it, and lets the visitor change the distance', async () => {
    const user = userEvent.setup();
    const calls = mockApi();
    const ask = answerLocation({ latitude: 12.9715987, longitude: 77.5945627 });
    open('?place=Pune');
    await screen.findByRole('heading', { name: '1 charger for “Pune”' });
    expect(ask).not.toHaveBeenCalled();

    await user.click(screen.getByRole('button', { name: 'Use my location' }));
    expect(await screen.findByRole('heading', { name: '1 charger within 10 km of your location' })).toBeInTheDocument();
    expect(lastSearch(calls)).toEqual({ latitude: '12.972', longitude: '77.595', radiusKm: '10', page: '0', size: '12' });
    expect(screen.getByLabelText('City, area or PIN code')).toHaveValue('');

    await user.selectOptions(screen.getByLabelText('Distance'), 'Within 25 km');
    expect(await screen.findByRole('heading', { name: '1 charger within 25 km of your location' })).toBeInTheDocument();
    expect(lastSearch(calls)).toMatchObject({ radiusKm: '25' });

    // A typed place replaces the location.
    await user.type(screen.getByLabelText('City, area or PIN code'), 'Pune{Enter}');
    await screen.findByRole('heading', { name: '1 charger for “Pune”' });
    expect(lastSearch(calls)).toEqual({ city: 'Pune', page: '0', size: '12' });
  });

  it.each([
    [1, /Location access is off for this site. Search by city/],
    [2, /We couldn’t find your location/],
    [3, /We couldn’t find your location/],
  ])('keeps the results and offers another way when the location fails with code %i', async (code, message) => {
    const user = userEvent.setup();
    const calls = mockApi();
    answerLocation(code);
    open();
    await screen.findByRole('heading', { name: '1 charger' });
    await user.click(screen.getByRole('button', { name: 'Use my location' }));
    expect(screen.getByRole('alert')).toHaveTextContent(message);
    expect(screen.getByRole('button', { name: 'Use my location' })).toBeEnabled();
    expect(screen.getByRole('link', { name: 'Driveway wall box' })).toBeInTheDocument();
    expect(searches(calls)).toHaveLength(1);

    await user.type(screen.getByLabelText('City, area or PIN code'), 'Pune{Enter}');
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('copes with a browser without geolocation', async () => {
    const user = userEvent.setup();
    vi.stubGlobal('navigator', Object.assign(Object.create(navigator), { geolocation: undefined }));
    open();
    await user.click(screen.getByRole('button', { name: 'Use my location' }));
    expect(screen.getByRole('alert')).toHaveTextContent(/search by city, area or PIN code/);
  });
});

describe('filters', () => {
  it('sends every filter to the API, keeps them in the address, and clears them', async () => {
    const user = userEvent.setup();
    const calls = mockApi();
    open('?place=Pune&page=2');
    await screen.findByRole('heading', { name: /for “Pune”/ });
    await user.click(screen.getByRole('button', { name: 'Filters' }));
    const dialog = within(screen.getByRole('dialog', { name: 'Filters' }));

    await user.type(dialog.getByLabelText('Date'), '2030-01-05');
    await user.selectOptions(dialog.getByLabelText('Start time'), '18:30');
    await user.selectOptions(dialog.getByLabelText('Length'), '2 hours');
    await user.click(dialog.getByLabelText('Type 2 (Mennekes)'));
    await user.click(dialog.getByLabelText('CCS Combo 2'));
    await user.selectOptions(dialog.getByLabelText('Charger type'), 'AC');
    await user.type(dialog.getByLabelText('Minimum power (kW)'), '3.3');
    await user.type(dialog.getByLabelText('Maximum power (kW)'), '22');
    await user.type(dialog.getByLabelText('Minimum ₹ per hour'), '50');
    await user.type(dialog.getByLabelText('Maximum ₹ per hour'), '120');
    await user.selectOptions(dialog.getByLabelText('Rating'), '4 or higher');
    await user.click(dialog.getByLabelText('CCTV / security camera'));
    await user.click(dialog.getByRole('button', { name: 'Show chargers' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    // Price and power count once each.
    expect(await screen.findByRole('button', { name: 'Filters (9)' })).toBeInTheDocument();
    await waitFor(() => expect(searches(calls)).toHaveLength(2));
    const sent = searches(calls).at(-1)!;
    expect(sent.getAll('connectorType')).toEqual(['TYPE_2', 'CCS2']);
    expect(Object.fromEntries(sent)).toMatchObject({
      city: 'Pune',
      availableDate: '2030-01-05',
      availableTime: '18:30',
      durationMinutes: '120',
      chargerType: 'AC',
      minPowerKw: '3.3',
      maxPowerKw: '22',
      minPrice: '50',
      maxPrice: '120',
      minRating: '4',
      amenity: 'CCTV',
      page: '0',
    });
    expect(address().get('maxPrice')).toBe('120');
    expect(await screen.findByText(/Free on Sat, 5 Jan.* at 6:30 pm/i)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Filters (9)' }));
    expect(screen.getByLabelText('CCS Combo 2')).toBeChecked();
    expect(screen.getByLabelText('Maximum ₹ per hour')).toHaveValue(120);
    await user.click(screen.getByRole('button', { name: 'Clear filters' }));
    await waitFor(() => expect(lastSearch(calls)).toEqual({ city: 'Pune', page: '0', size: '12' }));
    expect(screen.getByRole('button', { name: 'Filters' })).toBeInTheDocument();
  });

  it('refuses a maximum below the minimum and a time without a date', async () => {
    const user = userEvent.setup();
    const calls = mockApi();
    open();
    await screen.findByRole('heading', { name: '1 charger' });
    await user.click(screen.getByRole('button', { name: 'Filters' }));
    await user.type(screen.getByLabelText('Minimum ₹ per hour'), '100');
    await user.type(screen.getByLabelText('Maximum ₹ per hour'), '90');
    await user.selectOptions(screen.getByLabelText('Start time'), '10:00');
    await user.click(screen.getByRole('button', { name: 'Show chargers' }));
    expect(screen.getByLabelText('Maximum ₹ per hour')).toHaveAccessibleDescription(
      'This must not be lower than the minimum.',
    );
    expect(screen.getByLabelText('Date')).toHaveAccessibleDescription('Choose a date for this time or length.');
    expect(searches(calls)).toHaveLength(1);
  });

  it('offers to remove the filters when nothing matches', async () => {
    const user = userEvent.setup();
    mockApi({ 'GET /chargers': ({ key }) => chargerPage(key.includes('chargerType') ? [] : [charger]) });
    open('?chargerType=DC');
    expect(await screen.findByText(/No charger matches these filters/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Clear filters' }));
    expect(await screen.findByRole('link', { name: 'Driveway wall box' })).toBeInTheDocument();
  });
});

describe('preview', () => {
  const detail = {
    ...charger,
    description: 'Wall box on a driveway.',
    numberOfConnectors: 1,
    tetheredCable: true,
    parkingType: 'DRIVEWAY',
    houseRules: 'Do not block the gate.',
    amenities: [{ code: 'CCTV', name: 'CCTV / security camera' }],
    host: { displayName: 'Priya', memberSince: '2026-01-01' },
    bookingRules: { minDurationMinutes: 30, maxDurationMinutes: 720 },
    photoIds: [5, 6],
  };
  const slot = (localStart: string, maxDurationMinutes: number) => ({ localStart, maxDurationMinutes });

  it('opens from a card without searching again, shows details and free times, and closes', async () => {
    const user = userEvent.setup();
    const calls = mockApi({
      'GET /chargers/1': () => json(200, detail),
      'GET /chargers/1/availability': () =>
        json(200, {
          days: [
            {
              date: '2030-01-05',
              slots: [
                slot('2030-01-05T08:00:00', 60),
                slot('2030-01-05T08:30:00', 30),
                slot('2030-01-05T23:00:00', 120),
                slot('2030-01-05T23:30:00', 90),
              ],
            },
            { date: '2030-01-06', slots: [] },
          ],
        }),
    });
    open();
    await user.click(await screen.findByRole('link', { name: 'Driveway wall box' }));
    const dialog = await screen.findByRole('dialog', { name: 'Driveway wall box' });
    expect(dialog).toHaveTextContent('Do not block the gate.');
    expect(dialog).toHaveTextContent('Priya, member since 2026');
    expect(dialog).toHaveTextContent('30 minutes to 12 hours');
    expect(within(dialog).getByAltText('Driveway wall box, photo 2 of 2')).toBeInTheDocument();
    expect(await within(dialog).findByText(/8 am to 9 am, 11 pm to midnight/i)).toBeInTheDocument();
    expect(within(dialog).getByText('Not free')).toBeInTheDocument();
    expect(address().get('charger')).toBe('1');

    await user.click(within(dialog).getByRole('button', { name: 'Close' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(searches(calls)).toHaveLength(1);
  });

  it('says when a shared link points to a charger that is gone', async () => {
    mockApi({ 'GET /chargers/8': () => apiError(404, 'NOT_FOUND') });
    open('?charger=8');
    expect(await screen.findByText(/no longer listed/)).toBeInTheDocument();
  });
});

describe('map', () => {
  // Leaflet needs a size to work with.
  beforeEach(() => {
    vi.spyOn(HTMLElement.prototype, 'clientWidth', 'get').mockReturnValue(800);
    vi.spyOn(HTMLElement.prototype, 'clientHeight', 'get').mockReturnValue(600);
    return () => vi.restoreAllMocks();
  });

  it('switches between list and map on a phone, with one marker per result that opens the preview', async () => {
    const user = userEvent.setup();
    const calls = mockApi({ 'GET /chargers': () => chargerPage([charger, pune]) });
    open();
    await screen.findByRole('heading', { name: '2 chargers' });
    expect(screen.queryByRole('region', { name: 'Map of chargers' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Show map' }));
    const map = within(await screen.findByRole('region', { name: 'Map of chargers' }, { timeout: 5000 }));
    expect(screen.queryByRole('region', { name: 'Results' })).not.toBeInTheDocument();
    expect(map.getByRole('button', { name: 'Driveway wall box, ₹80 per hour' })).toHaveTextContent('₹80');
    expect(map.getByRole('link', { name: 'OpenStreetMap' })).toBeInTheDocument();
    await user.click(map.getByRole('button', { name: 'Car park fast charger, ₹350.50 per hour' }));
    expect(address().get('charger')).toBe('2');

    await user.click(screen.getByRole('button', { name: 'Close' }));
    map.getByRole('button', { name: /Driveway wall box/ }).focus();
    await user.keyboard('{Enter}');
    expect(address().get('charger')).toBe('1');
    await user.click(screen.getByRole('button', { name: 'Close' }));

    await user.click(screen.getByRole('button', { name: 'Show list' }));
    expect(screen.getByRole('region', { name: 'Results' })).toBeInTheDocument();
    expect(searches(calls)).toHaveLength(1);
  });

  it('shows both on a wide screen and searches the area the visitor moved to', async () => {
    vi.stubGlobal('matchMedia', () => Object.assign(new EventTarget(), { matches: true }));
    const user = userEvent.setup();
    const calls = mockApi();
    open('?latitude=12.972&longitude=77.595&radiusKm=5&origin=me&chargerType=AC');
    const map = within(await screen.findByRole('region', { name: 'Map of chargers' }, { timeout: 5000 }));
    expect(screen.getByRole('region', { name: 'Results' })).toBeInTheDocument();
    await map.findByRole('button', { name: /Driveway wall box/ });
    expect(screen.queryByRole('button', { name: 'Search this area' })).not.toBeInTheDocument();

    await user.click(map.getByRole('button', { name: 'Zoom out' }));
    await user.click(await screen.findByRole('button', { name: 'Search this area' }));
    expect(await screen.findByRole('heading', { name: /within \d+ km of the map centre/ })).toBeInTheDocument();
    const sent = lastSearch(calls);
    expect(sent).toMatchObject({ latitude: '12.972', longitude: '77.595', chargerType: 'AC' });
    expect(Number(sent.radiusKm)).toBeGreaterThan(5);
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Search this area' })).not.toBeInTheDocument());

    await user.click(screen.getByRole('button', { name: 'Hide map' }));
    expect(screen.queryByRole('region', { name: 'Map of chargers' })).not.toBeInTheDocument();
  });
});
