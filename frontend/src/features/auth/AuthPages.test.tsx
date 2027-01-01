import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import LoginPage from './LoginPage';
import RegisterPage from './RegisterPage';
import { validateRegister } from './validation';

describe('login and registration shells', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('reports missing login fields and focuses the first one', async () => {
    const user = userEvent.setup();
    render(<LoginPage />, { wrapper: MemoryRouter });
    await user.click(screen.getByRole('button', { name: 'Log in' }));
    expect(screen.getByLabelText('Email')).toHaveFocus();
    expect(screen.getByLabelText('Email')).toHaveAccessibleDescription('Enter your email address.');
    expect(screen.getByText('Enter your password.')).toBeInTheDocument();
  });

  it('sends nothing for a valid registration and says so', async () => {
    const fetchMock = vi.fn();
    vi.stubGlobal('fetch', fetchMock);
    const user = userEvent.setup();
    render(<RegisterPage />, { wrapper: MemoryRouter });
    await user.type(screen.getByLabelText('Full name'), 'Asha Rao');
    await user.type(screen.getByLabelText('Email'), 'asha@example.com');
    await user.type(screen.getByLabelText('Password'), 'charge2go');
    await user.click(screen.getByRole('button', { name: 'Sign up' }));
    expect(screen.getByText('Accept the terms to create an account.')).toBeInTheDocument();

    await user.click(screen.getByRole('checkbox'));
    await user.click(screen.getByRole('button', { name: 'Sign up' }));
    expect(screen.getByRole('status')).toHaveTextContent('Nothing was sent or saved');
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it.each(['short1', 'lettersonly', '12345678', `a1${'é'.repeat(36)}`, 'A1@example.com'])(
    'rejects the password %s like the backend does',
    (password) => {
      const errors = validateRegister({ fullName: 'A', email: 'a1@example.com', password, acceptTerms: true });
      expect(Object.keys(errors)).toEqual(['password']);
    },
  );
});
