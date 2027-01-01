import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { describe, expect, it } from 'vitest';
import App from '../../app/App';
import { apiError, json, mockApi, profile, tokens } from '../../test/mockApi';

const home = {
  id: 1,
  type: 'HOME',
  label: null,
  line1: '12 MG Road',
  line2: null,
  landmark: null,
  locality: null,
  city: 'Pune',
  stateRegion: 'Maharashtra',
  postalCode: '411001',
  countryCode: 'IN',
  latitude: 18.5,
  longitude: 73.8,
};

function open(path: string, handlers: Parameters<typeof mockApi>[0]) {
  const calls = mockApi({ 'POST /auth/refresh': () => tokens(), ...handlers });
  render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  );
  return { calls, user: userEvent.setup() };
}

describe('profile', () => {
  it('saves details and the mobile number separately', async () => {
    const { calls, user } = open('/account/profile', {
      'PUT /profile': ({ body }) => json(200, { ...profile, ...(body as object) }),
      'PUT /profile/phone': () => json(200, { ...profile, phone: '+919876543210' }),
    });
    await user.clear(await screen.findByLabelText('City (optional)'));
    await user.click(screen.getByRole('button', { name: 'Save details' }));
    expect(await screen.findByText('Your details have been saved.')).toBeInTheDocument();
    expect(calls.at(-1)?.body).toEqual({ fullName: 'Asha Rao', city: null });

    await user.type(screen.getByLabelText('Your number'), '98765 43210{Enter}');
    expect(screen.getByText(/^Enter the number with its country code/)).toBeInTheDocument();
    await user.clear(screen.getByLabelText('Your number'));
    await user.type(screen.getByLabelText('Your number'), '+91 98765 43210{Enter}');
    expect(await screen.findByText('+919876543210 (not verified yet)')).toBeInTheDocument();
  });

  it('offers a retry when loading fails', async () => {
    let fails = true;
    const { user } = open('/account/profile', {
      'GET /profile': () => (fails ? apiError(500, 'INTERNAL_ERROR') : json(200, profile)),
    });
    const retry = await screen.findByRole('button', { name: 'Try again' });
    fails = false;
    await user.click(retry);
    expect(await screen.findByLabelText('Full name')).toHaveValue('Asha Rao');
  });
});

describe('addresses', () => {
  it('adds the first address after checking it', async () => {
    const { calls, user } = open('/account/addresses', {
      'GET /addresses': () => json(200, []),
      'POST /addresses': ({ body }) => json(201, { ...(body as object), id: 5 }),
    });
    expect(await screen.findByText('You haven’t added an address yet.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Add an address' }));
    await user.type(screen.getByLabelText('House or building, street'), '4 Park Street');
    await user.type(screen.getByLabelText('City'), 'Kolkata');
    await user.type(screen.getByLabelText('PIN code'), '7000');
    await user.click(screen.getByRole('button', { name: 'Save address' }));
    expect(screen.getByText('Enter the 6-digit PIN code.')).toBeInTheDocument();
    await user.type(screen.getByLabelText('PIN code'), '16{Enter}');
    expect(await screen.findByText('Your address has been saved.')).toBeInTheDocument();
    expect(screen.getByText('Kolkata, 700016')).toBeInTheDocument();
    expect(calls.at(-1)?.body).toMatchObject({ type: 'HOME', line2: null, countryCode: 'IN', latitude: null });
  });

  it('keeps stored coordinates unless the place changes', async () => {
    const { calls, user } = open('/account/addresses', {
      'GET /addresses': () => json(200, [home]),
      'PUT /addresses/1': ({ body }) => json(200, { ...(body as object), id: 1 }),
    });
    await user.click(await screen.findByRole('button', { name: 'Edit Home' }));
    await user.type(screen.getByLabelText('Name for this address (optional)'), 'Flat{Enter}');
    await user.click(await screen.findByRole('button', { name: 'Edit Flat' }));
    expect(calls.at(-1)?.body).toMatchObject({ label: 'Flat', latitude: 18.5, longitude: 73.8 });

    await user.clear(screen.getByLabelText('City'));
    await user.type(screen.getByLabelText('City'), 'Mumbai{Enter}');
    await screen.findByText('Your address has been saved.');
    expect(calls.at(-1)?.body).toMatchObject({ city: 'Mumbai', latitude: null, longitude: null });
  });

  it('deletes only after confirmation', async () => {
    const { calls, user } = open('/account/addresses', {
      'GET /addresses': () => json(200, [home]),
      'DELETE /addresses/1': () => json(204, null),
    });
    await user.click(await screen.findByRole('button', { name: 'Delete Home' }));
    expect(screen.getByRole('button', { name: 'Keep it' })).toHaveFocus();
    await user.click(screen.getByRole('button', { name: 'Keep it' }));
    expect(calls.some((c) => c.key.startsWith('DELETE'))).toBe(false);

    await user.click(screen.getByRole('button', { name: 'Delete Home' }));
    await user.click(screen.getByRole('button', { name: 'Yes, delete' }));
    expect(await screen.findByText('The address has been deleted.')).toBeInTheDocument();
    expect(within(screen.getByRole('main')).queryByText('12 MG Road')).not.toBeInTheDocument();
  });
});
