import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { describe, expect, it } from 'vitest';
import App from '../../app/App';
import { apiError, json, mockApi, tokens } from '../../test/mockApi';
import { validateRegister } from './validation';

function renderAt(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  );
  return userEvent.setup();
}

async function fillLogin(user: ReturnType<typeof userEvent.setup>) {
  await user.type(await screen.findByLabelText('Email'), 'asha@example.com');
  await user.type(screen.getByLabelText('Password'), 'charge2go{Enter}');
}

async function fillRegistration(user: ReturnType<typeof userEvent.setup>) {
  await user.type(screen.getByLabelText('Full name'), ' Asha Rao ');
  await user.type(screen.getByLabelText('Email'), 'asha@example.com');
  await user.type(screen.getByLabelText('Password'), 'charge2go');
  await user.click(screen.getByRole('checkbox'));
  await user.click(screen.getByRole('button', { name: 'Sign up' }));
}

describe('login', () => {
  it('reports missing fields, focuses the first one and sends nothing', async () => {
    const calls = mockApi();
    const user = renderAt('/login');
    await user.click(screen.getByRole('button', { name: 'Log in' }));
    expect(screen.getByLabelText('Email')).toHaveFocus();
    expect(screen.getByLabelText('Email')).toHaveAccessibleDescription('Enter your email address.');
    expect(screen.getByText('Enter your password.')).toBeInTheDocument();
    expect(calls.map((c) => c.key)).toEqual(['POST /auth/refresh']);
  });

  it('opens the page the visitor asked for', async () => {
    mockApi({ 'POST /auth/login': () => tokens(), 'GET /addresses': () => json(200, []) });
    const user = renderAt('/account/addresses');
    expect(await screen.findByText('Log in to open that page.')).toBeInTheDocument();
    await fillLogin(user);
    expect(await screen.findByRole('heading', { level: 1, name: 'Addresses' })).toBeInTheDocument();
  });

  it.each([
    [401, 'INVALID_CREDENTIALS', {}, 'Message for INVALID_CREDENTIALS.'],
    [423, 'LOGIN_LOCKED', { details: { retryAfterSeconds: 890 } }, 'Too many failed attempts. Try again in 15 minutes.'],
    [429, 'RATE_LIMITED', {}, 'Too many attempts. Wait a minute and try again.'],
    [500, 'INTERNAL_ERROR', { requestId: 'r1' }, 'Something went wrong on our side. Try again in a moment. If it keeps happening, quote reference r1.'],
  ])('explains a %i %s answer', async (status, code, extra, message) => {
    mockApi({ 'POST /auth/login': () => apiError(status, code, extra) });
    const user = renderAt('/login');
    await fillLogin(user);
    expect(await screen.findByRole('alert')).toHaveTextContent(message);
    expect(screen.getByLabelText('Email')).toHaveValue('asha@example.com');
  });

  it('shows progress and sends a double click only once', async () => {
    const calls = mockApi({ 'POST /auth/login': () => new Promise(() => {}) });
    const user = renderAt('/login');
    await fillLogin(user);
    await user.click(screen.getByRole('button', { name: 'Logging in…' }));
    expect(calls.filter((c) => c.key === 'POST /auth/login')).toHaveLength(1);
  });
});

describe('registration', () => {
  it('creates the account, logs in and opens the profile', async () => {
    const calls = mockApi({ 'POST /auth/register': () => json(201, {}), 'POST /auth/login': () => tokens() });
    const user = renderAt('/register');
    await fillRegistration(user);
    expect(await screen.findByRole('heading', { level: 1, name: 'Profile' })).toBeInTheDocument();
    expect(calls.find((c) => c.key === 'POST /auth/register')?.body).toEqual({
      fullName: 'Asha Rao',
      email: 'asha@example.com',
      password: 'charge2go',
      acceptTerms: true,
    });
  });

  it('puts "already registered" on the email field', async () => {
    mockApi({ 'POST /auth/register': () => apiError(409, 'EMAIL_ALREADY_REGISTERED') });
    const user = renderAt('/register');
    await fillRegistration(user);
    expect(await screen.findByText('This email already has an account. Log in instead.')).toBeInTheDocument();
    expect(screen.getByLabelText('Email')).toHaveFocus();
  });

  it('sends the visitor to the login page when only the login fails', async () => {
    mockApi({ 'POST /auth/register': () => json(201, {}), 'POST /auth/login': () => apiError(429, 'RATE_LIMITED') });
    const user = renderAt('/register');
    await fillRegistration(user);
    expect(await screen.findByText('Your account is ready. Log in to use it.')).toBeInTheDocument();
  });

  it.each(['short1', 'lettersonly', '12345678', `a1${'é'.repeat(36)}`, 'A1@example.com'])(
    'rejects the password %s like the backend does',
    (password) => {
      const errors = validateRegister({ fullName: 'A', email: 'a1@example.com', password, acceptTerms: true });
      expect(Object.keys(errors).filter((name) => errors[name])).toEqual(['password']);
    },
  );
});

describe('logout and protected routes', () => {
  it('logs out from a protected page and closes it', async () => {
    const calls = mockApi({ 'POST /auth/refresh': () => tokens(), 'POST /auth/logout': () => json(204, null) });
    const user = renderAt('/account/profile');
    await user.click(await screen.findByRole('button', { name: 'Log out' }));
    expect(await screen.findByText('You have logged out.')).toBeInTheDocument();
    expect(calls.some((c) => c.key === 'POST /auth/logout')).toBe(true);
    expect(screen.queryByRole('navigation', { name: 'Account' })).not.toBeInTheDocument();
  });

  it('says so when logout fails', async () => {
    mockApi({ 'POST /auth/refresh': () => tokens(), 'POST /auth/logout': () => Promise.reject(new TypeError()) });
    const user = renderAt('/account/profile');
    await user.click(await screen.findByRole('button', { name: 'Log out' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('You are still logged in.');
  });

  it('restores the session on page load', async () => {
    mockApi({ 'POST /auth/refresh': () => tokens() });
    renderAt('/account');
    expect(screen.getByText('Loading your account…')).toBeInTheDocument();
    expect(await screen.findByRole('heading', { level: 1, name: 'Profile' })).toBeInTheDocument();
  });

  it('offers a retry, not a login, when the server is unreachable', async () => {
    let online = false;
    mockApi({ 'POST /auth/refresh': () => (online ? tokens() : Promise.reject(new TypeError())) });
    const user = renderAt('/account/profile');
    const retry = await screen.findByRole('button', { name: 'Try again' });
    online = true;
    await user.click(retry);
    expect(await screen.findByRole('heading', { level: 1, name: 'Profile' })).toBeInTheDocument();
  });

  it('asks for a login when the session ends while in use', async () => {
    let restored = false;
    mockApi({
      'POST /auth/refresh': () => {
        if (restored) return apiError(401, 'UNAUTHENTICATED');
        restored = true;
        return tokens();
      },
      'GET /profile': () => apiError(401, 'UNAUTHENTICATED'),
    });
    renderAt('/account/profile');
    expect(await screen.findByText(/^(Your session has ended|Log in to open)/)).toHaveTextContent('Your session has ended');
  });

  it.each([
    ['/host', ['DRIVER'], 'You don’t have access to this page'],
    ['/admin/users', ['DRIVER', 'HOST'], 'You don’t have access to this page'],
    ['/host', ['DRIVER', 'HOST'], 'Page not found'],
    ['/admin/users', ['ADMIN', 'DRIVER'], 'Page not found'],
  ] as const)('opens %s for roles %s as "%s"', async (path, roles, heading) => {
    mockApi({ 'POST /auth/refresh': () => tokens('t', { roles: [...roles] }) });
    renderAt(path);
    expect(await screen.findByRole('heading', { level: 1, name: heading })).toBeInTheDocument();
  });

  it('sends visitors from role pages to the login page', async () => {
    renderAt('/admin');
    expect(await screen.findByRole('heading', { level: 1, name: 'Log in' })).toBeInTheDocument();
  });

  it('shows account links instead of login links on public pages', async () => {
    mockApi({ 'POST /auth/refresh': () => tokens() });
    renderAt('/faq');
    expect(await screen.findByRole('link', { name: 'My account' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Sign up', hidden: false })).toHaveAttribute('href', '/register'); // footer only
  });
});

describe('password change', () => {
  it('uses the new access token, clears the fields and keeps the session', async () => {
    const calls = mockApi({
      'POST /auth/refresh': () => tokens('old'),
      'POST /users/me/password': () => tokens('new'),
    });
    const user = renderAt('/account/password');
    await user.type(await screen.findByLabelText('Current password'), 'charge2go');
    await user.type(screen.getByLabelText('New password'), 'charge3go');
    await user.type(screen.getByLabelText('Repeat new password'), 'charge3g');
    await user.click(screen.getByRole('button', { name: 'Change password' }));
    expect(screen.getByText('The two new passwords don’t match.')).toBeInTheDocument();

    await user.type(screen.getByLabelText('Repeat new password'), 'o{Enter}');
    expect(await screen.findByText('Your password has been changed.')).toBeInTheDocument();
    expect(screen.getByLabelText('Current password')).toHaveValue('');
    await user.click(screen.getByRole('link', { name: 'Profile' }));
    await screen.findByLabelText('Full name');
    expect(calls.at(-1)).toMatchObject({ key: 'GET /profile', authorization: 'Bearer new' });
  });

  it('shows a wrong current password on its field', async () => {
    mockApi({
      'POST /auth/refresh': () => tokens(),
      'POST /users/me/password': () =>
        apiError(400, 'VALIDATION_FAILED', {
          fieldErrors: [{ field: 'currentPassword', code: 'INCORRECT', message: 'Current password is incorrect.' }],
        }),
    });
    const user = renderAt('/account/password');
    await user.type(await screen.findByLabelText('Current password'), 'wrong');
    await user.type(screen.getByLabelText('New password'), 'charge3go');
    await user.type(screen.getByLabelText('Repeat new password'), 'charge3go{Enter}');
    expect(await screen.findByText('Current password is incorrect.')).toBeInTheDocument();
    expect(screen.getByLabelText('Current password')).toHaveFocus();
  });
});
