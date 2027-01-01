import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { expect, it } from 'vitest';
import App from '../../app/App';
import { apiError, json, mockApi, tokens } from '../../test/mockApi';

const nexon = {
  id: 1,
  manufacturer: 'Tata',
  model: 'Nexon EV',
  connectorTypes: ['CCS2'],
  compatibleConnectorTypes: ['CCS2', 'TYPE_2'],
  batteryCapacityKwh: 40.5,
  acChargingKw: 7.2,
  imageKey: 'vehicles/7/a.jpg',
  isDefault: true,
};
const comet = { ...nexon, id: 2, manufacturer: 'MG', model: 'Comet', imageKey: undefined, isDefault: false };

function open(handlers: Parameters<typeof mockApi>[0]) {
  const calls = mockApi({ 'POST /auth/refresh': () => tokens(), ...handlers });
  render(
    <MemoryRouter initialEntries={['/vehicles']}>
      <App />
    </MemoryRouter>,
  );
  return { calls, user: userEvent.setup() };
}

it('adds a vehicle after checking it, and shows the server’s own objections on the field', async () => {
  let refuse = true;
  const list: object[] = [];
  const { calls, user } = open({
    'GET /vehicles': () => json(200, list),
    'POST /vehicles': ({ body }) => {
      if (refuse) {
        return apiError(400, 'VALIDATION_FAILED', {
          fieldErrors: [{ field: 'acChargingKw', code: 'AC_NOT_SUPPORTED', message: 'Add the AC connector.' }],
        });
      }
      list.push({ ...nexon, ...(body as object) });
      return json(201, list[0]);
    },
  });
  await user.click(await screen.findByRole('button', { name: 'Add a vehicle' }));
  await user.type(screen.getByLabelText('Make'), 'Tata');
  await user.type(screen.getByLabelText('Model'), 'Nexon EV');
  await user.type(screen.getByLabelText('Battery size (kWh)'), '400');
  await user.type(screen.getByLabelText('Maximum AC charging (kW)'), '7.2');
  await user.click(screen.getByRole('button', { name: 'Save vehicle' }));
  expect(screen.getByText('Choose at least one connector.')).toBeInTheDocument();
  expect(screen.getByText('Enter 1 to 300 kWh, such as 40.5.')).toBeInTheDocument();
  expect(calls.some(({ key }) => key === 'POST /vehicles')).toBe(false);

  await user.click(screen.getByLabelText('CCS Combo 2'));
  await user.clear(screen.getByLabelText('Battery size (kWh)'));
  await user.type(screen.getByLabelText('Battery size (kWh)'), '40.5{Enter}');
  expect(await screen.findByText('Add the AC connector.')).toBeInTheDocument();

  refuse = false;
  await user.click(screen.getByRole('button', { name: 'Save vehicle' }));
  expect(await screen.findByText('Your vehicle has been saved.')).toBeInTheDocument();
  expect(await screen.findByRole('heading', { name: 'Tata Nexon EV' })).toBeInTheDocument();
  expect(calls.filter(({ key }) => key === 'POST /vehicles').at(-1)?.body).toEqual({
    manufacturer: 'Tata',
    model: 'Nexon EV',
    connectorTypes: ['CCS2'],
    batteryCapacityKwh: 40.5,
    acChargingKw: 7.2,
  });
});

it('edits without losing what the form does not show, and changes which vehicle is used first', async () => {
  const { calls, user } = open({
    'GET /vehicles': () => json(200, [nexon, comet]),
    'PUT /vehicles/1': () => json(200, nexon),
    'POST /vehicles/2/set-default': () => json(200, comet),
  });
  await user.click(await screen.findByRole('button', { name: 'Edit Tata Nexon EV' }));
  await user.type(screen.getByLabelText('Year (optional)'), '2024{Enter}');
  await screen.findByText('Your vehicle has been saved.');
  expect(calls.find(({ key }) => key === 'PUT /vehicles/1')?.body).toMatchObject({
    modelYear: 2024,
    imageKey: 'vehicles/7/a.jpg',
  });
  await user.click(screen.getByRole('button', { name: 'Use MG Comet first' }));
  expect(await screen.findByText('MG Comet is now used first.')).toBeInTheDocument();
});

it('says why a vehicle with a booking cannot be deleted', async () => {
  const { user } = open({
    'GET /vehicles': () => json(200, [nexon]),
    'DELETE /vehicles/1': () => apiError(409, 'VEHICLE_IN_USE'),
  });
  await user.click(await screen.findByRole('button', { name: 'Delete Tata Nexon EV' }));
  await user.click(screen.getByRole('button', { name: 'Yes, delete' }));
  expect(await screen.findByRole('alert')).toHaveTextContent('Message for VEHICLE_IN_USE.');
  expect(screen.getByRole('heading', { name: 'Tata Nexon EV' })).toBeInTheDocument();
});
