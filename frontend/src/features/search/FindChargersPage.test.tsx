import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { expect, it } from 'vitest';
import FindChargersPage from './FindChargersPage';

it('labels the listings as samples, filters them, and recovers from an empty result', async () => {
  const user = userEvent.setup();
  render(
    <MemoryRouter>
      <FindChargersPage />
    </MemoryRouter>,
  );
  expect(screen.getByText(/These are sample listings/)).toBeInTheDocument();
  expect(screen.getAllByRole('listitem')).toHaveLength(6);

  await user.type(screen.getByLabelText('City or area'), 'bengaluru');
  await user.selectOptions(screen.getByLabelText('Connector'), 'TYPE_2');
  await user.click(screen.getByRole('button', { name: 'Search' }));
  expect(screen.getAllByRole('listitem')).toHaveLength(2);

  await user.selectOptions(screen.getByLabelText('Charging speed'), 'DC');
  await user.click(screen.getByRole('button', { name: 'Search' }));
  expect(screen.getByText(/No sample charger matches/)).toBeInTheDocument();

  await user.click(screen.getByRole('button', { name: 'Clear search' }));
  expect(screen.getAllByRole('listitem')).toHaveLength(6);
  expect(screen.getByLabelText('City or area')).toHaveValue('');
});
