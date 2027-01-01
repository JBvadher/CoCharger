import { describe, expect, it } from 'vitest';
import { apiError, json, mockApi, tokens } from '../test/mockApi';
import { apiGet, apiSend } from './client';
import { currentAccess, login, logout, restoreSession } from './session';

const keys = (calls: { key: string }[]) => calls.map((call) => call.key);

describe('session', () => {
  it('sends the access token and keeps it out of browser storage', async () => {
    const calls = mockApi({ 'POST /auth/login': () => tokens('secret'), 'GET /thing': () => json(200, 1) });
    await login('a@example.com', 'charge2go');
    await apiGet('/thing');
    expect(calls.at(-1)?.authorization).toBe('Bearer secret');
    expect(localStorage).toHaveLength(0);
    expect(sessionStorage).toHaveLength(0);
    expect(document.cookie).toBe('');
  });

  it('refreshes once for parallel calls with an expired token, then repeats them', async () => {
    let refreshes = 0;
    const calls = mockApi({
      'POST /auth/refresh': () => tokens(`token-${++refreshes}`),
      'GET /a': ({ authorization }) => (authorization === 'Bearer token-2' ? json(200, 'a') : apiError(401, 'TOKEN_EXPIRED')),
      'POST /b': ({ authorization }) => (authorization === 'Bearer token-2' ? json(200, 'b') : apiError(401, 'TOKEN_EXPIRED')),
    });
    await restoreSession();
    await expect(Promise.all([apiGet('/a'), apiSend('POST', '/b', { x: 1 })])).resolves.toEqual(['a', 'b']);
    expect(refreshes).toBe(2); // page load + one shared refresh
    expect(calls.filter((c) => c.key === 'POST /b').map((c) => c.body)).toEqual([{ x: 1 }, { x: 1 }]);
  });

  it('ends the session when the refresh is refused, without looping', async () => {
    const calls = mockApi({ 'POST /auth/login': () => tokens(), 'GET /a': () => apiError(401, 'UNAUTHENTICATED') });
    await login('a@example.com', 'charge2go');
    await expect(apiGet('/a')).rejects.toMatchObject({ status: 401 });
    expect(keys(calls)).toEqual(['POST /auth/login', 'GET /a', 'POST /auth/refresh']);
    expect(currentAccess()).toBeNull();
  });

  it('keeps the session when the server is unreachable during a refresh', async () => {
    mockApi({
      'POST /auth/login': () => tokens(),
      'POST /auth/refresh': () => Promise.reject(new TypeError('offline')),
      'GET /a': () => apiError(401, 'TOKEN_EXPIRED'),
    });
    await login('a@example.com', 'charge2go');
    await expect(apiGet('/a')).rejects.toMatchObject({ code: 'NETWORK_ERROR' });
    expect(currentAccess()?.token).toBe('token-1');
  });

  it('never repeats a request as another user', async () => {
    const calls = mockApi({
      'POST /auth/login': () => tokens('old', { id: 7 }),
      'POST /auth/refresh': () => tokens('new', { id: 8 }),
      'PUT /profile': () => apiError(401, 'UNAUTHENTICATED'),
    });
    await login('a@example.com', 'charge2go');
    await expect(apiSend('PUT', '/profile', {})).rejects.toMatchObject({ status: 401 });
    expect(keys(calls).filter((key) => key === 'PUT /profile')).toHaveLength(1);
    expect(currentAccess()?.userId).toBe(8);
  });

  it('runs a login after a refresh that is already on its way', async () => {
    let answer = (_: Response) => {};
    const calls = mockApi({
      'POST /auth/refresh': () => new Promise((resolve) => (answer = resolve)),
      'POST /auth/login': () => tokens('fresh'),
    });
    const restoring = restoreSession();
    const loggingIn = login('a@example.com', 'charge2go');
    await Promise.resolve();
    expect(keys(calls)).toEqual(['POST /auth/refresh']);
    answer(apiError(401, 'UNAUTHENTICATED'));
    await Promise.all([restoring, loggingIn]);
    expect(currentAccess()?.token).toBe('fresh');
  });

  it('stays logged in when logout fails', async () => {
    mockApi({ 'POST /auth/login': () => tokens(), 'POST /auth/logout': () => apiError(500, 'INTERNAL_ERROR') });
    await login('a@example.com', 'charge2go');
    await expect(logout()).rejects.toMatchObject({ status: 500 });
    expect(currentAccess()).not.toBeNull();
  });
});
